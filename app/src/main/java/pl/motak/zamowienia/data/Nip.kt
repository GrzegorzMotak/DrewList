package pl.motak.zamowienia.data

/** Dokument sprzedaży wymagany przez klienta. */
enum class DocKind(val key: String, val label: String) {
    RECEIPT("paragon", "Paragon"), INVOICE("faktura", "Faktura");
    companion object { fun of(s: String?): DocKind? = values().firstOrNull { it.key.equals(s?.trim(), ignoreCase = true) } }
}

/** Dokument zamówienia: rodzaj, NIP (same cyfry) i nazwa firmy (tylko faktura). */
data class DocInfo(val kind: DocKind, val nip: String? = null, val firma: String? = null) {
    /** Tekst etykiety na kafelku: „PARAGON” albo „FAKTURA • NIP 123-456-78-90”. */
    val label: String get() = when (kind) {
        DocKind.RECEIPT -> "PARAGON"
        DocKind.INVOICE -> (firma?.trim()?.takeIf { it.isNotEmpty() }?.let { "FV: $it" } ?: "FAKTURA") + (nip?.let { " • NIP " + Nip.format(it) } ?: "")
    }
}

object Nip {
    /** Same cyfry (spacje i myślniki wolne, ewentualny prefiks „PL” pomijany). */
    fun digits(s: String?): String = s.orEmpty().removePrefix("PL").removePrefix("pl").filter { it.isDigit() }

    /** NIP poprawny: 10 cyfr i zgodna suma kontrolna (wagi 6,5,7,2,3,4,5,6,7; mod 11). */
    fun isValid(s: String?): Boolean {
        val d = digits(s)
        if (d.length != 10) return false
        val w = intArrayOf(6, 5, 7, 2, 3, 4, 5, 6, 7)
        val sum = (0 until 9).sumOf { (d[it] - '0') * w[it] }
        val c = sum % 11
        return c != 10 && c == d[9] - '0'
    }

    /** 123-456-78-90 (gdy 10 cyfr, inaczej same cyfry). */
    fun format(s: String?): String {
        val d = digits(s)
        return if (d.length == 10) "${d.substring(0, 3)}-${d.substring(3, 6)}-${d.substring(6, 8)}-${d.substring(8)}" else d
    }
}
