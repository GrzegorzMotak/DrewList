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

    /** v1.51: ukryte linie historii dostaw – w otwartej reszcie i w każdej dostarczonej części. */
    val orderedLine = Regex("""^\s*zamówiono\s*:\s*([\d.,]+)\s*(mp|pal\.?)?\s*$""", RegexOption.IGNORE_CASE)
    val deliveriesLine = Regex("""^\s*dostawy\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val deliveryItem = Regex("""^\s*(\d{1,2})\.(\d{1,2})\.(\d{2,4})\s+([\d.,]+)\s*(?:mp|pal\.?)?\s*$""", RegexOption.IGNORE_CASE)
    private val dmy = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yy")

    data class Log(val ordered: Double, val deliveries: List<Pair<java.time.LocalDate, Double>>, val unit: String) {
        val delivered: Double get() = deliveries.sumOf { it.second }
        val remaining: Double get() = (ordered - delivered).coerceAtLeast(0.0)
        /** „Zamówiono 15 mp • 12.10: 5 mp • 14.10: 5 mp • zostało 5 mp” (po całości: „• całość dostarczona”). */
        fun label(): String = buildString {
            append("Zamówiono ").append(fmt(ordered)).append(' ').append(unit)
            deliveries.forEach { (d, q) -> append(" • ").append(d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))).append(": ").append(fmt(q)).append(' ').append(unit) }
            if (remaining > 1e-9) append(" • zostało ").append(fmt(Math.round(remaining * 100) / 100.0)).append(' ').append(unit) else append(" • całość dostarczona")
        }
        fun lines(): List<String> = listOf("Zamówiono: ${fmt(ordered)}$unit",
            "Dostawy: " + deliveries.joinToString("; ") { (d, q) -> d.format(dmy) + " " + fmt(q) + unit })
    }

    fun log(notes: String?, title: String? = null): Log? {
        val ls = notes.orEmpty().lines()
        val ord = ls.firstNotNullOfOrNull { orderedLine.matchEntire(it) } ?: return null
        val q = parseQty(ord.groupValues[1]) ?: return null
        val u = ord.groupValues[2].lowercase().takeIf { it.isNotEmpty() }?.removeSuffix(".") ?: unit(title)
        val items = ls.firstNotNullOfOrNull { deliveriesLine.matchEntire(it) }?.groupValues?.get(1).orEmpty().split(';').mapNotNull { s ->
            val m = deliveryItem.matchEntire(s) ?: return@mapNotNull null
            val y = m.groupValues[3].toInt().let { if (it < 100) 2000 + it else it }
            runCatching { java.time.LocalDate.of(y, m.groupValues[2].toInt(), m.groupValues[1].toInt()) }.getOrNull()?.let { d -> parseQty(m.groupValues[4])?.let { d to it } }
        }
        return Log(q, items, u)
    }
    fun label(notes: String?, title: String? = null): String? = log(notes, title)?.label()

    private fun isLogLine(l: String) = orderedLine.matches(l) || deliveriesLine.matches(l)
    /** Notatki z zaktualizowanym logiem (stare linie logu usunięte). */
    fun withLog(notes: String, log: Log): String = (notes.lines().filterNot { isLogLine(it) }.joinToString("\n").trim() + "\n" + log.lines().joinToString("\n")).trim()
    /** Log po kolejnej dostawie: zamówiona ilość z istniejącego logu albo bieżąca ilość z tytułu. */
    fun nextLog(title: String, notes: String, ordered: Double, delivered: Double, date: java.time.LocalDate): Log {
        val prev = log(notes, title)
        return Log(prev?.ordered ?: ordered, (prev?.deliveries ?: emptyList()) + (date to delivered), prev?.unit ?: unit(title))
    }

    fun isPart(notes: String?) = notes.orEmpty().lineSequence().any { partLine.matches(it) }
    fun hasPartialHistory(notes: String?) = notes.orEmpty().lineSequence().any { historyLine.matches(it) }
    fun isMarked(notes: String?) = isPart(notes) || hasPartialHistory(notes) || notes.orEmpty().lineSequence().any { orderedLine.matches(it) }
    fun isHidden(line: String) = partLine.matches(line) || isLogLine(line)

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
        val log = nextLog(title, notes, ordered, delivered, date)
        val base = notes.lines().filterNot { stampRe.matches(it) || partLine.matches(it) || isLogLine(it) || historyLine.matches(it) }.joinToString("\n").trim()
        val partNotes = withLog((replacePrice(base, partPrice) + "\nCzęściowa: ${fmt(delivered)}/${fmt(ordered)} z zamówienia $sourceId").trim(), log)
        // v1.51: zamiast widocznej linii „Dostarczono częściowo …” – ukryty log „Zamówiono:” / „Dostawy:” (pokazywany jako etykieta)
        val restBase = notes.lines().filterNot { deliveryLineRe.matches(it) }.joinToString("\n")
        val restNotes = withLog(replacePrice(restBase, restPrice), log)
        return Split(rewriteTitle(title, delivered), partNotes, rewriteTitle(title, remaining), restNotes)
    }
}
