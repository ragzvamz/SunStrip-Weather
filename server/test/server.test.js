// Runs the whole server in Cloudflare's own engine, with stand-in feeds.
import test, { after, before, beforeEach } from "node:test";
import assert from "node:assert/strict";
import { readFileSync } from "node:fs";
import { build } from "esbuild";
import { Miniflare, Response as R } from "miniflare";
import { metReply, waReply, metar } from "./fake.js";

let mf, db, seen, feeds, script;
const now = () => Math.floor(Date.now() / 1000), KEY = "test-key-not-real";
const CITIES = [["VOBL", 13.2, 77.71], ["VABB", 19.09, 72.87], ["VIDP", 28.57, 77.1], ["VOMM", 12.99, 80.17], ["VECC", 22.65, 88.45], ["VOHS", 17.24, 78.43], ["VAAH", 23.07, 72.63], ["VEGT", 26.1, 91.59], ["VOCI", 10.15, 76.4], ["VILK", 26.76, 80.89]];
const ok = (j, h = {}) => new R(JSON.stringify(j), { headers: { "Content-Type": "application/json", ...h } });
const start = async bindings => {
  const m = new Miniflare({ modules: true, script, compatibilityDate: "2026-08-06", d1Databases: ["DB"], bindings,
    outboundService: async req => { const u = new URL(req.url); seen.push({ host: u.hostname, path: u.pathname, q: u.searchParams, headers: req.headers }); return feeds[u.hostname](u, req); } });
  const d = await m.getD1Database("DB");
  for (const s of readFileSync("schema.sql", "utf8").replace(/--.*$/gm, "").split(";")) if (s.trim()) await d.prepare(s).run();
  return [m, d];
};
before(async () => {
  script = (await build({ entryPoints: ["src/index.js"], bundle: true, format: "esm", write: false })).outputFiles[0].text;
  [mf, db] = await start({ CONTACT: "test@example.com", WEATHERAPI_KEY: KEY });
});
after(() => mf.dispose());
beforeEach(async () => {
  seen = [];
  const read = now() - 900; // one fixed reading time, as an airport would send
  feeds = { "api.met.no": () => ok(metReply(now()), { "Last-Modified": "Thu, 24 Dec 2026 05:00:00 GMT" }), "api.weatherapi.com": () => ok(waReply(now())),
    "aviationweather.gov": () => ok(CITIES.map(([id, a, b]) => metar(id, a, b, read, 25))) };
  await db.batch(["cache", "usage", "settings", "samples", "rainlog"].map(t => db.prepare(`DELETE FROM ${t}`)));
});
const ask = async (p = "/v1/weather?lat=12.9716&lon=77.5946") => { const r = await mf.dispatchFetch("http://x" + p); const text = await r.text(); await new Promise(f => setTimeout(f, 60)); return { status: r.status, text, json: r.headers.get("content-type").includes("json") ? JSON.parse(text) : null }; };
const tick = async t => { const w = await mf.getWorker(); await w.scheduled({ scheduledTime: new Date((t ?? now()) * 1000), cron: "*/10 * * * *" }); };
const hits = h => seen.filter(s => s.host === h).length;

