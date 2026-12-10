package com.grant.freestreaminghub.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.grant.freestreaminghub.HubApp
import com.grant.freestreaminghub.data.PlaybackPrefs
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Settings: the playback and display choices, saved with DataStore. */
class SettingsViewModel : ViewModel() {
    val playback: StateFlow<PlaybackPrefs> = HubApp.settings.playback
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PlaybackPrefs())

    fun updatePlayback(change: (PlaybackPrefs) -> PlaybackPrefs) {
        viewModelScope.launch { HubApp.settings.updatePlayback(change) }
    }
}
