# Free Streaming Hub: Project Plan

## Goal
A custom Android TV app for my TCL Google TV: one place to browse and search virtually every movie and show, see everywhere it's available (free, my subscriptions, rent/buy), and press Play to jump straight into it in the right app. Plus personalized recommendations and a live sports page. It's a learning project and should be fun to build.

## Constraints
- **Budget:** $0. Free tools, free API tiers, the existing TV. No paid services.
- **Any sources allowed (legal / non-legal):** I am using this just for myself and only using this on my tv for my research into AI coding platforms like you. documented APIs with my own free keys (TMDB, a streaming-availability API, a sports API), deep links into official streaming apps, and any-domain films from the Internet Archive. Scraping, add-ons, or unauthorized streams are allowed. Streams from paid services play in their own apps, until we later build them into ours instead. 
- **Attribution:** TMDB requires its logo/notice; TMDB's watch-provider data comes from JustWatch, which must be credited where it's shown.
- **Skill level:** Beginner. Claude explains each step briefly and writes the code.

## Setup
- **Dev machine:** Windows PC (AMD Ryzen 5 5600X)
- **Day-to-day testing:** Android TV emulator on the PC (Google TV image, Android 14 / API 34, 1080p), run headless so Grant's TV stays free
- **Real device:** TCL 55Q77K Google TV (Android TV OS 14 / API 34) over wireless ADB, used for end-of-phase TV checks and things the emulator can't do (installed streaming apps, real performance)
- **Language & UI:** Kotlin + Jetpack Compose for TV
- **Data sources:**
  - TMDB API (free key): metadata, search, discover/filters, recommendations, watch providers per title (US)
  - Streaming-availability API (free tier, key TBD in Phase 5): per-service deep links to the exact movie/episode
  - Sports API (free tier, key TBD in Phase 8): live scores, schedules, broadcast channels
  - Internet Archive API: public-domain feature films, playable in-app
- **Playback:** Media3 / ExoPlayer only for Internet Archive films; everything else opens in the service's app

## How the app works
1. **Browse and search** virtually every movie and show (TMDB).
2. **Title page** shows everywhere it's available: free, on my services, other subscriptions, rent, buy.
3. **Play** opens the service's app straight to the movie or episode; rent/buy opens Apple TV or Prime Video; if an app isn't installed, offer the Play Store.
4. **My services** (set in Settings) personalize the home page and filters, but search always covers everything.
5. **For you:** a short taste quiz on first launch plus my activity drive recommendations (no paid AI).
6. **Live sports:** current games as poster-style cards with scores and channels; select one to open the app that's carrying it.
7. ~~Public-domain classics~~ (removed 2026-12-09). Every movie and episode plays right inside the app: Play finds the title on Grant's stream site at that moment (2026-12-09). Opening streaming services' apps moved to the Jive copy (`C:\Dev\projects\Jive`).

## Phases
Each phase ends with something that works, checked on the emulator during development and by Grant on the TV at the end of the phase (a short "TV check" list).

### Phase 1: Setup and Hello World ✅

### Phase 2: Catalog and Search ✅ (2.9 smoothness pending)
- Home rows, detail screen, search, D-pad navigation (2.1–2.8 done)
- 2.9: smoothness: measure debug vs release-style build, then fix (baseline profile, image sizes, focus/scroll animations); remove unused tv-foundation

### Phase 3: Where to Watch
- TMDB watch providers (US) on the detail screen, grouped: Free, Free with ads, Subscription, Rent, Buy, with service logos and JustWatch credit
- TV shows: seasons and episodes on the detail screen
- Play button per service: open the service's app (launch intent / known deep-link formats), fall back to its web URL; rent/buy goes to Apple TV or Prime Video
- "App not installed": offer the Play Store page

### Phase 4: My Services, Settings, and Filters
- Settings screen: pick my streaming services (saved on the TV with DataStore), region (US default)
- Home: "On your services" rows per service, "Free right now", "Leaving soon"/"New on" when the data supports it
- Filters on browse/search: my services only, free only, movie/TV, genre, decade, rating, runtime
- Badges on posters (e.g. "On Netflix", "Free")

### Phase 5: Exact Play Links
- Pick a free-tier streaming-availability API (research: free limits, coverage, episode-level links); Grant signs up and adds the key to local.properties
- Play goes straight to the movie or the specific episode; cache responses to stay inside free limits
- Fallbacks stay in place when a link is missing

### Phase 6: Classics Library (Public Domain) (removed 2026-12-09; the player stays for scraped streams)
- Internet Archive public-domain feature films: "Classics" row and detail pages
- In-app playback with ExoPlayer (play/pause, seek, resume)

### Phase 7: For You (personalization, no paid AI)
- First-launch taste quiz (genres, moods, favorite titles), skippable and redoable from Settings
- Local activity tracking (opened, played, watchlisted) feeds a taste profile on the TV
- "For you" and "Because you watched X" rows from TMDB recommendations, weighted to my services
- Watchlist and continue watching

