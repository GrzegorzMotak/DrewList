package pl.motak.zamowienia.data

/**
 * Pola zapisywane w notatkach zadania Google Tasks jako osobne linie:
 *   Tel: +48 600 123 456
 *   Adres: Gorlice, ul. Leśna 5
 * Dzięki temu nic nie ginie przy synchronizacji (brak zmian w schemacie bazy).
 */
object NotesFields {
    private val statusLine = Regex("""^\s*status\s*:\s*rezygnacja\s*$""", RegexOption.IGNORE_CASE)
    const val CANCELLED_LINE = "Status: Rezygnacja"

    /** Klient zrezygnował (linia "Status: Rezygnacja" w notatkach). */
    fun isCancelled(notes: String?): Boolean = notes.orEmpty().lineSequence().any { statusLine.matches(it) }

    fun withoutStatusLine(notes: String): String =
        notes.lineSequence().filterNot { statusLine.matches(it) }.joinToString("\n").trim()

    /** Dodaje / usuwa linię "Status: Rezygnacja" (na początku notatek). */
    fun withCancelled(notes: String, cancelled: Boolean): String {
        val rest = withoutStatusLine(notes)
        if (!cancelled) return rest
        return if (rest.isEmpty()) CANCELLED_LINE else "$CANCELLED_LINE\n$rest"
    }

    private val starLine = Regex("""^\s*gwiazdka\s*:\s*tak\s*$""", RegexOption.IGNORE_CASE)
    const val STAR_LINE = "Gwiazdka: tak"

    fun isStarred(notes: String?): Boolean = notes.orEmpty().lineSequence().any { starLine.matches(it) }

    fun withoutStarLine(notes: String): String =
        notes.lineSequence().filterNot { starLine.matches(it) }.joinToString("\n").trim()

    /** Dodaje / usuwa linię "Gwiazdka: tak" (na początku notatek). */
    fun withStar(notes: String, starred: Boolean): String {
        val rest = withoutStarLine(notes)
        if (!starred) return rest
        return if (rest.isEmpty()) STAR_LINE else "$STAR_LINE\n$rest"
    }

