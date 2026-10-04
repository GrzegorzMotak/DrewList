package pl.motak.zamowienia.call

import pl.motak.zamowienia.data.Order
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object Format {
    private val pl = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun dueDate(due: String?): LocalDate? = try {
        if (due.isNullOrBlank()) null else LocalDate.parse(due.take(10))
    } catch (e: Exception) { null }

    fun due(due: String?): String? = dueDate(due)?.format(pl)

    fun dueToRfc(date: LocalDate?): String? = date?.let { "${it}T00:00:00.000Z" }

    private val phoneLine = Regex("""^\s*(tel\.?|telefon|nr)?\s*:?\s*\+?[\d][\d\s\-.()]{7,}\s*$""", RegexOption.IGNORE_CASE)

    /** Notatki bez linii zawierających wyłącznie numer telefonu (numer jest pokazany osobno). */
    fun notesPreview(notes: String): String =
        notes.lineSequence().filterNot { phoneLine.matches(it) }.joinToString("\n").trim()

    fun status(o: Order): String = if (o.isCompleted) "Zrealizowane" else "Do realizacji"

    fun summary(o: Order): String = buildString {
        append(o.title.ifBlank { "(bez tytułu)" })
        due(o.due)?.let { append(" • termin ").append(it) }
        append(" • ").append(status(o))
    }
}
