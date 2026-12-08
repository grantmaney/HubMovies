package com.grant.freestreaminghub.ui.home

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import com.grant.freestreaminghub.ui.components.LogoMark
import com.grant.freestreaminghub.ui.components.SecondaryButton
import com.grant.freestreaminghub.ui.theme.Hub

/** One stop on the first-start tour. */
internal data class TourStep(val title: String, val lines: List<String>)

/**
 * The first-start tour, the same as Sports LIVE's: a card low on the screen (Home stays visible
 * above it) with a few short steps, ending on picking your services. Settings > About replays it.
 * Keep it short: no obvious explanations.
 */
internal val TourSteps = listOf(
    TourStep("Welcome to Hub Movies", listOf(
        "Every movie and show, and everywhere you can watch it.",
    )),
    TourStep("Where to watch", listOf(
        "A title's page lists every way to watch it, best first. Play opens it in that app.",
    )),
    TourStep("Continue watching", listOf(
        "What you started stays at the top of Home. Hold OK on one to remove it.",
    )),
    TourStep("Classics", listOf(
        "Public-domain films that play right here, no other app needed.",
    )),
    TourStep("Your services", listOf(
        "Pick the services you have, and Home and Play put them first. Settings > About shows this tour again.",
    )),
)

@Composable
internal fun TourCard(
    index: Int,
    onStep: (Int) -> Unit,
    onPickServices: () -> Unit,
    onSkip: () -> Unit,
    steps: List<TourStep> = TourSteps,
) {
    val step = steps[index]
    val last = index == steps.lastIndex
    val first = remember(index) { FocusRequester() }
    BackHandler { if (index > 0) onStep(index - 1) else onSkip() }
    LaunchedEffect(index) { runCatching { first.requestFocus() } }
    // Darker toward the bottom so Home above stays visible.
    Box(
        Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Color.Black.copy(alpha = 0.25f), 0.55f to Color.Black.copy(alpha = 0.45f), 1f to Color.Black.copy(alpha = 0.85f))),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .padding(bottom = 40.dp)
                .width(760.dp)
                .background(Hub.Surface, RoundedCornerShape(24.dp))
                .padding(36.dp)
                // Focus stays in the card until the tour ends.
                .focusProperties { onExit = { cancelFocusChange() } }
                .focusGroup(),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LogoMark(Modifier.size(30.dp))
                Spacer(Modifier.width(14.dp))
                Text(step.title, style = MaterialTheme.typography.headlineSmall, color = Hub.Text, modifier = Modifier.weight(1f))
                // Where you are in the tour: one dot per step.
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    steps.indices.forEach { i ->
                        Box(Modifier.size(if (i == index) 9.dp else 7.dp).background(if (i == index) Hub.Text else Hub.TextFaint, CircleShape))
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            step.lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = Hub.TextDim, modifier = Modifier.padding(bottom = 8.dp)) }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                if (last) {
                    SecondaryButton("Pick my services", onPickServices, Modifier.focusRequester(first), primary = true)
                    SecondaryButton("Not now", onSkip)
                } else {
                    SecondaryButton("Next", { onStep(index + 1) }, Modifier.focusRequester(first), primary = true)
                    if (index > 0) SecondaryButton("Previous", { onStep(index - 1) })
                    SecondaryButton("Skip tour", onSkip)
                }
            }
        }
    }
}
