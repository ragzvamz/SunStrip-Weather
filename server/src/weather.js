// Turns cached source data into the one reply that the widget reads. No network here.
import { km } from "./places.js";
import { nearest, rate } from "./naqi.js";
const HOUR = 3600, r1 = v => (v === null || v === undefined ? null : Math.round(v * 10) / 10);

export const DEFAULTS = {
  useMet: true, useWeatherApi: true, useStations: true,
  rainMm: 2,             // show the rain line from this amount in 3 hours
  stormMm: 0.2,          // storm clouds at the airport count from this amount
  rainChance: 50,        // the same from this chance, when only WeatherAPI.com is there
  stationKm: 30, stationMaxAgeMin: 90,
  stationMaxHeightGap: 200, // metres. A valley airport says little about a hill town
  dailyCalls: 3200,      // WeatherAPI.com: 100,000 a month
};

// ---- Conditions: 9 words that the app translates and draws ----
const BANDS = [[/thunder/, "thunder"], [/snow|sleet/, "snow"], [/heavyrain/, "heavy_rain"], [/lightrain/, "light_rain"],
  [/rain/, "rain"], [/fog/, "fog"], [/partlycloudy|fair/, "partly_cloudy"], [/cloudy/, "cloudy"], [/clear/, "clear"]];
export const fromMet = s => (s ? BANDS.find(([re]) => re.test(s))?.[1] ?? null : null);
export function fromWa(c) {
  if (c === null || c === undefined) return null;
  if (c === 1000) return "clear";
  if (c === 1003) return "partly_cloudy";
  if (c === 1006 || c === 1009) return "cloudy";
  if ([1030, 1135, 1147].includes(c)) return "fog";
  if ([1087, 1273, 1276, 1279, 1282].includes(c)) return "thunder";
  if ([1192, 1195, 1201, 1243, 1246].includes(c)) return "heavy_rain";
  if ([1063, 1072, 1150, 1153, 1168, 1171, 1180, 1183, 1198, 1240].includes(c)) return "light_rain";
  if ([1186, 1189].includes(c)) return "rain";
  return "snow";
}
const isWet = c => ["light_rain", "rain", "heavy_rain", "thunder", "snow"].includes(c);

// ---- Air quality, worked out from PM2.5 alone, so always an estimate ----
const scale = (steps, names) => pm => {
  let i = steps.findIndex(s => pm <= s[1]);
  if (i < 0) i = steps.length - 1;
  const [a, b, c, d] = steps[i];
  return { value: Math.min(500, Math.round(c + ((d - c) * (Math.min(pm, b) - a)) / (b - a))), rating: names[i] };
};
// India: National AQI (CPCB). The top step has no official end; 380 is the figure in common use.
export const indiaAqi = scale([[0, 30, 0, 50], [30, 60, 50, 100], [60, 90, 100, 200], [90, 120, 200, 300], [120, 250, 300, 400], [250, 380, 400, 500]],
  ["good", "satisfactory", "moderate", "poor", "very_poor", "severe"]);
const dustAqi = scale([[0, 50, 0, 50], [50, 100, 50, 100], [100, 250, 100, 200], [250, 350, 200, 300], [350, 430, 300, 400], [430, 510, 400, 500]], ["good", "satisfactory", "moderate", "poor", "very_poor", "severe"]); // PM10
// NAQI judges a whole day of air, so an estimate also takes the day's mean where the hours are known.
function dayMean(w, key, now) {
  const day = w.hours.filter(h => h[key] !== null && h[key] !== undefined && h.t > now - 24 * HOUR && h.t < now + 12 * HOUR).slice(0, 24).map(h => h[key]);
  return day.length >= 18 ? day.reduce((a, b) => a + b, 0) / day.length : w[key] ?? null;
}
export function airOf(place, w, naqi, now) {
  const s = nearest(place, naqi ?? [], now), pm = w ? dayMean(w, "pm", now) : null, coarse = w ? dayMean(w, "pm10", now) : null;
  if (s) return { pm25: r1(s.pm), at: s.at, estimated: false, main: s.main, station: { name: s.name, km: Math.round(s.km) }, india: { value: s.value, rating: rate(s.value) } };
  if (pm === null) return null;
  const a = indiaAqi(pm), b = coarse === null ? a : dustAqi(coarse);
  return { pm25: r1(pm), at: w.at, estimated: true, main: b.value > a.value ? "PM10" : "PM2.5", station: null, india: b.value > a.value ? b : a };
}

