package pl.motak.zamowienia.data

/**
 * Podpowiedzi adresu w formularzu zamówienia: wcześniejsze zamówienia
 * z tym samym numerem telefonu (także zrealizowane).
 */
object AddressSuggestions {
    const val MAX = 5

    private val spaces = Regex("\\s+")
    /** Końcowa interpunkcja i zbędne separatory – tylko do porównywania, nie do wyświetlania. */
    private val trailingPunct = Regex("[\\s.,;:!?…·•/\\\\-]+$")

    /** Klucz do deduplikacji: bez wielkości liter, zbędnych spacji i końcowej interpunkcji. */
    fun addressKey(s: String): String =
        trailingPunct.replace(spaces.replace(s.trim(), " "), "").lowercase()

    fun normalizePhone(raw: String?): String? = PhoneUtils.normalize(raw)

    /** Główny adres z pola (pierwszy, gdy jest kilka po „ / ”). */
    fun mainAddress(current: String?): String =
        NotesFields.splitAddresses(current).firstOrNull() ?: current.orEmpty().trim()

    /**
     * Lista do pokazania pod polem: pusta, gdy brak dopasowań albo wpisany
     * (główny) adres już jest jedną z podpowiedzi.
     */
    fun visible(suggestions: List<String>, currentAddress: String?): List<String> {
        if (suggestions.isEmpty()) return emptyList()
        val main = mainAddress(currentAddress)
        if (main.isEmpty()) return suggestions
        val k = addressKey(main)
        if (k.isEmpty()) return suggestions
        return if (suggestions.any { addressKey(it) == k }) emptyList() else suggestions
    }

    /** Wstawia wybraną podpowiedź tylko do głównego adresu; dodatkowe pola zostają. */
    fun applyToMain(current: String?, suggestion: String): String {
        val parts = NotesFields.splitAddresses(current)
        return NotesFields.joinAddresses(listOf(suggestion.trim()) + parts.drop(1))
    }

    /**
     * Unikalne adresy z zamówień o tym samym numerze (po normalizacji).
     * Najnowsze pierwsze; przy powtórzeniach zostaje najnowsza pisownia.
     * [phoneRaw] może zawierać kilka numerów (główny + dodatkowe pola).
     */
    fun fromOrders(
        orders: List<Order>,
        phoneRaw: String?,
        excludeLocalId: Long? = null,
        max: Int = MAX,
    ): List<String> {
        val needles = PhoneUtils.splitNumbers(phoneRaw).toSet()
        if (needles.isEmpty()) return emptyList()
        return orders.asSequence()
            .filter { !it.deleted && it.localId != excludeLocalId }
            .mapNotNull { o ->
                val phones = PhoneUtils.fromColumn(o.phones).ifEmpty {
                    PhoneUtils.extractAll(o.notes) + PhoneUtils.extractAll(o.title)
                }
                if (phones.none { PhoneUtils.normalize(it) in needles }) return@mapNotNull null
                o
            }
            .sortedByDescending { recency(it) }
            .flatMap { o ->
                val addrs = NotesFields.addresses(o.notes).ifEmpty { listOfNotNull(NotesFields.address(o.notes)) }
                addrs.asSequence().map { spaces.replace(it.trim(), " ") }.filter { it.isNotEmpty() }
            }
            .distinctBy { addressKey(it) }
            .filter { addressKey(it).isNotEmpty() }
            .take(max)
            .toList()
    }

    internal fun recency(o: Order): Long = maxOf(
        o.localUpdatedAt,
        ms(o.completedAt),
        ms(o.createdAt),
    )

    private fun ms(s: String?): Long =
        s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() } ?: 0L
}
