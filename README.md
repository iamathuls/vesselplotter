# VesselPlotter

Native Android ship-tracking app built with Kotlin and Jetpack Compose.

## Features
- First-launch fleet profile with multiple saved ships (name + 7-digit IMO).
- Local persistence of the fleet and selected vessel.
- Pelyr OPEN-AIS vessel search by IMO, latest available position, speed, vessel identity, AIS-reported destination and ETA when supplied.
- Vessel photo lookup through Wikimedia Commons.
- OpenStreetMap/Leaflet map with ship marker, coastlines and place labels.
- Plain-language report showing when the position was last reported.
- Manual refresh and vessel management.
- User-provided Pelyr API key; no separate backend server required.

## Pelyr OPEN-AIS setup
1. Create an API key in the [Pelyr dashboard](https://dashboard.pelyr.com/). Ensure the key has the **HTTPS** capability.
2. Build and install VesselPlotter.
3. Open the app's **Settings**, paste the Pelyr key, and tap **Save token**.
4. Tap **Test connection** to search for the selected vessel.
5. Add a vessel using its name and 7-digit IMO number, or select an existing vessel.

The Android app sends HTTPS requests directly to `https://api.pelyr.com` using the `Authorization: Bearer` header. It searches `GET /v1/vessels/search?imo=...` and reads the vessel's registry, static AIS data and last available position from the returned result. The token is encrypted locally with AES-GCM using a key held in Android Keystore. It is not included in the APK, source code, GitHub repository, or sent to a VesselPlotter server. You can remove it from Settings at any time.

**Security note:** Direct API access means the key exists on the device. Android Keystore encryption protects the saved key at rest, but a rooted or compromised device may still expose it. Use a dedicated key and revoke it from Pelyr if the device is lost or compromised. Never share your key or commit it to GitHub.

## Free-tier limits and data availability
- Pelyr's Free plan currently allows **2 requests per minute** for vessel/search/track endpoints and **1 request per minute** for the source-attribution directory. Limits are counted per account, not separately for each key.
- VesselPlotter caches vessel results for 60 seconds and enforces a 35-second minimum interval between vessel API requests. Test connection also uses the vessel-search endpoint and is subject to the same cooldown.
- The Free plan is for **non-commercial use**. Check Pelyr's current [plans and terms](https://dashboard.pelyr.com/) before using the app for any commercial purpose. The service is best-effort and has no SLA.
- The app uses the Pelyr vessel search endpoint, which can return a live position or a last-known position from the preceding 30 days. The dashboard report deliberately says “last reported” rather than implying that a possibly old position is current.
- Destination and ETA are shown only when the vessel's AIS static report includes them. These are vessel-reported values and may be stale or inaccurate.
- Pelyr's Free API does not provide the same port-call/departure history as the previous AIS Friends integration. Departure port and time are therefore left unavailable rather than guessed.
- Position and static-data attribution is resolved through Pelyr's `/v1/sources` directory and displayed in the app where supplied by the data licence.
- AIS data is for information only and is not a navigational aid.

## Build the Android app
- Open the repository root in Android Studio with JDK 17.
- Install Android SDK Platform 36 and sync Gradle.
- Run the `app` configuration on a device or emulator.
- On first launch, enter a ship name and its 7-digit IMO number. Then add your Pelyr API key in Settings.

The fleet and encrypted API key are stored locally on the device. Cloud profile sync is not included.

## Structure
- `app/`: Android application.
