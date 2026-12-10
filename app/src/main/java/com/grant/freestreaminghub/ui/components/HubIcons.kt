package com.grant.freestreaminghub.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The app's own icons, drawn in code (no icon library): thin rounded lines on a 24-unit grid,
 * so they match each other and scale cleanly on a 4K TV.
 */
enum class HubIcon { Search, Home, Movies, Shows, MyList, Settings, Mic, Backspace, Space, Play, Plus, Check, Restart, Trailer, Close }

@Composable
fun Icon(icon: HubIcon, color: Color, modifier: Modifier = Modifier, size: Dp = 24.dp) {
    Canvas(modifier.size(size)) {
        val u = this.size.minDimension / 24f
        val line = Stroke(width = 1.9f * u, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun p(x: Float, y: Float) = Offset(x * u, y * u)
        fun l(x1: Float, y1: Float, x2: Float, y2: Float) = drawLine(color, p(x1, y1), p(x2, y2), line.width, StrokeCap.Round)
        fun path(vararg pts: Float, close: Boolean = false, fill: Boolean = false) {
            val path = Path().apply {
                moveTo(pts[0] * u, pts[1] * u)
                var i = 2
                while (i < pts.size) { lineTo(pts[i] * u, pts[i + 1] * u); i += 2 }
                if (close) close()
            }
            if (fill) drawPath(path, color) else drawPath(path, color, style = line)
        }
        fun rect(x: Float, y: Float, w: Float, h: Float, r: Float) =
            drawRoundRect(color, p(x, y), Size(w * u, h * u), CornerRadius(r * u), style = line)
        when (icon) {
            HubIcon.Search -> {
                drawCircle(color, 6.6f * u, p(10.5f, 10.5f), style = line)
                l(15.4f, 15.4f, 20.5f, 20.5f)
            }
            HubIcon.Home -> path(4f, 11f, 12f, 4f, 20f, 11f, 20f, 20f, 14.5f, 20f, 14.5f, 14f, 9.5f, 14f, 9.5f, 20f, 4f, 20f, close = true)
            HubIcon.Movies -> {
                // A strip of film.
                rect(5f, 3f, 14f, 18f, 2f)
                l(9f, 3f, 9f, 21f); l(15f, 3f, 15f, 21f)
                listOf(7.5f, 12f, 16.5f).forEach { y -> l(5f, y, 9f, y); l(15f, y, 19f, y) }
            }
            HubIcon.Shows -> {
                rect(3f, 7f, 18f, 12.5f, 2.2f)
                path(8.5f, 3.2f, 12f, 7f, 15.5f, 3.2f)
            }
            HubIcon.MyList -> path(6.5f, 3.5f, 17.5f, 3.5f, 17.5f, 20.5f, 12f, 16.4f, 6.5f, 20.5f, close = true)
            HubIcon.Settings -> {
                drawCircle(color, 3f * u, p(12f, 12f), style = line)
                drawCircle(color, 6.4f * u, p(12f, 12f), style = line)
                for (k in 0 until 8) {
                    val a = Math.toRadians(k * 45.0)
                    val c = kotlin.math.cos(a).toFloat()
                    val s = kotlin.math.sin(a).toFloat()
                    l(12f + c * 6.4f, 12f + s * 6.4f, 12f + c * 9.2f, 12f + s * 9.2f)
                }
            }
            HubIcon.Mic -> {
                rect(9f, 3f, 6f, 11f, 3f)
                drawArc(color, 0f, 180f, false, p(5.5f, 4.5f), Size(13f * u, 13f * u), style = line)
                l(12f, 17.5f, 12f, 21f); l(8.5f, 21f, 15.5f, 21f)
            }
            HubIcon.Backspace -> {
                path(8.5f, 5.5f, 20.5f, 5.5f, 20.5f, 18.5f, 8.5f, 18.5f, 3.5f, 12f, close = true)
                l(11.5f, 9.5f, 16.5f, 14.5f); l(16.5f, 9.5f, 11.5f, 14.5f)
            }
            HubIcon.Space -> path(4f, 12.5f, 4f, 16.5f, 20f, 16.5f, 20f, 12.5f)
            HubIcon.Play -> path(7f, 4.5f, 19.5f, 12f, 7f, 19.5f, close = true, fill = true)
            HubIcon.Plus -> { l(12f, 5f, 12f, 19f); l(5f, 12f, 19f, 12f) }
            HubIcon.Check -> path(5f, 12.5f, 10f, 17.5f, 19f, 7f)
            HubIcon.Restart -> {
                drawArc(color, -60f, 300f, false, p(4.5f, 4.5f), Size(15f * u, 15f * u), style = line)
                path(15.5f, 3f, 16f, 6.2f, 12.8f, 6.8f)
            }
            HubIcon.Trailer -> {
                rect(3f, 5.5f, 18f, 13f, 2.5f)
                path(10.2f, 9f, 14.8f, 12f, 10.2f, 15f, close = true, fill = true)
            }
            HubIcon.Close -> { l(6f, 6f, 18f, 18f); l(18f, 6f, 6f, 18f) }
        }
    }
}
