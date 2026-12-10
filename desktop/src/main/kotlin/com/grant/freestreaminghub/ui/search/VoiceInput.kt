package com.grant.freestreaminghub.ui.search

import androidx.compose.runtime.Composable

// The Windows app's stand-in for the TV's voice search: a PC has no remote microphone, so the
// mic button doesn't appear (typing on the keyboard works instead).

@Composable
@Suppress("UNUSED_PARAMETER")
fun rememberVoiceInput(onText: (String) -> Unit): (() -> Unit)? = null
