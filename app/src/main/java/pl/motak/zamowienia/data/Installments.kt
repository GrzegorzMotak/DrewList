package pl.motak.zamowienia.data

import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * v1.67: spłata zaległości w ratach. Każda wpłata to ukryta linia w notatkach zadania Google:
 *   Wpłata: 04.11.2026 15:30 | 200 zł | saszetka | notatka
 *   (albo „biuro” – nie wchodzi do gotówki). Parser: „gotówka”/„saszetka” = cash; „biuro”/„inne”/…
 */
object Installments {
    data class Payment(val at: Instant, val amount: Double, val cash: Boolean, val note: String = "")

    private val line = Regex("""^\s*wpłata\s*:\s*(.*)$""", RegexOption.IGNORE_CASE)
    private val fmt = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")
    private val dayFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")

    fun isLine(l: String): Boolean = line.matches(l)

    fun parseLine(l: String, zone: ZoneId = ZoneId.systemDefault()): Payment? {
        val body = line.matchEntire(l)?.groupValues?.get(1) ?: return null
        val parts = body.split('|', ';').map { it.trim() }
        if (parts.size < 2) return null
        val at = runCatching { LocalDateTime.parse(parts[0], fmt).atZone(zone).toInstant() }.getOrNull()
            ?: runCatching { java.time.LocalDate.parse(parts[0], dayFmt).atStartOfDay(zone).toInstant() }.getOrNull()
            ?: return null
        val amount = parts[1].lowercase().replace("zł", "").replace(Regex("[\\s\\u00a0\\u202f]"), "").replace(',', '.').toDoubleOrNull()
            ?.takeIf { it > 0 } ?: return null
        val kind = parts.getOrNull(2)?.lowercase().orEmpty()
        val cash = !(kind.startsWith("inne") || kind.startsWith("przelew") || kind.startsWith("biuro") || kind.startsWith("karta") || kind.startsWith("w biur"))
        return Payment(at, amount, cash, parts.drop(3).joinToString(" | ").trim())
    }

    fun list(notes: String?, zone: ZoneId = ZoneId.systemDefault()): List<Payment> =
        notes.orEmpty().lineSequence().mapNotNull { parseLine(it, zone) }.sortedBy { it.at }.toList()

    fun paid(notes: String?): Double = Math.round(list(notes).sumOf { it.amount } * 100) / 100.0

    fun remaining(total: Double, notes: String?): Double = Math.max(0.0, Math.round((total - paid(notes)) * 100) / 100.0)

    fun format(p: Payment, zone: ZoneId = ZoneId.systemDefault()): String {
        val amt = Stats.fmtNum(p.amount).replace(Regex("[\\s\\u00a0\\u202f]"), "")
        val note = p.note.replace(Regex("\\s*[\\r\\n|;]+\\s*"), " ").trim()
        return "Wpłata: " + p.at.atZone(zone).format(fmt) + " | " + amt + " zł | " + (if (p.cash) "saszetka" else "biuro") +
            (if (note.isNotEmpty()) " | $note" else "")
    }

    /** Dopisuje wpłatę; gdy suma ≥ kwota zamówienia – oznacza jako zapłacone („Zapłacono:” zamiast „Płatność: później”). */
    fun add(notes: String, total: Double, p: Payment, zone: ZoneId = ZoneId.systemDefault()): String {
        val withLine = notes.trimEnd() + (if (notes.isBlank()) "" else "\n") + format(p, zone)
        return if (total > 0 && paid(withLine) + 0.005 >= total && NotesFields.isPayLater(withLine))
            NotesFields.applyPay(withLine, withLine, false) else withLine
    }

    /** „Zapłacono 300 zł z 1 000 zł, zostało 700 zł”. */
    fun summary(total: Double, notes: String?): String? {
        val p = paid(notes); if (p <= 0) return null
        return "Zapłacono " + Settlement.fmtZl(p) + " z " + Settlement.fmtZl(total) + ", zostało " + Settlement.fmtZl(remaining(total, notes))
    }

    fun historyLine(p: Payment, zone: ZoneId = ZoneId.systemDefault()): String =
        p.at.atZone(zone).format(fmt) + " – " + Settlement.fmtZl(p.amount) + (if (p.cash) " (saszetka)" else " (biuro)") + (if (p.note.isNotBlank()) " – " + p.note else "")
}