test("one request fills the cache, the next costs nothing", async () => {
  const a = await ask(); assert.equal(a.status, 200); assert.equal(a.json.air.pm25, 48); assert.equal(a.json.now.kind, "estimate");
  const met = seen.find(s => s.host === "api.met.no");
  assert.equal(met.headers.get("user-agent"), "SunStripWeather/0.1 test@example.com");
  assert.deepEqual([met.q.get("lat"), met.q.get("lon")], ["13", "77.6"]); // only the area leaves the server
  await ask("/v1/weather?lat=12.99&lon=77.61");
  assert.equal(hits("api.met.no"), 1); assert.equal(hits("api.weatherapi.com"), 1);
});
test("the 10-minute task stores stations and logs 10 cities", async () => {
  await tick(); assert.equal(hits("aviationweather.gov"), 1); assert.equal(hits("api.met.no"), 4);
  const { results } = await db.prepare("SELECT * FROM samples").all(); assert.equal(results.length, 10); assert.equal(results.filter(r => r.wa === 26).length, 10);
  const o = await ask("/v1/weather?lat=13.2&lon=77.7"); assert.equal(o.json.now.kind, "measured"); assert.equal(o.json.now.temp, 25);
  await tick(); assert.equal((await db.prepare("SELECT count(*) n FROM samples").first()).n, 10); // same readings are not logged twice
  const h = await ask("/health"); assert.equal(h.status, 200); assert.equal(h.json.stations, 10); assert.deepEqual(h.json.problems, []);
  assert.equal(h.json.weatherApiCallsToday, 10);
  const p = await ask("/report"); assert.match(p.text, /Bengaluru/); assert.match(p.text, /1\.0°C/);
});
test("a task that crashes says so", async () => {
  await db.prepare("ALTER TABLE samples RENAME TO hidden").run();
  await tick(); const h = await ask("/health"); await db.prepare("ALTER TABLE hidden RENAME TO samples").run();
  assert.equal(h.json.lastRunMinutesAgo, 0); assert.match(h.json.problems[0], /failed/); assert.equal(h.status, 503);
});
test("the second station address is tried when the first fails", async () => {
  const good = feeds["aviationweather.gov"]; feeds["aviationweather.gov"] = u => (u.pathname.startsWith("/api/data") ? new R("", { status: 404 }) : good());
  await tick(); assert.equal((await ask("/health")).json.stations, 10);
});
test("MET Norway down: the backup answers, and is not hammered", async () => {
  feeds["api.met.no"] = () => new R("", { status: 503 });
  const a = await ask(); assert.equal(a.json.forecast.source, "weatherapi"); assert.equal(a.json.now.temp, 26);
  await ask(); assert.equal(hits("api.met.no"), 1);
});
test("WeatherAPI.com down: temperature still works, air quality is empty", async () => {
  feeds["api.weatherapi.com"] = () => new R("{}", { status: 403 });
  const a = await ask(); assert.equal(a.status, 200); assert.equal(a.json.air, null); assert.equal(a.json.now.temp, 24);
});
test("nonsense from a source is treated as a failure", async () => {
  feeds["api.met.no"] = () => new R("<html>"); feeds["api.weatherapi.com"] = () => ok({ hello: 1 });
  const a = await ask(); assert.equal(a.status, 503); assert.equal(a.json.error, "no_data");
});
test("an unchanged forecast is asked for politely and kept", async () => {
  await ask(); await db.prepare("UPDATE cache SET expires = 0 WHERE k LIKE 'met:%'").run();
  feeds["api.met.no"] = () => new R(null, { status: 304 });
  const a = await ask(); assert.equal(a.json.forecast.source, "met");
  assert.equal(seen.filter(s => s.host === "api.met.no")[1].headers.get("if-modified-since"), "Thu, 24 Dec 2026 05:00:00 GMT");
});
test("near the daily allowance, new areas lose air quality first", async () => {
  await ask(); await db.batch([db.prepare("UPDATE usage SET calls = 2600 WHERE source = 'weatherapi'"), db.prepare("UPDATE cache SET expires = 0 WHERE k LIKE 'wa:%'")]);
  assert.equal((await ask("/v1/weather?lat=19.07&lon=72.87")).json.air, null);
  assert.equal((await ask()).json.air.pm25, 48); assert.equal(hits("api.weatherapi.com"), 2);
  await db.batch([db.prepare("UPDATE usage SET calls = 3200 WHERE source = 'weatherapi'"), db.prepare("UPDATE cache SET expires = 0 WHERE k LIKE 'wa:%'")]);
  await ask(); assert.equal(hits("api.weatherapi.com"), 2);
});
test("readings older than 60 minutes from WeatherAPI.com are never shown", async () => {
  await ask(); await db.prepare("UPDATE cache SET fetched = fetched - 3700, expires = 0 WHERE k LIKE 'wa:%'").run();
  feeds["api.weatherapi.com"] = () => new R("", { status: 500 }); assert.equal((await ask()).json.air, null);
});
test("switches work without republishing", async () => {
  await db.batch([["useMet", "false"], ["rainChance", "5"], ["stationKm", "oops"]].map(([k, v]) => db.prepare("INSERT INTO settings VALUES (?, ?)").bind(k, v)));
  const a = await ask(); assert.equal(a.json.forecast.source, "weatherapi"); assert.equal(a.json.rain.expected, true); assert.equal(hits("api.met.no"), 0);
});
test("bad requests, other countries, and no secrets in replies", async () => {
  assert.equal((await ask("/v1/weather?lat=abc&lon=1")).status, 400); assert.equal((await ask("/v1/weather?lat=51.5&lon=-0.1")).status, 404); assert.equal((await ask("/x")).status, 404); assert.equal(seen.length, 0);
  feeds["api.weatherapi.com"] = () => { throw new Error("boom"); };
  await tick(); for (const p of ["/v1/weather?lat=13&lon=77.6", "/health", "/report", "/report.json"]) assert.ok(!(await ask(p)).text.includes(KEY));
  assert.ok(!JSON.stringify((await db.prepare("SELECT * FROM cache").all()).results).includes(KEY));
});
test("without a contact address MET Norway is never called", async () => {
  const [m] = await start({ CONTACT: "", WEATHERAPI_KEY: KEY });
  const r = await m.dispatchFetch("http://x/v1/weather?lat=13&lon=77.6"); assert.equal((await r.json()).forecast.source, "weatherapi"); assert.equal(hits("api.met.no"), 0); await m.dispose();
});
test("the privacy policy opens without data or a key", async () => {
  const p = await ask("/privacy"); assert.equal(p.status, 200); assert.match(p.text, /privacy policy/); assert.match(p.text, /mailto:[^"@]+@[^"]+"/); assert.match(p.text, /AVRV Studios/);
});
test("the NAQI feed is read in pages once a key is set, and never shows the key", async () => {
  const D = "data-key-not-real", [m, d] = await start({ CONTACT: "test@example.com", WEATHERAPI_KEY: KEY, DATAGOV_KEY: D });
  const t = new Date((now() + 19800 - 3600) * 1000).toISOString(), stamp = `${t.slice(8, 10)}-${t.slice(5, 7)}-${t.slice(0, 4)} ${t.slice(11, 19)}`;
  const rows = Array.from({ length: 1003 }, (_, i) => ({ station: i < 1000 ? `S${i}` : "Mine - KSPCB", last_update: stamp, latitude: i < 1000 ? "28.6" : "12.95", longitude: i < 1000 ? "77.2" : "77.6", pollutant_id: ["PM2.5", "PM10", "NO2"][i % 3], avg_value: "77" }));
  feeds["api.data.gov.in"] = u => { const o = +u.searchParams.get("offset"); return ok({ total: rows.length, records: rows.slice(o, o + +u.searchParams.get("limit")) }); };
  const w = await m.getWorker(), odd = Math.floor(now() / 1200) * 1200 - 600, run = t => w.scheduled({ scheduledTime: new Date(t * 1000), cron: "*/10 * * * *" });
  await run(odd - 600); await run(odd);
  const text = await (await m.dispatchFetch("http://x/v1/weather?lat=12.97&lon=77.59")).text(), a = JSON.parse(text).air;
  assert.equal(a.estimated, false); assert.equal(a.india.value, 77); assert.equal(a.station.name, "Mine");
  feeds["api.data.gov.in"] = () => new R("no", { status: 403 });
  await run(odd + 1200 > now() ? now() : odd + 1200);
  const h = await (await m.dispatchFetch("http://x/health")).text(); assert.match(h, /naqi 403/); assert.ok(!h.includes(D) && !text.includes(D));
  await d.prepare("SELECT 1").first(); await m.dispose();
});
