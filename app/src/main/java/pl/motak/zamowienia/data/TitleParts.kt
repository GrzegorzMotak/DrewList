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
        /** Szybki wybór liczby palet w formularzu; inna wartość = pole „Inne”. */
        val PAL_QTY = listOf("1", "2", "3", "4")
        private val lengthToken = Regex("""(\d+(?:[.,]\d+)?)\s*cm\b""", RegexOption.IGNORE_CASE)
        private val amountOnly = Regex("""^(\d+(?:[.,]\d+)?)\s*mp$""", RegexOption.IGNORE_CASE)

        const val FINE = "drobno rąbane"
        private val fineRe = Regex("""drobno\s+r[ąa]bane""", RegexOption.IGNORE_CASE)
        const val COARSE = "grubo rąbane"
        private val coarseRe = Regex("""grubo\s+r[ąa]bane""", RegexOption.IGNORE_CASE)
        /** Czy tytuł zawiera „grubo rąbane”. */
        fun isCoarse(title: String?): Boolean = coarseRe.containsMatchIn(title.orEmpty())
        private val dryRe = Regex("""(?<![\p{L}])(suche|mokre)(?![\p{L}])""", RegexOption.IGNORE_CASE)
        private val multiSpace = Regex("""\s{2,}""")
        private val plainNumber = Regex("""\d+([.,]\d+)?""")

        /** Czy tytuł zawiera „drobno rąbane”. */
        fun isFine(title: String?): Boolean = fineRe.containsMatchIn(title.orEmpty())
        /** "suche" / "mokre" / "" (palety). */
        fun dryness(title: String?): String = dryRe.find(title.orEmpty())?.groupValues?.get(1)?.lowercase().orEmpty()
        /** Tytuł bez znaczników „drobno rąbane”, „suche”, „mokre”. */
        fun stripFlags(title: String?): String = title.orEmpty().replace(fineRe, " ").replace(coarseRe, " ").replace(dryRe, " ").replace(multiSpace, " ").trim()

        fun parse(title: String?): TitleParts {
            val t = stripFlags(title)
            val m = lengthToken.find(t)
            val length = m?.let { it.groupValues[1] + "cm" }.orEmpty()
            val rest = (if (m != null) t.removeRange(m.range) else t).replace(multiSpace, " ").trim()
            val amount = amountOnly.matchEntire(rest)?.let { it.groupValues[1] + "mp" } ?: rest
            return TitleParts(amount, length)
        }

        /** "7" -> "7mp", "40" -> "40cm"; inny tekst bez zmian. */
        fun normalizeAmount(s: String): String = s.trim().let { if (it.matches(plainNumber)) it + "mp" else it }
        fun normalizeLength(s: String): String = s.trim().let { if (it.matches(plainNumber)) it + "cm" else it }
    }
}
