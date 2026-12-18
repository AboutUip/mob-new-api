package com.kite.mnewapi.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

internal val Ink = Color(0xFF1C1B1F)
internal val InkDeep = Color(0xFF111111)
internal val Paper = Color(0xFFFFFBFE)
private val PaperDim = Color(0xFFF2F2F2)
private val Ash = Color(0xFF8A8A8A)

private val LightInkScheme = lightColorScheme(
    primary = Ink,
    onPrimary = Paper,
    primaryContainer = PaperDim,
    onPrimaryContainer = Ink,
    secondary = Ink,
    onSecondary = Paper,
    secondaryContainer = PaperDim,
    onSecondaryContainer = Ink,
    background = Paper,
    onBackground = Ink,
    surface = Paper,
    onSurface = Ink,
    surfaceVariant = PaperDim,
    onSurfaceVariant = InkDeep,
    outline = Ash,
    outlineVariant = PaperDim,
    error = Ink,
    onError = Paper,
)

private val InkShapes = Shapes(
    extraSmall = RoundedCornerShape(12.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun MNewTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LightInkScheme,
        shapes = InkShapes,
        content = content,
    )
}
