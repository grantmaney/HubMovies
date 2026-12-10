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
        SoundFx.init(this)
        appScope.launch { settings.playback.collect { SoundFx.enabled = it.uiSounds } }
        // Old builds kept every title page you opened; that history is no longer used.
        appScope.launch { library.clearOpenedHistory() }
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

        /** Where downloaded files are cached (caption files, availability answers). */
        val cacheDir: File get() = appContext.cacheDir

        /** The app's own files (streams.json from the scraper). */
        val dataDir: File get() = appContext.filesDir

        /** App-wide settings (my services). Ready before any screen opens. */
        lateinit var settings: SettingsRepository
            private set

        /** Watchlist, recently opened titles, and resume points. Stays on this TV. */
        lateinit var library: LibraryRepository
            private set
    }
}
