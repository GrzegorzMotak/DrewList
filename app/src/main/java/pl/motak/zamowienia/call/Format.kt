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
}
