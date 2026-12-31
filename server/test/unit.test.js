import test from "node:test";
import assert from "node:assert/strict";
import { area, covered, km } from "../src/places.js";
import { readMet, readStations, readWa } from "../src/sources.js";
import { DEFAULTS, compose, fromMet, fromWa, indiaAqi, nearestStation, rainLine, tempAt } from "../src/weather.js";
import { RULE_SINCE, rainScore, report, page } from "../src/report.js";
import { dustOf, nearest, readPage, readTime } from "../src/naqi.js";
import { metReply, waReply, metar } from "./fake.js";

const now = Date.parse("2026-12-24T12:30:00Z") / 1000; // 6 pm in India
const place = area(12.97, 77.59);
const build = (o = {}) => compose({ place, now, offset: 330, set: DEFAULTS, stations: {},
  met: { body: readMet(metReply(now)), fetched: now }, wa: { body: readWa(waReply(now, { peak: 33.3 })), fetched: now }, ...o });

test("a position becomes an area about 11 km wide", () => {
  assert.deepEqual(area(12.9716, 77.5946), { id: "130_776", lat: 13, lon: 77.6 });
  assert.ok(covered(12.97, 77.59)); assert.ok(!covered(51.5, -0.1));
  assert.ok(Math.abs(km({ lat: 12.97, lon: 77.59 }, { lat: 13.1989, lon: 77.7068 }) - 28.4) < 0.5);
});
test("air quality steps match India's table", () => {
  for (const [pm, v, r] of [[0, 0, "good"], [30, 50, "good"], [60, 100, "satisfactory"], [90, 200, "moderate"], [120, 300, "poor"], [250, 400, "very_poor"], [900, 500, "severe"]])
    assert.deepEqual(indiaAqi(pm), { value: v, rating: r });
});
test("condition words", () => {
  assert.equal(fromMet("heavyrainshowersandthunder_day"), "thunder"); assert.equal(fromMet("lightrainshowers_night"), "light_rain");
  assert.equal(fromMet("fair_day"), "partly_cloudy"); assert.equal(fromMet("cloudy"), "cloudy"); assert.equal(fromMet("clearsky_night"), "clear");
  assert.equal(fromMet("heavysleet"), "snow"); assert.equal(fromMet(null), null);
  assert.equal(fromWa(1195), "heavy_rain"); assert.equal(fromWa(1000), "clear"); assert.equal(fromWa(1225), "snow");
});
test("station reports: rain, nearby rain, humidity, broken values", () => {
  const s = readStations([metar("A", 1, 1, 100, 30, { wxString: "-RA BR" }), metar("B", 1, 1, 100, 30, { wxString: "VCSH" }), metar("C", 1, 1, 100, 30, { wxString: "+TSRA" }),
    metar("D", 1, 1, 100, null), metar("E", 1, 1, 100, 88), metar("F", 1, 1, 100, 20, { wxString: "VCRA" }), metar("A", 1, 1, 50, 10)]);
  assert.deepEqual(Object.keys(s), ["A", "B", "C", "F"]);
  assert.deepEqual([s.A.rain, s.B.rain, s.C.rain, s.C.thunder, s.F.rain, s.A.temp], [true, false, true, true, false, 30]);
  assert.equal(s.A.hum, 40); assert.equal(s.A.wind, 18.5);
});
test("a fresh nearby station gives Measured", () => {
  const o = build({ stations: readStations([metar("VOBG", 12.95, 77.67, now - 1200, 28)]) });
  assert.equal(o.now.kind, "measured"); assert.equal(o.now.temp, 28); assert.equal(o.now.station.id, "VOBG"); assert.equal(o.now.at, now - 1200);
});
for (const [why, m] of Object.entries({
  "too old": metar("X", 12.95, 77.67, now - 6000, 28), "too far": metar("X", 13.4, 77.6, now, 28),
  "much lower than the town": metar("X", 12.95, 77.67, now, 28, { elev: 100 }), "a broken sensor": metar("X", 12.95, 77.67, now, 45) }))
  test(`falls back to Estimate when the station is ${why}`, () => assert.equal(build({ stations: readStations([m]) }).now.kind, "estimate"));