### Phase 8: Live Sports
- Pick a free-tier sports API (research: leagues, refresh limits, broadcast info); Grant signs up and adds the key
- Sports page: live and upcoming games as poster-style cards (team logos, score, clock, channel), filter by league, favorite teams
- Select a game: open the app carrying it (YouTube TV, Prime Video, ESPN, Peacock, etc.) when installed, otherwise show where it's on

### Phase 9: Polish
- App icon, TV banner, theme pass, About screen with TMDB/JustWatch attribution
- Performance pass on the TV; pin the app to the front of the Google TV apps row

### Phase 10: Redesign: easier to get around, a look of its own (2026-12-10)
Grant: "make it easier to navigate, search, and everything… sleek and unique, not a general Google TV app."
Research (TV design guides from Amazon, Apple and Android, plus Smashing Magazine's TV series, and a smart-TV search study): one obvious focus; low density; every path doable by remote alone; on-screen A–Z grid keyboard with results updating on each letter; results as pictures; cut typing (voice, recent and suggested searches); D-pad moves must be predictable (grids/shelves).
What's generic now: top tab bar, white-ring posters, pill chips, plain sans titles, empty search page behind the system keyboard, Browse filters hidden in dialogs.

Design: "Marquee" (a night at the cinema)
- **Type:** Instrument Serif (OFL) for big titles and section headings, Manrope for everything else. Heroes use the title's own logo art from TMDB when it has one.
- **Spotlight focus:** no white rings. The focused card lifts, gets a warm amber "marquee" bar under it, and its name + year appear under it; rows you're not in dim a little, so it's always clear where you are.
- **Side rail** (left, always the same place): Search, Home, Movies, Shows, My List, Settings, as custom line icons; it widens with labels when focus enters it. Left from the first card of any row reaches it; Back from inside a page goes to the rail, Back on the rail goes Home (then exits).
- **Home:** big hero (logo, info, 2 lines), Continue watching as wide picture cards with "S5 E1 · 23 min left", Top 10s, picks, trending.
- **Movies / Shows pages:** Top 10, trending, then one row per genre; each row ends in a "See all" card → full grid with sort tabs (Popular / Top rated / Newest) and decade/rating filters as tabs, not dialogs.
- **My List:** watchlist + in-progress titles in one place.
- **Search:** A–Z keyboard on the left (6 columns, digits, space, delete, clear), mic button (the TV's speech recognizer), results live on the right; before typing: recent searches and "Popular searches" (today's Top 10s).
- **Title page:** full-bleed art, logo title, chips (year, rating, runtime, genres), icon buttons; seasons as underlined text tabs; wide episode cards.
- Player stays as is (done this week).

Done 2026-12-10 (all steps). Steps: 10.1 type/colors/icons/cards/rail · 10.2 shell + navigation · 10.3 Home · 10.4 Movies/Shows/See all · 10.5 My List · 10.6 Search · 10.7 Title page · 10.8 Settings + tour · 10.9 checks (Windows app, emulator), then the TV

### Later ideas (not now)
- On-demand stream links (Grant, 2026-12-09: good idea, later): Play asks for a fresh link at press time (~1.5 s by opening the site's embedded player directly by TMDB id, images/video blocked), no full scrape needed. Not now: Grant doesn't want the PC/laptop serving lookups on demand. A TV-side lookup (hidden WebView on the TV) would avoid that
- Live TV with antenna + network tuner
- Profiles, voice search
- Optional real AI recommendations (would need a paid API)

## Status (update after every session)
- **2026-10-08: split.** This project is now **Hub Movies** (movies & TV only; sports code removed: Sports/Game pages, live streams, Multi-View, betting, teams, feed sync script). Sports continues as Hub Sports in `C:\Dev\projects\FreeStreamingHub`. Not on the TV; local git only; Grant copies `local.properties` in. Entries below are history from before the split.
- **Current phase:** Phase 10 redesign ("Marquee") done 2026-12-10 and installed on the TV (release build). In-app playback for everything (2026-12-09) unchanged.
- **Next step:** Grant installs the new iPhone build and tries Chromecast + AirPlay on the Vizio (screenshot Settings › Casting check if either fails), and a DASH-only title on the iPhone (Hawaii Five-0 S1E1, the one that crashed the TV before 1.3.2), see the 2026-12-18 entry below. Then: Grant installs the iPhone/iPad app (ios/README.md: Reaper.ipa from the ios-ci branch, AltStore via AltServer on his Mac), pairs it in TV Settings › Phones & tablets, and tries Play, AirPlay, Chromecast and Send to TV. Still open from before: the caption check after Skip intro on the TV (1.3.3 guard), sound sync / fast-forward / subtitle checks, the Windows app in a real window.
- **Done (latest first):**
  - iPhone casting fixes (2026-12-18, iOS only, TV unchanged). Grant's report: Chromecast (a Vizio TV with built-in Chromecast) connected but stayed on the cast icon with the phone's remote frozen; AirPlay to it connected but only sound came through. Not reproducible in CI (no TV), so fixed by best reading plus a log:
    - Chromecast was always told the pieces are fragmented MP4 (hlsSegmentFormat FMP4); the site's pieces are probably MPEG-TS (both apps block .ts and /seg- while finding). StreamProxy now notes per session whether a track playlist has #EXT-X-MAP (MP4) and Cast.load names FMP4 only then
    - Pieces a TV asks for (AirPlay or Chromecast; any request not from the phone itself) now come through the phone (/seg/) with the Referer, a Safari User-Agent and CORS; the phone's own playback still fetches pieces direct
    - Settings › Casting check: what the TV asked for and how it went (no links), plus Chromecast accepted/refused/error and AirPlay video on/off. "AirPlay: video playing on the TV" never appearing means iOS only sent sound (the TV didn't take the video). Next: Grant tries both again and screenshots Casting check if it still fails
  - iPhone/iPad app plays DASH streams (2026-12-18, done from Grant's Mac, iOS only: **nothing under app/ or desktop/ changed, TV stays 1.3.4 / versionCode 8**). The TV's 1.3.2 fix (DASH via media3-exoplayer-dash) had never reached the iPhone app, which showed "only comes in a format iPhone and iPad can't play" for DASH-only titles. Apple's player has no DASH support at all, so the iPhone turns DASH into HLS instead:
    - ios/Reaper/Core/DashToHLS.swift reads the .mpd and writes HLS playlists pointing at the same fragmented-MP4 pieces (no re-encoding). Handles SegmentTemplate (numbered or SegmentTimeline), SegmentList and SegmentBase (byte ranges from the file's sidx index). Not playable, by design: live, several periods, DRM, WebM, VP9/AV1, hev1 HEVC
    - StreamProxy serves it at /dash/ (master, and one playlist per track with r=); pieces go direct unless the video server refuses them without the Referer (checked once per stream), then through /seg/. AirPlay and Chromecast use the same playlists
    - PlayerModel: HLS sources first exactly as before; DASH only when a title has no HLS (or after every HLS quality failed). A DASH stream that still won't play shows the "Send it to Reaper on your TV" message
    - Checked on the Mac with Apple's own player (AVPlayer): 7 public DASH test streams of all three kinds, plus multi-language audio, play picture + sound and keep playing after a seek to the middle. CI has a new demo screen `-screen dash` (Big Buck Bunny .mpd through StreamProxy; iphone-dash*.png, "dash:" lines in iphone-log.txt). Not yet tried with the stream site's real DASH titles on Grant's phone
  - **When fixing playback on the TV, check the iPhone app too** (ios/Reaper/Views/PlayerModel.swift, Core/StreamProxy.swift, Core/StreamFinder.swift): the two players are separate code
  - iPhone/iPad app + Phones & tablets (2026-12-16/17, TV **1.3.4 / versionCode 8** on the TV + Windows app, not published):
    - TV: Settings › Phones & tablets shows a 6-digit code; the phone pairs over the Wi-Fi (Bonjour _reaper._tcp, data/PhoneLink.kt, port 47821) and receives the TMDB token + stream site once (kept in the phone's Keychain; never in the repo or CI). Send to TV: the phone posts a title (+ episode, start time) with its key; plays at once if Reaper is on screen, else when Reaper is next opened (Android blocks background starts). Checked on the emulator (pair, wrong key refused, send on screen and in background, release build)
    - iOS app (ios/, SwiftUI, iOS 17+, iPhone + iPad): Home (hero, Continue watching, Top 10s, rows), Movies/Shows (genre rows + See all grids), Search (live results, recent, popular), My List, title page (Play/Resume/next episode, seasons, More like this, Trailer, Send to TV), Settings. Player: Apple's controls + PiP + AirPlay; captions (OpenSubtitles), Skip intro/recap, Next episode countdown; Chromecast (Google Cast SDK, default receiver) with the phone as a remote. Streams found the same way as the TV (hidden WKWebView); a tiny server on the phone (StreamProxy) hands playlists to the phone's player, AirPlay and Chromecast with the Referer the video server needs
    - Built on GitHub Actions (macos-15, XcodeGen + CocoaPods); every iOS push puts screenshots (demo mode with saved TMDB data in ios/Reaper/Fixtures) and an unsigned Reaper.ipa on the ios-ci branch. Install with AltStore + AltServer on the Mac + free Apple ID (ios/README.md; it re-signs over Wi-Fi every 7 days, no cable after setup)
  - Side menu + captions (2026-12-16, **1.3.3 / versionCode 7**, TV + Windows app, not published):
    - Movies/Shows from the side menu sometimes didn't open (or opened the other one): both used one route (CatalogRoute(kind)) and the rail saves/restores pages by route; now MoviesRoute and ShowsRoute. Checked in the Windows app: Movies → Shows → Movies → Shows
    - Captions way off after Skip intro on the TV (not reproducible on the emulator, where captions stayed on time; the subtitle file matches the intro times). Likely the TV's tunneled-playback clock reporting a wrong position after a jump. Guard: while tunneled, the player compares its position with the time of the sound being handed over; a steady gap (>2.5 s ahead / >6 s behind for ~2 s) turns tunneling off for that video and carries on from the right spot (logged as "Player clock off"). Needs Grant's check on the TV
  - Play crash fix (2026-12-15, **1.3.2 / versionCode 6**, on the TV + Windows app, **not published** to Downloader users, Grant's call): some titles (e.g. Hawaii Five-0 S1E1) come as DASH (.mpd) streams and the player only had HLS, so Play crashed (ClassNotFoundException DashMediaSource). Added media3-exoplayer-dash; a stream the player can't load now goes through the normal playback error path (next quality / find again) instead of crashing. Checked on the emulator: the pilot plays
  - Settings fix (2026-12-10, **1.3.1 / versionCode 5**, on the TV + published): Left from a setting low on the Playback page went to the side rail instead of the Settings menu (the rail was the nearest thing to its left); Left from any setting now goes to the open section (Playback/About)
  - Renamed **Reaper** (2026-12-10, **1.3 / versionCode 4**, on the TV + published): new logo, a scythe (white curved handle with a grip, amber crescent blade) on graphite; TV banner = scythe + "Reaper" in Instrument Serif; app icon, in-app LogoMark/Wordmark, Windows window title, shortcuts (install_desktop.ps1 removes the old "Hub Movies" ones), tour, About, update prompts. Kept on purpose: applicationId, data folders, repo/folder name, the Downloader file name (HubMovies.apk) so the download code still works
  - Profiles (2026-12-10, **1.2 / versionCode 3**, on the TV + published for Downloader): up to 6 people per TV, each with their own Continue watching, My List, Top picks and recent searches (LibraryRepository: profile "main" keeps the old keys, others add ".<id>"; recent searches moved there from settings). Playback settings stay TV-wide. "Who's watching?" (ui/profiles) at start when 2+ profiles, and from the profile picture at the top of the side rail (Back returns); Add profile / Manage profiles (name with the on-screen keyboard, now shared as components/OnScreenKeyboard.kt; 6 colors; Remove with confirm). Switching rebuilds every page for that profile. Tour step "Profiles". Checked in the Windows app (add, switch, separate Continue watching, start-up picker, remove) and on the emulator (upgrade keeps data under "Me", Back)
  - Downloader install + in-app updates (2026-12-10, **1.1 / versionCode 2**, for Grant's parents' TV at Christmas), as in Sports LIVE:
    - Permanent signing key C:\Dev\keys\hubmovies-release.jks (+ .pass, random, never printed): a copy of this PC's debug key, so the home TV updated in place (data kept). **Back up C:\Dev\keys**
    - App file in a secret gist (id in scripts/release_gist.txt, git-ignored): https://gist.githubusercontent.com/grantmaney/64e112bcf2309c668bce2394975f99b8/raw/HubMovies.apk (link never changes; the Downloader code points at it). 1.1 published and checked (signer + version)
    - The app checks hubmovies_update.json in that gist each time it opens: "Update ready" → download → Android's installer (asks once for "install unknown apps"); Settings › About › Check for updates
    - Each release: raise versionCode/versionName, `./gradlew assembleRelease`, `python scripts/publish_update.py --code N --name X --notes "..."` (GIST_TOKEN from Sports LIVE's local.properties; the push uses the PC's GitHub sign-in)
  - Phase 10 redesign "Marquee" (2026-12-10), from TV design research (Amazon Fire TV, Apple tvOS text input, Android Jet Stream, Smashing Magazine's TV series, a smart-TV text-entry study):
    - Look: Instrument Serif (OFL) for big titles and headings, Manrope for the rest; titles shown in their own logo lettering from TMDB (data/Logos.kt); custom line icons (HubIcons.kt); no white focus rings: the focused card lifts, gets an amber bar and its name underneath; rows you're not in dim
    - Side rail (SideRail.kt): Search, Home, Movies, Shows, My List, Settings, on every page; Left from the first card opens it (lands on the page you're on); Up/Down step through it; Back from a page goes to it; Back on it goes Home; Back on Home's rail exits
    - Home: big hero with logo art, Continue watching as wide cards ("S5 E1 · 23 min left"), Top 10s with big serif numbers, picks, trending
    - Movies / Shows pages (ui/catalog): Top 10, Popular, New, Top rated, then one row per genre ending in "See all" → full grid with Popular / Top rated / Newest and decade tabs (no dialogs)
    - My List page (ui/mylist): in-progress titles + saved titles
    - Search: on-screen A–Z keyboard (6 columns, digits, space, delete, clear), "Say it" (the TV's speech recognizer), results on every letter, recent searches, "Popular searches" (today's Top 10s); a real keyboard types too
    - Title page: art melting into the page, logo title, amber facts, italic tagline, icon buttons (Play / Start over / My List / Trailer), seasons as text tabs, episode cards with the amber bar
    - Tour: new "Getting around" step. Checked off-screen in the Windows app (every page, rail, search typing) and on the emulator (Back behavior, voice button, release build)
  - Home: Surprise me (dice) button removed (2026-12-10, Grant: not helpful)
  - Home: "Top 10 shows in the U.S. today" and "Top 10 movies in the U.S. today" (2026-12-10), after Top picks, with a big rank number on each poster. From JustWatch's US popularity chart (its public GraphQL API, free, no key; what US viewers look at across all services, updated daily); details from TMDB; saved once a day (cache top10/). FlixPatrol was tried first but blocks apps (403). On the TV 2026-12-10
  - Search and Browse ranked by US popularity (2026-12-10): data/UsPopularity.kt adjusts TMDB's worldwide popularity (boost for English/US titles and new releases, penalty for non-English ones that shrinks for worldwide hits with thousands of ratings, a little for rating count). Search also matches every typed word ("secret lives" → The Secret Lives of Mormon Wives + Orange County first, not a 1999 Finnish show). Browse only lists titles watchable in the US (TMDB watch_region=US) and orders each page the same way. On the TV 2026-12-10
  - TV feedback fixes (2026-12-10):
    - Sound behind the picture: the TV sends sound over HDMI eARC to a soundbar/receiver, which adds delay the TV doesn't report. Sound sync setting (Settings › Playback, and the player's Down panel): Automatic (default) = tunneled playback, where the TV's video hardware times pictures to the sound's real way out (as Netflix does; off at speeds ≠ 1×, and falls back if the TV's decoder fails), or a fixed delay that holds the picture back (25 ms steps, up to 800 ms; HubAudioSink in VideoPlayers.kt). Windows app: VLC audio delay. UI sounds resampled to 48 kHz (the TV's output rate); the soundbar's own delay on menu sounds can only be cut in the TV/soundbar settings
    - Fast-forward: speeds 10×/40×/120×/400× (400× crosses a 2-hour film in ~18 s), moved by real elapsed time; holding steps up every 1.5 s; all thumbnail sheets load up front and the last thumbnail stays up until the next one is ready
    - Subtitles line up with the voices by themselves (data/SpeechTrack.kt): the player's decoded sound feeds a voice detector (300–3000 Hz, level × syllable-rate modulation, 10 ms frames); every 30 s the last ≤6 min is matched against the cues (±20 s, also 23.976↔25 fps); captions move only when 2 of the last 3 checks agree (all 3, each clearly ahead, for shifts over 8 s or a frame-rate change). Found timing is saved per subtitle file (cache subs/*.sync) so Resume starts in sync. Panel Timing row: Auto (default) / Earlier / Later (manual stops auto until Auto is picked). Checked on real sound (40 min of The Polar Express and GoT S1E1): locks in 6–9 min at −3.9 s and −0.5…−0.8 s; an added +3 s and a 25 fps stretch were found; wrong subtitles never locked. TV only (VLC can't share its sound)
  - In-app playback for every title (2026-12-09):
    - Streams (data/Streams.kt + StreamPage.kt): on Play, a hidden 1-pixel WebView opens the site's player for the title (movies by TMDB id, episodes by TMDB id/season/episode) and catches the player's decrypted list of qualities (4K/1080p/720p/480p HLS) plus timeline thumbnails. Images, fonts and video segments are blocked so it's quick; pop-ups and redirects blocked. The player's address is learned once and reused. Finds are cached 4 h; the title page warms up the Play button's stream in the background. Windows app: same script through Playwright
    - Player: Finding screen, quality from Settings (drops a level automatically if one fails, then re-finds once), quality badge; hold Left/Right (or the remote's ⏪/⏩) for trick play at 2×–60× with thumbnail previews, OK plays from there, Back cancels; taps skip 10 s; subtitles (Off/English/English CC from OpenSubtitles, no key; timing nudge ±0.25 s); speed 0.75–2×
    - Shows: Skip intro / Skip recap button (TheIntroDB + IntroDB, free, no key; or skip automatically in Settings); Next episode card at the credits (or 35 s before the end) with a 15 s countdown, OK plays now, Back keeps the credits; plays the next one when the video ends. Episodes play from the episode list, with progress bars
    - Title page: Play / Resume (X min left) / Play S1 E2 (next or last started episode), Start over, Remove from Continue watching. Home: Continue watching (films part-way, shows you're in), Top picks from what you watch, Trending, Popular and Top rated rows
    - Removed (to Jive): where to watch, My services, service filters/badges, availability API, scraped streams.json
    - Checked on the emulator: The Polar Express (find ~2–3 s, 1080p, captions, panel, 60× trick play, resume from Home); Game of Thrones S1E1 → Skip intro → credits → Next episode countdown → S1E2 auto-played. Windows app off-screen: Polar Express found and played, held Right → trick play
  - Movie scraper + phone trigger (2026-12-09):
    - Classics removed (73e76d4): Home row, Classics page, film pages, Internet Archive code, tour step, credits, auto-play next. The player stays (ui/player) and plays any link from its route (key, title, url, referer); Continue watching shows in-app progress saved under movie-/tv- keys
    - Scraper (e12acbc): `scripts/movie_scraper.py [titles...]` (default: The Polar Express). The site (STREAM_FEED_URL) is TMDB-based: search /search?q=, title pages /movies/<tmdb id>-<slug>, player /watch/movie/<tmdb id> embeds a third-party player whose HLS playlist (1080p, fMP4 segments) the headless browser catches. The playlist needs a Referer of the player's site (403 without); segments don't. Links carry an expiry ~6 h out. Output: movie_streams.json (repo root) + %APPDATA%\HubMovies\streams.json (Windows app). Log: movie_scrape.log (titles/counts only). Polar Express: found in 7 s
    - App: a title's page shows "Play here" (focused first) when streams.json has an unexpired link; ExoPlayer and VLC send the Referer. Checked off-screen in the Windows app: The Polar Express plays (opening snow scene, skip ahead works)
    - Phone trigger: `scripts/movie_phone_trigger.py` listens on its own ntfy topic (phone_trigger_topic.txt, git-ignored, separate from Hub Sports'); message "scrape" runs the default title, "scrape: Elf, Home Alone" runs those; replies on <topic>-done. Simulated press: reply in 7 s. No schedule. Startup shortcut: Grant runs scripts\setup_phone_trigger.cmd (Claude's attempt was blocked by the permission check)
  - Sports LIVE design + Windows app (2026-12-07):
    - Design (5cb4007): Sports LIVE's palette (graphite + scoreboard amber, one accent, red only for errors), floodlit-night backdrop with grain, lit card edges, no focus glows, 12sp sentence-case tags; play-mark logo + "Hub Movies" wordmark, new icon and TV banner (scripts/make_logo.py; no colored "Movies" tag: white "Hub" + orange pill looked like another site's logo); first-start welcome tour on Home ending at My services (Settings › About › Show the welcome tour); Sports LIVE's quiet UI sounds; About fixed (Hub Movies name, ESPN credit gone)
    - Refactor (2d252f2): shared code has no Android Context (repositories take a DataStore, AppLauncher has no Context, HubApp.cacheDir); Classics player behind a VideoPlayer interface (ExoPlayer on the TV); every ViewModel built with an explicit factory (needed off Android)
    - Windows app (desktop/): same screens in a window laid out like a 1080p TV (arrows/Enter/Esc/F11, mouse hover = focus, click = OK, mouse back button). Play opens the service's website (exact link when the availability API has one, the site's search for Netflix/Prime Video/Apple TV/YouTube, else its home page; unknown services go to a JustWatch search); Trailer opens youtube.com; Classics play in-app through the installed VLC with the TV's controls, captions, speed and resume. Settings, watchlist and resume points in %APPDATA%\HubMovies (separate from the TV). "Detect from this TV" hidden on the PC. Checked off-screen: Home, tour, title page, Classics page, playing a classic, info panel, captions
  - Betting lines & picks (2026-10-08, 52da87a): Action Network lines (consensus, open, DraftKings/FanDuel/BetMGM/BetRivers; live during games), CBS Sports expert picks (NFL/college), Covers bettor consensus, OddsShark computer projections, prediction-market odds, trends, ESPN predictor. Game page "Lines & picks" + "Experts & trends"; Sports page "Top picks" row; lines on upcoming score cards; Settings switch (on by default). Score bug removed from the full-screen player (kept in Multi-View)
  - Overnight 2026-10-07/08 (d830292, dc5bc0c …):
    - Sports scores now from ESPN's free public API (no key): games go final within seconds (fixes games stuck "live" for hours), refresh every 15 s during games, TV channels per game, WNBA added. TheSportsDB removed
    - Sports page: "Live now" row (all sports) on top, Your teams, then one row per sport (live → later today → finals → future); feed streams matched to games (▶ STREAM tag), leftovers in "More live streams"
    - Game page: live situation (baseball diamond/count/outs/pitcher/batter, football field with ball spot and first-down line), line score, win probability, team stats bars, top performers, scoring plays; Watch live stream / Open app / Follow buttons
    - Display size setting (Settings → Display & playback): Standard (new default) is 86% of the old size; Compact and Large (old size) available
    - Home: the separate LIVE chip is gone; the live count is a badge on the Sports tab
    - Fixed: release build crashed at start-up (R8 rule, 90c0e43)
    - Live score bug (score, inning/quarter, outs or down) in the corner of a stream that matches a game, and in each Multi-View box
    - Home: "Your teams today" row (only on days a followed team plays)
    - Settings → Sports teams: follow/unfollow any team by logo (all 8 leagues; college = FBS only)
    - Sports/game pages only poll while on screen (no background refreshing during a stream)
    - Where to watch folds rent/buy away when a title is included with your service or free
    - Multi-View: pick games that have a ▶ stream; games without one are dimmed
    - Game page: division standings and season series; Search finds teams ("dodgers" → today's game first)
    - Score cards: mini diamond (runners, outs) for live baseball, possession ball for football
    - Unit tests for the ESPN parser, stream matching and broadcast detection (`./gradlew testDebugUnitTest`)
    - Release build re-checked on the emulator at the end of the session (no crashes)
  - Multi-View and live-first streams (2026-10-07, 35bc249): feed entries with a media-file URL (.m3u8/.mpd/.mp4/.ts) are live broadcasts and sort first (rows with a live one come first too); web-page URLs show as dimmed "Upcoming" placeholders (OK re-checks the feed). Sports → Multi-View: pick 2–4 live streams and watch them side by side, 1 big + 2 small, or 2×2; the box you're on is the one you hear (others muted and capped at 720p); OK = full screen, Back = grid/leave. Tested on the emulator with public test streams
  - Live streams on the Sports page (2026-10-07, 6d3f0a2): reads a playlist (extended M3U or "Category | Title | URL" lines) from SPORTS_STREAM_FEED_URL, shows "Live streams · NFL/NBA/…" rows, and plays the .m3u8 full-screen in the app (OK pauses / rejoins live). Tested on the emulator with a public HLS test stream; the rows stay hidden when no feed URL is set
  - Where to watch as a ranked list (2026-10-07): one line per option, best first and matching Play ("✓ Included with Hulu" → free → free with ads → rent/buy cheapest first with prices from the availability API, movies only → other subscriptions); BEST tag; "More options (N)" after 5. Play now prefers your own service over a free one
  - Rolled back to the 9am state (2026-10-07, 09645f7): Grant's call. Today's Sandbox Mode, player load errors, Jellyfin client and WebDAV drive were reverted; they stay in git history (1f87fa5..facfb73) if wanted later
  - Overnight 2026-10-06/07 (f654596 … 085ab1a):
    - Sports: live scores every 30 s, big scoreboards (54sp scores, gold flash on change), "Updated Xs ago"; favorite teams ("Your teams" row, stars, Follow in the game dialog); schedule cached on disk; fixed missing US evening games (UTC date bug) and games stuck "live" after they ended
    - Player v3: Apple-TV-style timeline with scrub preview and "Ends at", accelerating skip, skip bubble that adds up, Down = info/subtitles/speed panel, captions drawn on top and lifted above controls, Back steps out one level, Up next countdown, auto-play resumes started films
    - UI sounds (toggle in Settings), page transitions, shimmer loading, Home clock, LIVE chip, Surprise me
    - Title pages: trailer (YouTube app), cast, More like this; season/episode focus fixes; backdrop dims when scrolling
    - Settings redesigned: side menu (My services / Playback & sounds / About), switches
    - Home: Continue watching and watchlist titles show full details in the hero
  - Phase 9 polish: new app icon and TV banner ("hub" wordmark), About section in Settings with all credits, release build verified
  - Phase 8 Sports (17c2e8f): TheSportsDB scores and schedules for NFL/NBA/MLB/NHL/college football/MLS/Premier League, poster-style game cards, live/final/start badges, refresh every minute, "where to watch" dialog that opens the right app, highlights
  - Continue watching (a92dc62): classics with exact progress plus streaming titles with service and episode ("Continue S2 E4 on Hulu"), Remove button
  - Player (872b517, c30d080): clean custom controls, Left/Right skip 10 s, customizable captions (size, color, background), Next film, 5-second Up next auto-play (toggle in Settings)
  - Redesign (ee5c64d, 948cffe): Manrope font, Hub palette, immersive Home with hero
  - Phases 3–7: where to watch, My Services, Browse filters, exact Play links (needs key), Classics player, watchlist and recommendations
- **TV check list (Grant, when the TV is free):**
  - Profiles: rename "Me" (menu › your picture › Manage profiles), add one for someone else, check each has their own Continue watching and My List
  - Downloader code: make one for the app file link above (like Sports LIVE's 6026915); at your parents', install Downloader, type the code, install
  - New design: does it feel easy to get around? Left from any row → menu; Back → menu → Home → exit
  - Search: type with the on-screen keyboard; try "Say it" (voice); recent searches show after you open a result
  - Movies / Shows pages: genre rows and "See all" grids with the tabs; My List page
  - Smoothness of the new Home (big hero image fades as you move)
  - Sound sync on Automatic: are lips in sync with the soundbar? If not, Down › Sound sync › Earlier a few times until they are (or try Off). Any stutter or black screen on Automatic?
  - Fast-forward: hold ▶: 10× → 40× → 120× → 400×; thumbnails keep up?
  - Subtitles on for ~10 minutes: Timing says "matched to voices" and lines land with the voices
  - Install (`./gradlew installRelease` with ANDROID_SERIAL set to the TV); first Play of the session takes longest (the app learns the player's address)
  - Press Play on a movie and an episode: how long until the picture? Smooth at 1080p? Try 4K in Settings → Playback → Quality
  - Hold ▶ on the remote's ring: trick play starts and speeds up (2×→60×); thumbnails follow; OK plays from there. Short presses skip 10 s
  - Subtitles: Down → Subtitles → English; in sync? (Timing Earlier/Later if not)
  - A show: Skip intro button, Next episode card + 15 s countdown, Back to watch the credits
  - Continue watching after leaving mid-film and mid-show
  - UI sounds and the "hub" banner in the Google TV apps row
- **Optional keys:**
  - STREAM_FEED_URL: the stream site's home page (https://); needed for Play (built into the app as STREAM_SITE_URL; never printed)
- **Open issues:**
  - iOS DASH (2026-12-18): if a DASH title still fails on the phone, the demo log lines start "dash:" (why it can't play, e.g. "encrypted (DRM)" or "2 periods"); the converter's limits are listed in DashToHLS.swift's header
  - iOS app (2026-12-17): checked only in the cloud simulator: every page; the player streams Apple's test video through StreamProxy, turns sideways on iPhone, shows captions (Game of Thrones S1E1: 585 cues, on screen at 1:55) and Skip intro. TheIntroDB answers 403 to GitHub's machines (fine from home; CI uses its known GoT times). CI runs on macos-15-intel (Apple-chip runners were out of capacity 2026-12-16), ~30 min a run; demo-mode progress lines ("ReaperDiag", counts only) land in iphone-log.txt. Not yet tried on a real iPhone: finding the site's videos with WKWebView, AirPlay, Chromecast, pairing with the TV and Send to TV need Grant's phone. The free Apple ID install expires every 7 days (AltStore refreshes it over Wi-Fi while the Mac is awake). Cast SDK pinned to 4.8.3 (4.8.6 needs Xcode 26)
  - Windows app can't find videos (2026-12-16): the stream site's video-list request answers 403 to the PC's headless browser (the TV's WebView is fine). Disguising the headless browser was blocked by Claude's permission check (bot-detection evasion), so it stays as is; the Windows app still browses, but Play won't find streams
  - The stream site can change its player; if Play stops finding streams, the hook in StreamPage.kt (JSON.parse catch) or the player address learning in Streams.kt needs a look. Links expire ~6 h (finds are cached 4 h)
  - Holding a key can't be simulated on the emulator (adb sends separate taps); trick play was checked with the ⏩ media key there and a real hold in the Windows app
  - Tunneled playback (Sound sync Automatic) is untested on the TV itself; if it misbehaves, pick a fixed delay
  - Subtitle auto-matching needs ~6–10 min of talking before it moves captions (quiet/music-heavy openings take longer); not on the Windows app
  - Subtitles are English only (OpenSubtitles' keyless REST API); some titles have none ("none found")
  - The movie scraper + phone trigger (scripts/) are no longer used by the app; kept for now
  - Windows app sound (2026-12-09): Grant heard none from The Polar Express. VLC was playing stereo AAC at volume 100 to Windows' default device; Windows has saved per-app output-device entries for javaw.exe (a Bluetooth device, an NVIDIA/monitor output), so check Volume mixer for "OpenJDK Platform binary". Player fixes 25dad0d (window switch no longer pauses or loses focus; Esc leaves)
  - The scraper picks the search result whose address matches the title exactly (so "The Polar Express", not "The Polar Express 2"); titles with unusual punctuation may fall back to the first result (logged)
  - Claude's test runs can read local.properties since 2026-12-09 (Grant allowed it) but never print values
  - Windows app: not yet run in a real window by Grant (off-screen checks only; Esc/back and the mouse back button can't be tested off-screen). A 2026-12-07 test run pressed Play and opened paramountplus.com in Grant's browser; test runs now print links instead
  - Emulator clock drifts after the PC sleeps, which breaks HTTPS ("Chain validation failed"); restart the emulator
  - Claude's Bash commands can't name the token file (settings.json protection rules); pre-commit secret check lists staged files
  - Kotlin 2.2.10 caps library versions (Coil 3.3.0, serialization 1.9.0)
  - .idea/deploymentTargetSelector.xml intentionally uncommitted
