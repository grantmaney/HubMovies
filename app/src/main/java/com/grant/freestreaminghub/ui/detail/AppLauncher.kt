package com.grant.freestreaminghub.ui.detail

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.StreamingApps
import com.grant.freestreaminghub.data.TvApp
import com.grant.freestreaminghub.data.WatchProvider

/** What happened when we tried to open a service. */
sealed interface LaunchResult {
    data object Opened : LaunchResult
    /** We know the app, but it isn't installed on this TV. */
    data class NotInstalled(val provider: WatchProvider, val app: TvApp) : LaunchResult
    /** We don't know this service's TV app; offer a Play Store search instead. */
    data class UnknownApp(val provider: WatchProvider) : LaunchResult
}

/**
 * Opens streaming apps with Android "intents" (messages asking the system to start something).
 * [open] starts the app; [openLink] goes straight to a movie or episode when we have its link.
 * (desktop/ has a Windows version with the same functions that opens websites instead.)
 */
object AppLauncher {
    private val context get() = HubApp.appContext

    /** The TV can see which apps are installed (Settings > Detect from this TV). */
    const val canDetectApps = true

    fun open(provider: WatchProvider): LaunchResult {
        val app = StreamingApps.appFor(provider.name) ?: return LaunchResult.UnknownApp(provider)
        val pm = context.packageManager
        // TV apps register a "leanback" launch intent; fall back to the regular one.
        val intent = pm.getLeanbackLaunchIntentForPackage(app.packageName)
            ?: pm.getLaunchIntentForPackage(app.packageName)
            ?: return LaunchResult.NotInstalled(provider, app)
        return if (start(intent)) LaunchResult.Opened else LaunchResult.NotInstalled(provider, app)
    }

    /**
     * Opens [url] (a movie/episode page from the availability API) inside the provider's app.
     * The intent is pinned to that app's package, so it never falls into a browser. If the app
     * can't handle the link, it falls back to just opening the app.
     */
    fun openLink(provider: WatchProvider, url: String): LaunchResult {
        val app = StreamingApps.appFor(provider.name) ?: return LaunchResult.UnknownApp(provider)
        if (!isInstalled(app.packageName)) return LaunchResult.NotInstalled(provider, app)
        val intent = Intent(Intent.ACTION_VIEW, tvLink(url).toUri()).setPackage(app.packageName)
        if (intent.resolveActivity(context.packageManager) != null && start(intent)) return LaunchResult.Opened
        return open(provider)
    }

    fun isInstalled(pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }

    /**
     * Without an exact link, the next best thing: open the app's own search with the title typed
     * in. Only works for apps that accept a search request from another app (on Grant's TV that's
     * Hulu). Returns null when the app doesn't support it, so the caller can just open the app.
     */
    fun openSearch(provider: WatchProvider, title: String): LaunchResult? {
        val app = StreamingApps.appFor(provider.name) ?: return null
        val intent = Intent(Intent.ACTION_SEARCH).setPackage(app.packageName)
            .putExtra(android.app.SearchManager.QUERY, title)
        if (intent.resolveActivity(context.packageManager) == null) return null
        return if (start(intent)) LaunchResult.Opened else null
    }

    /** The app's page in the Play Store, so it can be installed. */
    fun openStorePage(packageName: String) {
        start(Intent(Intent.ACTION_VIEW, "market://details?id=$packageName".toUri()))
    }

    /** A Play Store search, for services whose TV app we don't know. */
    fun searchStore(query: String) {
        start(Intent(Intent.ACTION_VIEW, "market://search?q=${android.net.Uri.encode(query)}&c=apps".toUri()))
    }

    /** Opens the official trailer in the YouTube app (or anything that handles YouTube links). */
    fun openTrailer(key: String) {
        val uri = "https://www.youtube.com/watch?v=$key".toUri()
        if (!start(Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.youtube.tv"))) start(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun start(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: ActivityNotFoundException) {
        false
    }

    /**
     * Some TV apps only accept their own link formats (checked on Grant's TV):
     * - Prime Video ignores amazon.com links but opens watch.amazon.com/detail?asin=<id>.
     * - Peacock only opens www.peacocktv.com/deeplink?deeplinkData={...} with the title's id.
     * Every other app takes the web link as-is.
     */
    private fun tvLink(url: String): String {
        val amazon = Regex("amazon\\.com/gp/video/detail/([A-Z0-9]+)").find(url)
        if (amazon != null) return "https://watch.amazon.com/detail?asin=${amazon.groupValues[1]}"
        if ("peacocktv.com" in url && "/deeplink" !in url) {
            val id = url.substringBefore('?').trimEnd('/').substringAfterLast('/')
            val data = """{"pvid":"$id","type":"PROGRAMME","action":"PLAY"}"""
            return "https://www.peacocktv.com/deeplink?deeplinkData=${android.net.Uri.encode(data)}"
        }
        return url
    }
}
