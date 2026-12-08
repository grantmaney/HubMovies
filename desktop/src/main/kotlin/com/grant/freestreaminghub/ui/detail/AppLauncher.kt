package com.grant.freestreaminghub.ui.detail

import com.grant.freestreaminghub.data.StreamingApps
import com.grant.freestreaminghub.data.TvApp
import com.grant.freestreaminghub.data.WatchProvider
import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder

/** What happened when we tried to open a service. */
sealed interface LaunchResult {
    data object Opened : LaunchResult
    /** We know the app, but it isn't installed (TV only; the PC opens websites). */
    data class NotInstalled(val provider: WatchProvider, val app: TvApp) : LaunchResult
    /** We couldn't open anything for this service. */
    data class UnknownApp(val provider: WatchProvider) : LaunchResult
}

/**
 * The Windows app's AppLauncher (same functions as the TV app's): where the TV opens a service's
 * app, the PC opens its website in the default browser. An exact movie/episode link (from the
 * availability API) is a web page already, so it opens as is.
 */
object AppLauncher {
    /** The PC can't see which TV apps are installed: Settings hides "Detect from this TV". */
    const val canDetectApps = false

    /** Each service's website, by the app name in StreamingApps. */
    private val sites = mapOf(
        "Netflix" to "https://www.netflix.com/",
        "Hulu" to "https://www.hulu.com/",
        "Prime Video" to "https://www.amazon.com/gp/video/storefront",
        "Disney+" to "https://www.disneyplus.com/",
        "HBO Max" to "https://play.hbomax.com/",
        "Peacock" to "https://www.peacocktv.com/",
        "Paramount+" to "https://www.paramountplus.com/",
        "Apple TV" to "https://tv.apple.com/",
        "YouTube" to "https://www.youtube.com/",
        "YouTube TV" to "https://tv.youtube.com/",
        "The Roku Channel" to "https://therokuchannel.roku.com/",
        "Tubi" to "https://tubitv.com/",
        "Pluto TV" to "https://pluto.tv/",
        "Plex" to "https://watch.plex.tv/",
        "Crunchyroll" to "https://www.crunchyroll.com/",
        "Kanopy" to "https://www.kanopy.com/",
        "hoopla" to "https://www.hoopladigital.com/",
        "Fandango at Home" to "https://athome.fandango.com/",
        "Google TV" to "https://play.google.com/store/movies",
        "Sling TV" to "https://watch.sling.com/",
        "Shudder" to "https://www.shudder.com/",
        "MUBI" to "https://mubi.com/",
        "PBS" to "https://www.pbs.org/video/",
        "STARZ" to "https://www.starz.com/",
        "AMC+" to "https://www.amcplus.com/",
        "discovery+" to "https://www.discoveryplus.com/",
        "Acorn TV" to "https://acorn.tv/",
        "BritBox" to "https://www.britbox.com/",
        "Philo" to "https://www.philo.com/",
        "Fubo" to "https://www.fubo.tv/",
        "Xumo Play" to "https://play.xumo.com/",
    )

    /** Services whose website has a search page that takes the title in the address. */
    private val searches = mapOf(
        "Netflix" to "https://www.netflix.com/search?q=",
        "Prime Video" to "https://www.amazon.com/s?i=instant-video&k=",
        "Apple TV" to "https://tv.apple.com/search?term=",
        "YouTube" to "https://www.youtube.com/results?search_query=",
    )

    fun open(provider: WatchProvider): LaunchResult {
        val site = StreamingApps.appFor(provider.name)?.let { sites[it.appName] }
            // Not a site we know: JustWatch's page for the service's titles.
            ?: ("https://www.justwatch.com/us/search?q=" + encode(provider.name))
        return if (browse(site)) LaunchResult.Opened else LaunchResult.UnknownApp(provider)
    }

    /** An exact movie/episode page: open it in the browser. */
    fun openLink(provider: WatchProvider, url: String): LaunchResult =
        if (browse(url)) LaunchResult.Opened else open(provider)

    /** The service's own search with the title filled in, when its website has one; null otherwise. */
    fun openSearch(provider: WatchProvider, title: String): LaunchResult? {
        val search = StreamingApps.appFor(provider.name)?.let { searches[it.appName] } ?: return null
        return if (browse(search + encode(title))) LaunchResult.Opened else null
    }

    @Suppress("UNUSED_PARAMETER")
    fun isInstalled(pkg: String) = false

    /** There's no app store to open on the PC. */
    @Suppress("UNUSED_PARAMETER")
    fun openStorePage(packageName: String) = Unit

    @Suppress("UNUSED_PARAMETER")
    fun searchStore(query: String) = Unit

    /** The official trailer on youtube.com. */
    fun openTrailer(key: String) {
        browse("https://www.youtube.com/watch?v=" + encode(key))
    }

    private fun encode(s: String) = URLEncoder.encode(s, Charsets.UTF_8)

    /** Test runs (Snapshot.kt) print the address instead of opening the browser on the PC. */
    private val testRun = System.getProperty("hub.silent") == "true"

    private fun browse(url: String): Boolean {
        if (testRun) {
            println("would open: ${url.substringBefore('?')}")
            return true
        }
        return runCatching { Desktop.getDesktop().browse(URI(url)) }.isSuccess
    }
}
