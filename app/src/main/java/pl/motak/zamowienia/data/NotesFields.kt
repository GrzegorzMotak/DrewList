package pl.motak.zamowienia.data

/**
 * Pola zapisywane w notatkach zadania Google Tasks jako osobne linie:
 *   Tel: +48 600 123 456
 *   Adres: Gorlice, ul. Leśna 5
 * Dzięki temu nic nie ginie przy synchronizacji (brak zmian w schemacie bazy).
 */
object NotesFields {
    private val addressLine = Regex("""^\s*adres\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val phoneLine = Regex("""^\s*(tel\.?|telefon|nr|tel\. kom\.?|kom\.?)?\s*:?\s*\+?\d[\d\s\-.()]{7,}\s*$""", RegexOption.IGNORE_CASE)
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
            if (l.isBlank() || phoneLine.matches(l) || addressLine.matches(l)) continue
            val cleaned = l.replace(phoneInText, " ").replace(telPrefix, " ")
                .replace(Regex("""\s{2,}"""), " ")
                .trim().trim(',', ';', '-', '–', '/', '.', ' ')
            return if (cleaned.length >= 3 && cleaned.any { it.isLetter() }) l to cleaned else null
        }
        return null
    }

    /** Adres: jawny albo pierwsza niepusta linia notatek bez numerów telefonu. */
    fun address(notes: String?): String? = explicitAddress(notes) ?: derivedLine(notes)?.second

    fun isAddressDerived(notes: String?): Boolean = explicitAddress(notes) == null && derivedLine(notes) != null

    /** Notatki bez linii "Adres:" (do edycji – adres jest w osobnym polu). */
    fun withoutAddressLine(notes: String): String =
        notes.lineSequence().filterNot { addressLine.matches(it) }.joinToString("\n").trim()

    /** Ustawia / usuwa linię "Adres: ..." (na początku notatek). */
    fun withAddress(notes: String, address: String?): String {
        val rest = withoutAddressLine(notes)
        val a = address?.trim()?.replace('\n', ' ').orEmpty()
        if (a.isEmpty()) return rest
        return if (rest.isEmpty()) "Adres: $a" else "Adres: $a\n$rest"
    }

    /** Podgląd notatek bez linii z telefonem i adresem (pokazywane jako przyciski). */
    fun preview(notes: String): String {
        val derived = if (explicitAddress(notes) == null) derivedLine(notes)?.first else null
        var derivedSkipped = false
        return notes.lineSequence().filterNot { l ->
            when {
                phoneLine.matches(l) || addressLine.matches(l) -> true
                derived != null && !derivedSkipped && l == derived -> { derivedSkipped = true; true }
                else -> false
            }
        }.joinToString("\n").trim()
    }
}
