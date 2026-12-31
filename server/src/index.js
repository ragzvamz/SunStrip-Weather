import { AIRPORTS, TEST_CITIES, area, covered } from "./places.js";
import { fetchMet, fetchStations, fetchWa } from "./sources.js";
import { airportSees, compose, rainLine, rainSigns, tempAt } from "./weather.js";
import { load, save } from "./store.js";
import { page, report } from "./report.js";
import { fetchPage, PAGE } from "./naqi.js";
import { privacy } from "./privacy.js";

const HOUR = 3600, RETRY = 600, KEEP = 24 * HOUR;
const clock = () => Math.floor(Date.now() / 1000);
const AQ = ["aq:0", "aq:1", "aq:2", "aq:3", "aq:4", "aq:5"]; // pages of the NAQI feed
const reply = (body, status = 200) => new Response(JSON.stringify(body), {
  status, headers: { "Content-Type": "application/json", "Cache-Control": "no-store", "X-Content-Type-Options": "nosniff" } });

// Fresh data for one area, from the cache where possible. A source that fails
// leaves its older data in place and is asked again after 10 minutes.
async function gather(env, place, state, now, mayFetchMet = true) {
  const mk = `met:${place.id}`, wk = `wa:${place.id}`, { cache, set } = state;
  const entries = [], calls = { met: 0, weatherapi: 0 }, errors = [];
  const oldMet = cache[mk]?.body ? cache[mk] : null, oldWa = cache[wk]?.body ? cache[wk] : null;
  const due = c => !c || c.expires <= now;
  // Near the daily allowance, areas not seen lately go without air quality first.
  const room = state.calls < set.dailyCalls * (cache[wk] ? 1 : 0.8);

  const job = async (key, source, old, run) => {
    calls[source]++;
    try {
      const got = { k: key, fetched: now, ...(await run()) };
      entries.push(got); return got;
    } catch (e) {
      errors.push(e.message);
      // Remember the failure, but keep the real age of the data.
      entries.push({ k: key, body: old?.body ?? null, fetched: old?.fetched ?? 0, modified: old?.modified ?? null, expires: now + RETRY });
      return old;
    }
  };
  const [met, wa] = await Promise.all([
    !set.useMet ? null : mayFetchMet && due(cache[mk]) ? job(mk, "met", oldMet, () => fetchMet(env, place, oldMet, now)) : oldMet,
    !set.useWeatherApi ? null : due(cache[wk]) && room ? job(wk, "weatherapi", oldWa, () => fetchWa(env, place, now)) : oldWa,
  ]);
  state.calls += calls.weatherapi;
  return {
    met: met && now - met.fetched < KEEP ? met : null,
    wa: wa && now - wa.fetched <= HOUR ? wa : null, // never used past their 60 minutes
    entries, calls, errors,
  };
}

async function weather(url, env, ctx) {
  const lat = parseFloat(url.searchParams.get("lat")), lon = parseFloat(url.searchParams.get("lon"));
  const offset = Number(url.searchParams.get("offset") ?? 330); // minutes from UTC; India by default
  if (!Number.isFinite(lat) || !Number.isFinite(lon) || !Number.isInteger(offset) || Math.abs(offset) > 840) return reply({ error: "bad_request" }, 400);
  if (!covered(lat, lon)) return reply({ error: "not_covered" }, 404);
  const now = clock(), place = area(lat, lon);
  const state = await load(env, ["stations", ...AQ, `met:${place.id}`, `wa:${place.id}`], now);
  const g = await gather(env, place, state, now);
  if (g.entries.length) ctx.waitUntil(save(env, g.entries, g.calls, now));
  const out = compose({ place, met: g.met, wa: g.wa, stations: state.cache.stations?.body, naqi: AQ.map(k => state.cache[k]?.body), now, offset, set: state.set });
  return out ? reply(out) : reply({ error: "no_data" }, 503);
}

// Every 10 minutes: read all stations in one call, then log the test cities.
const status = (env, now, errors) => env.DB.prepare(`INSERT OR REPLACE INTO cache VALUES ('status', ?, ?, 0, NULL)`)
  .bind(JSON.stringify({ errors: [...new Set(errors)] }), now);

export async function run(env, now) {
  // Written first and replaced at the end, so a task that is cut off is visible in /health.
  await status(env, now, ["the last task started but did not finish"]).run();
  try { await tick(env, now); }
  catch (e) { await status(env, now, [`the last task failed: ${e.name}`]).run(); }
}

