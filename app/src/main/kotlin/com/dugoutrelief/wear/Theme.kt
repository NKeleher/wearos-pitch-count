package com.dugoutrelief.wear

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.ColorScheme
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Typography

// The web app's dark theme on black: DESIGN.md, Colors.
private val colors =
    ColorScheme(
        background = Color.Black,
        onBackground = Color.White,
        onSurface = Color.White,
        onSurfaceVariant = Color(0xFFA9B7C4),
        surfaceContainer = Color(0xFF2F4353),
        primary = Color(0xFF4CC2B4),
        onPrimary = Color.Black,
        tertiary = Color(0xFFF2C14E),
        error = Color(0xFFFF8A7A),
    )

// By what they mean on the Mound.
val ColorScheme.ink get() = onBackground
val ColorScheme.muted get() = onSurfaceVariant
val ColorScheme.track get() = surfaceContainer
val ColorScheme.go get() = primary
val ColorScheme.warn get() = tertiary
val ColorScheme.limit get() = error

@OptIn(ExperimentalTextApi::class)
private fun franklin(weight: FontWeight) =
    Font(R.font.libre_franklin, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val LibreFranklin = FontFamily(franklin(FontWeight.Medium), franklin(FontWeight.Bold))

/** Digits only. */
val BigShoulders = FontFamily(Font(R.font.big_shoulders_digits, FontWeight.ExtraBold))

val type
    @Composable @ReadOnlyComposable
    get() = MaterialTheme.typography

// Sizes by what they're for: DESIGN.md, Type.
private fun Typography.of(
    size: Int,
    weight: FontWeight = FontWeight.Bold,
) = bodyMedium.copy(fontSize = size.sp, lineHeight = (size * 1.15f).sp, fontWeight = weight)

val Typography.button get() = of(17)
val Typography.sentence get() = of(15)

/** Names, balls and strikes, and the words in the corners. */
val Typography.label get() = of(14)
val Typography.second get() = of(13)
val Typography.status get() = of(12, FontWeight.Medium)
val Typography.dimmed get() = of(14, FontWeight.Medium)

/** Only the menu tells the time: the Mound has no room for it. */
@Composable
fun Theme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = colors, typography = Typography(defaultFontFamily = LibreFranklin)) {
        AppScaffold(timeText = {}) { content() }
    }
