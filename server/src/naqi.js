// India's National Air Quality Index, from the monitors of the Central Pollution Control Board.
// The feed gives one row for each pollutant at each station: its index over the last 24 hours.
// The NAQI of a station is the highest of these. It needs three pollutants, one of them dust.
import { km } from "./places.js";
export const PAGE = 1000, REACH_KM = 25, MAX_AGE = 5 * 3600;
const URL_ = "https://api.data.gov.in/resource/3b01bcb8-0b14-4abf-b6f2-c1bfd384ba69";
const DUST = ["PM2.5", "PM10"];

// "31-12-2026 09:00:00", in Indian time.
export function readTime(s) {
  const m = /^(\d\d)-(\d\d)-(\d{4}) (\d\d):(\d\d)/.exec(s ?? "");
  return m ? Date.UTC(+m[3], m[2] - 1, +m[1], +m[4], +m[5]) / 1000 - 19800 : null;
}

export function readPage(j) {
  if (!Array.isArray(j?.records)) throw new Error("naqi unexpected reply");
  const out = {};
  for (const r of j.records) {
    const v = Number(r.avg_value ?? r.pollutant_avg), t = readTime(r.last_update), lat = Number(r.latitude), lon = Number(r.longitude);
    if (!r.station || !t || !lat || !lon || !(v >= 0 && v <= 999)) continue;
    (out[r.station] ??= { lat, lon, t, sub: {} }).sub[r.pollutant_id] = Math.round(v);
  }
  return { total: Number(j.total) || 0, stations: out };
}

export async function fetchPage(env, n) {
  const q = new URLSearchParams({ "api-key": env.DATAGOV_KEY, format: "json", limit: PAGE, offset: n * PAGE });
  let r;
  try { r = await fetch(`${URL_}?${q}`, { signal: AbortSignal.timeout(8000) }); } catch { throw new Error("naqi unreachable"); }
  if (r.status !== 200) throw new Error(`naqi ${r.status}`); // the address holds the key, so it is never shown
  let j;
  try { j = await r.json(); } catch { throw new Error("naqi unreadable"); }
  const page = readPage(j);
  if (j.records.length < PAGE && n * PAGE + j.records.length < page.total) throw new Error("naqi sent a short page");
  return page;
}

// A station's rows can be split between two pages.
export function merge(pages) {
  const all = {};
  for (const p of pages) for (const [name, s] of Object.entries(p?.stations ?? {})) {
    const a = all[name];
    if (!a || s.t > a.t) all[name] = { ...s, sub: { ...s.sub } };
    else if (s.t === a.t) Object.assign(a.sub, s.sub);
  }
  return all;
}

export const rate = v => (v <= 50 ? "good" : v <= 100 ? "satisfactory" : v <= 200 ? "moderate" : v <= 300 ? "poor" : v <= 400 ? "very_poor" : "severe");
const STEPS = [[0, 30, 0, 50], [30, 60, 50, 100], [60, 90, 100, 200], [90, 120, 200, 300], [120, 250, 300, 400], [250, 380, 400, 500]];
/** The 24-hour PM2.5 in µg/m³ that gives this index. */
export function dustOf(index) {
  const [a, b, c, d] = STEPS.find(s => index <= s[3]) ?? STEPS[5];
  return a + ((b - a) * (Math.min(index, d) - c)) / (d - c);
}

/** The nearest station with a valid NAQI, and the nearest one with PM2.5. */
export function nearest(place, pages, now) {
  let best = null, dust = null;
  for (const [name, s] of Object.entries(merge(pages))) {
    if (now - s.t > MAX_AGE || s.t > now + 1800) continue;
    const d = km(place, s), subs = Object.entries(s.sub);
    if (d > REACH_KM) continue;
    if (s.sub["PM2.5"] !== undefined && (!dust || d < dust.km)) dust = { km: d, pm: dustOf(s.sub["PM2.5"]) };
    if (subs.length < 3 || !DUST.some(p => s.sub[p] !== undefined) || (best && d >= best.km)) continue;
    const [main, value] = subs.reduce((x, y) => (y[1] > x[1] ? y : x));
    best = { name: name.replace(/ - [^-]*$/, ""), km: d, at: s.t, value: Math.min(500, value), main, own: s.sub["PM2.5"] };
  }
  return best ? { ...best, pm: best.own !== undefined ? dustOf(best.own) : dust?.pm ?? null } : null;
}
