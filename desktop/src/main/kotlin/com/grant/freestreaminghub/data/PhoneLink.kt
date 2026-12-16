package com.grant.freestreaminghub.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

/** A title a paired phone asked this TV to play. */
data class PlayRequest(val mediaType: String, val id: Int, val season: Int, val episode: Int, val startMs: Long)

/** Windows: phones pair with Reaper on the TV, not the PC (same API, does nothing). */
object PhoneLink {
    const val supported = false
    val pairCode: StateFlow<String?> = MutableStateFlow(null)
    val playRequests: SharedFlow<PlayRequest> = MutableSharedFlow()
    val devices: Flow<List<String>> = flowOf(emptyList())
    fun startPairing() {}
    fun stopPairing() {}
    fun forget(device: String) {}
    fun take(): PlayRequest? = null
}
