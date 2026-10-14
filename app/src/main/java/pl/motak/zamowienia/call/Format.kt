package pl.motak.zamowienia.call

import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.NotesFields
import java.time.LocalDate
import java.time.format.DateTimeFormatter

object Format {
    private val pl = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun dueDate(due: String?): LocalDate? = try {
        if (due.isNullOrBlank()) null else LocalDate.parse(due.take(10))
    } catch (e: Exception) { null }

    fun due(due: String?): String? = dueDate(due)?.format(pl)

    fun dueToRfc(date: LocalDate?): String? = date?.let { "${it}T00:00:00.000Z" }

    /** Notatki bez linii z telefonem / adresem (są pokazane jako przyciski). */
    fun notesPreview(notes: String): String = NotesFields.preview(notes)

    fun status(o: Order): String = if (o.isCompleted) "Zrealizowane" else "Do realizacji"

    /** „Zapisano: 5mp 25cm, Gorlice, ul. Leśna 5, na 10.10” (części puste pomijane). */
    fun savedText(title: String, address: String?, due: String?): String = buildString {
        append("Zapisano: ").append(title.ifBlank { "zamówienie" })
        address?.takeIf { it.isNotBlank() }?.let { append(", ").append(it.trim()) }
        dueDate(due)?.let { append(", na ").append(it.format(DateTimeFormatter.ofPattern("dd.MM"))) }
    }

    fun summary(o: Order): String = buildString {
        append(o.title.ifBlank { "(bez tytułu)" })
        due(o.due)?.let { append(" • termin ").append(it) }
        append(" • ").append(status(o))
    }

    /** v1.55: termin otwartego zamówienia w oknie połączenia: „📅 na 16.10 (za 2 dni)”, „⚠️ zaległe 3 dni (termin 11.10)”, „bez terminu”. second = zaległe. */
    fun dueStatus(due: String?, today: LocalDate = LocalDate.now()): Pair<String, Boolean> {
        val d = dueDate(due) ?: return "bez terminu" to false
        val dm = d.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM"))
        val n = java.time.temporal.ChronoUnit.DAYS.between(today, d)
        return when {
            n < 0 -> "⚠️ zaległe ${-n} ${if (n == -1L) "dzień" else "dni"} (termin $dm)" to true
            n == 0L -> "📅 na dziś ($dm)" to false
            n == 1L -> "📅 na jutro ($dm)" to false
            else -> "📅 na $dm (za $n dni)" to false
        }
    }
}
