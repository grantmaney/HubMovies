"""
Finds playable video links for movies on the stream site (STREAM_FEED_URL in local.properties).

For each title: the site's search (/search?q=...) finds its page, whose address carries the TMDB
id the app already uses (/movies/5255-the-polar-express). Its player page (/watch/movie/5255)
embeds a third-party player that loads an HLS playlist (.m3u8); a headless browser opens it and
catches that request. Results go to movie_streams.json in the repo root (git-ignored) and to
the Windows app's data folder (streams.json), one entry per title, keyed like the app's titles
("movie-5255"); the app then shows "Play here" on that title's page:
  url      the .m3u8 link
  referer  the player's site; the link's server refuses requests without it (HTTP 403)
  expires  when the link stops working (seconds since 1970; about 6 hours after the scrape)

Usage:
  python scripts/movie_scraper.py                       # the test title, The Polar Express
  python scripts/movie_scraper.py "Elf" "Home Alone"    # any titles

Safety: the site's address is never printed or logged. The log (movie_scrape.log in the repo
root, git-ignored) records only times, titles, found/not found and counts.
"""
import json
import os
import re
import sys
import time
import unicodedata
import urllib.parse
from datetime import datetime, timezone
from pathlib import Path

from playwright.sync_api import sync_playwright

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "movie_streams.json"
# The Windows app reads its copy from its own data folder (%APPDATA%\HubMovies\streams.json).
APP_COPY = Path(os.environ.get("APPDATA", Path.home())) / "HubMovies" / "streams.json"
LOG = ROOT / "movie_scrape.log"
DEFAULT_TITLES = ["The Polar Express"]
UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
SEARCH_WAIT_S = 20
PLAYER_WAIT_S = 30


def log(msg: str) -> None:
    line = f"{datetime.now():%Y-%m-%d %H:%M:%S}  {msg}\n"
    with LOG.open("a", encoding="utf-8") as f:
        f.write(line)
    lines = LOG.read_text(encoding="utf-8").splitlines(keepends=True)
    if len(lines) > 300:
        LOG.write_text("".join(lines[-300:]), encoding="utf-8")


def site() -> str:
    for raw in (ROOT / "local.properties").read_text(encoding="utf-8").splitlines():
        line = raw.strip()
        if line.startswith("STREAM_FEED_URL") and "=" in line:
            url = line.split("=", 1)[1].strip().rstrip("/")
            if url.startswith("https://"):
                return url
    raise SystemExit("STREAM_FEED_URL (https://...) is missing from local.properties")


def slug(title: str) -> str:
    """"The Polar Express" -> "the-polar-express", the way the site writes its addresses."""
    t = unicodedata.normalize("NFKD", title).encode("ascii", "ignore").decode().lower()
    return re.sub(r"[^a-z0-9]+", "-", t).strip("-")


def find_title(page, base: str, title: str) -> dict | None:
    """The site's best match for [title]: {"type": "movie", "id": 5255, "label": ...} or None."""
    page.goto(f"{base}/search?q={urllib.parse.quote(title)}", wait_until="domcontentloaded", timeout=45_000)
    want = slug(title)
    end = time.time() + SEARCH_WAIT_S
    while time.time() < end:
        links = page.eval_on_selector_all(
            "a[href]", "els => els.map(e => [e.getAttribute('href'), (e.innerText || '').replace(/\\s+/g, ' ').trim()])")
        found = []
        for href, text in links:
            m = re.match(r"^/(movies|tv)/(\d+)-([a-z0-9-]+)$", href or "")
            if m:
                found.append({"type": "movie" if m[1] == "movies" else "tv", "id": int(m[2]), "slug": m[3], "label": text})
        if found:
            # Same address name first ("the-polar-express", not "the-polar-express-2"), movies before shows.
            exact = [f for f in found if f["slug"] == want]
            pick = sorted(exact or found, key=lambda f: f["type"] != "movie")[0]
            if not exact:
                log(f"  no exact match for '{title}'; using the first result")
            return pick
        page.wait_for_timeout(500)
    return None


