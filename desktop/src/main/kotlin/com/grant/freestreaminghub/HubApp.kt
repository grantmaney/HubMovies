package com.grant.freestreaminghub

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.grant.freestreaminghub.data.LibraryRepository
import com.grant.freestreaminghub.data.SettingsRepository
import com.grant.freestreaminghub.ui.components.SoundFx
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * The Windows app's version of the TV app's HubApp: the app-wide objects the shared screens use.
 * Settings, watchlist and resume points live in %APPDATA%\HubMovies (separate from the TV's,
 * which stay on the TV).
 */
object HubApp {
    /** For small writes that must finish even if the screen that started them closes. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** The app's own folder (a test run can pass its own in hub.data). */
    val dataDir: File by lazy {
        (System.getProperty("hub.data")?.let(::File) ?: File(System.getenv("APPDATA") ?: System.getProperty("user.home"), "HubMovies")).apply { mkdirs() }
    }

    /** Where downloaded files are cached (subtitles, intro times, the hidden browser's script). */
    val cacheDir: File by lazy { File(dataDir, "cache").apply { mkdirs() } }

    /** App-wide settings (playback, captions, display, sounds). */
    lateinit var settings: SettingsRepository
        private set

    /** Watchlist, Continue watching and resume points. */
    lateinit var library: LibraryRepository
        private set

    fun init() {
        settings = SettingsRepository(PreferenceDataStoreFactory.create { File(dataDir, "settings.preferences_pb") })
        library = LibraryRepository(PreferenceDataStoreFactory.create { File(dataDir, "library.preferences_pb") })
        // Who watched last, before any screen reads Continue watching or My List (a tiny read).
        kotlinx.coroutines.runBlocking { library.loadActive() }
        appScope.launch { library.clearOldData() }
        SoundFx.init()
        appScope.launch { settings.playback.collect { SoundFx.enabled = it.uiSounds } }
    }
}
