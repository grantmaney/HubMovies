package com.grant.freestreaminghub

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import com.grant.freestreaminghub.data.LibraryRepository
import com.grant.freestreaminghub.data.SettingsRepository
import com.grant.freestreaminghub.ui.components.SoundFx
import kotlinx.coroutines.launch
import java.io.File

// The app's two DataStore files ("settings.preferences_pb" and "library.preferences_pb" in the
// app's private storage). The Windows app has its own HubApp that keeps them in %APPDATA%.
private val Context.settingsStore by preferencesDataStore(name = "settings")
private val Context.libraryStore by preferencesDataStore(name = "library")

/**
 * Runs once when the app process starts, before any screen. It's the natural home for
 * app-wide objects that need a Context, like the settings store.
 * (desktop/ has a Windows version with the same members; the shared screens use only those.)
 */
class HubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        appContext = this
        settings = SettingsRepository(settingsStore)
        library = LibraryRepository(libraryStore)
        // Who watched last, before any screen reads Continue watching or My List (a tiny read).
        kotlinx.coroutines.runBlocking { library.loadActive() }
        SoundFx.init(this)
        // Reaper for iPhone/iPad finds this TV on the Wi-Fi (pairing, Send to TV).
        com.grant.freestreaminghub.data.PhoneLink.start(this)
        appScope.launch { settings.playback.collect { SoundFx.enabled = it.uiSounds } }
        // Data older builds kept (opened titles, apps started) is no longer used.
        appScope.launch { library.clearOldData() }
    }

    companion object {
        /**
         * For small writes that must finish even if the screen that started them closes
         * (e.g. saving the player position on exit). Runs on a background thread.
         */
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** The application Context (safe to keep; it lives as long as the app). */
        lateinit var appContext: Application
            private set

        /** Where downloaded files are cached (subtitle files). */
        val cacheDir: File get() = appContext.cacheDir

        /** App-wide settings (quality, captions, display). Ready before any screen opens. */
        lateinit var settings: SettingsRepository
            private set

        /** Watchlist and resume points. Stays on this TV. */
        lateinit var library: LibraryRepository
            private set
    }
}
