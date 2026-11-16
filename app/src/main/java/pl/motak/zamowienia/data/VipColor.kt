package pl.motak.zamowienia.data

/** Kolor etykiety VIP (per klient). Zapis w notatkach: ukryta linia „VIP kolor: niebieski”; brak linii = pomarańczowy. */
enum class VipColor(val key: String, val label: String, val argb: Long, val fgArgb: Long) {
    ORANGE("pomarańczowy", "Pomarańczowy", 0xFFFF9800, 0xFF1A1000),
    BLUE("niebieski", "Niebieski", 0xFF2196F3, 0xFFFFFFFF),
    GREEN("zielony", "Zielony", 0xFF43A047, 0xFFFFFFFF),
    PURPLE("fioletowy", "Fioletowy", 0xFF8E24AA, 0xFFFFFFFF),
    RED("czerwony", "Czerwony", 0xFFE53935, 0xFFFFFFFF);

    val argbInt: Int get() = argb.toInt()
    val fgInt: Int get() = fgArgb.toInt()

    /** Nieprzezroczyste tło [base] z nalotem koloru VIP (czytelne w jasnym i ciemnym motywie). */
    fun tintOver(base: Int, alpha: Float = 0.22f): Int {
        val a = alpha.coerceIn(0f, 1f)
        val c = argbInt
        fun ch(shift: Int): Int {
            val fg = (c ushr shift) and 0xFF
            val bg = (base ushr shift) and 0xFF
            return (fg * a + bg * (1 - a)).toInt().coerceIn(0, 255)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    companion object {
        fun of(key: String?): VipColor? = key?.trim()?.lowercase()?.let { k ->
            values().firstOrNull { it.key == k || it.key.replace('ń', 'n').replace('ó', 'o') == k || it.name.lowercase() == k }
        }
        fun orDefault(key: String?): VipColor = of(key) ?: ORANGE
    }
}
