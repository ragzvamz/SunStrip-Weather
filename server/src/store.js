// Reads and writes the shared cache. Every request costs one trip to the database.
import { DEFAULTS } from "./weather.js";
export const dayOf = now => new Date(now * 1000).toISOString().slice(0, 10);

export async function load(env, keys, now) {
  const [rows, sets, use] = await env.DB.batch([
    env.DB.prepare("SELECT * FROM cache WHERE k IN (SELECT value FROM json_each(?))").bind(JSON.stringify(keys)),
    env.DB.prepare("SELECT k, v FROM settings"),
    env.DB.prepare("SELECT calls FROM usage WHERE day = ? AND source = 'weatherapi'").bind(dayOf(now)),
  ]);
  const cache = {}, set = { ...DEFAULTS };
  for (const r of rows.results) cache[r.k] = { ...r, body: JSON.parse(r.body) };
  for (const { k, v } of sets.results) {
    if (!(k in DEFAULTS)) continue;
    try { const x = JSON.parse(v); if (typeof x === typeof DEFAULTS[k]) set[k] = x; } catch { /* a mistyped switch keeps its default */ }
  }
  return { cache, set, calls: use.results[0]?.calls ?? 0 };
}

export function save(env, entries, calls, now, more = []) {
  const jobs = [...more];
  if (entries.length) jobs.push(env.DB.prepare(
    `INSERT OR REPLACE INTO cache (k, body, fetched, expires, modified)
     SELECT value->>'k', value->>'body', value->>'fetched', value->>'expires', value->>'modified' FROM json_each(?)`)
    .bind(JSON.stringify(entries.map(e => ({ ...e, body: JSON.stringify(e.body) })))));
  for (const [source, n] of Object.entries(calls)) if (n) jobs.push(env.DB.prepare(
    `INSERT INTO usage (day, source, calls) VALUES (?, ?, ?)
     ON CONFLICT (day, source) DO UPDATE SET calls = calls + excluded.calls`).bind(dayOf(now), source, n));
  return jobs.length ? env.DB.batch(jobs) : null;
}
