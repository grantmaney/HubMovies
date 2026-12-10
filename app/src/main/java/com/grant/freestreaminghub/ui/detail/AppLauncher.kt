package com.grant.freestreaminghub.ui.detail

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.core.net.toUri
import com.grant.freestreaminghub.HubApp

/**
 * Opens things outside the app with Android "intents" (messages asking the system to start
 * something). Everything plays in the app now, so that's only trailers, in the YouTube app.
 * (desktop/ has a Windows version that opens youtube.com instead.)
 */
object AppLauncher {
    private val context get() = HubApp.appContext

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
}
