import test from "node:test";
import assert from "node:assert/strict";
import { area, covered, km } from "../src/places.js";
import { readMet, readStations, readWa } from "../src/sources.js";
import { DEFAULTS, compose, fromMet, fromWa, indiaAqi, usAqi, nearestStation, rainLine, tempAt } from "../src/weather.js";
import { rainScore, report, page } from "../src/report.js";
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
test("air quality steps match India's and the US tables", () => {
  for (const [pm, v, r] of [[0, 0, "good"], [30, 50, "good"], [60, 100, "satisfactory"], [90, 200, "moderate"], [120, 300, "poor"], [250, 400, "very_poor"], [900, 500, "severe"]])
    assert.deepEqual(indiaAqi(pm), { value: v, rating: r });
  for (const [pm, v, r] of [[9, 50, "good"], [35.4, 100, "moderate"], [55.4, 150, "unhealthy_sensitive"], [125.4, 200, "unhealthy"], [225.4, 300, "very_unhealthy"], [900, 500, "hazardous"]])
    assert.deepEqual(usAqi(pm), { value: v, rating: r });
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
test("rain line: threshold, window, current rain, fallback", () => {
  const h = Math.floor(now / 3600) * 3600 + 1800, wa = c => readWa(waReply(now, { chance: c })), L = c => rainLine(wa(c), null, now, DEFAULTS, false);
  assert.deepEqual(L(t => (t === h + 3 * 3600 ? 50 : 20)), { expected: true, now: false, startsAt: h + 3 * 3600, chance: 50 });
  assert.equal(L(() => 49).expected, false);
  assert.equal(L(t => (t > now + 12 * 3600 ? 90 : 0)).expected, false);
  assert.equal(L(() => 80).startsAt, now);
  assert.equal(rainLine(wa(() => 0), null, now, DEFAULTS, true).now, true);
  const met = readMet(metReply(now, { mm: t => (t === h + 5400 ? 2 : 0) }));
  assert.deepEqual(rainLine(null, met, now, DEFAULTS, false), { expected: true, now: false, startsAt: h + 5400, chance: null });
});
test("rain that is falling now gets an end time, if the forecast saw it coming", () => {
  const h = Math.floor(now / 3600) * 3600 - 1800, wa = c => readWa(waReply(now, { chance: c }));
  assert.equal(rainLine(wa(t => (t < h + 3 * 3600 ? 80 : 10)), null, now, DEFAULTS, true).endsAt, h + 3 * 3600);
  assert.equal(rainLine(wa(() => 5), null, now, DEFAULTS, true).endsAt, null);
  assert.deepEqual(build({ wa: { body: wa(() => 35), fetched: now } }).days.slice(0, 4).map(d => d.chance), [35, 35, 35, null]);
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
test("report: median error and page", () => {
  const r = report([1, 2, 9].map((d, i) => ({ station: "VOBL", obs: i, measured: 20, met: 20 + d, wa: null, raining: 0, line: 0 })));
  assert.deepEqual(r.met, { readings: 3, error: 2, lean: 4 }); assert.equal(r.weatherapi.error, null);
  assert.match(page(r, 7), /Meets the 2°C goal/); assert.match(page(report([]), 7), /Waiting for data/);
});
