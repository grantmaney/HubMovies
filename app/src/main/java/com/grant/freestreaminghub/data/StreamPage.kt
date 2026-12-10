package com.grant.freestreaminghub.data

import android.annotation.SuppressLint
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayInputStream
import kotlin.coroutines.resume

/**
 * The TV app's hidden browser for Streams (desktop/ has a Windows version with the same API).
 * A 1-pixel WebView, invisible and never focused, loads a player page; a script added before
 * the page's own scripts catches the player's decrypted list of video links and hands it to
 * the app through a message channel ("hubBridge").
 *
 * Kept quick and quiet: images, fonts and video segments are refused (so nothing plays or
 * downloads), and the page can't open pop-ups or send the browser to another site (ads try).
 */
object StreamPage {
    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0 Safari/537.36"

    // Runs in every frame before the page's scripts. Any JSON the page parses that has a list
    // of sources goes to the app (with the frame's own address, which the app reads as origin).
    private const val HOOK = """
        (() => {
          if (window.__hubHooked) return; window.__hubHooked = true;
          const orig = JSON.parse;
          JSON.parse = function (text, reviver) {
            const v = orig.call(this, text, reviver);
            try {
              if (v && typeof v === 'object' && Array.isArray(v.sources) && v.sources.length && window.hubBridge) {
                window.hubBridge.postMessage(JSON.stringify(v));
              }
            } catch (e) {}
            return v;
          };
        })();
    """

    private val blocked = Regex("""\.(m4s|ts|aac|png|jpe?g|gif|webp|avif|svg|ico|woff2?|ttf|otf)(\?|$)|/seg-""", RegexOption.IGNORE_CASE)
    private val playlist = Regex("""\.m3u8(\?|$)""", RegexOption.IGNORE_CASE)

    /** Opens [url] hidden and waits up to [timeoutMs] for the player's data; null if none came. */
    suspend fun capture(url: String, timeoutMs: Long): PageCatch? = withContext(Dispatchers.Main) {
        var web: WebView? = null
        try {
            withTimeoutOrNull(timeoutMs) {
                suspendCancellableCoroutine { cont ->
                    var done = false
                    fun finish(c: PageCatch?) {
                        if (done) return
                        done = true
                        if (cont.isActive) cont.resume(c)
                    }
                    web = build(url, ::finish)
                }
            }
        } finally {
            web?.let(::dispose)
        }
    }

    @SuppressLint("SetJavaScriptEnabled", "RequiresFeature")
    private fun build(url: String, finish: (PageCatch?) -> Unit): WebView {
        val activity = MainActivity.current
        val web = WebView(activity ?: HubApp.appContext)
        val startHost = Uri.parse(url).host
        web.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            userAgentString = UA
            loadsImagesAutomatically = false
            blockNetworkImage = true
            setSupportMultipleWindows(false)
            javaScriptCanOpenWindowsAutomatically = false
        }
        web.isFocusable = false
        web.isFocusableInTouchMode = false
        web.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        web.alpha = 0f

        var lastPlaylist: Pair<String, String>? = null
        web.webViewClient = object : WebViewClient() {
            // Background thread: refuse what isn't needed, and note a playlist request as a fallback.
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? {
                val u = request.url.toString()
                if (playlist.containsMatchIn(u) && lastPlaylist == null) {
                    val ref = request.requestHeaders["Referer"] ?: request.requestHeaders["referer"] ?: ""
                    lastPlaylist = u to ref
                }
                if (blocked.containsMatchIn(u)) {
                    return WebResourceResponse("text/plain", "utf-8", 404, "Blocked", emptyMap(), ByteArrayInputStream(ByteArray(0)))
                }
                return null
            }

            // The page itself can't leave for another site (ad redirects), or open other apps.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                val scheme = request.url.scheme
                if (scheme != "http" && scheme != "https") return true
                return request.isForMainFrame && request.url.host != startHost
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish(null)
                return true
            }
        }

        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER) &&
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        ) {
            WebViewCompat.addWebMessageListener(web, "hubBridge", setOf("*")) { _, message, sourceOrigin, _, _ ->
                val data = message.data ?: return@addWebMessageListener
                finish(PageCatch(data, sourceOrigin.toString().trimEnd('/')))
            }
            WebViewCompat.addDocumentStartJavaScript(web, HOOK, setOf("*"))
        }

        // Without the script channel (very old WebView), use the first playlist the player asks for.
        web.postDelayed(object : Runnable {
            override fun run() {
                if (web.tag == "disposed") return
                val p = lastPlaylist
                if (p != null && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    val origin = Uri.parse(p.second).let { if (it.scheme != null) "${it.scheme}://${it.host}" else "" }
                    finish(PageCatch("""{"sources":[{"quality":"auto","url":${quote(p.first)}}]}""", origin))
                } else {
                    web.postDelayed(this, 300)
                }
            }
        }, 300)

        // Attached to the screen (1 px, invisible) so the page runs at full speed.
        (activity?.findViewById<ViewGroup>(android.R.id.content))?.addView(web, FrameLayout.LayoutParams(1, 1))
        web.loadUrl(url)
        return web
    }

    private fun quote(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private fun dispose(web: WebView) {
        runCatching {
            web.tag = "disposed"
            web.stopLoading()
            (web.parent as? ViewGroup)?.removeView(web)
            web.destroy()
        }
    }
}
