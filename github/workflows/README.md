# Skycast

Android weather app (Kotlin, Jetpack Compose). Data: Open-Meteo (free for non-commercial use, CC BY 4.0).

## Build the APK with GitHub
1. Unzip. Create a new GitHub repository.
2. Upload the **contents** of the Skycast folder, so `settings.gradle.kts` is at the top level.
3. Check that `.github/workflows/build.yml` is there. It is a hidden folder and uploads can skip it.
   If missing: Add file > Create new file, type `.github/workflows/build.yml`, paste the contents.
4. Open the Actions tab > Build APK > Run workflow (it also runs on each commit).
5. When green, open the run and download **Skycast-APK** under Artifacts.
6. Unzip it, copy `app-debug.apk` to your phone, open it and allow "Install unknown apps".

Each build is signed with a new debug key. Uninstall the old app before installing a new build.

## Behaviour notes
- Background refresh runs about hourly. Android can delay it to save battery.
- Background refresh reuses your last location; opening the app updates it.
- Alerts are estimated from forecast data, not official warnings.
- Wind is in mph and visibility in miles.
