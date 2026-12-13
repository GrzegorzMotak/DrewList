package pl.motak.zamowienia.data

/**
 * Normalizacja numerów telefonów (PL). Dopasowanie odbywa się po ostatnich 9 cyfrach,
 * więc 600123456, 600 123 456, +48 600-123-456, 0048600123456 to ten sam numer.
 */
object PhoneUtils {
    /** Klik skrótu zmienia tylko pierwszy numer, pozostawiając dodatkowe pola. */
    fun withLastIncoming(current: String, incoming: String?): String {
        if (normalize(incoming) == null) return current
        return (listOf(pretty(incoming)) + current.split(",").map { it.trim() }.drop(1)).joinToString(", ")
    }

    // 9 cyfr w grupach 3-3-3 lub 2-3-2-2 (separator: spacja, myślnik, kropka), opcjonalnie z +48 / 0048 / 48
    private val candidate = Regex("""(?<!\d)(?:(?:\+|00)\s?48[\s\-.]?|48)?(?:\d{3}[\s\-.]?\d{3}[\s\-.]?\d{3}|\d{2}[\s\-.]?\d{3}[\s\-.]?\d{2}[\s\-.]?\d{2})(?!\d)""")

    /** Zwraca ostatnie 9 cyfr numeru lub null, jeśli to nie wygląda na numer. */
    fun normalize(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        if (digits.length < 9) return null
        if (digits.length > 13) return null
        return digits.takeLast(9)
    }

    /** E.164 dla wyświetlania, np. +48600123456 (zakłada PL dla 9 cyfr). */
    fun toE164(raw: String?): String? {
        if (raw.isNullOrBlank()) return null
        val digits = raw.filter { it.isDigit() }
        return when {
            raw.trim().startsWith("+") -> "+$digits"
            digits.startsWith("00") -> "+" + digits.drop(2)
            digits.length == 9 -> "+48$digits"
            digits.length == 11 && digits.startsWith("48") -> "+$digits"
            else -> digits
        }
    }

    /** Ładny format do wyświetlania: +48 600 123 456 */
    fun pretty(raw: String?): String {
        val n = normalize(raw) ?: return raw.orEmpty()
        val e = toE164(raw) ?: return raw.orEmpty()
        val cc = if (e.startsWith("+") && e.length > 10) e.dropLast(9) + " " else ""
        return cc + n.chunked(3).joinToString(" ")
    }

    /** Krótki format krajowy: 600 123 456 (dla przycisków). */
    fun short(raw: String?): String = normalize(raw)?.chunked(3)?.joinToString(" ") ?: raw.orEmpty()

    /** Wszystkie numery znalezione w dowolnym tekście (np. w notatkach). */
    fun extractAll(text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return candidate.findAll(text)
            .map { m -> m.value.filter { it.isDigit() }.takeLast(9) }
            .filter { it.length == 9 }
            .distinct()
            .toList()
    }

    /** Numery z pola „Telefon” rozdzielone przecinkiem / średnikiem / „/” (pierwszy = główny). Bez powtórzeń. */
    fun splitNumbers(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', ';', '/', '\n').mapNotNull { normalize(it) }.distinct()
    }

    /** Numery zamówienia z kolumny `phones` (pierwszy = główny). */
    fun fromColumn(col: String?): List<String> = col.orEmpty().trim(',').split(',').filter { it.isNotBlank() }

    /** Format kolumny `phones` w bazie. */
    fun encode(numbers: List<String>): String =
        if (numbers.isEmpty()) "" else numbers.joinToString(",", prefix = ",", postfix = ",")

    fun phonesColumn(title: String?, notes: String?): String =
        encode((extractAll(notes) + extractAll(title)).distinct())

    /**
     * Cyfry numeru do podpowiedzi (v1.66): ignoruje spacje i myślniki; zdejmuje +48 / 0048 / 48
     * gdy wygląda na prefiks kraju, żeby „600” i „+48 600” dawały to samo.
     */
    fun queryDigits(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val trimmed = raw.trim()
        var d = trimmed.filter { it.isDigit() }
        when {
            // Jawny +48 / 0048 — zdejmij nawet przy niepełnym numerze („+48 700” → „700”)
            trimmed.startsWith("+") && d.startsWith("48") -> d = d.drop(2)
            d.startsWith("0048") -> d = d.drop(4)
            d.startsWith("48") && d.length > 9 -> d = d.drop(2)
        }
        if (d.length > 9) d = d.takeLast(9)
        return d
    }

    /** Fragmenty numerów z pola Telefon (także niepełne) – do częściowego dopasowania, min. 3 cyfry. */
    fun queryDigitParts(raw: String?, minLen: Int = 3): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', ';', '/', '\n').map { queryDigits(it) }.filter { it.length >= minLen }.distinct()
    }

    /** Czy zapisany numer (9 cyfr) pasuje do wpisanego fragmentu. */
    fun digitsMatch(stored9: String, query: String): Boolean {
        if (query.length < 3) return false
        val s = stored9.filter { it.isDigit() }.let { if (it.length > 9) it.takeLast(9) else it }
        return s.startsWith(query) || (query.length >= 9 && s == query.takeLast(9)) || (query.length in 3..8 && s.contains(query))
    }
}
