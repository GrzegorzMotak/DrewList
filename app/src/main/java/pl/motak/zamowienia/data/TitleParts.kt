package pl.motak.zamowienia.data

/**
 * Tytuł zamówienia w formacie "<ilość> <długość>", np. "10mp 25cm".
 * Parsowanie jest bezstratne: nierozpoznana część trafia do pola "Inne".
 */
data class TitleParts(val amount: String, val length: String) {
    val title: String get() = listOf(amount, length).filter { it.isNotBlank() }.joinToString(" ")

    companion object {
        const val OTHER = "Inne"
        val AMOUNTS = listOf("3mp", "5mp", "10mp")
        val LENGTHS = listOf("20cm", "25cm", "33cm")
        private val lengthToken = Regex("""(\d+(?:[.,]\d+)?)\s*cm\b""", RegexOption.IGNORE_CASE)
        private val amountOnly = Regex("""^(\d+(?:[.,]\d+)?)\s*mp$""", RegexOption.IGNORE_CASE)

        fun parse(title: String?): TitleParts {
            val t = title.orEmpty().trim()
            val m = lengthToken.find(t)
            val length = m?.let { it.groupValues[1] + "cm" }.orEmpty()
            val rest = (if (m != null) t.removeRange(m.range) else t).replace(Regex("""\s{2,}"""), " ").trim()
            val amount = amountOnly.matchEntire(rest)?.let { it.groupValues[1] + "mp" } ?: rest
            return TitleParts(amount, length)
        }

        /** "7" -> "7mp", "40" -> "40cm"; inny tekst bez zmian. */
        fun normalizeAmount(s: String): String = s.trim().let { if (it.matches(Regex("""\d+([.,]\d+)?"""))) it + "mp" else it }
        fun normalizeLength(s: String): String = s.trim().let { if (it.matches(Regex("""\d+([.,]\d+)?"""))) it + "cm" else it }
    }
}
