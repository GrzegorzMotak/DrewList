package pl.motak.zamowienia.ui

/**
 * Palety kolorów w stylu „glass” (v1.12): czarne tło (ciemny) / jasnoszare tło (jasny), półprzezroczyste
 * szare panele z delikatną ramką, pomarańczowy (domyślnie) akcent. Czysty Kotlin (ARGB jako Long) –
 * używane przez Compose (Theme.kt) i przez nakładkę przy połączeniu (Android View).
 *
 * Akcent („Kolor akcentu” w Ustawieniach → Wygląd) jest niezależny od motywu Jasny/Ciemny/Systemowy.
 */
data class AppPalette(
    val dark: Boolean,
    /** Tło ekranu. */
    val bg: Long,
    /** Półprzezroczysty panel („szkło”) i jego ramka. */
    val glass: Long, val glassBorder: Long,
    /** Ciemniejsze wnętrze kafelków statystyk w nagłówku. */
    val tile: Long,
    /** Nieprzezroczyste powierzchnie (menu, dialogi, panel nakładki). */
    val s1: Long, val s2: Long, val s3: Long,
    val text: Long, val sub: Long, val sub2: Long,
    val line: Long, val line2: Long,
    /** Akcent: wypełnienie (przyciski), tekst na akcencie, akcent jako kolor tekstu/ikony na tle. */
    val accent: Long, val onAccent: Long, val accentText: Long,
    /** Akcent tonalny (tło + ramka), np. wybrana zakładka, „+ Nowe”. */
    val accentSoft: Long, val accentBorder: Long,
    /** Przycisk adresu: antracyt z ikoną w kolorze akcentu. */
    val anth: Long, val onAnth: Long,
    val error: Long, val errorBg: Long,
    val payFg: Long, val payBg: Long,
    val okFg: Long, val okBg: Long,
    val infoFg: Long, val infoBg: Long,
    val inverse: Long, val onInverse: Long,
) {
    /** Zgodność ze starszym kodem nakładki (obrys plakietki „Zapłaci później”). */
    val payBorder: Long get() = payFg
    /** Przycisk telefonu (M3): obrys + ikona w kolorze akcentu, wypełnienie 7% akcentu. */
    val phoneLine: Long get() = if (dark) accent else accentText
    val phoneFill: Long get() = (accent and 0xFFFFFF) or 0x12000000L
    /** Przycisk adresu (M3): zielony obrys + ikona, wypełnienie 7% zieleni. */
    val addrLine: Long get() = if (dark) 0xFF4CC878 else 0xFF1E8E4E
    val addrFill: Long get() = if (dark) 0x124CC878 else 0x121E8E4E
}

object AppPalettes {
    const val ORANGE = "orange"; const val BLUE = "blue"; const val TEAL = "teal"; const val AMBER = "amber"
    val ids = listOf(ORANGE, BLUE, TEAL, AMBER)

    /** Stare wartości (v1.11: a1…a4) i nieznane → pomarańcz. */
    fun norm(id: String?) = if (id in ids) id!! else ORANGE

    fun label(id: String?) = when (norm(id)) {
        BLUE -> "Niebieski"
        TEAL -> "Morski"
        AMBER -> "Bursztyn"
        else -> "Pomarańcz"
    }

    /** Kolor próbki w wyborze akcentu. */
    fun swatch(id: String, dark: Boolean): Long = get(id, dark).accent

    private val darkBase = AppPalette(
        dark = true,
        bg = 0xFF000000,
        glass = 0x14FFFFFF, glassBorder = 0x1CFFFFFF, tile = 0x59000000,
        s1 = 0xFF161618, s2 = 0xFF1F1F22, s3 = 0xFF2A2A2E,
        text = 0xFFF2F2F2, sub = 0xFFA6A6A6, sub2 = 0xFFD0D0D0,
        line = 0x24FFFFFF, line2 = 0x14FFFFFF,
        accent = 0xFFFF9F1C, onAccent = 0xFF140C00, accentText = 0xFFFFB547,
        accentSoft = 0x29FF9F1C, accentBorder = 0x8CFF9F1C,
        anth = 0xFF2B2E33, onAnth = 0xFFF2F2F2,
        error = 0xFFFF8A80, errorBg = 0x2EFF5252,
        payFg = 0xFFFFD54F, payBg = 0x2EFFCA28,
        okFg = 0xFF7EE0A2, okBg = 0x2E4CC878,
        infoFg = 0xFF9EC2FF, infoBg = 0x2E64A0FF,
        inverse = 0xFFE8E8E8, onInverse = 0xFF1A1A1A,
    )
    private val lightBase = AppPalette(
        dark = false,
        bg = 0xFFEEEFF3,
        glass = 0xF2FFFFFF, glassBorder = 0x14000000, tile = 0xFFF3F4F7,
        s1 = 0xFFFFFFFF, s2 = 0xFFF6F7F9, s3 = 0xFFE6E8EC,
        text = 0xFF1B1B1D, sub = 0xFF63666C, sub2 = 0xFF3F4146,
        line = 0x1F000000, line2 = 0x12000000,
        accent = 0xFFFF9F1C, onAccent = 0xFF1F1300, accentText = 0xFFB35F00,
        accentSoft = 0x24FF9F1C, accentBorder = 0x99E08300,
        anth = 0xFF2B2E33, onAnth = 0xFFF5F5F5,
        error = 0xFFC62828, errorBg = 0x1FE53935,
        payFg = 0xFF8A6100, payBg = 0x33FFC107,
        okFg = 0xFF1E7B3E, okBg = 0x264CAF50,
        infoFg = 0xFF1F5FBF, infoBg = 0x1F2979FF,
        inverse = 0xFF303033, onInverse = 0xFFF2F2F2,
    )

    private fun accent(p: AppPalette, fill: Long, on: Long, text: Long): AppPalette {
        val rgb = fill and 0xFFFFFF
        return p.copy(
            accent = fill, onAccent = on, accentText = text,
            accentSoft = (if (p.dark) 0x29000000L else 0x24000000L) or rgb,
            accentBorder = (if (p.dark) 0x8C000000L else 0x99000000L) or rgb,
        )
    }

    fun get(id: String?, dark: Boolean): AppPalette {
        val b = if (dark) darkBase else lightBase
        return when (norm(id)) {
            BLUE -> if (dark) accent(b, 0xFF5B9BFF, 0xFF001A40, 0xFF8AB8FF) else accent(b, 0xFF1A73E8, 0xFFFFFFFF, 0xFF1557B0)
            TEAL -> if (dark) accent(b, 0xFF3FC6D8, 0xFF00262B, 0xFF6FDDEA) else accent(b, 0xFF00939F, 0xFFFFFFFF, 0xFF00707A)
            AMBER -> if (dark) accent(b, 0xFFFFCA28, 0xFF2A1F00, 0xFFFFD75E) else accent(b, 0xFFFFC107, 0xFF2A1F00, 0xFF8A6300)
            else -> b
        }
    }
}
