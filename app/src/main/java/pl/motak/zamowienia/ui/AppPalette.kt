package pl.motak.zamowienia.ui

/**
 * Palety kolorów w stylu Google Tasks (v1.11). Czysty Kotlin (ARGB jako Long) – używane przez Compose
 * (Theme.kt) i przez nakładkę przy połączeniu (Android View).
 *
 * Styl ("Kolor" w Ustawieniach → Wygląd) jest niezależny od motywu Jasny/Ciemny/Systemowy.
 */
data class AppPalette(
    val bg: Long, val s1: Long, val s2: Long, val s3: Long,
    val text: Long, val sub: Long, val sub2: Long,
    val line: Long, val line2: Long,
    val accent: Long, val onAccent: Long,
    val error: Long, val errorBg: Long,
    val payFg: Long, val payBorder: Long,
    val okFg: Long, val okBg: Long,
    val inverse: Long, val onInverse: Long,
    /** A4: grupy dni w zaokrąglonych kontenerach. */
    val grouped: Boolean = false,
    /** A3: nieco wyższe wiersze i większy tekst. */
    val large: Boolean = false,
    /** A4: przycisk "+" wypełniony akcentem. */
    val fabFilled: Boolean = false,
)

object AppPalettes {
    const val A1 = "a1"; const val A2 = "a2"; const val A3 = "a3"; const val A4 = "a4"
    val ids = listOf(A1, A2, A3, A4)

    fun label(id: String) = when (id) {
        A2 -> "Antracyt + morski"
        A3 -> "Czerń + bursztyn"
        A4 -> "Grafit + karty"
        else -> "Czerń + niebieski"
    }

    private val baseDark = AppPalette(
        bg = 0xFF000000, s1 = 0xFF1E1F20, s2 = 0xFF28292A, s3 = 0xFF333537,
        text = 0xFFE3E3E3, sub = 0xFF9AA0A6, sub2 = 0xFFC4C7C5,
        line = 0xFF2A2A2A, line2 = 0xFF1C1C1C,
        accent = 0xFF8AB4F8, onAccent = 0xFF062E6F,
        error = 0xFFF28B82, errorBg = 0xFF3C1F1E,
        payFg = 0xFFFDD663, payBorder = 0xFF5F4B1E,
        okFg = 0xFF81C995, okBg = 0xFF1E3A2B,
        inverse = 0xFFE3E3E3, onInverse = 0xFF1F1F1F,
    )
    private val baseLight = AppPalette(
        bg = 0xFFFFFFFF, s1 = 0xFFF0F4F9, s2 = 0xFFE9EEF6, s3 = 0xFFDDE3EA,
        text = 0xFF1F1F1F, sub = 0xFF5F6368, sub2 = 0xFF444746,
        line = 0xFFE3E3E3, line2 = 0xFFEEEEEE,
        accent = 0xFF0B57D0, onAccent = 0xFFFFFFFF,
        error = 0xFFB3261E, errorBg = 0xFFF9DEDC,
        payFg = 0xFF7A5900, payBorder = 0xFFE8C46A,
        okFg = 0xFF146C2E, okBg = 0xFFC4EED0,
        inverse = 0xFF303030, onInverse = 0xFFF2F2F2,
    )

    fun get(id: String?, dark: Boolean): AppPalette = when (id) {
        A2 -> if (dark) baseDark.copy(
            bg = 0xFF1E1F22, s1 = 0xFF2B2D31, s2 = 0xFF313338, s3 = 0xFF3A3C42,
            line = 0xFF34363B, line2 = 0xFF292B2F, sub = 0xFF9BA1A6,
            accent = 0xFF5ED3B8, onAccent = 0xFF00382E,
        ) else baseLight.copy(
            bg = 0xFFF6F8F7, s1 = 0xFFE8EEEC, s2 = 0xFFDFE7E4, s3 = 0xFFD3DDD9,
            accent = 0xFF00796B, onAccent = 0xFFFFFFFF,
        )
        A3 -> (if (dark) baseDark.copy(accent = 0xFFFFB74D, onAccent = 0xFF3E2600, payFg = 0xFFFFD54F)
        else baseLight.copy(accent = 0xFFA15C00, onAccent = 0xFFFFFFFF)).copy(large = true)
        A4 -> (if (dark) baseDark.copy(
            bg = 0xFF17181A, s1 = 0xFF26272A, s2 = 0xFF2F3033, s3 = 0xFF3A3B3F,
            line = 0xFF333438, line2 = 0xFF2E2F33,
            accent = 0xFFF1F1F1, onAccent = 0xFF17181A,
        ) else baseLight.copy(
            bg = 0xFFF1F3F4, s1 = 0xFFFFFFFF, s2 = 0xFFFFFFFF, s3 = 0xFFE3E5E8,
            line = 0xFFE0E2E5, line2 = 0xFFECEEF0,
            accent = 0xFF1F1F1F, onAccent = 0xFFFFFFFF,
        )).copy(grouped = true, fabFilled = true)
        else -> if (dark) baseDark else baseLight
    }
}
