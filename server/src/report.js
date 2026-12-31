// The accuracy report. It compares each forecast with what the airport measured.
import { TEST_CITIES } from "./places.js";
const HOUR = 3600;
export const RULE_SINCE = Date.UTC(2026, 11, 31, 12) / 1000; // the rain rule changed then, so earlier warnings do not count
const median = a => { if (!a.length) return null; const s = [...a].sort((x, y) => x - y), m = s.length >> 1; return s.length % 2 ? s[m] : (s[m - 1] + s[m]) / 2; };
const r2 = v => (v === null ? null : Math.round(v * 100) / 100);

function score(rows, key) {
  const d = rows.filter(r => r[key] !== null).map(r => r[key] - r.measured);
  return { readings: d.length, error: r2(median(d.map(Math.abs))), lean: d.length ? r2(d.reduce((a, b) => a + b, 0) / d.length) : null };
}

export function rainScore(rows) { // one city, oldest first
  let spells = 0, warned = 0, alerts = 0, falseAlerts = 0;
  const end = rows.at(-1)?.obs ?? 0;
  rows.forEach((r, i) => {
    const before = rows.slice(0, i).filter(p => p.obs >= r.obs - 2 * HOUR);
    if (r.raining && before.length && before.every(p => !p.raining)) {
      const seen = rows.findLast(p => p.obs <= r.obs - HOUR && p.obs > r.obs - 3 * HOUR && p.line !== null);
      if (seen) { spells++; if (seen.line) warned++; }
    }
    const last = rows[i - 1];
    if (r.line === 1 && last?.line === 0 && !r.raining && end >= r.obs + 12 * HOUR) {
      alerts++;
      if (!rows.some(p => p.obs > r.obs && p.obs <= r.obs + 12 * HOUR && p.raining)) falseAlerts++;
    }
  });
  return { spells, warned, alerts, falseAlerts };
}

export function report(rows) {
  const cities = TEST_CITIES.map(({ city, station }) => {
    const mine = rows.filter(r => r.station === station).sort((a, b) => a.obs - b.obs);
    return { city, station, met: score(mine, "met"), weatherapi: score(mine, "wa"), rain: rainScore(mine.map(r => (r.obs < RULE_SINCE ? { ...r, line: null } : r))) };
  });
  const sum = k => cities.reduce((n, c) => n + c.rain[k], 0);
  return { met: score(rows, "met"), weatherapi: score(rows, "wa"),
    rain: { spells: sum("spells"), warned: sum("warned"), alerts: sum("alerts"), falseAlerts: sum("falseAlerts") }, cities };
}

export function page(r, days) {
  const deg = s => (s.error === null ? "no data" : `${s.error.toFixed(1)}°C`), of = (a, b) => (b ? `${a} of ${b}` : "none yet");
  const lean = s => (s.lean === null ? "" : Math.abs(s.lean) < 0.3 ? "no lean" : `${Math.abs(s.lean).toFixed(1)}° too ${s.lean > 0 ? "warm" : "cool"}`);
  const verdict = s => (s.error === null ? "Waiting for data" : s.error <= 2 ? "Meets the 2°C goal" : "Misses the 2°C goal");
  return `<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>SunStrip accuracy</title>
<style>:root{color-scheme:light dark}body{font:16px/1.5 system-ui;max-width:52rem;margin:2rem auto;padding:0 1rem}div{overflow-x:auto}table{border-collapse:collapse;width:100%}td,th{text-align:left;padding:.5rem;border-bottom:1px solid #8886;white-space:nowrap}small{opacity:.75}</style>
<h1>Forecast against airport readings, last ${days} days</h1>
<p><b>MET Norway:</b> typical error ${deg(r.met)}. ${verdict(r.met)}.<br><b>WeatherAPI.com:</b> typical error ${deg(r.weatherapi)}. ${verdict(r.weatherapi)}.<br>
<b>Rain shown an hour ahead (goal 70%):</b> ${of(r.rain.warned, r.rain.spells)}.<br><b>Rain warnings followed by 12 dry hours:</b> ${of(r.rain.falseAlerts, r.rain.alerts)}.<br><small>Rain is counted from 31 December 2026, when its rule changed.</small></p>
<div><table><tr><th>City<th>MET Norway<th>WeatherAPI.com<th>Rain shown ahead<th>Readings</tr>
${r.cities.map(c => `<tr><td>${c.city}<td>${deg(c.met)} <small>${lean(c.met)}</small><td>${deg(c.weatherapi)} <small>${lean(c.weatherapi)}</small><td>${of(c.rain.warned, c.rain.spells)}<td>${c.met.readings}</tr>`).join("\n")}
</table></div><p><small>Typical error is the median difference from the airport thermometer, at the airport itself.</small></p></html>`;
}
