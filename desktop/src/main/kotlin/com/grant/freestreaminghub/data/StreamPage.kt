package com.grant.freestreaminghub.data

import com.grant.freestreaminghub.HubApp
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * The Windows app's hidden browser for Streams (same API as the TV app's WebView version).
 * Runs a small Python script with Playwright's headless Chromium (already installed for the movie
 * scraper): the same script as on the TV catches the player's list of video links in any frame
 * and prints it as one JSON line. Images, fonts and video segments are refused; pop-ups are closed.
 */
object StreamPage {
    private val python: String =
        System.getProperty("hub.python")
            ?: File(System.getenv("LOCALAPPDATA") ?: "", "Python/bin/python.exe").takeIf { it.exists() }?.path
            ?: "python"

    private val script: File by lazy {
        File(HubApp.cacheDir, "stream_page.py").apply { writeText(SCRIPT) }
    }

    private val json = Json { ignoreUnknownKeys = true }

    /** Opens [url] hidden and waits up to [timeoutMs] for the player's data; null if none came. */
    suspend fun capture(url: String, timeoutMs: Long): PageCatch? = runInterruptible(Dispatchers.IO) {
        val proc = runCatching {
            ProcessBuilder(python, "-I", script.path, url, timeoutMs.toString())
                .redirectError(ProcessBuilder.Redirect.DISCARD)
                .start()
        }.getOrNull() ?: return@runInterruptible null
        try {
            // A few extra seconds for Chromium to start.
            if (!proc.waitFor(timeoutMs + 8_000, TimeUnit.MILLISECONDS)) return@runInterruptible null
            val line = proc.inputStream.bufferedReader().readLines().lastOrNull { it.startsWith("{") }
                ?: return@runInterruptible null
            val o = json.parseToJsonElement(line).jsonObject
            PageCatch(o["json"]!!.jsonPrimitive.content, o["origin"]!!.jsonPrimitive.content.trimEnd('/'))
        } catch (e: Exception) {
            null
        } finally {
            proc.destroyForcibly()
        }
    }

    private const val SCRIPT = """
import json, sys
from urllib.parse import urlsplit
from playwright.sync_api import sync_playwright

UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"
HOOK = '''
(() => {
  if (window.__hubHooked) return; window.__hubHooked = true;
  const orig = JSON.parse;
  JSON.parse = function (text, reviver) {
    const v = orig.call(this, text, reviver);
    try {
      if (v && typeof v === 'object' && Array.isArray(v.sources) && v.sources.length && window.hubBridgePost) {
        window.hubBridgePost(JSON.stringify(v));
      }
    } catch (e) {}
    return v;
  };
})();
'''
BLOCK = ("image", "font", "media")
SKIP = (".m4s", ".ts", ".aac", "/seg-")

url, timeout = sys.argv[1], int(sys.argv[2])
caught = []

def on_catch(source, data):
    if not caught:
        u = urlsplit(source["frame"].url)
        caught.append({"json": data, "origin": f"{u.scheme}://{u.netloc}"})

def route(r):
    req = r.request
    path = req.url.split("?")[0].lower()
    if req.resource_type in BLOCK or path.endswith(SKIP) or "/seg-" in path:
        r.abort()
    else:
        r.continue_()

with sync_playwright() as pw:
    browser = pw.chromium.launch(headless=True)
    ctx = browser.new_context(user_agent=UA, viewport={"width": 1280, "height": 720})
    ctx.add_init_script(HOOK)
    ctx.expose_binding("hubBridgePost", on_catch)
    ctx.route("**/*", route)
    page = ctx.new_page()
    # Pop-up windows (ads) close at once.
    ctx.on("page", lambda p: p.close() if p is not page else None)
    try:
        page.goto(url, wait_until="commit", timeout=timeout)
    except Exception:
        pass
    waited = 0
    while not caught and waited < timeout:
        page.wait_for_timeout(200)
        waited += 200
    if caught:
        print(json.dumps(caught[0]), flush=True)
    browser.close()
"""
}
