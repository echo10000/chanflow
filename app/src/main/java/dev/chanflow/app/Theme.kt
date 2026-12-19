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
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal data class FlowPalette(
    val ink: Color, val paper: Color, val gray: Color, val sage: Color, val line: Color,
    val danger: Color, val paperInk: Color, val masthead: Color, val surface: Color, val sageInk: Color,
    val dark: Boolean, val scheme: androidx.compose.material3.ColorScheme,
)

private fun palette(ink: Color, paper: Color, gray: Color, sage: Color, line: Color, danger: Color, paperInk: Color, masthead: Color, surface: Color, sageInk: Color, dark: Boolean) =
    FlowPalette(ink, paper, gray, sage, line, danger, paperInk, masthead, surface, sageInk, dark,
        (if (dark) darkColorScheme() else lightColorScheme()).copy(
            primary = sage, onPrimary = sageInk, primaryContainer = if (dark) Color(0xFF482418) else Color(0xFFFFDBCF),
            onPrimaryContainer = if (dark) Color(0xFFFFDBCF) else Color(0xFF2B1109),
            secondary = sage, onSecondary = sageInk, background = ink, onBackground = paper, surface = ink, onSurface = paper,
            surfaceVariant = surface, onSurfaceVariant = gray, surfaceContainerLowest = ink, surfaceContainerLow = surface,
            surfaceContainer = surface, surfaceContainerHigh = surface, surfaceContainerHighest = surface,
            outline = line, outlineVariant = line, error = danger, onError = if (dark) Color(0xFF2C1610) else Color.White,
            inverseSurface = masthead, inverseOnSurface = paperInk,
        ))

private val DarkPalette = palette(Color(0xFF101114), Color(0xFFF6F5F2), Color(0xFFB1B4BC), Color(0xFFFF9069), Color(0xFF303238), Color(0xFFE7B5A0), Color(0xFF16171A), Color(0xFFF5F4F1), Color(0xFF1D1F24), Color(0xFF2B1109), true)
private val AmoledPalette = palette(Color.Black, Color(0xFFF6F5F2), Color(0xFFB1B4BC), Color(0xFFFF9069), Color(0xFF2A2A2A), Color(0xFFE7B5A0), Color(0xFF16171A), Color(0xFFF5F4F1), Color(0xFF0A0A0A), Color(0xFF2B1109), true)
private val LightPalette = palette(Color(0xFFF7F7F9), Color(0xFF18191D), Color(0xFF585C68), Color(0xFFB23A12), Color(0xFFDADCE2), Color(0xFF9C4A32), Color(0xFF16171A), Color(0xFFF5F4F1), Color(0xFFFFFFFF), Color(0xFFF7F7F9), false)

private val LocalFlowPalette = staticCompositionLocalOf { DarkPalette }

internal val Ink: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.ink
internal val Paper: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.paper
internal val Gray: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.gray
internal val Sage: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.sage
internal val Line: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.line
internal val Danger: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.danger
internal val PaperInk: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.paperInk
internal val Masthead: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.masthead
internal val SurfaceRaised: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.surface
internal val SageInk: Color @Composable @ReadOnlyComposable get() = LocalFlowPalette.current.sageInk

internal fun paletteFor(choice: String, systemDark: Boolean): FlowPalette = when (choice) {
    "amoled" -> AmoledPalette
    "light" -> LightPalette
    "system" -> if (systemDark) DarkPalette else LightPalette
    else -> DarkPalette
}

private val FlowTypography = Typography(
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 40.sp, letterSpacing = (-1).sp),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.8).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 32.sp, letterSpacing = (-0.6).sp),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 24.sp, lineHeight = 28.sp, letterSpacing = (-0.4).sp),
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
internal fun FlowTheme(choice: String, content: @Composable () -> Unit) {
    val palette = paletteFor(choice, androidx.compose.foundation.isSystemInDarkTheme())
    val view = LocalView.current
    if (!view.isInEditMode) SideEffect {
        val window = (view.context as? ComponentActivity)?.window ?: return@SideEffect
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !palette.dark
        controller.isAppearanceLightNavigationBars = !palette.dark
    }
    CompositionLocalProvider(LocalFlowPalette provides palette) {
        MaterialTheme(colorScheme = palette.scheme, typography = FlowTypography, shapes = FlowShapes, content = content)
    }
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
