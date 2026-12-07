package dev.chanflow.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Text
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Ink = Color(0xFF111210)
internal val Paper = Color(0xFFEDEDE6)
internal val Gray = Color(0xFFB7B6AB)
internal val Sage = Color(0xFFBED69F)
internal val Line = Color(0xFF34362F)
internal val Danger = Color(0xFFE7B5A0)
internal val PaperInk = Color(0xFF20231D)
internal val Masthead = Color(0xFFE7E6D7)
internal val SurfaceRaised = Color(0xFF1C1E1A)
internal val SageInk = Color(0xFF1C2616)

private val Palette = darkColorScheme(
    primary = Sage,
    onPrimary = SageInk,
    primaryContainer = Color(0xFF2C3A24),
    onPrimaryContainer = Color(0xFFD7E8C8),
    secondary = Color(0xFFD5C7A8),
    onSecondary = Color(0xFF241E12),
    secondaryContainer = Color(0xFF3A3426),
    onSecondaryContainer = Color(0xFFF0E6D0),
    tertiary = Sage,
    onTertiary = SageInk,
    background = Ink,
    onBackground = Paper,
    surface = Ink,
    onSurface = Paper,
    surfaceVariant = SurfaceRaised,
    onSurfaceVariant = Gray,
    surfaceContainerLowest = Color(0xFF0C0D0B),
    surfaceContainerLow = Color(0xFF161714),
    surfaceContainer = SurfaceRaised,
    surfaceContainerHigh = Color(0xFF242622),
    surfaceContainerHighest = Color(0xFF2E302B),
    outline = Line,
    outlineVariant = Color(0xFF3E4038),
    error = Danger,
    onError = Color(0xFF2C1610),
    errorContainer = Color(0xFF3D2922),
    onErrorContainer = Color(0xFFF6D5C6),
    inverseSurface = Masthead,
    inverseOnSurface = PaperInk,
    inversePrimary = Color(0xFF3E5230),
    scrim = Color(0xCC000000),
)

private val FlowTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp, letterSpacing = (-0.2).sp),
    titleSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 18.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 14.sp),
)

private val FlowShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
internal fun FlowTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Palette, typography = FlowTypography, shapes = FlowShapes, content = content)
}

@Composable
internal fun Loading(text: String) {
    Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        CircularProgressIndicator(Modifier.size(32.dp), color = Sage, strokeWidth = 3.dp)
        Text(text, color = Gray, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 16.dp), textAlign = TextAlign.Center)
    }
}

@Composable
internal fun Empty(text: String, action: String? = null, icon: ImageVector? = null, onAction: () -> Unit = {}) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 36.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.padding(bottom = 14.dp).size(28.dp), tint = Sage)
        }
        Text(text, color = Paper, style = MaterialTheme.typography.bodyLarge, lineHeight = 24.sp, textAlign = TextAlign.Center)
        if (action != null) {
            Button(onClick = onAction, modifier = Modifier.padding(top = 18.dp)) { Text(action) }
        }
    }
}
