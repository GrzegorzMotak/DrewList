package pl.motak.zamowienia.data

/** v1.46: dostawa częściowa – podział ilości i przepisanie tytułu. */
object PartialDelivery {
    private val mpRe = Regex("""(\d+(?:[.,]\d+)?)(\s*mp)(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
    private val palRe = Regex("""(\d+(?:[.,]\d+)?)(\s*pal\.?)(?![a-ząćęłńóśźż])""", RegexOption.IGNORE_CASE)
    /** Ukryta linia w zrealizowanej części. */
    val partLine = Regex("""^\s*częściowa\s*:\s*([\d.,]+)\s*/\s*([\d.,]+).*$""", RegexOption.IGNORE_CASE)
    /** Linia historii w zamówieniu pierwotnym. */
    val historyLine = Regex("""^\s*dostarczono\s+częściowo\s+.*$""", RegexOption.IGNORE_CASE)

    fun unit(title: String?): String = if (Assortment.ofTitle(title) == Assortment.PALETY) "pal" else "mp"
    fun supported(o: Order): Boolean = Assortment.of(o.title, o.notes) != Assortment.INNE && Stats.units(o.title) > 0
    fun fmt(d: Double): String = if (d == Math.floor(d)) d.toLong().toString() else d.toString().replace('.', ',')
    fun parseQty(s: String): Double? = s.trim().replace(',', '.').toDoubleOrNull()

    /** Szybkie wybory mniejsze od zamówionej ilości. */
    fun chips(title: String?, ordered: Double): List<Double> =
        (if (unit(title) == "pal") listOf(1.0, 2.0, 3.0) else listOf(3.0, 5.0, 10.0)).filter { it < ordered }

    /** Tytuł z nową ilością (pierwszy token mp/pal). */
    fun rewriteTitle(title: String, qty: Double): String {
        val r = if (unit(title) == "pal") palRe else mpRe
        val m = r.find(title) ?: return title
        return title.replaceRange(m.range, fmt(qty) + m.groupValues[2])
    }

    enum class Check { OK, FULL, INVALID }
    fun check(ordered: Double, delivered: Double?): Check = when {
        delivered == null || delivered <= 0 || delivered > ordered -> Check.INVALID
        delivered == ordered -> Check.FULL
        else -> Check.OK
    }

    fun isPart(notes: String?) = notes.orEmpty().lineSequence().any { partLine.matches(it) }
    fun hasPartialHistory(notes: String?) = notes.orEmpty().lineSequence().any { historyLine.matches(it) }
    fun isMarked(notes: String?) = isPart(notes) || hasPartialHistory(notes)
    fun isHidden(line: String) = partLine.matches(line)

    private val priceLineRe = Regex("""^\s*cena\s*:.*$""", RegexOption.IGNORE_CASE)
    private val deliveryLineRe = Regex("""^\s*dostawa\s*:\s*[\d\s.,]+(?:zł)?\s*$""", RegexOption.IGNORE_CASE)
    private val stampRe = Regex("""^\s*(dodano|zrealizowano|zapłacono)\s*:.*$|^\s*płatność\s*:.*$""", RegexOption.IGNORE_CASE)

    private fun replacePrice(notes: String, price: Double?): String {
        val rest = notes.lines().filterNot { priceLineRe.matches(it) }
        return (listOfNotNull(price?.let { "Cena: " + Stats.fmtNum(it) }) + rest).joinToString("\n").trim()
    }

    data class Split(val partTitle: String, val partNotes: String, val restTitle: String, val restNotes: String)

    /**
     * Notatki części: kopia (bez dat/płatności – ustawiane przy zapisie), cena własna proporcjonalnie, dostawa zostaje (tylko w pierwszej części),
     * ukryta linia „Częściowa: 5/15 z zamówienia <id>”. Reszta: ilość pomniejszona, bez dostawy, cena pomniejszona, linia historii.
     */
    fun split(title: String, notes: String, ordered: Double, delivered: Double, sourceId: String, date: java.time.LocalDate): Split {
        val u = unit(title)
        val remaining = ordered - delivered
        val own = NotesFields.price(notes)
        val partPrice = own?.let { Math.round(it * delivered / ordered * 100) / 100.0 }
        val restPrice = own?.let { Math.round((it - partPrice!!) * 100) / 100.0 }
        val base = notes.lines().filterNot { stampRe.matches(it) || partLine.matches(it) }.joinToString("\n").trim()
        val partNotes = (replacePrice(base, partPrice) + "\nCzęściowa: ${fmt(delivered)}/${fmt(ordered)} z zamówienia $sourceId").trim()
        val hist = "Dostarczono częściowo ${fmt(delivered)}$u " + date.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
        val restBase = notes.lines().filterNot { deliveryLineRe.matches(it) }.joinToString("\n")
        val restNotes = (replacePrice(restBase, restPrice) + "\n" + hist).trim()
        return Split(rewriteTitle(title, delivered), partNotes, rewriteTitle(title, remaining), restNotes)
    }
}
