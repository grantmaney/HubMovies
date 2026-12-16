# Reaper for iPhone and iPad

A native iPhone/iPad app (SwiftUI, iOS 17+): browse, search, My List, Continue watching, and
play every title on the phone, with AirPlay, Chromecast and **Send to TV** (plays it on Reaper on
the TV). It's built for free on GitHub's Macs (`.github/workflows/ios.yml`) and installed with
your free Apple ID through Sideloadly.

## Get the app file
1. GitHub → grantmaney/Reaper → branch **ios-ci** → `Reaper.ipa` → Download (rebuilt on every
   iOS change; `iphone-*.png` / `ipad-*.png` there are screenshots from that build).

## Install it (once, then every 7 days)
A free Apple ID signs apps for 7 days. After that the app won't open until it's installed again
(your saved data stays).
1. On the PC, install **iTunes** and **iCloud** from apple.com (not the Microsoft Store versions),
   then **Sideloadly** from sideloadly.io.
2. Connect the iPhone/iPad with a cable, unlock it, tap **Trust**.
3. Open Sideloadly, drag `Reaper.ipa` in, type your Apple ID, press **Start** (it asks for the
   password; use an app-specific password if you have two-factor sign-in prompts).
4. On the phone: Settings › General › VPN & Device Management › your Apple ID › **Trust**.
5. iOS 16+: Settings › Privacy & Security › **Developer Mode** › On (the phone restarts).
6. Every 7 days: run Sideloadly again with the same file (or turn on its automatic refresh on
   Wi-Fi with the PC on).

## First start: pair with the TV
The phone gets what it needs from the TV once, so no keys are stored anywhere else.
1. On the TV: Reaper › Settings › **Phones & tablets** (shows a 6-digit code).
2. On the phone (same Wi-Fi): open Reaper, allow "find devices on your network", choose the TV,
   type the code. After that the phone works anywhere.

## Watching
- **On the phone:** Play. Apple's controls (scrub, Picture in Picture, speed), Reaper's captions
  button, Skip intro, Next episode.
- **AirPlay** (Apple TV, AirPlay TVs like many Samsung/LG/Roku/Vizio): the AirPlay button in the player.
- **Chromecast / Google TV:** the Cast button in the player (shows when one is on the Wi-Fi). The
  phone becomes a remote. Keep Reaper open on the phone: it hands the TV the video list.
- **Send to TV:** plays the title on Reaper on your TV, with the TV's own captions and skips.
  If Reaper isn't open on the TV, it starts as soon as you open it.

## Limits
- A few titles only come as DASH, which iPhone can't play: use Send to TV for those.
- Captions over AirPlay show on the phone, not the TV (Chromecast shows them on the TV).