    // "Zapłaci później": linia "Płatność: później"; po zapłacie "Zapłacono: dd.MM.yyyy HH:mm"
    private val payLine = Regex("""^\s*płatność\s*:\s*(później|biuro)\s*$""", RegexOption.IGNORE_CASE)
    private val laterLine = Regex("""^\s*płatność\s*:\s*później\s*$""", RegexOption.IGNORE_CASE)
    private val officeLine = Regex("""^\s*płatność\s*:\s*biuro\s*$""", RegexOption.IGNORE_CASE)
    const val OFFICE_LINE = "Płatność: biuro"
    private val paidLine = Regex("""^\s*zapłacono\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    const val PAY_LATER_LINE = "Płatność: później"

    /** Chwila zapłaty z linii "Zapłacono: dd.MM.yyyy HH:mm". */
    fun paidAt(notes: String?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): java.time.Instant? =
        lineValue(notes, paidLine)?.let { parseStamp(it, zone) }

    fun isPayLater(notes: String?): Boolean = notes.orEmpty().lineSequence().any { laterLine.matches(it) }
    /** „Zapłacone w biurze” – rozliczone, ale kwota nie wchodzi do gotówki przy sobie. */
    fun isOffice(notes: String?): Boolean = notes.orEmpty().lineSequence().any { officeLine.matches(it) }
    fun payMode(notes: String?): PayMode = when { isPayLater(notes) -> PayMode.LATER; isOffice(notes) -> PayMode.OFFICE; else -> PayMode.CASH }

    /** Ustawia tryb płatności (zachowuje się jak applyPay; Biuro = linia „Płatność: biuro”). */
    fun applyPayMode(base: String, notes: String, mode: PayMode): String =
        if (mode == PayMode.OFFICE) {
            val rest = withoutPayLines(notes)
            if (rest.isEmpty()) OFFICE_LINE else "$OFFICE_LINE\n$rest"
        } else applyPay(base, notes, mode == PayMode.LATER)

    // ---- VIP, cena własna, asortyment „Inne” (ukryte linie)
    private val extraLine = Regex("""^\s*(?:(?:vip|vip\s+opis|vip\s+kolor|notatka|cena|asortyment|km|dokument|nip|firma|ostrzeżenie|wpłata)\s*:.*|dostawa\s*:\s*[\d\s.,]+(?:zł)?\s*|auto\s*:\s*(?:małe|duże|male|duze)\s*)$""", RegexOption.IGNORE_CASE)
    private val deliveryLine = Regex("""^\s*dostawa\s*:\s*([\d\s.,]+?)\s*(?:zł)?\s*$""", RegexOption.IGNORE_CASE)
    private val vehicleLine = Regex("""^\s*auto\s*:\s*(małe|duże|male|duze)\s*$""", RegexOption.IGNORE_CASE)
    private val vipLine = Regex("""^\s*vip\s*:\s*tak\s*$""", RegexOption.IGNORE_CASE)
    private val priceLine = Regex("""^\s*cena\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val kmLine = Regex("""^\s*km\s*:\s*(\d+)\s*$""", RegexOption.IGNORE_CASE)
    private val inneLine = Regex("""^\s*asortyment\s*:\s*inne\s*$""", RegexOption.IGNORE_CASE)
    private val docLine = Regex("""^\s*dokument\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val nipLine = Regex("""^\s*nip\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val firmaLine = Regex("""^\s*firma\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    /** Dokument z ukrytych linii „Dokument: paragon|faktura”, „NIP: …”, „Firma: …” (null = brak dokumentu). */
    fun doc(notes: String?): DocInfo? {
        val kind = DocKind.of(lineValue(notes, docLine)) ?: return null
        if (kind == DocKind.RECEIPT) return DocInfo(kind)
        return DocInfo(kind, Nip.digits(lineValue(notes, nipLine)).takeIf { it.isNotEmpty() }, lineValue(notes, firmaLine))
    }
    private val warningLine = Regex("""^\s*ostrzeżenie\s*:\s*(.*?)\s*$""", RegexOption.IGNORE_CASE)
    /** Ostrzeżenie klienta z ukrytej linii „Ostrzeżenie: powód” (null = brak linii; "" = bez opisu). */
    fun warning(notes: String?): String? = notes.orEmpty().lineSequence().firstNotNullOfOrNull { warningLine.matchEntire(it)?.groupValues?.get(1) }
    /** Ustawia (reason != null) albo usuwa (null) linię ostrzeżenia; reszta notatek bez zmian. Linia w jednej linii. */
    fun withWarning(notes: String, reason: String?): String {
        val rest = notes.lineSequence().filterNot { warningLine.matches(it) }.joinToString("\n")
        if (reason == null) return rest
        val line = "Ostrzeżenie: " + reason.replace(Regex("\\s*[\\r\\n]+\\s*"), " / ").trim()
        return if (rest.isBlank()) line else line + "\n" + rest
    }
    private val vipDescLine = Regex("""^\s*vip\s+opis\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    /** Opis VIP z ukrytej linii „VIP opis: teść” (null = brak). */
    fun vipDesc(notes: String?): String? = lineValue(notes, vipDescLine)?.takeIf { it.isNotBlank() }
    private val noteLine = Regex("""^\s*notatka\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    /** Notatka do zamówienia (ukryta linia „Notatka: …”), tylko dla tego zamówienia – nie trafia do historii klienta. */
    fun note(notes: String?): String? = lineValue(notes, noteLine)?.takeIf { it.isNotBlank() }
    /** Ustawia (niepusta) albo usuwa linię „Notatka:”; reszta notatek bez zmian. */
    fun withNote(notes: String, note: String?): String {
        val rest = notes.lineSequence().filterNot { noteLine.matches(it) || Regex("""^\s*notatka\s*:\s*$""", RegexOption.IGNORE_CASE).matches(it) }.joinToString("\n").trim()
        val n = note?.replace(Regex("\\s*[\\r\\n]+\\s*"), " / ")?.trim()?.takeIf { it.isNotEmpty() } ?: return rest
        return if (rest.isEmpty()) "Notatka: $n" else "Notatka: $n\n$rest"
    }
    private val vipColorLine = Regex("""^\s*vip\s+kolor\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    /** Kolor etykiety VIP z ukrytej linii „VIP kolor: niebieski” (brak / nieznany = pomarańczowy). */
    fun vipColor(notes: String?): VipColor = VipColor.orDefault(lineValue(notes, vipColorLine))
    /** Etykieta VIP: „VIP teść” albo samo „VIP”. */
    fun vipLabel(desc: String?): String = if (desc.isNullOrBlank()) "VIP" else "VIP " + desc.trim()
    fun isVip(notes: String?) = notes.orEmpty().lineSequence().any { vipLine.matches(it) }
    /** Odległość od bazy w km (ukryta linia „Km: 30”). */
    fun km(notes: String?): Int? = lineValue(notes, kmLine)?.toIntOrNull()
    /** Kwota dostawy (transport) z ukrytej linii „Dostawa: 50” – doliczana do kwoty zamówienia. */
    fun delivery(notes: String?): Double? =
        lineValue(notes, deliveryLine)?.let { Prices.parse(it) }?.takeIf { it > 0 }
    /** Auto z ukrytej linii „Auto: małe|duże”. */
    fun vehicle(notes: String?): DeliveryCar? = lineValue(notes, vehicleLine)?.let { DeliveryCar.of(it) }
    /** Etykieta dostawy na kafelku: „+dostawa 50 zł”. */
    fun deliveryLabel(amount: Double) = "+dostawa " + Settlement.fmtZl(amount)

    /** Etykieta ceny własnej na kafelku: „Cena: 1 200 zł”. */
    fun priceLabel(price: Double) = "Cena: " + Settlement.fmtZl(price)
    fun isInne(notes: String?) = notes.orEmpty().lineSequence().any { inneLine.matches(it) }
    /** Cena własna = całkowita kwota zamówienia (zł). */
    fun price(notes: String?): Double? =
        lineValue(notes, priceLine)?.replace("zł", "", ignoreCase = true)?.trim()?.let { Prices.parse(it) }
    fun withoutExtra(notes: String): String = notes.lineSequence().filterNot { extraLine.matches(it) }.joinToString("\n").trim()
    /** Dopisuje ukryte linie VIP / Cena / Asortyment (po jednej, na początku). */
    fun withExtra(notes: String, vip: Boolean, price: String?, inne: Boolean, km: Int? = null, doc: DocInfo? = null, delivery: String? = null, vehicle: DeliveryCar? = null, vipDesc: String? = null, vipColor: VipColor = VipColor.ORANGE, note: String? = null): String {
        val p = price?.let { Prices.parse(it) }
        val lines = listOfNotNull(note?.replace(Regex("\\s*[\\r\\n]+\\s*"), " / ")?.trim()?.takeIf { it.isNotEmpty() }?.let { "Notatka: $it" }, if (vip) "VIP: tak" else null,
            if (vip && vipColor != VipColor.ORANGE) "VIP kolor: ${vipColor.key}" else null,
            if (vip) vipDesc?.replace(Regex("\\s*[\\r\\n]+\\s*"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { "VIP opis: $it" } else null, p?.let { "Cena: " + Stats.fmtNum(it) }, if (inne) "Asortyment: Inne" else null, km?.let { "Km: $it" },
            delivery?.let { Prices.parse(it) }?.takeIf { it > 0 }?.let { "Dostawa: " + Stats.fmtNum(it).replace(Regex("[\\s\\u00a0\\u202f]"), "") },
            vehicle?.let { "Auto: " + it.short },
            doc?.let { "Dokument: " + it.kind.key }, doc?.takeIf { it.kind == DocKind.INVOICE }?.nip?.let { "NIP: $it" },
            doc?.takeIf { it.kind == DocKind.INVOICE }?.firma?.replace(Regex("\\s*[\\r\\n]+\\s*"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { "Firma: $it" })
        val rest = withoutExtra(notes)
        return (lines + listOf(rest).filter { it.isNotEmpty() }).joinToString("\n")
    }

    fun withoutPayLines(notes: String): String =
        notes.lineSequence().filterNot { payLine.matches(it) || paidLine.matches(it) }.joinToString("\n").trim()

    /**
     * Ustawia stan płatności na podstawie starych notatek [base] i nowej treści [notes]:
     * zapłaci później → linia "Płatność: później" na początku; zdjęcie flagi → "Zapłacono: <teraz>" na końcu;
     * wcześniejsza linia "Zapłacono:" zostaje.
     */
    fun applyPay(base: String, notes: String, payLater: Boolean, now: java.time.Instant = java.time.Instant.now()): String {
        val rest = withoutPayLines(notes)
        if (payLater) return if (rest.isEmpty()) PAY_LATER_LINE else "$PAY_LATER_LINE\n$rest"
        val paid = if (isPayLater(base)) "Zapłacono: " + formatStamp(now)
        else base.lineSequence().firstOrNull { paidLine.matches(it) }?.trim()
        return (listOf(rest).filter { it.isNotEmpty() } + listOfNotNull(paid)).joinToString("\n")
    }

    private val createdLine = Regex("""^\s*dodano\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val doneLine = Regex("""^\s*zrealizowano\s*:\s*(.+?)\s*$""", RegexOption.IGNORE_CASE)
    private val stampFmt = java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")

    fun formatStamp(i: java.time.Instant, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        i.atZone(zone).format(stampFmt)

    private fun parseStamp(s: String, zone: java.time.ZoneId): java.time.Instant? =
        runCatching { java.time.LocalDateTime.parse(s.trim(), stampFmt).atZone(zone).toInstant() }.getOrNull()
            ?: runCatching { java.time.LocalDate.parse(s.trim(), java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy")).atStartOfDay(zone).toInstant() }.getOrNull()

    private fun lineValue(notes: String?, r: Regex) =
        notes.orEmpty().lineSequence().firstNotNullOfOrNull { r.matchEntire(it)?.groupValues?.get(1) }

    /** "Dodano: dd.MM.yyyy HH:mm" */
    fun created(notes: String?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()) = lineValue(notes, createdLine)?.let { parseStamp(it, zone) }
    /** "Zrealizowano: dd.MM.yyyy HH:mm" */
    fun completed(notes: String?, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()) = lineValue(notes, doneLine)?.let { parseStamp(it, zone) }

    /** Notatki bez linii z datami (do edycji – daty są pokazane osobno). */
    fun withoutMeta(notes: String): String =
        notes.lineSequence().filterNot { createdLine.matches(it) || doneLine.matches(it) }.joinToString("\n").trim()

    /** Ustawia linie dat na końcu notatek (null = usuń). */
    fun withDates(notes: String, created: java.time.Instant?, completed: java.time.Instant?): String {
        val rest = withoutMeta(notes)
        val meta = listOfNotNull(created?.let { "Dodano: " + formatStamp(it) }, completed?.let { "Zrealizowano: " + formatStamp(it) })
        return (listOf(rest).filter { it.isNotEmpty() } + meta).joinToString("\n")
    }

    /** Przenosi linie dat ze starej wersji notatek do nowej (edycja formularza). */
    fun copyMeta(from: String, to: String): String {
        val keep = from.lineSequence().filter { createdLine.matches(it) || doneLine.matches(it) || PartialDelivery.isHidden(it) || Installments.isLine(it) }.toList()
        val rest = withoutMeta(to).lineSequence().filterNot { Installments.isLine(it) }.joinToString("\n").trim()
        return (listOf(rest).filter { it.isNotEmpty() } + keep).joinToString("\n")
    }

    private val addressLine = Regex("""^\s*adres\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val phoneLine = Regex("""^(?=(?:\D*\d){9})\s*(tel\.?|telefon|nr|tel\. kom\.?|kom\.?)?\s*:?\s*\+?\d[\d\s\-.()+,;/]{7,}\s*$""", RegexOption.IGNORE_CASE)
    private val phoneInText = Regex("""(?:(?:\+|00)\s?48[\s\-.]?)?\d{3}[\s\-.]?\d{3}[\s\-.]?\d{3}|\d{2}[\s\-.]?\d{3}[\s\-.]?\d{2}[\s\-.]?\d{2}""")
    private val telPrefix = Regex("""\b(tel\.?|telefon|kom\.?)\s*:?""", RegexOption.IGNORE_CASE)

    /** Adres zapisany jawnie w linii "Adres: ...". */
    fun explicitAddress(notes: String?): String? =
        notes.orEmpty().lineSequence().firstNotNullOfOrNull { l ->
            addressLine.matchEntire(l)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
        }

    /** Linia notatek, z której heurystycznie wzięto adres (dla zadań bez "Adres:"). */
    private fun derivedLine(notes: String?): Pair<String, String>? {
        for (l in notes.orEmpty().lineSequence()) {
            if (l.isBlank() || phoneLine.matches(l) || addressLine.matches(l) || statusLine.matches(l) || createdLine.matches(l) || doneLine.matches(l) || (starLine.matches(l) || extraLine.matches(l)) || payLine.matches(l) || paidLine.matches(l)) continue
            val cleaned = l.replace(phoneInText, " ").replace(telPrefix, " ")
                .replace(Regex("""\s{2,}"""), " ")
                .trim().trim(',', ';', '-', '–', '/', '.', ' ')
            return if (cleaned.length >= 3 && cleaned.any { it.isLetter() }) l to cleaned else null
        }
        return null
    }

    /** Adres: jawny albo pierwsza niepusta linia notatek bez numerów telefonu. */
    fun address(notes: String?): String? =
        (explicitAddress(notes)?.let { splitAddresses(it).firstOrNull() ?: it }) ?: derivedLine(notes)?.second

    /** Kilka adresów w jednej linii "Adres:" rozdziela " / " (pierwszy = podstawowy). */
    const val ADDR_SEP = " / "
    fun splitAddresses(raw: String?): List<String> =
        raw.orEmpty().split(ADDR_SEP).map { it.trim() }.filter { it.isNotEmpty() }
    fun joinAddresses(list: List<String>): String = list.map { it.trim() }.filter { it.isNotEmpty() }.joinToString(ADDR_SEP)

    /** Wszystkie adresy zamówienia (podstawowy pierwszy). */
    fun addresses(notes: String?): List<String> {
        val e = explicitAddress(notes)
        return if (e != null) splitAddresses(e) else listOfNotNull(derivedLine(notes)?.second)
    }

    fun isAddressDerived(notes: String?): Boolean = explicitAddress(notes) == null && derivedLine(notes) != null

    /** Notatki bez linii "Adres:" (do edycji – adres jest w osobnym polu). */
    fun withoutAddressLine(notes: String): String =
        notes.lineSequence().filterNot { addressLine.matches(it) }.joinToString("\n").trim()

    /** Ustawia / usuwa linię "Adres: ..." (na początku notatek). */
    fun withAddress(notes: String, address: String?): String {
        val rest = withoutAddressLine(notes)
        val a = joinAddresses(splitAddresses(address?.replace('\n', ' ')))
        if (a.isEmpty()) return rest
        return if (rest.isEmpty()) "Adres: $a" else "Adres: $a\n$rest"
    }

    /**
     * Pełna treść uwag (karta rozwinięta / nakładka): bez linii technicznych (Tel:, Adres:, Status, Gwiazdka, daty),
     * ale z linią, z której zgadnięto adres – nic z opisu nie ginie.
     */
    fun fullText(notes: String): String =
        notes.lineSequence().filterNot { l ->
            phoneLine.matches(l) || addressLine.matches(l) || statusLine.matches(l) ||
                createdLine.matches(l) || doneLine.matches(l) || (starLine.matches(l) || extraLine.matches(l)) || payLine.matches(l) || paidLine.matches(l) || PartialDelivery.isHidden(l)
        }.joinToString("\n").trim()

    /** Podgląd notatek bez linii z telefonem i adresem (pokazywane jako przyciski). */
    /** Linia „Tel: główny, drugi” na początku; dotychczasowe linie z samymi numerami są zastępowane. */
    fun withPhones(notes: String, numbers: List<String>): String {
        val rest = notes.lines().filterNot { isPhoneLine(it) }.joinToString("\n").trim()
        val line = "Tel: " + numbers.joinToString(", ") { PhoneUtils.short(it) }
        return if (rest.isBlank()) line else "$line\n$rest"
    }

    fun isPhoneLine(l: String): Boolean = phoneLine.matches(l)

    fun preview(notes: String): String {
        val derived = if (explicitAddress(notes) == null) derivedLine(notes)?.first else null
        var derivedSkipped = false
        return notes.lineSequence().filterNot { l ->
            when {
                phoneLine.matches(l) || addressLine.matches(l) || statusLine.matches(l) ||
                    createdLine.matches(l) || doneLine.matches(l) || (starLine.matches(l) || extraLine.matches(l)) || payLine.matches(l) || paidLine.matches(l) || PartialDelivery.isHidden(l) -> true
                derived != null && !derivedSkipped && l == derived -> { derivedSkipped = true; true }
                else -> false
            }
        }.joinToString("\n").trim()
    }
}

/** Zamówienie anulowane – klient zrezygnował (zadanie odhaczone w Google + linia statusu). */
val Order.isCancelled: Boolean get() = isCompleted && NotesFields.isCancelled(notes)

/** Klient zapłaci później (linia "Płatność: później"). */
val Order.isPayLater: Boolean get() = NotesFields.isPayLater(notes)
