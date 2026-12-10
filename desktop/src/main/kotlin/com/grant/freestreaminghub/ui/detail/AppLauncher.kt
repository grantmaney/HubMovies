package com.grant.freestreaminghub.ui.detail

import java.awt.Desktop
import java.net.URI
import java.net.URLEncoder

/** The Windows app's AppLauncher (same functions as the TV app's): trailers open on youtube.com. */
object AppLauncher {
    fun openTrailer(key: String) {
        browse("https://www.youtube.com/watch?v=" + URLEncoder.encode(key, Charsets.UTF_8))
    }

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
