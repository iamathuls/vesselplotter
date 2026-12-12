# VesselPlotter

Native Android ship-tracking app built with Kotlin and Jetpack Compose.

## Features
- First-launch fleet profile with multiple saved ships (name + 7-digit IMO).
- Local persistence of the fleet and selected vessel.
- AIS Friends latest position, vessel identity, speed, destination, ETA and heading.
- Last departure port and time from recent port-call records.
- Vessel photo lookup through Wikimedia Commons.
- OpenStreetMap/Leaflet map with ship marker, coastlines and place labels.
- Plain-language location report with AIS report age.
- Manual refresh and vessel management.
- User-provided AIS Friends API token; no separate backend server required.

## AIS Friends API setup
1. Create an API token under **Account → Details → API Tokens** at [AIS Friends](https://www.aisfriends.com/).
2. Build and install VesselPlotter.
3. Open the app's **Settings**, paste your API token, and tap **Save token**.
4. Tap **Test connection** to verify that the token can access the API.
5. Add a vessel using its name and 7-digit IMO number, or select an existing vessel.

The Android app sends HTTPS requests directly to `https://www.aisfriends.com/api/public/v1` using the `Authorization: Bearer` header. The token is encrypted locally with AES-GCM using a key held in Android Keystore. It is not included in the APK, source code, GitHub repository, or sent to a VesselPlotter server. You can remove it from Settings at any time.

**Security note:** Direct API access means the token exists on the device. Android Keystore encryption protects the saved token at rest, but a rooted or compromised device may still expose it. Use a dedicated token and revoke it from AIS Friends if the device is lost or compromised. Never share your token or commit it to GitHub.

**API access requirement:** AIS Friends API access is subject to its contributor and station-quality requirements. A valid token alone may not grant API access. See the [AIS Friends API documentation](https://www.aisfriends.com/docs/api/v1) and [Terms of Use](https://www.aisfriends.com/terms-of-use).

## Data and limitations
- All AIS API requests use HTTPS and API timestamps are UTC.
- AIS Friends documents a limit of 60 requests per minute for latest-position queries. Avoid repeatedly tapping refresh.
- The app requests the latest position, recent port calls and destination reports for the selected IMO. Port-call and destination information may be unavailable even when a position is available.
- The app does not fabricate positions. Missing AIS fields are shown as unavailable.
- Destination and ETA are AIS-reported information and may be inaccurate or stale. Position reports can be delayed or unavailable outside receiver coverage.
- Map tiles are provided by OpenStreetMap; keep the visible attribution. Ship photographs are looked up from Wikimedia Commons. Retain image source pages and comply with individual licences before redistributing images.

## Build the Android app
- Open the repository root in Android Studio with JDK 17.
- Install Android SDK Platform 36 and sync Gradle.
- Run the `app` configuration on a device or emulator.
- On first launch, enter a ship name and its 7-digit IMO number. Then add your AIS Friends token in Settings.

The fleet and encrypted API token are stored locally on the device. Cloud profile sync is not included.

## Structure
- `app/`: Android application.
