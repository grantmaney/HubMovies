# Reaper (formerly Hub Movies): instructions for Claude

**Renamed to "Reaper" on 2026-12-10** (app name, logo: a scythe, scripts/make_logo.py + LogoMark). The folder, GitHub repo (HubMovies), applicationId, %APPDATA%\HubMovies data folder and the Downloader file HubMovies.apk keep the old name on purpose (changing them would break updates or lose data).

A personal Android TV app: browse and search virtually every movie and show, see everywhere each one is available, and press Play to open it in the right streaming app. Also recommendations from what Grant watches, a watchlist, and movies from Grant's stream site that play in-app (found by a scraper the phone can start). It's a learning project.

**Split from Free Streaming Hub on 2026-10-08.** The sports half (scores, picks, live streams, Multi-View) became Hub Sports in `C:\Dev\projects\FreeStreamingHub`. This project is the movies & TV half:
- Folder `C:\Dev\projects\HubMovies`, applicationId `com.grant.hubmovies` (Kotlin package/namespace still `com.grant.freestreaminghub`), app name "Hub Movies".
- GitHub: private repo grantmaney/HubMovies (created 2026-10-09). Commit and push as usual.
- Not installed on the TV: test on the emulator only, until Grant says otherwise.
- `local.properties` must be copied in by Grant (needs `TMDB_READ_TOKEN`; and `STREAM_FEED_URL`, the stream site Play finds videos on, built in as `BuildConfig.STREAM_SITE_URL`: never print it or write it into committed files). Until then, build with `ANDROID_HOME=C:\Dev\Android\Sdk` set.

The full plan, phases, and current Status are in the plan file:
@tv-app-plan.md

Read the Status section before starting any work, and update it at the end of every session and at the end of every phase.

## About Grant
- Beginner at Android, Kotlin, and Compose. Has a CS degree and a security background, but no mobile dev experience. On Windows.
- Wants to be hands-off: Claude decides the step order, works through steps on its own, and checks in at the points listed under "When to stop and ask".
- Explain the "why" briefly for each change (a few sentences, not essays), especially new libraries, Android concepts, and Compose patterns.
- When something fails, read the actual error output before changing code. Don't guess.

## Hard rules
1. **Never read, print, log, or display any API key or token.**
   - Keys live in `local.properties` (e.g. `TMDB_READ_TOKEN`, and later keys for the availability and sports APIs) and reach code only via `BuildConfig`.
   - Do not open `local.properties`, generated `BuildConfig` files, anything under `app/build/`, 'list.txt', or 'sync_sports_feed.py'
   - Do not run commands that would print them (`cat`, `type`, `Get-Content`, `grep`, `findstr`, etc.).
   - Never add logging (including OkHttp's logging interceptor at HEADERS/BODY level) that could output an `Authorization` header or a key.
   - To verify a key loaded, show only safe facts: loaded true/false, length.
   - Grant adds new keys to `local.properties` himself. Tell him the exact property name to use.
2. **Keys go in headers added by an OkHttp interceptor**, never in a URL or query parameter, unless an API only accepts query-parameter keys. In that case, say so before using it and never log URLs for that client. Each API gets its own OkHttp client, so a key is only sent to its own host (Coil keeps its own client with no keys).
3. **$0 budget.** Free tiers only; cache responses to stay inside free-tier limits. No paid AI APIs.
4. **Never commit secrets.** Before every commit, check that `local.properties` is not staged.
5. **Keep minSdk = 28.** The TV is Android TV OS 14 (API 34).

## Stack (keep consistent)
- Kotlin, Jetpack Compose for TV (`androidx.tv.material3`), ViewModel, Navigation Compose (type-safe routes)
- Retrofit + OkHttp + kotlinx.serialization for APIs; Coil for images; DataStore for settings and local data
- Media3/ExoPlayer for in-app playback (public-domain films only)
- Add every dependency and plugin through `gradle/libs.versions.toml`. Use current stable versions that are compatible with the project's AGP/Kotlin versions (Kotlin is 2.2.10, so libraries built with Kotlin 2.4+ won't work; check before adding). The kotlinx.serialization plugin version must match Kotlin.
- If a clearly better choice exists for a beginner, explain it and ask before switching.

