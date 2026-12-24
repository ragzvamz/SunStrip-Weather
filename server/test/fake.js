// Stand-ins for the live feeds, in the layouts that their documents describe.
export const iso = t => new Date(t * 1000).toISOString().replace(".000", "");
export function metReply(now, { alt = 900, temp = t => 24, mm = () => 0, sym = "partlycloudy_day" } = {}) {
  const h0 = Math.floor(now / 3600) * 3600, timeseries = [];
  for (let i = 0; i < 56; i++) { const t = h0 + i * 3600; timeseries.push({ time: iso(t), data: {
    instant: { details: { air_temperature: temp(t), relative_humidity: 60, wind_speed: 2 } },
    next_1_hours: { summary: { symbol_code: mm(t) ? "rain" : sym }, details: { precipitation_amount: mm(t) } } } }); }
  let t = Math.ceil((h0 + 56 * 3600) / 21600) * 21600;
  for (let i = 0; i < 28; i++, t += 21600) timeseries.push({ time: iso(t), data: {
    instant: { details: { air_temperature: temp(t), relative_humidity: 60, wind_speed: 2 } },
    ...(i < 27 ? { next_6_hours: { summary: { symbol_code: "cloudy" }, details: { precipitation_amount: 0, air_temperature_max: 31, air_temperature_min: 19 } } } : {}) } });
  return { type: "Feature", geometry: { type: "Point", coordinates: [77.6, 13, alt] }, properties: { meta: { updated_at: iso(now) }, timeseries } };
}
export function waReply(now, { temp = 26, pm = 48, chance = () => 10, offset = 19800, peak = null } = {}) {
  const day0 = Math.floor((now + offset) / 86400) * 86400 - offset;
  return { location: {}, current: { last_updated_epoch: now - 600, temp_c: temp, humidity: 55, wind_kph: 9, condition: { code: 1003 }, air_quality: { pm2_5: pm, "us-epa-index": 2 } },
    forecast: { forecastday: [0, 1, 2].map(d => ({ hour: Array.from({ length: 24 }, (_, h) => { const t = day0 + d * 86400 + h * 3600;
      return { time_epoch: t, temp_c: peak !== null && d === 0 && h === 14 ? peak : temp, humidity: 55, wind_kph: 9, condition: { code: 1003 }, precip_mm: 0, chance_of_rain: chance(t) }; }) })) } };
}
export const metar = (id, lat, lon, t, temp, extra = {}) => ({ icaoId: id, obsTime: t, reportTime: iso(t), temp, dewp: 15, wspd: 10, wxString: null, lat, lon, elev: 900, ...extra });
