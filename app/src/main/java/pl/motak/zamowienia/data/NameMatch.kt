package pl.motak.zamowienia.data

import java.text.Normalizer

/**
 * v1.62 / v1.66: podpowiedzi klienta po imieniu / nazwisku oraz adresów po częściowym numerze.
 * Dopasowanie bez wielkości liter i polskich znaków, słowa min. 3 litery, prefiks („kowal” → „Kowalski”).
 */
object NameMatch {
    private val MARKS = Regex("\\p{M}+")
    private val NON_LETTER = Regex("[^a-z]+")
    private val SPACES = Regex("\\s+")

    data class Phone(val phone: String, val label: String)
    data class Result(val phones: List<Phone>, val addresses: List<String>) { val isEmpty get() = phones.isEmpty() && addresses.isEmpty() }
    data class Doc(val localId: Long, val text: String, val phones: List<String>, val addresses: List<String>, val at: Long, val label: String)

    /** Słowa, które nie są nazwiskiem (asortyment, typowe uwagi). */
    private val STOP = setOf(
        "drewno", "drewna", "suche", "suchy", "sucha", "mokre", "mokry", "rabane", "rabany", "drobno", "grubo", "drobne", "grube",
        "buk", "bukowe", "dab", "debowe", "brzoza", "brzozowe", "olcha", "olchowe", "sosna", "sosnowe", "jesion", "grab", "mieszane",
        "palety", "paleta", "palet", "inne", "faktura", "paragon", "vip", "uwagi", "adres", "tel", "telefon", "prosze", "dzwonic",
        "przed", "przyjazdem", "brama", "wjazd", "dom", "pan", "pani", "pana", "panu", "ulica", "ul", "nr", "dla", "bez", "jest",
        "rano", "wieczorem", "po", "zaplaci", "pozniej", "gotowka", "przelew", "biuro", "dostawa", "cena", "zamowienie", "zostawic",
    )

    fun fold(s: String): String = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        .replace(MARKS, "").replace('ł', 'l')

    fun tokens(text: String?): List<String> = fold(text.orEmpty()).split(NON_LETTER)
        .filter { it.length >= 3 && it !in STOP }.distinct()

    /** Ile słów zapytania występuje (prefiksem) w tekście dokumentu. */
    fun score(query: List<String>, text: String): Int {
        val words = tokens(text)
        return query.count { q -> words.any { it.startsWith(q) } }
    }

    fun match(query: String?, docs: List<Doc>, excludeLocalId: Long? = null, max: Int = 3): Result {
        val q = tokens(query)
        if (q.isEmpty()) return Result(emptyList(), emptyList())
        val need = minOf(2, q.size)
        val hits = docs.asSequence().filter { it.localId != excludeLocalId }
            .map { it to score(q, it.text) }.filter { it.second >= need }
            .sortedWith(compareByDescending<Pair<Doc, Int>> { it.second }.thenByDescending { it.first.at })
            .map { it.first }.toList()
        val phones = hits.flatMap { d -> d.phones.map { Phone(it, d.label) } }
            .distinctBy { PhoneUtils.normalize(it.phone) ?: it.phone }.take(max)
        val addrs = hits.flatMap { it.addresses }.map { it.trim().replace(SPACES, " ") }.filter { it.isNotEmpty() }
            .distinctBy { fold(it) }.take(max)
        return Result(phones, addrs)
    }

    /**
     * v1.66: adresy klientów pasujących do wpisanego (także niepełnego) numeru.
     * Częściowe cyfry, bez spacji/+48; najnowsze pierwsze, bez powtórzeń.
     */
    fun addressesForPhone(phoneRaw: String?, docs: List<Doc>, excludeLocalId: Long? = null, max: Int = 3): List<String> {
        val parts = PhoneUtils.queryDigitParts(phoneRaw)
        if (parts.isEmpty()) return emptyList()
        val hits = docs.asSequence().filter { it.localId != excludeLocalId }
            .filter { d -> d.phones.any { ph -> parts.any { q -> PhoneUtils.digitsMatch(ph, q) } } }
            .sortedByDescending { it.at }
            .toList()
        return hits.flatMap { it.addresses }.map { it.trim().replace(SPACES, " ") }.filter { it.isNotEmpty() }
            .distinctBy { fold(it) }.take(max)
    }

    private fun ms(s: String?): Long? = s?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() }

    fun docOf(o: Order): Doc {
        val preview = NotesFields.preview(o.notes)
        val label = preview.lineSequence().firstOrNull { it.isNotBlank() }?.take(40)?.trim() ?: o.title
        val addrs = NotesFields.addresses(o.notes).ifEmpty { NotesFields.splitAddresses(NotesFields.address(o.notes)) }
        return Doc(
            o.localId,
            o.title + "\n" + preview,
            PhoneUtils.fromColumn(o.phones).ifEmpty { PhoneUtils.extractAll(o.notes) + PhoneUtils.extractAll(o.title) },
            addrs,
            maxOf(ms(o.completedAt) ?: 0L, ms(o.createdAt) ?: 0L, o.localUpdatedAt),
            label,
        )
    }
}
