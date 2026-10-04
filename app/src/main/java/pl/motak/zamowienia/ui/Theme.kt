package pl.motak.zamowienia.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Paleta "drewno / las": brązy, bursztyn, krem, głęboka zieleń. */
object Wood {
    val Bark = Color(0xFF5D4037)
    val BarkDark = Color(0xFF3E2723)
    val Oak = Color(0xFF8B5A2B)
    val Amber = Color(0xFFE0A13A)
    val AmberSoft = Color(0xFFFFE0B2)
    val Cream = Color(0xFFFFF8F0)
    val Sand = Color(0xFFF3E5D3)
    val Forest = Color(0xFF2E6B3A)
    val ForestSoft = Color(0xFFC8E6C9)
}

private val LightColors = lightColorScheme(
    primary = Color(0xFF7A4B26),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDCC2),
    onPrimaryContainer = Color(0xFF2E1500),
    secondary = Color(0xFF8C5D00),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFDDB0),
    onSecondaryContainer = Color(0xFF2C1A00),
    tertiary = Color(0xFF2E6B3A),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFB2F1B8),
    onTertiaryContainer = Color(0xFF00210A),
    error = Color(0xFFBA1A1A),
    errorContainer = Color(0xFFFFDAD6),
    background = Wood.Cream,
    onBackground = Color(0xFF221A15),
    surface = Wood.Cream,
    onSurface = Color(0xFF221A15),
    surfaceVariant = Color(0xFFF2DFD1),
    onSurfaceVariant = Color(0xFF52443A),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFFF1E6),
    surfaceContainer = Color(0xFFFAEBDF),
    surfaceContainerHigh = Color(0xFFF4E5D9),
    surfaceContainerHighest = Color(0xFFEEDFD3),
    outline = Color(0xFF857468),
    outlineVariant = Color(0xFFD7C3B5),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFFFB77C),
    onPrimary = Color(0xFF4A2800),
    primaryContainer = Color(0xFF5F3A16),
    onPrimaryContainer = Color(0xFFFFDCC2),
    secondary = Color(0xFFFFBA48),
    onSecondary = Color(0xFF472A00),
    secondaryContainer = Color(0xFF6A4500),
    onSecondaryContainer = Color(0xFFFFDDB0),
    tertiary = Color(0xFF96D59D),
    onTertiary = Color(0xFF003916),
    tertiaryContainer = Color(0xFF125224),
    onTertiaryContainer = Color(0xFFB2F1B8),
    background = Color(0xFF1B1410),
    onBackground = Color(0xFFF0DFD5),
    surface = Color(0xFF1B1410),
    onSurface = Color(0xFFF0DFD5),
    surfaceVariant = Color(0xFF52443A),
    onSurfaceVariant = Color(0xFFD7C3B5),
    surfaceContainerLowest = Color(0xFF15100C),
    surfaceContainerLow = Color(0xFF231C17),
    surfaceContainer = Color(0xFF28201B),
    surfaceContainerHigh = Color(0xFF332A25),
    surfaceContainerHighest = Color(0xFF3E352F),
    outline = Color(0xFFA08D81),
    outlineVariant = Color(0xFF52443A),
)

private val AppTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.Bold),
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.Bold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, fontSize = 18.sp),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
        labelMedium = labelMedium.copy(fontWeight = FontWeight.Medium),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

/** Kolory statusów (poza standardowym schematem M3). */
@Immutable
data class StatusColors(
    val openBg: Color, val openFg: Color,
    val doneBg: Color, val doneFg: Color,
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Wood.AmberSoft, Color(0xFF6A4500), Wood.ForestSoft, Color(0xFF1B5E20))
}

@Composable
fun ZamowieniaTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    // celowo bez dynamic color (Material You) – zachowujemy kolory marki
    val colors: ColorScheme = if (dark) DarkColors else LightColors
    val status = if (dark) StatusColors(Color(0xFF5A3D00), Color(0xFFFFDDB0), Color(0xFF1E4D27), Color(0xFFB2F1B8))
    else StatusColors(Wood.AmberSoft, Color(0xFF6A4500), Wood.ForestSoft, Color(0xFF1B5E20))
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides status) {
        MaterialTheme(colorScheme = colors, typography = AppTypography, shapes = AppShapes, content = content)
    }
}

@Suppress("unused")
private val unusedStyle = TextStyle()
