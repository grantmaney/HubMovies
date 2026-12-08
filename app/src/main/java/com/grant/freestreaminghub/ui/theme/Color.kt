package com.grant.freestreaminghub.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor

/**
 * The Hub palette, shared with Sports LIVE (its "night game" design pass, 2026-10-11):
 * graphite like a stadium after dark and ONE accent, the warm amber of scoreboard bulbs.
 *
 * The rule: [Violet] is the accent; [Mint] ("you have this", selected) and [Gold] (badges) are
 * the same color, kept as names so screens read clearly. [Red] is for errors and nothing else.
 * [Cyan] is only a second data color; never decoration.
 *
 * Contrast (WCAG): text on cards is at least 4.5:1 for even the faintest small labels.
 */
object Hub {
    val Ink = Color(0xFF0B0E13)          // App background
    val Surface = Color(0xFF141821)      // Cards, dialogs
    val SurfaceHigh = Color(0xFF1D2230)  // Unfocused buttons and chips
    val Line = Color(0xFF2A3140)         // Hairlines and outlines
    val Text = Color(0xFFEEF1F6)
    val TextDim = Color(0xFFA9B1BF)
    val TextFaint = Color(0xFF8A93A3)

    /** The accent: scoreboard amber. */
    val Violet = Color(0xFFF2B33D)
    /** Second data color (charts only). */
    val Cyan = Color(0xFF6FA8E6)
    /** = accent: "you have this", selected. */
    val Mint = Violet
    /** = accent: badges. */
    val Gold = Violet
    /** Errors (and live, in Sports LIVE). White on it is 4.7:1. */
    val Red = Color(0xFFD63A2F)
    /** Section titles. */
    val Heading = Text

    /** The accent as a brush (the selected-tab underline, progress bars). */
    val Accent: Brush = SolidColor(Violet)
}
