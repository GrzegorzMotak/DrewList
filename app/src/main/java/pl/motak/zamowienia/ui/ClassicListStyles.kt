package pl.motak.zamowienia.ui

/**
 * Opcjonalne style widoku klasycznego listy (inspiracja mokapami v1.78).
 * Nie zastępują „Koloru akcentu” – działają tylko przy włączonym widoku klasycznym.
 * LEGACY = dotychczasowy wygląd wierszy Tasks.
 */
object ClassicListStyles {
    const val LEGACY = "legacy"
    const val SAGE = "sage"           // Biel i szałwia
    const val NAVY = "navy"           // Granat i błękit
    const val TERRACOTTA = "terracotta" // Krem i terakota
    const val GRAPHITE = "graphite"   // Grafit i turkus

    val ids = listOf(LEGACY, SAGE, NAVY, TERRACOTTA, GRAPHITE)

    fun norm(id: String?): String = if (id in ids) id!! else LEGACY

    fun label(id: String?): String = when (norm(id)) {
        SAGE -> "Biel i szałwia"
        NAVY -> "Granat i błękit"
        TERRACOTTA -> "Krem i terakota"
        GRAPHITE -> "Grafit i turkus"
        else -> "Dotychczasowy"
    }

    /** true = styl z własną paletą (nie legacy). */
    fun isThemed(id: String?): Boolean = norm(id) != LEGACY

    /**
     * Paleta ekranu listy dla stylu. Motyw jasny/ciemny wynika ze stylu (nie z ustawienia Motyw),
     * żeby zachować kontrast z mokapów; akcent globalny pozostaje osobno w Ustawieniach.
     */
    fun palette(id: String?): AppPalette? = when (norm(id)) {
        SAGE -> sage
        NAVY -> navy
        TERRACOTTA -> terracotta
        GRAPHITE -> graphite
        else -> null
    }

    private val sage = AppPalette(
        dark = false,
        bg = 0xFFFAF8F4,
        glass = 0xF2FFFFFF, glassBorder = 0x1A3F6F5A, tile = 0xFFF1F4F0,
        s1 = 0xFFFFFFFF, s2 = 0xFFF3F6F2, s3 = 0xFFE4EBE5,
        text = 0xFF1B2A22, sub = 0xFF5C6B62, sub2 = 0xFF3A4A41,
        line = 0x243F6F5A, line2 = 0x143F6F5A,
        accent = 0xFF3F6F5A, onAccent = 0xFFFFFFFF, accentText = 0xFF2F5544,
        accentSoft = 0x243F6F5A, accentBorder = 0x993F6F5A,
        anth = 0xFF2B2E33, onAnth = 0xFFF5F5F5,
        error = 0xFFC62828, errorBg = 0x1FE53935,
        payFg = 0xFF8A6100, payBg = 0x33FFC107,
        okFg = 0xFF2F6B45, okBg = 0x263F6F5A,
        infoFg = 0xFF1F5FBF, infoBg = 0x1F2979FF,
        inverse = 0xFF303033, onInverse = 0xFFF2F2F2,
    )

    private val navy = AppPalette(
        dark = true,
        bg = 0xFF0F1B2D,
        glass = 0x14FFFFFF, glassBorder = 0x286FA8D8, tile = 0x59000000,
        s1 = 0xFF16253A, s2 = 0xFF1C2E48, s3 = 0xFF243A58,
        text = 0xFFF2F6FB, sub = 0xFFA8B7C9, sub2 = 0xFFD0DBE8,
        line = 0x286FA8D8, line2 = 0x146FA8D8,
        accent = 0xFF6FA8D8, onAccent = 0xFF0A1524, accentText = 0xFF9CC6E8,
        accentSoft = 0x296FA8D8, accentBorder = 0x8C6FA8D8,
        anth = 0xFF2B2E33, onAnth = 0xFFF2F2F2,
        error = 0xFFFF8A80, errorBg = 0x2EFF5252,
        payFg = 0xFFFFD54F, payBg = 0x2EFFCA28,
        okFg = 0xFF7EE0A2, okBg = 0x2E4CC878,
        infoFg = 0xFF9EC2FF, infoBg = 0x2E64A0FF,
        inverse = 0xFFE8E8E8, onInverse = 0xFF1A1A1A,
    )

    private val terracotta = AppPalette(
        dark = false,
        bg = 0xFFF6EFE6,
        glass = 0xF2FFFBF6, glassBorder = 0x1AC56A3F, tile = 0xFFF3E8DC,
        s1 = 0xFFFFFBF6, s2 = 0xFFF7EDE2, s3 = 0xFFEAD9C8,
        text = 0xFF2A1C14, sub = 0xFF6B5648, sub2 = 0xFF433126,
        line = 0x24C56A3F, line2 = 0x14C56A3F,
        accent = 0xFFC56A3F, onAccent = 0xFFFFFFFF, accentText = 0xFF9A4A28,
        accentSoft = 0x24C56A3F, accentBorder = 0x99C56A3F,
        anth = 0xFF2B2E33, onAnth = 0xFFF5F5F5,
        error = 0xFFC62828, errorBg = 0x1FE53935,
        payFg = 0xFF8A6100, payBg = 0x33FFC107,
        okFg = 0xFF1E7B3E, okBg = 0x264CAF50,
        infoFg = 0xFF1F5FBF, infoBg = 0x1F2979FF,
        inverse = 0xFF303033, onInverse = 0xFFF2F2F2,
    )

    private val graphite = AppPalette(
        dark = true,
        bg = 0xFF121417,
        glass = 0x14FFFFFF, glassBorder = 0x283FA9A0, tile = 0x59000000,
        s1 = 0xFF1C2026, s2 = 0xFF242A32, s3 = 0xFF2E3640,
        text = 0xFFF0F3F5, sub = 0xFF9AA3AB, sub2 = 0xFFC5CCD2,
        line = 0x283FA9A0, line2 = 0x143FA9A0,
        accent = 0xFF3FA9A0, onAccent = 0xFF041412, accentText = 0xFF6FCDC5,
        accentSoft = 0x293FA9A0, accentBorder = 0x8C3FA9A0,
        anth = 0xFF2B2E33, onAnth = 0xFFF2F2F2,
        error = 0xFFFF8A80, errorBg = 0x2EFF5252,
        payFg = 0xFFFFD54F, payBg = 0x2EFFCA28,
        okFg = 0xFF7EE0A2, okBg = 0x2E4CC878,
        infoFg = 0xFF9EC2FF, infoBg = 0x2E64A0FF,
        inverse = 0xFFE8E8E8, onInverse = 0xFF1A1A1A,
    )
}