// ---- Temperature ----
export function tempAt(hours, t) {
  const i = hours.findIndex(h => h.t > t);
  if (i < 1) return null;
  const a = hours[i - 1], b = hours[i];
  if (b.t - a.t > 6 * HOUR) return null;
  return a.temp + ((b.temp - a.temp) * (t - a.t)) / (b.t - a.t);
}

export function nearestStation(place, alt, stations, now, set, skip) {
  let best = null;
  for (const [id, s] of Object.entries(stations ?? {})) {
    if (id === skip || now - s.t > set.stationMaxAgeMin * 60 || s.t > now + 600) continue;
    if (alt !== null && s.alt !== null && Math.abs(alt - s.alt) > set.stationMaxHeightGap) continue;
    const d = km(place, s);
    if (alt === null && d > 10) continue; // height unknown, so only a very close station will do
    if (d <= set.stationKm && (!best || d < best.km)) best = { id, km: d, ...s };
  }
  return best;
}

// ---- Rain in the next 12 hours ----
// The rule was chosen on 1,355 rain spells at 10 airports, June to December 2026. See README.
export function rainSigns(met, now) { // the largest expected amount in a 3-hour block, in mm
  const blocks = new Map(), B = 3 * HOUR;
  for (const h of met?.hours ?? []) {
    const k = Math.floor(h.t / B) * B;
    if (h.span !== 1 || k + B <= now || k >= now + 12 * HOUR) continue;
    const b = blocks.get(k) ?? { mm: 0, from: null };
    b.mm += h.mm ?? 0; if (b.from === null && h.mm >= 0.3 && h.t + HOUR > now) b.from = h.t;
    blocks.set(k, b);
  }
  const list = [...blocks].sort((x, y) => x[0] - y[0]).map(([k, b]) => ({ k, ...b })), top = l => Math.max(0, ...l.map(b => b.mm));
  return { list, mm12: top(list), mm6: top(list.filter(b => b.k < now + 6 * HOUR)) };
}
// What the airport reports: thunder, storm clouds, or its own 2-hour outlook with rain in it.
export const airportSees = (st, mm6, set) => !!st && !!(st.thunder || st.near || st.outlook || (st.storm && mm6 >= set.stormMm));

export function rainLine(wa, met, now, set, st) {
  if (st?.rain) return { expected: true, now: true, startsAt: null, endsAt: null, chance: null };
  const yes = (startsAt, chance = null) => ({ expected: true, now: false, startsAt: Math.max(startsAt, now), chance });
  const signs = rainSigns(met, now);
  if (airportSees(st, signs.mm6, set)) return yes(now);
  if (met) {
    const b = signs.list.find(x => x.mm >= set.rainMm);
    if (b) return yes(b.from ?? b.k);
  } else if (wa) { // the backup: WeatherAPI.com's chance of rain
    const hs = wa.hours.filter(h => h.chance !== null && h.t + HOUR > now && h.t < now + 12 * HOUR), first = hs.find(h => h.chance >= set.rainChance);
    if (first) return yes(first.t, Math.max(...hs.map(h => h.chance)));
  }
  return { expected: false, now: false, startsAt: null, chance: null };
}

