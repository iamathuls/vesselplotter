# VesselPlotter

Native Android ship-tracking app built with Kotlin and Jetpack Compose.

## Features
- First-launch fleet profile with multiple saved ships (name + 7-digit IMO).
- Local persistence of the fleet and selected vessel.
- Vessel photo lookup through Wikimedia Commons.
- AIS identity, latest position, speed, reported destination and ETA.
- Last departure port and time when provider port-call data is available.
- OpenStreetMap/Leaflet map with ship marker, coastlines and place labels.
- Plain-language location report with AIS report age.
- Manual refresh and vessel management.

## Data provider and limitations
The included Cloudflare Worker connects to the Wingo Marine vessel API. Wingo documents lookup by IMO, AIS position, destination, ETA and port-call history. The vessel detail endpoint is documented as 1 credit and port calls as 5 credits; a new free account currently advertises 200 trial credits. Provider coverage, freshness and subscription limits apply.

The app never fabricates positions. Missing AIS fields are shown as unavailable. Destination and ETA are crew-reported AIS fields and may be inaccurate. Position reports can be delayed or unavailable outside receiver coverage.

The provider explicitly requires API keys to remain server-side. Do not put the Wingo key in the Android app.

## Setup
### Deploy the AIS backend
1. Create an account at https://wingo-marine.com/ and create an API key under Developers → API.
2. Install Wrangler: `npm install -g wrangler`.
3. In a terminal, enter the `worker` folder and run `wrangler login`.
4. Add the key as a secret: `wrangler secret put AIS_API_KEY`.
5. Deploy: `wrangler deploy`.
6. Copy the deployed Worker URL, for example `https://vesselplotter-api.<your-account>.workers.dev`.

The Worker exposes `GET /vessel/{IMO}` and caches each response for three minutes. It is a small personal-use proxy. Before public release, add Cloudflare Access or another authentication and rate-limit layer to protect your AIS credits.

### Build the Android app
- Open the repository root in Android Studio with JDK 17.
- Install Android SDK Platform 36 and sync Gradle.
- Run the `app` configuration on a device or emulator.
- On first launch, enter a ship name and its 7-digit IMO number.
- Open Settings and paste the deployed Worker URL.

The fleet is stored locally on the device. Cloud profile sync is not included in this first version.

## Map and image attribution
The map uses Leaflet and OpenStreetMap tiles; keep the visible OpenStreetMap attribution. Ship photographs are looked up from Wikimedia Commons. Retain each image source page and comply with its individual licence before redistributing images in a public release.

## Structure
- `app/`: Android application.
- `worker/`: Cloudflare Worker proxy; AIS key is a server secret.
