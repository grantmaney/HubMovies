package com.grant.freestreaminghub.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.grant.freestreaminghub.data.AppInstaller
import com.grant.freestreaminghub.data.UpdateInfo
import com.grant.freestreaminghub.data.Updates
import kotlinx.coroutines.launch

/**
 * In-app updates (for TVs that got the app with Downloader): looks for a newer version each time
 * the app comes to the front, and shows the update steps over whatever is on screen. Coming back
 * from Android's "install unknown apps" screen picks up where the update left off.
 * Does nothing on the Windows app or in builds without a release gist.
 */
@Composable
fun UpdateHost() {
    if (!AppInstaller.supported) return
    val scope = rememberCoroutineScope()
    val install: (UpdateInfo) -> Unit = { info -> scope.launch { Updates.install(info) } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val retry = Updates.retryAfterPermission()
            if (retry != null) install(retry) else Updates.check()
        }
    }
    val state by Updates.state.collectAsStateWithLifecycle()
    val dismissed by Updates.dismissed.collectAsStateWithLifecycle()
    val show = when (val s = state) {
        is Updates.State.Available -> dismissed != s.info.versionCode
        Updates.State.Idle -> false
        else -> true
    }
    if (show) UpdatePrompt(state, install)
}

/** One button of a [Prompt]: its label, what it does, and whether it's the main one. */
private class PromptButton(val label: String, val primary: Boolean = false, val onClick: () -> Unit)

/** The update steps: on offer, downloading, permission, installing, failed. */
@Composable
private fun UpdatePrompt(state: Updates.State, onInstall: (UpdateInfo) -> Unit) {
    when (state) {
        is Updates.State.Available -> Prompt(
            "Update ready",
            listOfNotNull(
                "Hub Movies ${state.info.versionName} is ready to install. It takes about a minute.",
                state.info.notes.takeIf { it.isNotBlank() }?.let { "What's new: $it" },
                "On the next screen Android starts on Cancel: press Left to Update, then OK.",
            ),
            listOf(PromptButton("Update now", primary = true) { onInstall(state.info) }, PromptButton("Later") { Updates.later(state.info) }),
            onBack = { Updates.later(state.info) },
            key = "available",
        )
        is Updates.State.Downloading -> Prompt(
            "Downloading the update",
            listOf("${state.percent}%  ·  Keep this screen open."),
            emptyList(),
            onBack = null,
            key = "downloading",
        )
        is Updates.State.NeedsPermission -> Prompt(
            "One-time setting",
            listOf(
                "To update itself, Hub Movies needs permission to install apps.",
                "On the screen that opened, press OK to turn on Hub Movies, then press Back. The update starts by itself.",
            ),
            listOf(PromptButton("Open the setting", primary = true) { AppInstaller.openPermissionSettings() }, PromptButton("Later") { Updates.later(state.info) }),
            onBack = { Updates.later(state.info) },
            key = "permission",
        )
        is Updates.State.Installing -> Prompt(
            "Installing…",
            listOf("On Android's screen, press Left to Update, then OK. Hub Movies closes; open it again for the new version."),
            listOf(PromptButton("Try again", primary = true) { onInstall(state.info) }, PromptButton("Later") { Updates.later(state.info) }),
            onBack = { Updates.later(state.info) },
            key = "installing",
        )
        is Updates.State.Failed -> Prompt(
            "The update didn't finish",
            listOf(state.message),
            listOf(PromptButton("Try again", primary = true) { onInstall(state.info) }, PromptButton("Later") { Updates.later(state.info) }),
            onBack = { Updates.later(state.info) },
            key = "failed",
        )
        Updates.State.Idle -> Unit
    }
}

/**
 * A card over the whole screen (the rest dimmed) with a title, a few lines and buttons. The focus
 * starts on the first button and can't wander off to the screen underneath; Back = [onBack].
 */
@Composable
private fun Prompt(title: String, lines: List<String>, buttons: List<PromptButton>, onBack: (() -> Unit)?, key: Any) {
    val first = remember(key) { FocusRequester() }
    BackHandler(enabled = true) { onBack?.invoke() }
    LaunchedEffect(key, buttons.size) { runCatching { first.requestFocus() } }
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(640.dp)
                .background(com.grant.freestreaminghub.ui.theme.Hub.Surface, RoundedCornerShape(24.dp))
                .padding(40.dp)
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoMark(Modifier.size(34.dp))
                Spacer(Modifier.width(14.dp))
                Text(title, style = com.grant.freestreaminghub.ui.theme.Display.section, color = com.grant.freestreaminghub.ui.theme.Hub.Text)
            }
            Spacer(Modifier.height(18.dp))
            lines.forEach {
                Text(it, style = MaterialTheme.typography.bodyLarge, color = com.grant.freestreaminghub.ui.theme.Hub.TextDim, modifier = Modifier.padding(bottom = 8.dp))
            }
            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                buttons.forEachIndexed { i, b ->
                    SecondaryButton(b.label, b.onClick, if (i == 0) Modifier.focusRequester(first) else Modifier, primary = b.primary)
                }
            }
        }
    }
}
