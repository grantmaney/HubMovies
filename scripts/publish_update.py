r"""
Puts a new version of Hub Movies online for TVs that got it with Downloader (like Sports LIVE's):
a secret gist holds the app file (HubMovies.apk, whose raw link never changes: the Downloader
code points at it) and hubmovies_update.json (the app checks it each time it opens, data/Updates.kt).

  python scripts/publish_update.py --setup
      once: makes the secret gist and writes its id to scripts/release_gist.txt (git-ignored);
      the next build reads it so the app knows where to look for updates
  python scripts/publish_update.py --code 2 --name 1.1 --notes "..."
      every release: after ./gradlew assembleRelease (signed with C:\Dev\keys\hubmovies-release.jks)
      uploads the APK and announces the version

Needs GIST_TOKEN (a GitHub token allowed to make gists) in local.properties, or in Sports LIVE's
(C:\Dev\projects\FreeStreamingHub). Prints no token. Pushing the APK goes through git; if the
token can't do that, it uses this PC's own GitHub sign-in.
"""
import argparse
import base64
import json
import os
import shutil
import subprocess
import sys
import tempfile
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APK = ROOT / "app/build/outputs/apk/release/app-release.apk"
RELEASE_GIST = Path(__file__).resolve().parent / "release_gist.txt"
INFO_FILE = "hubmovies_update.json"
APK_NAME = "HubMovies.apk"
PROPERTY_FILES = [ROOT / "local.properties", ROOT.parent / "FreeStreamingHub" / "local.properties"]


def gist_token() -> str:
    for f in PROPERTY_FILES:
        if not f.exists():
            continue
        for line in f.read_text(encoding="utf-8").splitlines():
            k, sep, v = line.partition("=")
            if sep and k.strip() == "GIST_TOKEN" and v.strip():
                return v.strip()
    return ""


def api(token: str, method: str, url: str, body: dict | None = None) -> dict:
    req = urllib.request.Request(
        url,
        data=json.dumps(body).encode() if body is not None else None,
        method=method,
        headers={
            "Authorization": f"Bearer {token}",
            "Accept": "application/vnd.github+json",
            "X-GitHub-Api-Version": "2022-11-28",
            "Content-Type": "application/json",
            "User-Agent": "HubMovies-release",
        },
    )
    with urllib.request.urlopen(req, timeout=60) as r:
        return json.loads(r.read() or b"{}")


def setup(token: str) -> None:
    if RELEASE_GIST.exists():
        print("release gist already set up (scripts/release_gist.txt)")
        return
    g = api(token, "POST", "https://api.github.com/gists", {
        "description": "Hub Movies app download",
        "public": False,
        "files": {
            "README.txt": {"content": "Hub Movies for Android TV / Google TV. Install with the Downloader app.\n"},
            INFO_FILE: {"content": json.dumps({"versionCode": 0, "versionName": "", "apk": "", "notes": ""}, indent=2)},
        },
    })
    RELEASE_GIST.write_text(f"{g['id']} {g['owner']['login']}\n")
    print("release gist made; rebuild the app so it knows where to look for updates")
    print(f"app file link (for the Downloader code): https://gist.githubusercontent.com/{g['owner']['login']}/{g['id']}/raw/{APK_NAME}")


def push_apk(token: str, gist_id: str, owner: str, apk: Path) -> None:
    """Commits the APK into the gist's git repo (the API can't take binary files). The token goes
    in a header for this one command only; it's never written to disk or printed."""
    auth = base64.b64encode(f"{owner}:{token}".encode()).decode()
    env = dict(os.environ, GIT_TERMINAL_PROMPT="0", GCM_INTERACTIVE="never")
    git = ["git", "-c", "credential.helper=", "-c", f"http.extraHeader=Authorization: Basic {auth}"]
    with tempfile.TemporaryDirectory() as tmp:
        repo = Path(tmp) / "g"

        def run(*args, cwd=None):
            r = subprocess.run(git + list(args), cwd=cwd, env=env, capture_output=True, text=True)
            if r.returncode != 0:
                msg = (r.stderr or r.stdout).replace(auth, "***").replace(token, "***").strip().splitlines()
                raise RuntimeError(f"git {args[0]} failed: " + (msg[-1] if msg else "no message"))

        run("clone", "--depth", "1", f"https://gist.github.com/{gist_id}.git", str(repo))
        shutil.copyfile(apk, repo / APK_NAME)
        subprocess.run(["git", "add", APK_NAME], cwd=repo, check=True)
        subprocess.run(["git", "-c", "user.name=Hub Movies", "-c", "user.email=release@localhost", "commit", "-q", "-m", "Hub Movies app"], cwd=repo, check=True)
        try:
            run("push", "-q", "origin", "HEAD", cwd=repo)
        except RuntimeError:
            # A fine-grained token can't push to a gist over git: use this PC's own GitHub sign-in
            # (Git Credential Manager; may open a sign-in window the first time).
            print("gist token can't push files; using this PC's GitHub sign-in instead")
            subprocess.run(["git", "push", "-q", "origin", "HEAD"], cwd=repo, check=True)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--setup", action="store_true", help="make the release gist (once)")
    ap.add_argument("--code", type=int, help="versionCode of the new build")
    ap.add_argument("--name", help="versionName, e.g. 1.1")
    ap.add_argument("--apk", default=str(APK), help="the signed release APK (default: the last assembleRelease)")
    ap.add_argument("--notes", default="", help="one short line about what's new")
    a = ap.parse_args()
    token = gist_token()
    if not token:
        print("GIST_TOKEN missing from local.properties (Hub Movies' or Sports LIVE's)")
        return 1
    if a.setup:
        setup(token)
        return 0
    if a.code is None or not a.name:
        print("give --code and --name (or --setup)")
        return 1
    if not RELEASE_GIST.exists():
        print("run with --setup first")
        return 1
    gist_id, owner = RELEASE_GIST.read_text().split()
    push_apk(token, gist_id, owner, Path(a.apk))
    link = f"https://gist.githubusercontent.com/{owner}/{gist_id}/raw/{APK_NAME}"
    print(f"app file uploaded: {link}")
    info = {"versionCode": a.code, "versionName": a.name, "apk": link, "notes": a.notes}
    api(token, "PATCH", f"https://api.github.com/gists/{gist_id}", {"files": {INFO_FILE: {"content": json.dumps(info, indent=2)}}})
    print(f"published version {a.name} (code {a.code})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
