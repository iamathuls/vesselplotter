# VesselPlotter

Native Android ship-tracking app built with Kotlin and Jetpack Compose.

## Features
- First-launch fleet profile with multiple saved ships (name + 7-digit IMO).
- Local persistence of the fleet and selected vessel.
- Vessel photo lookup through Wikimedia Commons.
- AIS identity, latest position, speed, destination, ETA and heading from AIS Friends.
- Last departure port and time from recent port-call records.
- OpenStreetMap/Leaflet map with ship marker, coastlines and place labels.
- Plain-language location report with AIS report age.
- Manual refresh and vessel management.

## Data provider and limitations
The included Cloudflare Worker connects to the AIS Friends public API. AIS Friends provides latest vessel positions, historical tracks, recent port calls and destination reports. All API requests use HTTPS and a Bearer token. API timestamps are UTC.

AIS Friends documents endpoint-specific rate limits. VesselPlotter caches latest position responses for two minutes and port-call/destination responses for fifteen minutes to reduce requests. Provider coverage, freshness and account eligibility depend on AIS Friends station coverage and service requirements.

The app never fabricates positions. Missing AIS fields are shown as unavailable. Destination and ETA are AIS-reported information and may be inaccurate or stale. Position reports can be delayed or unavailable outside receiver coverage.

## Setup
### Deploy the AIS backend
1. Generate an API token under **Account → Details → API Tokens** at https://www.aisfriends.com/.
2. Install Wrangler: `npm install -g wrangler`.
3. In a terminal, enter the `worker` folder and run `wrangler login`.
4. Add your token as a Cloudflare secret: `wrangler secret put AISFRIENDS_TOKEN`.
5. Paste the token when Wrangler prompts you. Do not put it in source code, app settings, or GitHub.
6. Deploy: `wrangler deploy`.
7. Copy the deployed Worker URL, for example `https://vesselplotter-api.<your-account>.workers.dev`.

The Worker exposes `GET /vessel/{IMO}`. The Android app calls only this Worker; the AIS Friends token stays server-side. The Worker is intended for personal use. Before public release, add Cloudflare Access or another authentication and rate-limit layer to protect your API quota.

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
- `worker/`: Cloudflare Worker proxy; AIS Friends token is a Cloudflare secret.
