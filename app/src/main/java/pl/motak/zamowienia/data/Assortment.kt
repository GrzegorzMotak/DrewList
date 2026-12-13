package pl.motak.zamowienia.data

/**
 * Asortyment zamówienia (v1.16). Zapisany w tytule (syncuje się z Google Tasks):
 *  Drewno "10mp 25cm" • Palety "6pal 25cm" • Ścinki "5mp ścinki" • Inne – dowolny opis, znacznik w notatkach ("Asortyment: Inne").
 * Zamówienia bez znaczników to Drewno.
 */
enum class Assortment(val label: String) {
    DREWNO("Drewno"), PALETY("Palety"), SCINKI("Ścinki"), INNE("Inne");

    companion object {
        // "10pal", "10 pal", "10 pal.", "10 palet/palety/paleta"
        private val palAfterNum = Regex("""(\d+(?:[.,]\d+)?)\s*pal(?:ety|eta|et)?\.?(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
        // "Palety 10", "Palety: 10", "Palet 10"
        private val palBeforeNum = Regex("""(?<![a-ząćęłńóśźż])pal(?:ety|eta|et)\s*[:=\-]?\s*(\d+(?:[.,]\d+)?)""", RegexOption.IGNORE_CASE)
        private val scinkiWord = Regex("""ścink|scink""", RegexOption.IGNORE_CASE)
        private val mpToken = Regex("""(\d+(?:[.,]\d+)?)\s*mp(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)

        /** Trafienie ilości palet w tytule (cyfry w grupie 1), albo null. */
        fun palQtyMatch(title: String?): MatchResult? {
            val t = title.orEmpty()
            return palAfterNum.find(t) ?: palBeforeNum.find(t)
        }

        fun ofTitle(title: String?): Assortment {
            val t = title.orEmpty()
            return when {
                palQtyMatch(t) != null -> PALETY
                scinkiWord.containsMatchIn(t) -> SCINKI
                else -> DREWNO
            }
        }

        fun of(title: String?, notes: String?): Assortment =
            if (NotesFields.isInne(notes)) INNE else ofTitle(title)

        private fun num(r: Regex, t: String) = r.find(t)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        private fun num(m: MatchResult?) = m?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
        /** Ilość palet (sztuk) z tytułu: "6pal 25cm", "10 pal", "10 palet", "Palety 10". */
        fun pallets(title: String?): Double = if (ofTitle(title) == PALETY) num(palQtyMatch(title)) else 0.0
        /** mp ścinek z tytułu "5mp ścinki". */
        fun scinkiMp(title: String?): Double = if (ofTitle(title) == SCINKI) num(mpToken, title.orEmpty()) else 0.0
        /** mp drewna (tylko Drewno). */
        fun drewnoMp(title: String?): Double = if (ofTitle(title) == DREWNO) num(mpToken, title.orEmpty()) else 0.0
    }
}

/** Pola formularza ⇄ tytuł. */
data class OrderTitle(
    val assortment: Assortment,
    val amount: String = "",      // Drewno/Ścinki: "10mp"
    val length: String = "",      // Drewno/Palety: "25cm"
    val palQty: String = "",      // Palety: "6"
    val desc: String = "",        // Inne: opis
    val qty: String = "",         // Inne: ilość
    val unit: String = "",        // Inne: jednostka
    val fine: Boolean = false,    // Drewno: „drobno rąbane”
    val dry: String = "",         // Palety: "suche" / "mokre" / ""
    val coarse: Boolean = false,  // Drewno: „grubo rąbane” (wyklucza „drobno rąbane”)
    val palScinki: Boolean = false, // Palety: „ze ścinkami” (v1.68, magazyn)
    /** v1.71: własny gatunek drewna na paletach (np. „olcha”). */
    val woodKind: String = "",
) {
    val title: String get() = when (assortment) {
        Assortment.DREWNO -> TitleParts(amount, length).title.let { val flag = if (fine) TitleParts.FINE else if (coarse) TitleParts.COARSE else null
            if (flag != null) listOf(it, flag).filter { x -> x.isNotBlank() }.joinToString(" ") else it }
        Assortment.PALETY -> {
            val parts = mutableListOf<String>()
            palQty.trim().takeIf { it.isNotEmpty() }?.let { parts += it.replace(',', '.').trimEnd('.') + "pal" }
            // własny gatunek: „5pal olcha” (bez długości); zwykłe: długość + opcjonalnie ścinki + suchość
            if (woodKind.isNotBlank()) {
                // „5pal olcha mokre” (produkcja) / „5pal olcha” (suche po wyschnięciu)
                if (palScinki) parts += "ścinki"
                parts += woodKind.trim()
                if (dry.equals("mokre", ignoreCase = true)) parts += "mokre"
            } else {
                if (length.isNotBlank()) parts += length
                if (palScinki) parts += "ścinki"
                if (dry.isNotBlank()) parts += dry
            }
            parts.joinToString(" ")
        }
        Assortment.SCINKI -> amount.takeIf { it.isNotBlank() }?.let { "$it ścinki" }.orEmpty()
        Assortment.INNE -> {
            val q = listOf(qty.trim(), unit.trim()).filter { it.isNotEmpty() }.joinToString(" ")
            if (q.isEmpty()) desc.trim() else if (desc.isBlank()) q else "${desc.trim()} • $q"
        }
    }

    companion object {
        fun parse(title: String?, assortment: Assortment): OrderTitle {
            val t = title.orEmpty().trim()
            return when (assortment) {
                Assortment.DREWNO -> TitleParts.parse(t).let { OrderTitle(assortment, it.amount, it.length, fine = TitleParts.isFine(t), coarse = !TitleParts.isFine(t) && TitleParts.isCoarse(t)) }
                Assortment.PALETY -> {
                    val m = Assortment.palQtyMatch(t)
                    val sc = Regex("""ścink\S*|scink\S*""", RegexOption.IGNORE_CASE)
                    var rest = TitleParts.stripFlags(if (m != null) t.removeRange(m.range) else t).replace(sc, " ").trim()
                    // suchość z TitleParts; potem odetnij mokre/suche z rest
                    val dry = TitleParts.dryness(t)
                    rest = rest.replace(Regex("""(?i)\b(suche|mokre)\b"""), " ").trim()
                    val length = TitleParts.parse(rest).length
                    if (length.isNotBlank()) rest = rest.replace(length, " ", ignoreCase = false).replace(Regex("""\s+"""), " ").trim()
                    // pozostały token = gatunek (olcha, czereśnia, …)
                    val wood = rest.split(Regex("""\s+""")).filter { it.isNotBlank() && !it.matches(Regex("""(?i)ścink\S*|scink\S*""")) }.joinToString(" ")
                    OrderTitle(assortment, length = length, palQty = m?.groupValues?.get(1).orEmpty(), dry = dry,
                        palScinki = sc.containsMatchIn(t), woodKind = wood)
                }
                Assortment.SCINKI -> {
                    val rest = t.replace(Regex("""ścinki|scinki""", RegexOption.IGNORE_CASE), "").trim()
                    OrderTitle(assortment, amount = TitleParts.parse(rest).amount)
                }
                Assortment.INNE -> {
                    val i = t.lastIndexOf(" • ")
                    if (i < 0) OrderTitle(assortment, desc = t)
                    else {
                        val q = t.substring(i + 3).trim()
                        val sp = q.indexOf(' ')
                        OrderTitle(assortment, desc = t.substring(0, i).trim(),
                            qty = if (sp < 0) q else q.substring(0, sp), unit = if (sp < 0) "" else q.substring(sp + 1).trim())
                    }
                }
            }
        }
    }
}

/** Stan płatności zamówienia. */
enum class PayMode(val label: String) { CASH("Gotówka przy odbiorze"), LATER("Zapłaci później"), OFFICE("Zapłacone w biurze") }

/** Ilości zamówień rozbite na asortymenty. */
data class Qty(val mp: Double = 0.0, val pal: Double = 0.0, val scinki: Double = 0.0, val inne: Int = 0) {
    operator fun plus(o: Qty) = Qty(mp + o.mp, pal + o.pal, scinki + o.scinki, inne + o.inne)
    val isZero get() = mp == 0.0 && pal == 0.0 && scinki == 0.0 && inne == 0

    /** "10 mp • 6 pal • 5 mp ścinek • 2 inne" (tylko niezerowe) */
    fun label(): String = listOfNotNull(
        mp.takeIf { it > 0 }?.let { Stats.fmtMp(it) },
        pal.takeIf { it > 0 }?.let { Stats.fmtNum(it) + " pal" },
        scinki.takeIf { it > 0 }?.let { Stats.fmtMp(it) + " ścinek" },
        inne.takeIf { it > 0 }?.let { "$it inne" },
    ).joinToString(" • ")
}