async function tick(env, now) {
  const first = await load(env, ["stations"], now), set = first.set, was = first.cache.stations?.body ?? {};
  let stations = was;
  const errors = [], entries = [], calls = { stations: 1, met: 0, weatherapi: 0 };
  try {
    stations = Object.fromEntries(Object.entries({ ...was, ...(await fetchStations(env, AIRPORTS)) }).filter(([, s]) => now - s.t < 3 * HOUR));
    entries.push({ k: "stations", body: stations, fetched: now, expires: now + RETRY, modified: null });
  } catch (e) { errors.push(e.message); }

  // The NAQI feed changes once an hour. It is large, so each run reads one page and stays
  // inside the free processing limit. All of India takes about 40 minutes.
  if (env.DATAGOV_KEY) {
    const { cache } = await load(env, ["aq:0"], now), first = cache["aq:0"]?.body;
    const n = first ? Math.floor(now / RETRY) % Math.min(AQ.length, Math.ceil((first.total || 1) / PAGE)) : 0;
    calls.naqi = 1;
    try { entries.push({ k: AQ[n], body: await fetchPage(env, n), fetched: now, expires: now + HOUR, modified: null }); }
    catch (e) { errors.push(e.message); }
  }

  const news = TEST_CITIES.filter(c => stations[c.station] && stations[c.station].t !== was[c.station]?.t)
    .map(c => ({ ...c, s: stations[c.station], place: area(stations[c.station].lat, stations[c.station].lon) }));
  const samples = [], rain = [];
  if (news.length) {
    const state = await load(env, news.flatMap(n => [`met:${n.place.id}`, `wa:${n.place.id}`]), now);
    let turns = 4; // forecasts read in one run, to stay inside the free processing limit
    for (let i = 0; i < news.length; i += 3) await Promise.all(news.slice(i, i + 3).map(async n => {
      const old = state.cache[`met:${n.place.id}`], mine = (!old || old.expires <= now) && turns-- > 0;
      const g = await gather(env, n.place, state, now, mine);
      entries.push(...g.entries); errors.push(...g.errors);
      calls.met += g.calls.met; calls.weatherapi += g.calls.weatherapi;
      const wa = g.wa?.body, met = g.met?.body;
      samples.push([n.station, n.s.t, n.s.temp, met ? tempAt(met.hours, n.s.t) : null,
        wa && Math.abs(wa.at - n.s.t) <= 45 * 60 ? wa.temp : null, n.s.rain ? 1 : 0,
        wa || met ? (rainLine(wa, met, n.s.t, set, { ...n.s, rain: false }).expected ? 1 : 0) : null]);
      const signs = rainSigns(met, n.s.t), soon = (wa?.hours ?? []).filter(h => h.chance !== null && h.t + HOUR > n.s.t && h.t < n.s.t + 12 * HOUR);
      rain.push([n.station, n.s.t, met ? Math.round(signs.mm12 * 10) / 10 : null, soon.length ? Math.max(...soon.map(h => h.chance)) : null, airportSees(n.s, signs.mm6, set) ? 1 : 0]);
    }));
  }
  const more = [
    env.DB.prepare(`INSERT OR IGNORE INTO samples SELECT value->>0, value->>1, value->>2, value->>3, value->>4, value->>5, value->>6 FROM json_each(?)`).bind(JSON.stringify(samples)),
    env.DB.prepare(`INSERT OR IGNORE INTO rainlog SELECT value->>0, value->>1, value->>2, value->>3, value->>4 FROM json_each(?)`).bind(JSON.stringify(rain)),
    status(env, now, errors),
  ];
  if (now % 86400 < RETRY) more.push( // once a day
    env.DB.prepare("DELETE FROM cache WHERE fetched < ? AND expires < ?").bind(now - 2 * 86400, now),
    env.DB.prepare("DELETE FROM samples WHERE obs < ?").bind(now - 60 * 86400),
    env.DB.prepare("DELETE FROM rainlog WHERE obs < ?").bind(now - 60 * 86400),
    env.DB.prepare("DELETE FROM usage WHERE day < ?").bind(new Date((now - 60 * 86400) * 1000).toISOString().slice(0, 10)));
  await save(env, entries, calls, now, more);
}

async function health(env) {
  const now = clock(), s = await load(env, ["stations", "status", "aq:0"], now), st = s.cache.stations, last = s.cache.status;
  const age = t => (t ? Math.round((now - t) / 60) : null);
  const ok = !!last && now - last.fetched < 30 * 60 && !!st && now - st.fetched < HOUR;
  return reply({ ok, lastRunMinutesAgo: age(last?.fetched), stationsMinutesAgo: age(st?.fetched), stations: Object.keys(st?.body ?? {}).length,
    naqiMinutesAgo: age(s.cache["aq:0"]?.fetched),
    weatherApiCallsToday: s.calls, dailyAllowance: s.set.dailyCalls, problems: last?.body.errors ?? ["the 10-minute task has not run yet"] }, ok ? 200 : 503);
}

export default {
  async fetch(req, env, ctx) {
    if (req.method !== "GET") return reply({ error: "not_allowed" }, 405);
    const url = new URL(req.url);
    try {
      if (url.pathname === "/v1/weather") return await weather(url, env, ctx);
      if (url.pathname === "/privacy") return privacy();
      if (url.pathname === "/health") return await health(env);
      if (url.pathname === "/report" || url.pathname === "/report.json") {
        const days = Math.min(30, Math.max(1, parseInt(url.searchParams.get("days") ?? "7", 10) || 7));
        const { results } = await env.DB.prepare("SELECT * FROM samples WHERE obs > ?").bind(clock() - days * 86400).all();
        const r = report(results);
        return url.pathname === "/report.json" ? reply(r) : new Response(page(r, days), { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "no-store" } });
      }
      return reply({ error: "not_found" }, 404);
    } catch { return reply({ error: "server" }, 500); } // no detail, so nothing private can leak
  },
  async scheduled(event, env) { await run(env, Math.floor(event.scheduledTime / 1000)); },
};
