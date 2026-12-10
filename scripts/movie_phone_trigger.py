"""
Lets an iPhone Shortcut start the movie scraper on this PC (Hub Sports' phone_trigger.py, for movies).

How it works: the phone posts a message to a private ntfy.sh topic (a free relay; no account).
This script (started at logon from the Startup folder, with pythonw so there's no window) keeps a
connection open to that topic and runs movie_scraper.py when a message arrives. When the scrape
finishes it posts the result ("The Polar Express: found ...") to <topic>-done, which the ntfy app
on the phone can show as a notification. Nothing on this PC is opened to the network, and
nothing runs on a schedule: only a phone press starts a scrape.

What to send:
  scrape                          the default title(s) in movie_scraper.py
  scrape: Elf, Home Alone         these titles (comma-separated)

The topic name is the secret: it's random, lives in phone_trigger_topic.txt in the repo root
(git-ignored, created on first run; Hub Sports uses a different one) and is never printed or
logged. Only messages newer than 10 minutes run, and at most one scrape at a time.
"""
import json
import re
import secrets
import subprocess
import sys
import time
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TOPIC_FILE = ROOT / "phone_trigger_topic.txt"
HANDLED = ROOT / "phone_handled.txt"  # message ids already run, so a reconnect doesn't repeat one
SCRAPER = Path(__file__).with_name("movie_scraper.py")
SERVER = "https://ntfy.sh"
MAX_AGE_S = 10 * 60
NO_WINDOW = getattr(subprocess, "CREATE_NO_WINDOW", 0)


def topic() -> str:
    if not TOPIC_FILE.exists():
        TOPIC_FILE.write_text("hubmovies-" + secrets.token_urlsafe(18).replace("_", "x").replace("-", "y") + "\n", encoding="utf-8")
    return TOPIC_FILE.read_text(encoding="utf-8").strip()


def handled() -> set[str]:
    try:
        return set(HANDLED.read_text(encoding="utf-8").split())
    except OSError:
        return set()


def mark_handled(msg_id: str) -> None:
    ids = (HANDLED.read_text(encoding="utf-8").split() if HANDLED.exists() else []) + [msg_id]
    HANDLED.write_text("\n".join(ids[-100:]) + "\n", encoding="utf-8")


def post(t: str, text: str) -> None:
    req = urllib.request.Request(f"{SERVER}/{t}", data=text.encode("utf-8"), method="POST",
                                 headers={"Title": "Hub Movies", "User-Agent": "HubMovies-phone-trigger"})
    try:
        urllib.request.urlopen(req, timeout=20).close()
    except Exception:  # noqa: BLE001 - a missed notice isn't worth failing over
        pass


def titles_from(message: str) -> list[str]:
    """"scrape: Elf, Home Alone" -> ["Elf", "Home Alone"]; plain "scrape" -> [] (the defaults)."""
    rest = re.sub(r"^\s*(scrape|sync|movies?)\b\s*:?", "", message, flags=re.I).strip()
    return [t.strip() for t in rest.split(",") if t.strip()]


def run_scrape(t: str, titles: list[str]) -> None:
    post(t + "-done", "Looking for " + (", ".join(titles) if titles else "the test movie") + "...")
    # A fresh process each time, so an updated scraper is used without restarting this listener.
    # Its printout is one line per title (titles and results only, never the site's address).
    try:
        r = subprocess.run([sys.executable.replace("pythonw.exe", "python.exe"), str(SCRAPER), *titles],
                           cwd=ROOT, capture_output=True, text=True, timeout=15 * 60, creationflags=NO_WINDOW)
        lines = [l for l in r.stdout.splitlines() if l.strip()]
        post(t + "-done", "\n".join(lines) if lines else f"The scraper stopped without a result (exit {r.returncode}).")
    except subprocess.TimeoutExpired:
        post(t + "-done", "The scrape took over 15 minutes and was stopped.")


def listen(t: str) -> None:
    req = urllib.request.Request(f"{SERVER}/{t}/json", headers={"User-Agent": "HubMovies-phone-trigger"})
    # A long-lived stream: one JSON object per line (keepalives every ~45 s).
    with urllib.request.urlopen(req, timeout=120) as resp:
        for raw in resp:
            try:
                ev = json.loads(raw)
            except ValueError:
                continue
            if ev.get("event") != "message":
                continue
            msg_id = str(ev.get("id"))
            if time.time() - float(ev.get("time", 0)) > MAX_AGE_S or msg_id in handled():
                continue
            mark_handled(msg_id)
            run_scrape(t, titles_from(str(ev.get("message", ""))))


def main() -> int:
    t = topic()
    wait = 5
    while True:
        try:
            listen(t)
            wait = 5
        except Exception:  # noqa: BLE001 - network drops, PC sleep: reconnect with backoff
            time.sleep(wait)
            wait = min(wait * 2, 300)


if __name__ == "__main__":
    sys.exit(main())
