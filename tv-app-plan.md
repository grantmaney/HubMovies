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
7. ~~Public-domain classics~~ (removed 2026-12-09). Movies from Grant's stream site play right inside the app (scraper, Play here).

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

### Later ideas (not now)
- On-demand stream links (Grant, 2026-12-09: good idea, later): Play asks for a fresh link at press time (~1.5 s by opening the site's embedded player directly by TMDB id, images/video blocked), no full scrape needed. Not now: Grant doesn't want the PC/laptop serving lookups on demand. A TV-side lookup (hidden WebView on the TV) would avoid that
- Live TV with antenna + network tuner
- Profiles, voice search
- Optional real AI recommendations (would need a paid API)

## Status (update after every session)
- **2026-10-08: split.** This project is now **Hub Movies** (movies & TV only; sports code removed: Sports/Game pages, live streams, Multi-View, betting, teams, feed sync script). Sports continues as Hub Sports in `C:\Dev\projects\FreeStreamingHub`. Not on the TV; local git only; Grant copies `local.properties` in. Entries below are history from before the split.
- **Current phase:** All phases (1–9) built. 2026-12-07: Sports LIVE's design + a Windows app. 2026-12-09: Classics removed; movie scraper for Grant's stream site (one test title) with a phone trigger. Emulator and PC only; nothing installed on the TV (Grant: not yet).
- **Next step:** Grant sets up the phone side (run `scripts\setup_phone_trigger.cmd`; iPhone Shortcut + ntfy app, steps below) and reinstalls the Windows app (`scripts\install_desktop.cmd`) to get Play here. Then the full scrape: every movie (and shows: /watch/tv/...) matched by TMDB id, links refreshed on demand since they expire after ~6 h, and a way to get streams.json to the TV
- **Done (latest first):**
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
  - Betting: Top picks row and a game's Lines & picks; do the picks feel useful? During a live game, do the lines move?
  - Display size: is Standard (new default, 86%) right on the TV? Settings → Display & playback → Display size (Compact / Standard / Large = old size)
  - During a live game: Sports page "Live now" row, scores updating within ~15 s, game page diamond/field matching the broadcast, game marked Final right after it ends
  - Install the release build (`./gradlew installRelease` with ANDROID_SERIAL set to the TV)
  - The new "hub" banner in the Google TV apps row; pin it to the front if you like
  - Play opens your installed apps (Netflix, Hulu, ...); Continue returns there
  - A classic film: controls, captions, smoothness on the real TV
  - Sports: opening a game's app (ESPN, YouTube TV, ...); scores updating during a live game; follow a team
  - UI sounds: volume/feel on the TV speakers (Settings → Playback & sounds to turn off)
  - Settings → My services → Detect from this TV (services were reset by the earlier reinstall)
  - Multi-View with 4 streams: do all 4 play smoothly (the TV has a limited number of video decoders)? Does sound switch cleanly as you move? Do boxes stay full-size when a stream changes quality (the emulator drew one box small after a quality drop)?
- **Phone setup (Grant):** open phone_trigger_topic.txt in the repo root yourself (it's the secret; don't paste it anywhere public). iPhone Shortcuts: new Shortcut with "Get Contents of URL", URL https://ntfy.sh/<topic>, Method POST, Request Body: Text "scrape" (or "scrape: Title 1, Title 2"). ntfy app: subscribe to <topic>-done for the result. Works while the PC is awake (it sleeps after 20 idle min)
- **Optional keys (app works without them):**
  - STREAMING_API_KEY (+ STREAMING_API_SOURCE=rapidapi if from RapidAPI) for exact movie/episode Play links
  - STREAM_FEED_URL: the stream site's home page (https://), read only by scripts/movie_scraper.py (not built into the app)
- **Open issues:**
  - Windows app sound (2026-12-09): Grant heard none from The Polar Express. VLC was playing stereo AAC at volume 100 to Windows' default device; Windows has saved per-app output-device entries for javaw.exe (a Bluetooth device, an NVIDIA/monitor output), so check Volume mixer for "OpenJDK Platform binary". Player fixes 25dad0d (window switch no longer pauses or loses focus; Esc leaves)
  - Scraped links expire ~6 h after a scrape; Play here disappears once they do (press the phone Shortcut again). The TV app doesn't get streams.json yet (PC only)
  - A phone press while the PC sleeps waits until it wakes (no wake task, by choice: no schedules)
  - The scraper picks the search result whose address matches the title exactly (so "The Polar Express", not "The Polar Express 2"); titles with unusual punctuation may fall back to the first result (logged)
  - Claude's test runs can read local.properties since 2026-12-09 (Grant allowed it) but never print values
  - Windows app: not yet run in a real window by Grant (off-screen checks only; Esc/back and the mouse back button can't be tested off-screen). A 2026-12-07 test run pressed Play and opened paramountplus.com in Grant's browser; test runs now print links instead
  - Windows app: Netflix/Hulu/etc. websites may ask you to sign in; website search pages are only used for services where the address format is known
  - Pick sources are public web pages (CBS, Covers); if a site changes its layout, that source disappears until its parser is updated (BettingParserTest shows which). Action Network's public-betting % is paywalled, so bettor % comes from Covers contest players. NBA picks are thin in preseason
  - The feed's live MLB stream answered HTTP 403 (its server refused the request) in Multi-View on 2026-10-07; the single-stream player makes the same request, so it likely fails there too (not tested)
  - Continue watching for streaming apps can't know exact minutes (those apps keep progress privately); it remembers service + episode
  - Classic posters for progress saved before 2026-10-06 show film stills (re-watching fixes them)
  - ESPN's API is public but undocumented; if a field changes, that part of the game page just disappears (parsing is defensive)
  - Live game situations (diamond/field) were tested with sample data on the emulator; check them during a real live game
  - Prime Video lands on its profile picker (no deep link on TV); Peacock deep link untested
  - Emulator clock drifts after the PC sleeps, which breaks HTTPS ("Chain validation failed"); restart the emulator
  - Claude's Bash commands can't name the token file (settings.json protection rules); pre-commit secret check lists staged files
  - Kotlin 2.2.10 caps library versions (Coil 3.3.0, serialization 1.9.0)
  - .idea/deploymentTargetSelector.xml intentionally uncommitted
