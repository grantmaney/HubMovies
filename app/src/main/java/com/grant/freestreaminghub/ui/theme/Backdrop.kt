package com.grant.freestreaminghub.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlin.random.Random

/**
 * The app's full-screen background, the same as Sports LIVE's: charcoal with the cool wash of
 * floodlights from the top left, darker toward the bottom, and a faint grain so the big dark
 * areas don't look flat. No color: the one accent is saved for what matters.
 *
 * Drawn once in its own graphics layer (the TV's chip is slow), so nothing redraws because of it.
 */
@Composable
fun Backdrop(modifier: Modifier = Modifier) {
    val grain = remember { grain(1400) }
    Canvas(modifier.fillMaxSize().graphicsLayer()) { floodlit(grain) }
}

private class Speck(val x: Float, val y: Float, val light: Boolean)

private fun grain(n: Int): List<Speck> {
    val r = Random(7)
    return List(n) { Speck(r.nextFloat(), r.nextFloat(), r.nextBoolean()) }
}

private fun DrawScope.floodlit(grain: List<Speck>) {
    val w = size.width
    val h = size.height
    drawRect(Hub.Ink)
    val light = Offset(w * 0.18f, -h * 0.25f)
    drawCircle(
        Brush.radialGradient(listOf(Color(0x1AD8E4FF), Color(0x08D8E4FF), Color.Transparent), center = light, radius = w * 0.75f),
        radius = w * 0.75f, center = light,
    )
    // Darker toward the bottom edge, like the stands.
    drawRect(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.35f)))
    val px = h / 900f
    grain.forEach { g ->
        drawRect(
            if (g.light) Color.White.copy(alpha = 0.025f) else Color.Black.copy(alpha = 0.08f),
            Offset(g.x * w, g.y * h), Size(px * 2f, px * 2f),
        )
    }
}

/** A card's one-pixel lit top edge, as if the floodlights were above (drawn inside, so layout never shifts). */
fun Modifier.litEdge(): Modifier = drawWithContent {
    drawContent()
    drawRect(Color.White.copy(alpha = 0.06f), Offset.Zero, Size(size.width, 1.dp.toPx()))
}
