// The public privacy policy. Google Play and the app both link here.
// Change it, and its date, before the app or server collects anything more.
export const EMAIL = "ragexpe@gmail.com";
const P = `<h1>SunStrip Weather privacy policy</h1>
<p class="d">Effective date: 31 December 2026</p>
<p>SunStrip Weather is made by AVRV Studios. This policy explains what the app uses, where it goes and how long it is kept.</p>
<h2>In short</h2>
<ul><li>There is no account, no advertising and no tracking.</li><li>The app sends only an area of about 11 km, so that it can show your weather.</li><li>We do not sell your data.</li></ul>
<h2>Your location</h2>
<p>You can choose a city or area from a list. If you tap “Use my location” instead, the app reads your approximate location once. It does this through your phone’s location service, which on most phones is provided by Google under Google’s own privacy policy. It rounds the position to about 1 km and saves it on your phone. It does not read your location in the background.</p>
<h2>What leaves your phone</h2>
<p>At each refresh, the app sends our weather server two things over an encrypted connection: your area, rounded to about 11 km, and your phone’s time zone difference. The request carries no name, email or device ID.</p>
<p>Our server runs on Cloudflare. Like any internet service, Cloudflare handles your network (IP) address to deliver the reply. We do not use it to find your location, and our server does not store it. Our request logs are turned off. Cloudflare handles network data under <a href="https://www.cloudflare.com/privacypolicy/">its own privacy policy</a>.</p>
<h2>Weather services</h2>
<p>Our server asks MET Norway and WeatherAPI.com for the weather in an area. They receive the area from our server. They do not receive your IP address or anything else about you or your phone. Airport and air quality station readings are collected for all of India at once and do not depend on where you are.</p>
<h2>How long data is kept</h2>
<ul><li><b>On our server:</b> the weather for an area is kept with that area’s position, and is deleted within about 3 days of its last refresh. It is not linked to the people who asked for it.</li>
<li><b>On your phone:</b> your place, settings, latest weather and last 200 refreshes stay until you clear the app’s data or uninstall it. They are left out of phone backups.</li></ul>
<h2>Your choices</h2>
<p>You can change your place at any time, refuse or remove the location permission, and still choose a place from the list. Uninstalling the app removes everything it saved on your phone. We hold no profile of you, so there is nothing on our server that we can match to you.</p>
<h2>If you write to us</h2>
<p>We use your email address and message only to answer you. You can ask us to delete them.</p>
<h2>Google Play</h2>
<p>Google may give us general figures such as installs and crash reports, under <a href="https://policies.google.com/privacy">Google’s own privacy policy</a>.</p>
<h2>Children</h2>
<p>The app is not aimed at children under 13.</p>
<h2>Changes</h2>
<p>If this policy changes, we will update this page and its date. We will change it before adding anything that collects more data, such as advertising.</p>
<h2>Contact</h2>
<p>AVRV Studios, <a href="mailto:${EMAIL}">${EMAIL}</a></p>`;
export const privacy = () => new Response(`<!doctype html><html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>SunStrip Weather privacy policy</title>
<style>:root{color-scheme:light dark}body{font:17px/1.6 system-ui,sans-serif;max-width:42rem;margin:0 auto;padding:24px 20px 64px;color:light-dark(#1b1f3b,#e8eaf6);background:light-dark(#fff,#12142a)}h1{font-size:1.7rem;line-height:1.25}h2{font-size:1.15rem;margin:2rem 0 .4rem}p,ul{margin:.4rem 0}.d{opacity:.75}a{color:light-dark(#2f49c9,#a9b8ff);overflow-wrap:anywhere}</style></head><body>${P}</body></html>`,
  { headers: { "Content-Type": "text/html; charset=utf-8", "Cache-Control": "public, max-age=3600", "X-Content-Type-Options": "nosniff" } });