// ---- Days ----
function daily(hours, name, offset, now, wa, chances) {
  const dayOf = t => Math.floor((t + offset * 60) / 86400), today = dayOf(now), days = new Map();
  for (const h of hours) {
    const k = dayOf(h.span === 6 ? h.t + 3 * HOUR : h.t);
    if (k < today || k > today + 6) continue;
    const d = days.get(k) ?? { temps: [], n: 0, mm: 0, seen: {} };
    if (h.span !== 6) d.temps.push(h.temp);
    if (h.span === 6) { d.temps.push(h.hi ?? h.temp, h.lo ?? h.temp); }
    d.n += h.span; d.mm += h.mm ?? 0;
    const local = ((h.t + offset * 60) % 86400) / HOUR, c = name(h);
    if (c && local >= 6 && local < 20) d.seen[c] = (d.seen[c] ?? 0) + h.span;
    days.set(k, d);
  }
  const out = [];
  for (const [k, d] of [...days].sort((a, b) => a[0] - b[0])) {
    if (k === today && d.n < 23 && wa) d.temps.push(...wa.hours.filter(h => dayOf(h.t) === k && h.t < hours[0].t).map(h => h.temp));
    if (k !== today && d.n < 18) continue; // a day at the end that is only partly covered
    const list = Object.entries(d.seen).sort((a, b) => b[1] - a[1]), rainy = list.filter(([c]) => isWet(c));
    out.push({
      date: new Date(k * 86400000).toISOString().slice(0, 10), high: r1(Math.max(...d.temps)), low: r1(Math.min(...d.temps)),
      chance: (c => (c.length ? Math.max(...c) : null))((chances ?? []).filter(h => dayOf(h.t) === k && h.t + HOUR > now && h.chance !== null).map(h => h.chance)),
      condition: (d.mm >= 1 && rainy[0]?.[0]) || list[0]?.[0] || name(hours.find(h => dayOf(h.t) === k)),
    });
  }
  return out;
}

// ---- The reply ----
export function compose({ place, met, wa, stations, naqi, now, offset, set }) {
  const main = met?.body ?? wa?.body;
  if (!main) return null;
  const isMet = !!met, name = h => (isMet ? fromMet(h.sym) : fromWa(h.code));
  const hours = main.hours, cur = hours.findLast(h => h.t <= now && h.span > 0) ?? hours[0];
  let guess = tempAt(hours, now) ?? cur.temp;
  const st = set.useStations ? nearestStation(place, met?.body.alt ?? null, stations, now, set) : null;
  // A reading 12 degrees away from every forecast is a broken sensor, not weather.
  const use = st && Math.abs(st.temp - guess) <= 12 ? st : null;

  let condition = name(cur);
  if (use?.thunder && use.rain) condition = "thunder";
  else if (use?.rain && !isWet(condition)) condition = "rain";
  else if (use && !use.rain && isWet(condition)) condition = "cloudy";

  const temp = use ? use.temp : guess, days = daily(hours, name, offset, now, isMet ? wa?.body : null, wa?.body.hours);
  if (days[0]) { days[0].high = Math.max(days[0].high, r1(temp)); days[0].low = Math.min(days[0].low, r1(temp)); }
  const w = wa?.body;
  // WeatherAPI.com counts hours in local time. India is 5 hours 30 minutes ahead, so its
  // hours start halfway through MET Norway's: take the higher of the two that overlap.
  const chance = t => {
    const c = (w?.hours ?? []).filter(h => Math.abs(h.t - t) < HOUR && h.chance !== null).map(h => h.chance);
    return c.length ? Math.max(...c) : null;
  };
  const air = airOf(place, w, naqi, now), credits = [];
  if (isMet) credits.push({ name: "MET Norway", url: "https://api.met.no/" });
  if (w) credits.push({ name: "WeatherAPI.com", url: "https://www.weatherapi.com/" });
  if (use) credits.push({ name: "NOAA Aviation Weather Center", url: "https://aviationweather.gov/" });
  if (air?.station) credits.push({ name: "CPCB, data.gov.in", url: "https://www.data.gov.in/" });
  return {
    v: 1, area: place.id, generatedAt: now,
    now: {
      temp: r1(temp), kind: use ? "measured" : "estimate", at: use ? use.t : now,
      station: use ? { id: use.id, km: Math.round(use.km) } : null,
      condition, humidity: use?.hum ?? cur.hum, wind: use?.wind ?? cur.wind,
    },
    rain: rainLine(w, met && now - met.fetched < 6 * HOUR ? met.body : null, now, set, use),
    air,
    hours: hours.filter(h => h.span === 1 && h.t + HOUR > now).slice(0, 24)
      .map(h => ({ t: h.t, temp: r1(h.temp), condition: name(h), chance: chance(h.t) })),
    days, forecast: { source: isMet ? "met" : "weatherapi", fetchedAt: (met ?? wa).fetched }, credits,
  };
}