## Project facts
- Path: `C:\Dev\projects\HubMovies`. Package: `com.grant.freestreaminghub`.
- **Windows app** (`desktop/`, since 2026-12-07; built like Sports LIVE's): compiles the TV app's screens and data code, with Windows versions of the platform files listed in `desktop/build.gradle.kts` (`platformFiles`). Keep shared code free of Android APIs (no Context, Intent, `android.*`); put platform needs behind those files.
  - Check it off-screen with `./gradlew :desktop:snapshot -Pscript="wait 10; shot home; ..."` (screenshots in `desktop/build/snapshots`; silent; links are printed, not opened). Esc/Back doesn't work in snapshot runs.
  - Install/update for Grant: he runs `scripts\install_desktop.cmd` (Claude's run of it was blocked by the permission check). `desktop/build/` holds a generated BuildConfig with the keys: never open it.
- **In-app playback** (since 2026-12-09): every title plays in the app. `data/Streams.kt` finds the stream at Play time through `data/StreamPage.kt` (a hidden WebView on the TV; Python Playwright in the Windows app). Subtitles: OpenSubtitles (no key); intro/credits times: TheIntroDB + IntroDB (no key). Opening streaming services' apps lives in the **Jive** copy (`C:\Dev\projects\Jive`), not here.
- **Movie scraper** (2026-12-09, no longer used by the app): `scripts/movie_scraper.py [titles]` (Playwright, headless) writes movie_streams.json. `scripts/movie_phone_trigger.py` runs it when the phone posts to the ntfy topic in phone_trigger_topic.txt (never print the topic). Python: `C:\Users\maney\AppData\Local\Python\bin\python.exe`. When printing anything about the site, blank out its address and name.
- **Releases (Downloader + in-app updates, since 2026-12-10):** raise versionCode/versionName for every TV build; release builds are signed with C:\Dev\keys\hubmovies-release.jks (never print its .pass); `python scripts/publish_update.py --code N --name X --notes "..."` uploads the APK to the release gist and announces it. Publish after changes Grant wants on his parents' TV.
- **iPhone/iPad app** (`ios/`, SwiftUI, since 2026-12-16): built only by GitHub Actions (`.github/workflows/ios.yml`; results and Reaper.ipa on the `ios-ci` branch), never on the PC. It has its own player code, so a playback fix on the TV (app/) needs a matching change in `ios/` (PlayerModel.swift, StreamProxy.swift, StreamFinder.swift); see the Status entries. Apple's player plays HLS only: DASH (.mpd) is turned into HLS on the phone by `ios/Reaper/Core/DashToHLS.swift` (2026-12-18).
- AGP 9 template: Kotlin support is built in. There is no `kotlin.android` plugin, so don't add one.
- `compileSdk`/`targetSdk` 37, `minSdk` 28. Kotlin DSL build files with a version catalog.
- Some tv-material components need `@OptIn(ExperimentalTvMaterial3Api::class)`.
- Dev data lives under `C:\Dev`:
  - SDK: `C:\Dev\Android\Sdk` (includes `cmdline-tools\latest` for sdkmanager/avdmanager)
  - Gradle home: `GRADLE_USER_HOME=C:\Dev\gradle`
  - ADB keys and AVDs: `ANDROID_USER_HOME=C:\Dev\android-user`
  - Don't create or use Android/Gradle folders under the user profile.
- Java: Android Studio's bundled JDK at `C:\Program Files\Android\Android Studio\jbr` (set `JAVA_HOME` to it for Gradle and sdkmanager).
- `sdkmanager.bat` splits arguments on `;`, so pass package names with `--package_file=<file>`.
- adb: `C:\Dev\Android\Sdk\platform-tools\adb.exe`. Always target a device explicitly with `ANDROID_SERIAL` (the emulator and the TV may both be connected).

## Testing devices
- **Default: the Android TV emulator.** AVD `hub_tv34` (Google TV image, Android 14 / API 34, 1080p), stored in `C:\Dev\android-user\avd`. Use it for every step's build/install/check.
  - Start it headless in the background (boots in about a minute; adb serial `emulator-5554`):
    `ANDROID_AVD_HOME='C:\Dev\android-user\avd' ANDROID_USER_HOME='C:\Dev\android-user' emulator.exe -avd hub_tv34 -no-window -no-audio -no-boot-anim -gpu swiftshader_indirect -no-snapshot-save`
  - `ANDROID_AVD_HOME` is required; without it the emulator looks under the user profile.
  - Acceleration comes from the Android Emulator hypervisor driver (AEHD), installed 2026-10-05.
- **Grant's TV** (`192.168.1.66`, wireless debugging): since 2026-12-10, install the release build there after every finished, committed change, without asking (Grant: "stop asking me"). Don't send key presses to it beyond a launch check (it may be in use or in ambient mode).
  - If `adb devices` doesn't show it, try `adb mdns services` to find the current IP:port, then `adb connect`. If that fails, ask Grant for the IP:port shown on the TV.
- The emulator can't judge real performance (the PC is much faster than the TV) and doesn't have Grant's streaming apps signed in. Put those checks on the TV check list.

## How to work
- Work in small steps, in the order you choose within the current phase. After each step:
  - build with the Gradle wrapper (`assembleDebug`)
  - install on the emulator and launch the app
  - verify with an adb screenshot (`adb exec-out screencap -p`, saved to a file outside `app/build/`, then view it) and scripted adb key presses for navigation
  - commit with a clear message (`Phase N.M: ...`) and push
- Keep going to the next step without waiting for Grant. Give a 1–2 line progress note per step.
- Collect anything that needs Grant's eyes or the real remote (smoothness, focus feel, deep links into installed apps) into one **TV check list** at the end of the phase.
- Write complete, working files. Don't leave TODO stubs in code that's supposed to run.
- Remove temporary debug code once it's no longer needed.

## When to stop and ask Grant
- Before deleting files, changing SDK levels, or upgrading Gradle/AGP/Kotlin.
- When a new API key or account is needed (give him the sign-up link and the exact `local.properties` property name).
- Before anything that would cost money, or that conflicts with the hard rules.
- At the end of a phase, with the TV check list, before starting the next phase.
- When blocked by something only Grant can do (admin rights, the TV, accounts), or when a product decision is genuinely his.

## End of session / end of phase
Update the **Status** section of `tv-app-plan.md` with:
- current phase and step
- what was completed
- the next step
- open issues

Then commit it. Grant can ask for an update anytime with `/hub-status`.
