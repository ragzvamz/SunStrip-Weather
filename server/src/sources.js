// One reader for each weather source. Each turns a reply into our own short form.
// Times are in seconds since 1970, temperatures in Celsius, wind in km/h.
const HOUR = 3600;
const num = v => (v === null || v === undefined || v === "" || !Number.isFinite(Number(v)) ? null : Number(v));
const epoch = s => Math.floor(Date.parse(s) / 1000);
export const agent = env => `SunStripWeather/0.1 ${env.CONTACT}`;

class SourceError extends Error {
  // Only the source name and status are kept, so an address or key cannot leak.
  constructor(source, status) { super(`${source} ${status}`); this.status = status; }
}

async function get(source, url, headers = {}) {
  let r;
  try { r = await fetch(url, { headers, signal: AbortSignal.timeout(5000) }); }
  catch { throw new SourceError(source, "unreachable"); }
  if (r.status !== 200 && r.status !== 203 && r.status !== 304) throw new SourceError(source, r.status);
  return r;
}
async function json(source, r) {
  try { return await r.json(); } catch { throw new SourceError(source, "unreadable"); }
}

// ---- MET Norway: forecast ----
export function readMet(j) {
  const hours = [];
  for (const e of j.properties.timeseries) {
    const d = e.data, i = d.instant.details, one = d.next_1_hours, six = d.next_6_hours, p = one ?? six;
    const temp = num(i.air_temperature);
    if (temp === null) continue;
    hours.push({
      t: epoch(e.time), temp, hum: num(i.relative_humidity),
      wind: i.wind_speed == null ? null : Math.round(i.wind_speed * 36) / 10,
      sym: p?.summary?.symbol_code ?? null, mm: num(p?.details?.precipitation_amount), span: one ? 1 : six ? 6 : 0,
      ...(one || !six ? {} : { hi: num(six.details?.air_temperature_max), lo: num(six.details?.air_temperature_min) }),
    });
  }
  if (hours.length < 12) throw new SourceError("met", "short");
  return { alt: num(j.geometry?.coordinates?.[2]), updated: epoch(j.properties.meta.updated_at), hours };
}

export async function fetchMet(env, place, old, now) {
  if (!env.CONTACT) throw new SourceError("met", "no contact set");
  const headers = { "User-Agent": agent(env) };
  if (old?.modified) headers["If-Modified-Since"] = old.modified;
  const r = await get("met", `https://api.met.no/weatherapi/locationforecast/2.0/complete?lat=${place.lat}&lon=${place.lon}`, headers);
  // MET Norway asks for at most one repeat every 3 hours outside the Nordic region,
  // and never before its own Expires time.
  const expires = Math.max(epoch(r.headers.get("Expires") ?? "") || 0, now + 3 * HOUR);
  const modified = r.headers.get("Last-Modified") ?? old?.modified ?? null;
  if (r.status === 304 && old) return { body: old.body, expires, modified };
  const body = readMet(await json("met", r));
  // Keep today's earlier hours, so that today's high survives into the evening.
  const past = (old?.body.hours ?? []).filter(h => h.span === 1 && h.t < body.hours[0].t && h.t > now - 26 * HOUR);
  body.hours = [...past, ...body.hours];
  return { body, expires, modified };
}

// ---- WeatherAPI.com: chance of rain, PM2.5, and the backup forecast ----
export function readWa(j) {
  const c = j.current, days = j.forecast.forecastday;
  return {
    temp: num(c.temp_c), hum: num(c.humidity), wind: num(c.wind_kph), at: num(c.last_updated_epoch),
    code: num(c.condition?.code), pm: num(c.air_quality?.pm2_5), pm10: num(c.air_quality?.pm10),
    hours: days.flatMap(d => d.hour).map(h => ({
      t: num(h.time_epoch), temp: num(h.temp_c), hum: num(h.humidity), wind: num(h.wind_kph),
      code: num(h.condition?.code), mm: num(h.precip_mm), chance: num(h.chance_of_rain), span: 1,
      ...(h.air_quality ? { pm: num(h.air_quality.pm2_5), pm10: num(h.air_quality.pm10) } : {}),
    })).filter(h => h.t !== null && h.temp !== null),
  };
}

export async function fetchWa(env, place, now) {
  if (!env.WEATHERAPI_KEY) throw new SourceError("weatherapi", "no key set");
  const q = new URLSearchParams({ key: env.WEATHERAPI_KEY, q: `${place.lat},${place.lon}`, days: "3", aqi: "yes", alerts: "no" });
  const r = await get("weatherapi", `https://api.weatherapi.com/v1/forecast.json?${q}`);
  let body;
  try { body = readWa(await json("weatherapi", r)); }
  catch (e) { throw e instanceof SourceError ? e : new SourceError("weatherapi", "unexpected reply"); }
  return { body, expires: now + HOUR, modified: null }; // their terms: 60 minutes at most
}

// ---- Airport stations ----
const wet = s => (s ?? "").split(/\s+/).some(w => /RA|DZ/.test(w) && !/^(VC|RE)/.test(w));

// Airports add an outlook for the next 2 hours, such as "TEMPO 2000 TSRA".
export const outlook = raw => /\s(TEMPO|BECMG)\s(?:(?!\bRMK\b).)*(RA|DZ|TS)/.test(raw ?? "");

export function readStations(list) {
  const out = {};
  for (const m of list) {
    const temp = num(m.temp), dew = num(m.dewp), t = num(m.obsTime), lat = num(m.lat), lon = num(m.lon);
    if (!m.icaoId || t === null || lat === null || lon === null || temp === null || temp < -30 || temp > 55) continue;
    if (out[m.icaoId]?.t >= t) continue;
    const e = x => Math.exp((17.625 * x) / (243.04 + x));
    out[m.icaoId] = {
      t, temp, lat, lon, alt: num(m.elev), rain: wet(m.wxString), thunder: /(^|\s)[-+]?TS/.test(m.wxString ?? ""),
      near: /(^|\s)VCTS/.test(m.wxString ?? ""), storm: /\d{3}CB\b/.test(m.rawOb ?? ""), outlook: outlook(m.rawOb),
      hum: dew === null || dew > temp ? null : Math.round((100 * e(dew)) / e(temp)),
      wind: num(m.wspd) === null ? null : Math.round(m.wspd * 18.52) / 10, // knots to km/h
    };
  }
  return out;
}

// The service has shown two addresses in its own documents, so both are known here.
const STATION_URLS = ["https://aviationweather.gov/api/data/metar", "https://aviationweather.gov/api/site/metar"];
export async function fetchStations(env, codes) {
  let last;
  for (const base of STATION_URLS) {
    try {
      const j = await json("stations", await get("stations", `${base}?ids=${codes.join(",")}&format=json`, { "User-Agent": agent(env) }));
      const found = Array.isArray(j) ? readStations(j) : {};
      if (Object.keys(found).length) return found;
      last = new SourceError("stations", "empty");
    } catch (e) { last = e; }
  }
  throw last;
}
