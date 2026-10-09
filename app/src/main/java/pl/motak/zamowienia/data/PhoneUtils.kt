package pl.motak.zamowienia.data

/**
 * Normalizacja numerów telefonów (PL). Dopasowanie odbywa się po ostatnich 9 cyfrach,
 * więc 600123456, 600 123 456, +48 600-123-456, 0048600123456 to ten sam numer.
 */
object PhoneUtils {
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
}
