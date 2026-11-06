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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Kolor z palety (ARGB Long) → Compose. */
fun pc(v: Long) = Color(v)

private fun scheme(p: AppPalette, dark: Boolean): ColorScheme {
    val base = if (dark) darkColorScheme() else lightColorScheme()
    // w jasnym motywie tekst/linki akcentu ciemniejsze (czytelność); wypełnienia "glass" używają p.accent
    val primary = if (dark) p.accent else p.accentText
    val onPrimary = if (dark) p.onAccent else 0xFFFFFFFF
    return base.copy(
        primary = pc(primary), onPrimary = pc(onPrimary),
        primaryContainer = pc(p.accentSoft).compositeOver(pc(p.s1)), onPrimaryContainer = pc(p.accentText),
        inversePrimary = pc(p.accent),
        secondary = pc(p.sub2), onSecondary = pc(p.bg),
        secondaryContainer = pc(p.s3), onSecondaryContainer = pc(p.text),
        tertiary = pc(p.okFg), onTertiary = pc(p.bg),
        tertiaryContainer = pc(p.okBg).compositeOver(pc(p.s1)), onTertiaryContainer = pc(p.okFg),
        error = pc(p.error), onError = pc(p.bg),
        errorContainer = pc(p.errorBg).compositeOver(pc(p.s1)), onErrorContainer = pc(p.error),
        background = pc(p.bg), onBackground = pc(p.text),
        surface = pc(p.bg), onSurface = pc(p.text),
        surfaceVariant = pc(p.s2), onSurfaceVariant = pc(p.sub),
        surfaceTint = pc(p.bg),
        inverseSurface = pc(p.inverse), inverseOnSurface = pc(p.onInverse),
        surfaceBright = pc(p.s2), surfaceDim = pc(p.bg),
        surfaceContainerLowest = pc(p.bg), surfaceContainerLow = pc(p.s1),
        surfaceContainer = pc(p.s1), surfaceContainerHigh = pc(p.s2), surfaceContainerHighest = pc(p.s3),
        outline = pc(p.sub), outlineVariant = pc(p.line).compositeOver(pc(p.bg)),
        scrim = Color.Black,
    )
}

/** Typografia: wyraźne, pogrubione tytuły (styl glass). */
private val AppTypography = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.SemiBold),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.SemiBold),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.Medium),
        titleSmall = titleSmall.copy(fontWeight = FontWeight.Medium),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.Medium),
        bodyLarge = bodyLarge.copy(fontSize = 16.sp),
    )
}

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/** Kolory statusów (poza standardowym schematem M3). */
@Immutable
data class StatusColors(
    val openBg: Color, val openFg: Color,
    val doneBg: Color, val doneFg: Color,
)

val LocalStatusColors = staticCompositionLocalOf {
    StatusColors(Color(0xFFE9EEF6), Color(0xFF444746), Color(0xFFC4EED0), Color(0xFF146C2E))
}

/** Aktywna paleta (kolory spoza M3: plakietki, linie, styl grup). */
val LocalAppPalette = staticCompositionLocalOf { AppPalettes.get(AppPalettes.ORANGE, true) }

@Composable
fun ZamowieniaTheme(dark: Boolean = isSystemInDarkTheme(), style: String = AppPalettes.ORANGE, content: @Composable () -> Unit) {
    val p = AppPalettes.get(style, dark)
    val status = StatusColors(pc(p.s3), pc(p.sub2), pc(p.okBg).compositeOver(pc(p.s1)), pc(p.okFg))
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides status, LocalAppPalette provides p) {
        MaterialTheme(colorScheme = scheme(p, dark), typography = AppTypography, shapes = AppShapes, content = content)
    }
}

/** true, gdy aktywny ciemny motyw (do elementów poza schematem M3). */
@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.background.luminance() < 0.3f

private fun Color.luminance() = 0.2126f * red + 0.7152f * green + 0.0722f * blue

/** v1.78: opcjonalna paleta listy dla stylu widoku klasycznego (nie zmienia globalnego koloru akcentu poza tym ekranem). */
@Composable
fun ClassicThemed(palette: AppPalette, content: @Composable () -> Unit) {
    val status = StatusColors(
        pc(palette.s3), pc(palette.sub2),
        pc(palette.okBg).compositeOver(pc(palette.s1)), pc(palette.okFg),
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalStatusColors provides status, LocalAppPalette provides palette) {
        MaterialTheme(colorScheme = scheme(palette, palette.dark), typography = AppTypography, shapes = AppShapes, content = content)
    }
}