def capture_stream(ctx, base: str, kind: str, tmdb_id: int) -> dict | None:
    """Opens the player page and returns the first HLS playlist the embedded player loads."""
    hits: list[dict] = []

    def on_response(r):
        ct = r.headers.get("content-type", "")
        if r.status == 200 and ("mpegurl" in ct or re.search(r"\.m3u8(\?|$)", r.url)):
            hits.append({"url": r.url, "frame": r.frame.url if r.frame else ""})

    page = ctx.new_page()
    page.on("response", on_response)
    try:
        page.goto(f"{base}/watch/{kind}/{tmdb_id}", wait_until="domcontentloaded", timeout=45_000)
        end = time.time() + PLAYER_WAIT_S
        clicked = False
        while time.time() < end and not hits:
            page.wait_for_timeout(500)
            # The player usually starts by itself; if not after 10 s, press its play button once.
            if not clicked and time.time() > end - PLAYER_WAIT_S + 10:
                clicked = True
                for fr in page.frames[1:]:
                    try:
                        fr.click("button[aria-label*=lay i], .play, .jw-icon-display, .vjs-big-play-button, video", timeout=2_000)
                        break
                    except Exception:  # noqa: BLE001 - not every frame has a play button
                        continue
        if not hits:
            return None
        # Prefer a master playlist (it lists every quality) over a single-quality one.
        hit = next((h for h in hits if "master" in h["url"]), hits[0])
        frame = urllib.parse.urlsplit(hit["frame"])
        referer = f"{frame.scheme}://{frame.netloc}/" if frame.netloc else ""
        exp = re.search(r"[?&]s=s\d+\.(\d{9,11})\.", hit["url"])
        quality = re.search(r"(\d{3,4})p", hit["url"])
        return {
            "url": hit["url"],
            "referer": referer,
            "expires": int(exp[1]) if exp else None,
            "quality": f"{quality[1]}p" if quality else None,
        }
    finally:
        page.close()


def main(titles: list[str]) -> int:
    base = site()
    started = time.time()
    log(f"scrape: {len(titles)} title(s)")
    data = json.loads(OUT.read_text(encoding="utf-8")) if OUT.exists() else {"streams": {}}
    found = 0
    with sync_playwright() as pw:
        browser = pw.chromium.launch(headless=True)
        ctx = browser.new_context(user_agent=UA, viewport={"width": 1366, "height": 800})
        page = ctx.new_page()
        for title in titles:
            t0 = time.time()
            try:
                match = find_title(page, base, title)
                if not match:
                    print(f"{title}: not on the site")
                    log(f"  '{title}': not found in search")
                    continue
                if match["type"] != "movie":
                    print(f"{title}: only a TV show matched (shows come later)")
                    log(f"  '{title}': only a show matched")
                    continue
                stream = capture_stream(ctx, base, "movie", match["id"])
                if not stream:
                    print(f"{title}: found its page, but the player gave no video link")
                    log(f"  '{title}' (movie-{match['id']}): no video link")
                    continue
                year = re.search(r"\b(19|20)\d{2}\b", match["label"])
                data["streams"][f"movie-{match['id']}"] = {
                    "title": title,
                    "year": year[0] if year else None,
                    **stream,
                    "found_at": int(time.time()),
                }
                found += 1
                hours = f", works for about {round((stream['expires'] - time.time()) / 3600, 1)} h" if stream["expires"] else ""
                print(f"{title}: found (movie-{match['id']}, {stream['quality'] or 'HLS'}{hours}) in {time.time() - t0:.0f} s")
                log(f"  '{title}' (movie-{match['id']}): found, {stream['quality'] or 'HLS'}, {time.time() - t0:.0f} s")
            except Exception as e:  # noqa: BLE001 - one title failing shouldn't stop the rest
                print(f"{title}: failed ({type(e).__name__})")
                log(f"  '{title}': failed ({type(e).__name__})")
        browser.close()
    data["updated"] = datetime.now(timezone.utc).isoformat(timespec="seconds")
    # Links past their expiry are dropped, so the app never offers one that no longer works.
    data["streams"] = {k: v for k, v in data["streams"].items() if not v.get("expires") or v["expires"] > time.time()}
    text = json.dumps(data, indent=2)
    OUT.write_text(text, encoding="utf-8")
    APP_COPY.parent.mkdir(parents=True, exist_ok=True)
    APP_COPY.write_text(text, encoding="utf-8")
    log(f"done: found {found} of {len(titles)} in {time.time() - started:.0f} s")
    return 0 if found == len(titles) else 1


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:] or DEFAULT_TITLES))