test("unknown height allows only a very close station", () => {
  const s = readStations([metar("X", 13.15, 77.6, now, 28)]);
  assert.equal(nearestStation(place, null, s, now, DEFAULTS), null); assert.equal(nearestStation(place, 900, s, now, DEFAULTS).id, "X");
});
test("temperature between two hours is read off the line", () => {
  assert.equal(tempAt([{ t: 0, temp: 20 }, { t: 3600, temp: 24 }], 900), 21); assert.equal(tempAt([{ t: 5, temp: 1 }], 1), null);
});
test("rain line: amount in a 3-hour block, window, backup", () => {
  const k = Math.ceil(now / 10800) * 10800, L = mm => rainLine(null, readMet(metReply(now, { mm })), now, DEFAULTS, null);
  assert.deepEqual(L(t => (t === k + 3600 ? 2 : 0)), { expected: true, now: false, startsAt: k + 3600, chance: null });
  assert.equal(L(t => (t >= k && t < k + 10800 ? 0.7 : 0)).startsAt, k); assert.equal(L(t => (t >= k && t < k + 10800 ? 0.6 : 0)).expected, false);
  assert.equal(L(t => (t >= now + 15 * 3600 ? 9 : 0)).expected, false); assert.equal(L(() => 5).startsAt, now);
  const wa = c => readWa(waReply(now, { chance: c })), h = Math.floor(now / 3600) * 3600 + 1800, dry = readMet(metReply(now));
  assert.deepEqual(rainLine(wa(t => (t === h + 10800 ? 50 : 20)), null, now, DEFAULTS, null), { expected: true, now: false, startsAt: h + 10800, chance: 50 });
  assert.equal(rainLine(wa(() => 49), null, now, DEFAULTS, null).expected, false); assert.equal(rainLine(wa(() => 90), dry, now, DEFAULTS, null).expected, false);
});
test("rain line: what the airport reports", () => {
  const at = (wxString, rawOb) => readStations([metar("VOBG", 12.95, 77.67, now, 24, { wxString, rawOb })]).VOBG;
  const dry = readMet(metReply(now)), damp = readMet(metReply(now, { mm: () => 0.1 })), L = (s, met = dry) => rainLine(null, met, now, DEFAULTS, s);
  assert.equal(L(at("RA", "x RA")).now, true); assert.equal(L(at("RA", "x RA")).endsAt, null);
  assert.equal(L(at("VCTS", "x VCTS")).startsAt, now); assert.equal(L(at("TS", "x TS")).expected, true);
  assert.equal(L(at(null, "VOBG 240830Z 09008KT 6000 SCT015 28/20 Q1015 TEMPO 2000 TSRA")).expected, true);
  assert.equal(L(at("BR", "VOBG 240830Z 09008KT 3000 BR FEW010 20/19 Q1015 TEMPO 1500 BR")).expected, false);
  assert.equal(L(at("RERA", "VOBG 240830Z 09008KT 6000 RERA SCT015 28/20 Q1015 NOSIG RMK TS")).expected, false);
  const cb = at(null, "VOBG 240830Z 09008KT 6000 SCT015 FEW030CB 28/20 Q1015 NOSIG");
  assert.equal(L(cb).expected, false); assert.equal(L(cb, damp).expected, true);
});
test("each day carries its highest rain chance", () => {
  assert.deepEqual(build({ wa: { body: readWa(waReply(now, { chance: () => 35 })), fetched: now } }).days.slice(0, 4).map(d => d.chance), [35, 35, 35, null]);
});
test("what the airport sees overrules the forecast's rain", () => {
  const wet = { body: readMet(metReply(now, { mm: () => 3 })), fetched: now }, dry = [metar("VOBG", 12.95, 77.67, now, 24)];
  assert.equal(build({ met: wet }).now.condition, "rain");
  assert.equal(build({ met: wet, stations: readStations(dry) }).now.condition, "cloudy");
  assert.equal(build({ stations: readStations([metar("VOBG", 12.95, 77.67, now, 24, { wxString: "RA" })]) }).now.condition, "rain");
});
test("days: afternoon high kept in the evening, local dates, only whole days", () => {
  const o = build();
  assert.equal(o.days[0].date, "2026-12-24"); assert.equal(o.days[0].high, 33.3);
  assert.equal(o.days.length, 7); assert.equal(o.days[5].high, 31); assert.equal(o.days[5].low, 19); assert.equal(o.hours.length, 24);
});
test("hourly rain chances survive India's half-hour time zone", () => {
  const start = Math.floor(now / 3600) * 3600 + 1800 + 3 * 3600;
  const o = build({ wa: { body: readWa(waReply(now, { chance: t => (t === start ? 70 : 5) })), fetched: now } });
  assert.ok(o.hours.every(h => h.chance !== null)); assert.deepEqual(o.hours.filter(h => h.chance === 70).map(h => h.t), [start - 1800, start + 1800]);
});
test("each source can be missing", () => {
  const a = build({ met: null }); assert.equal(a.now.temp, 26); assert.equal(a.forecast.source, "weatherapi");
  const b = build({ wa: null }); assert.equal(b.air, null); assert.equal(b.now.temp, 24);
  assert.equal(build({ met: null, wa: null }), null);
});
test("rain score: warned spell, missed spell, false alarm", () => {
  const row = (h, raining, line) => ({ obs: h * 3600, raining, line });
  assert.deepEqual(rainScore([row(0, 0, 0), row(1, 0, 1), row(2, 0, 1), row(3, 1, 1), row(4, 0, 0), row(5, 0, 0), row(6, 0, 0), row(7, 0, 0), row(8, 1, 0), row(9, 0, 0), row(10, 0, 0), row(11, 0, 1), row(23, 0, 0), row(24, 0, 0)]),
    { spells: 2, warned: 1, alerts: 2, falseAlerts: 1 });
});
test("report: warnings from the older rain rule do not count", () => {
  const rows = from => [0, 1, 2, 3, 4].map(h => ({ station: "VOBL", obs: from + h * 3600, measured: 20, met: 20, wa: 20, raining: h === 4 ? 1 : 0, line: 1 }));
  assert.equal(report(rows(RULE_SINCE - 86400)).rain.spells, 0); assert.equal(report(rows(RULE_SINCE)).rain.warned, 1);
});
test("report: median error and page", () => {
  const r = report([1, 2, 9].map((d, i) => ({ station: "VOBL", obs: i, measured: 20, met: 20 + d, wa: null, raining: 0, line: 0 })));
  assert.deepEqual(r.met, { readings: 3, error: 2, lean: 4 }); assert.equal(r.weatherapi.error, null);
  assert.match(page(r, 7), /Meets the 2°C goal/); assert.match(page(report([]), 7), /Waiting for data/);
});
const row = (station, id, v, o = {}) => ({ station, last_update: "24-12-2026 17:00:00", latitude: "12.95", longitude: "77.60", pollutant_id: id, avg_value: String(v), ...o });
const full = (name, pm, pm10, o) => [row(name, "PM2.5", pm, o), row(name, "PM10", pm10, o), row(name, "NO2", 20, o), row(name, "CO", "NA", o)];
const pages = (...rows) => [readPage({ total: rows.length, records: rows })];
test("NAQI is the highest index at the nearest station", () => {
  assert.equal(readTime("24-12-2026 17:00:00"), now - 3600); assert.equal(readTime("NA"), null);
  const far = { latitude: "13.05", longitude: "77.70" }, p = pages(...full("Near, Bengaluru - KSPCB", 84, 97), ...full("Far", 300, 300, far));
  const a = build({ naqi: p }).air;
  assert.deepEqual(a, { pm25: 50.4, at: now - 3600, estimated: false, main: "PM10", station: { name: "Near, Bengaluru", km: 6 }, india: { value: 97, rating: "satisfactory" } });
  assert.ok(build({ naqi: p }).credits.some(c => /CPCB/.test(c.name)));
});
test("a station that cannot give a NAQI is passed over", () => {
  const far = { latitude: "13.05", longitude: "77.70" }, good = full("Good", 120, 60, far);
  assert.equal(nearest(place, pages(row("Two", "PM2.5", 10), row("Two", "NO2", 10), ...good), now).name, "Good"); // only two pollutants
  assert.equal(nearest(place, pages(row("Gas", "SO2", 10), row("Gas", "NO2", 10), row("Gas", "CO", 10), ...good), now).name, "Good"); // no dust
  assert.equal(nearest(place, pages(...full("Old", 10, 10, { last_update: "24-12-2026 09:00:00" }), ...good), now).name, "Good");
  assert.equal(nearest(place, pages(...full("Away", 10, 10, { latitude: "14.5" })), now), null);
  const [a, b, c] = full("Split", 40, 60); // its rows fall on two pages
  assert.equal(nearest(place, [...pages(a), ...pages(b, c)], now).value, 60);
});
test("an index turns back into its PM2.5", () => { for (const pm of [0, 12, 30, 45, 60, 75, 100, 200, 300]) assert.ok(Math.abs(dustOf(indiaAqi(pm).value) - pm) < 1.4, `${pm}`); });
test("without a station, the estimate uses the whole day and coarse dust", () => {
  const w = readWa(waReply(now)); w.hours.forEach((h, i) => { h.pm = i % 2 ? 20 : 40; h.pm10 = 150; });
  const a = build({ wa: { body: w, fetched: now } }).air;
  assert.equal(a.estimated, true); assert.equal(a.pm25, 30); assert.equal(a.main, "PM10"); assert.equal(a.india.value, 133);
});
test("a station with PM2.5 is preferred, so that AQI and PM2.5 always agree", () => {
  const far = { latitude: "13.05", longitude: "77.70" }, half = [row("Half", "PM10", 105), row("Half", "NO2", 30), row("Half", "CO", 20)];
  const a = build({ naqi: pages(...half, ...full("Whole", 245, 180, far)) }).air;
  assert.equal(a.station.name, "Whole"); assert.equal(a.india.value, 245); assert.equal(a.main, "PM2.5"); assert.equal(indiaAqi(a.pm25).rating, a.india.rating);
  const b = build({ naqi: pages(...half) }).air; assert.equal(b.india.value, 105); assert.equal(b.pm25, null); // better than nothing, with no made-up PM2.5
});
