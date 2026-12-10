package com.priyanshu.trivio.core.designsystem.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val TrivioColorScheme = lightColorScheme(
    primary = TrivioColors.Violet,
    onPrimary = Color.White,
    primaryContainer = TrivioColors.VioletTint,
    onPrimaryContainer = TrivioColors.VioletDeep,
    secondary = TrivioColors.OrbCore,
    onSecondary = Color.White,
    background = TrivioColors.Canvas,
    onBackground = TrivioColors.Ink,
    surface = TrivioColors.Surface,
    onSurface = TrivioColors.Ink,
    surfaceVariant = TrivioColors.Canvas,
    onSurfaceVariant = TrivioColors.Muted,
    surfaceContainer = TrivioColors.Surface,
    outline = TrivioColors.Line,
    outlineVariant = TrivioColors.Line,
    error = TrivioColors.Weak,
)

/**
 * Corner radii by hierarchy, not one radius everywhere:
 * small → chips and pills · medium → list rows · large → cards · extraLarge → hero card, sheets.
 */
private val TrivioShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Light theme only for the MVP. Dynamic colour is off so the brand stays consistent. */
@Composable
fun TrivioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = TrivioColorScheme,
        typography = TrivioTypography,
        shapes = TrivioShapes,
        content = content,
    )
}
