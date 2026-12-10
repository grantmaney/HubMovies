package com.grant.freestreaminghub.ui.theme

import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font

// The Windows app's font: the same .ttf as the TV app (app/src/main/res/font), loaded as a
// resource. Type.kt is shared.

@OptIn(ExperimentalTextApi::class)
private fun manrope(weight: FontWeight) =
    Font("font/manrope.ttf", weight, FontStyle.Normal, FontVariation.Settings(FontVariation.weight(weight.weight)))

/** Manrope (SIL Open Font License): a variable font, one file holds every weight. */
val Manrope = FontFamily(
    manrope(FontWeight.Normal),
    manrope(FontWeight.Medium),
    manrope(FontWeight.SemiBold),
    manrope(FontWeight.Bold),
    manrope(FontWeight.ExtraBold),
)

/** Instrument Serif (SIL Open Font License): the display face for big titles and headings. */
val Serif = FontFamily(
    Font("font/instrument_serif.ttf", FontWeight.Normal, FontStyle.Normal),
    Font("font/instrument_serif_italic.ttf", FontWeight.Normal, FontStyle.Italic),
)
