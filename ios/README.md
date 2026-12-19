# Reaper for iPhone and iPad

A native iPhone/iPad app (SwiftUI, iOS 17+): browse, search, My List, Continue watching, and
play every title on the phone, with AirPlay, Chromecast and **Send to TV** (plays it on Reaper on
the TV). It's built for free on GitHub's Macs (`.github/workflows/ios.yml`) and installed with
your free Apple ID through **AltStore**, which keeps it signed over Wi-Fi from your Mac.

## Get the app file
1. On the Mac: GitHub → grantmaney/Reaper → branch **ios-ci** → `Reaper.ipa` → Download (rebuilt
   on every iOS change; `iphone-*.png` / `ipad-*.png` there are screenshots from that build).

## Install it (once, with a cable)
A free Apple ID only signs apps for 7 days. AltStore re-signs Reaper by itself over Wi-Fi before
that runs out, so after this setup you don't plug in again.
1. Download **AltServer for macOS** from altstore.io, move AltServer to Applications and open it.
   It lives in the menu bar: click its icon › turn on **Launch at Login**.
2. Connect the iPhone/iPad with a cable, unlock it, tap **Trust**.
3. In Finder, click the iPhone in the sidebar › turn on **Show this iPhone when on Wi-Fi** ›
   Apply. (This is what lets the Mac reach the phone without the cable later.)
4. AltServer menu › **Install AltStore** › your iPhone › type your Apple ID and password. If it
   asks to install a Mail plug-in, follow its steps, then try again.
5. On the phone: Settings › General › VPN & Device Management › your Apple ID › **Trust**.
6. Settings › Privacy & Security › **Developer Mode** › On (the phone restarts; confirm On).
7. Get the file straight onto the phone (no iCloud needed):
   - Settings › Apps › Safari › **Downloads** › **On My iPhone** (so downloads don't go to a
     full iCloud Drive).
   - In Safari on the phone, sign in to github.com, open grantmaney/Reaper › branch **ios-ci** ›
     `Reaper.ipa` › **View raw** (or the download button) › Download.
   - **AltStore** › My Apps › **+** › Browse › On My iPhone › Downloads › `Reaper.ipa`. Reaper
     appears on the Home Screen. Unplug the cable.

Do steps 2–7 on the iPad too if you want it there.

## Keeping it working (no cable)
- AltStore refreshes Reaper in the background whenever the phone and the Mac are on the same
  Wi-Fi, the Mac is awake and AltServer is running.
- AltStore › My Apps shows the days left. If it's getting low (you've been away from home),
  tap **Refresh All** once you're back on the home Wi-Fi.
- If the days ever run out, Reaper won't open until it's refreshed; your settings, My List and
  the TV pairing stay.
- **New Reaper version:** download the new `Reaper.ipa` in Safari on the phone and open it in AltStore
  (My Apps › +). It replaces the old one and keeps your data.
- A free Apple ID allows 3 sideloaded apps at once (AltStore counts as one).

Other ways, if you ever need them: **SideStore** (refreshes on the phone with no Mac at all, after
a one-time pairing file from the computer; sidestore.io), **Sideloadly** (Mac/PC, manual every
7 days), or open the project in **Xcode** on the Mac and run it on the phone (also 7 days).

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
- A few titles only come as DASH (.mpd), which Apple's player can't play; the app turns them into HLS on the phone (since 2026-12-18). If one still won't play (e.g. it's protected), use Send to TV.
- Captions over AirPlay show on the phone, not the TV (Chromecast shows them on the TV).
