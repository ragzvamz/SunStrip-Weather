# SunStrip Weather

By AVRV Studios. This holds the weather server (`server/`) and the Android app (`app/`).

## The Android app

GitHub builds and tests every change, then puts the results on the [`builds`](../../tree/builds) branch: the test app (`sunstrip-test.apk`), screenshots of each size, and a log from a virtual Android 16 phone.

- **Refresh:** scheduled work at the chosen interval, with an alarm as backup. In deep sleep Android blocks the internet for ordinary apps, so the widget catches up when the phone is picked up.
- **Privacy:** the approximate location is read once and stays on the phone. Only an area of about 11 km is sent.
- **Place data:** `places.tsv` comes from [GeoNames](https://www.geonames.org) (CC BY 4.0) and Wikidata (CC0). `areas.tsv` is made from © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright) and is available under the [Open Database Licence](https://opendatacommons.org/licenses/odbl/1-0/).
- **Test key:** `app/test-key.jks` is public on purpose. It signs test builds only (`com.avrvstudios.sunstrip.test`), never the Google Play app.


### Google Play build

1. **Make the signing key, once:** on this repository's page choose **Code**, then **Codespaces**, then **Create codespace on main**. In its terminal run `bash tools/make-key.sh`. It creates the folder `my-key`.
2. **Save it:** download all three files in `my-key` and keep them somewhere private. In Settings, Secrets and variables, Actions, add `UPLOAD_KEY` and `UPLOAD_PASSWORD` with the contents of the two text files. Then delete the codespace.
3. **Build:** open **Actions**, choose **Google Play build**, then **Run workflow**. Download `sunstrip-google-play` from the finished run and unzip it. The `.aab` file inside goes to Google Play.

## What the server does

- **Temperature:** uses the nearest airport reading within 30 km, if it is under 90 minutes old and within 200 m of the same height. Marked `measured`. Otherwise uses the forecast, marked `estimate`.
- **Forecast:** MET Norway, with WeatherAPI.com as the backup.
- **Rain line:** shown if MET Norway expects 2 mm or more in a 3-hour block of the next 12 hours, or if the nearest airport reports rain, thunder, storm clouds with some rain in the forecast, or rain in its own 2-hour outlook. WeatherAPI.com's chance is the backup.
  - Tested on 1,355 rain spells at 10 Indian airports, June to December 2026, with archived ECMWF forecasts (the model behind MET Norway's global forecast) and airport reports from the Iowa Environmental Mesonet. It showed 68% of spells an hour ahead. Rain reached the airport within 12 hours of 50% of new warnings. The expected hour was within 2 hours only 39% of the time, so the app names a part of the day.
- **PM2.5 and AQI estimates:** WeatherAPI.com, kept for 60 minutes at most.
- **Test cities:** every 10 minutes it compares both forecasts with airport readings in 10 Indian cities.

It keeps no user data and no request logs. Positions are rounded to an area of about 11 km.

## Setup, once

1. **Cloudflare:** create a free account. Open **Workers & Pages** once, so that it gives you a `workers.dev` address.
2. **Cloudflare token:** create an API token from the "Edit Cloudflare Workers" template and add the permission **D1: Edit**.
3. **WeatherAPI.com:** create a free account and copy the key.
4. **data.gov.in:** create a free account and copy the API key from **My Account**. It gives the official air quality (NAQI). Without it the app shows an estimate.
5. **This repository:** open Settings, then Secrets and variables, then Actions.
   - Add five repository secrets: `CLOUDFLARE_API_TOKEN`, `CLOUDFLARE_ACCOUNT_ID`, `WEATHERAPI_KEY`, `DATAGOV_KEY` and `CONTACT`.
   - `CONTACT` is your support email. MET Norway requires it and will see it. It is kept as a secret because this repository's run logs are public.
6. Open **Actions**, choose **Weather server**, then **Run workflow**. The log ends with the server's address.

Never paste a token or key into a chat, a file or an issue.

## Pages to open

| Address | Shows |
| --- | --- |
| `/report` | Accuracy for the last 7 days, by city |
| `/privacy` | The privacy policy that Google Play and the app link to |
| `/health` | Whether the 10-minute task and the sources work |
| `/v1/weather?lat=12.97&lon=77.59` | The reply that the widget reads |

## Switches

Change these in the Cloudflare D1 console, table `settings`. No publishing needed.

| Name | Default | Meaning |
| --- | --- | --- |
| `useMet`, `useWeatherApi`, `useStations` | `true` | Turns a source off |
| `rainMm` | `2` | Expected mm in 3 hours at which the rain line appears |
| `stormMm` | `0.2` | Expected mm at which storm clouds at the airport count as rain news |
| `rainChance` | `50` | Percent that counts, when only WeatherAPI.com is available |
| `stationKm`, `stationMaxAgeMin`, `stationMaxHeightGap` | `30`, `90`, `200` | When an airport reading may be used |
| `dailyCalls` | `3200` | WeatherAPI.com calls allowed a day |

Example: `INSERT OR REPLACE INTO settings VALUES ('useMet', 'false')`

## Tests

`cd server && npm ci && npm test`
