# Delivery Route Navigator

An offline-capable delivery route planner and turn-by-turn navigation app for Android (Android 8.0 / API 26+).

## Features

- **Offline Maps & Navigation:** Offline vector maps, address search, and turn-by-turn routing with TTS voice guidance, powered by [DeliveryRouteNavigator-SDK](https://github.com/KnollFrank/DeliveryRouteNavigator-SDK) (based on [Organic Maps](https://organicmaps.app)).
- **Multi-Stop Route Optimization:** Automatically optimizes stop sequences using [jsprit](https://github.com/graphhopper/jsprit) with road-distance caching, manual drag-and-drop reordering, and first/auto/last stop pinning.
- **Camera Address Scanner:** Scan delivery addresses directly from labels using CameraX and Google ML Kit (text recognition & entity extraction).
- **Route & Delivery Management:** Manage multiple saved routes, track stop status (*pending*, *delivered*, *failed*), search routes, duplicate routes, or copy open stops into a new route.
- **External Navigation & Overlay:** Optionally hand off stops to installed external navigation apps with a floating overlay to mark deliveries or return to the app.
- **In-App Updates:** Optional update check and APK download directly from [DeliveryRouteNavigator-Releases](https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases).

## Download

Pre-built release APKs are available on the download page and via GitHub Releases:

- **Download page:** https://knollfrank.github.io/DeliveryRouteNavigator-Releases/
- **GitHub Releases:** https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases

## Building from Source

### Prerequisites

- **JDK 17**
- **Android SDK** (compileSdk 37, minSdk 26)
- **[DeliveryRouteNavigator-SDK](https://github.com/KnollFrank/DeliveryRouteNavigator-SDK)** built and published locally with the version configured in [`gradle/libs.versions.toml`](gradle/libs.versions.toml) (`organicmapsSdkVersion`).

### 1. Publish the Organic Maps SDK

Clone and build [`DeliveryRouteNavigator-SDK`](https://github.com/KnollFrank/DeliveryRouteNavigator-SDK), then publish the SDK artifacts matching `organicmapsSdkVersion` (currently `0.0.0-sdk-check`):

```bash
cd /path/to/DeliveryRouteNavigator-SDK/android
./gradlew -Parm64 -Px86_64 -PsdkVersion=0.0.0-sdk-check publishSdkForChecks
```

### 2. Configure `sdkRepository`

Point this project to the published SDK Maven repository using any of the following options (checked in this order by [`settings.gradle.kts`](settings.gradle.kts)):

1. **Gradle property:** `-PsdkRepository=/path/to/repository` (or in `~/.gradle/gradle.properties`)
2. **`local.properties`** (ignored by Git):
   ```properties
   sdkRepository=/path/to/DeliveryRouteNavigator-SDK/android/build/sdk-check/repository
   ```
3. **Environment variable:** `SDK_REPOSITORY=/path/to/repository`
4. **Fallback:** If `sdkRepository` is not set, Gradle falls back to `mavenLocal()`.

### 3. Build & Run Tests

```bash
./gradlew assembleDebug
./gradlew testDebugUnitTest
```

### Release Builds (Optional)

To build a signed release APK, provide your keystore settings via `local.properties`, Gradle properties, or environment variables (`RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS`, `RELEASE_KEY_PASSWORD`):

```properties
release.storeFile=/path/to/keystore.jks
release.storePassword=...
release.keyAlias=...
release.keyPassword=...
```

Then build the signed APK:

```bash
./gradlew assembleRelease
```

To package the release assets (`DeliveryRouteNavigator.apk` and `update.json` for in-app updates) and print the GitHub Releases upload command, run [`tools/release/prepare_release.py`](tools/release/prepare_release.py):

```bash
python3 tools/release/prepare_release.py --changelog "Short description of changes"
```

Bump `versionCode` and `versionName` in [`app/build.gradle.kts`](app/build.gradle.kts) before building a new release, then upload the generated files from `build/release-assets/v<versionName>/` using the printed `gh release create` command (pass `--repo <owner/repo>` when publishing to your own fork).

## License & Attributions

- **App Source Code:** Licensed under the [GNU General Public License, Version 3 (GPLv3)](LICENSE) with an [Additional Permission (Linking Exception)](LICENSE-EXCEPTION) for Google Play Services and Google ML Kit.
- **Map Data:** © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright), available under the [Open Database License (ODbL 1.0)](https://opendatacommons.org/licenses/odbl/).
- **Third-Party Libraries:**
  - [Organic Maps Project](https://organicmaps.app) / [DeliveryRouteNavigator-SDK](https://github.com/KnollFrank/DeliveryRouteNavigator-SDK) (Apache License 2.0)
  - [jsprit](https://github.com/graphhopper/jsprit) (Apache License 2.0)
  - AndroidX / Jetpack, Material Components for Android, and Google Guava (Apache License 2.0)
  - Google Play Services Location & Google ML Kit (Google APIs Terms of Service)
