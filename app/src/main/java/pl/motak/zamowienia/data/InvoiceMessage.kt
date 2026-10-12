package pl.motak.zamowienia.data

import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** Wiadomość „Wyślij fakturę” do sekretarki (WhatsApp). */
object InvoiceMessage {
    /** Numer w formacie międzynarodowym bez „+”: 9 cyfr → prefiks 48; „00” / „+” usuwane. Pusty / za krótki = null. */
    fun waNumber(raw: String?): String? {
        var d = raw.orEmpty().trim().let { if (it.startsWith("00")) it.drop(2) else it }.filter { it.isDigit() }
        if (d.length == 9) d = "48$d"
        return d.takeIf { it.length >= 10 }
    }

    fun text(title: String, goods: Double?, delivery: Double?, doc: DocInfo?, address: String?, date: LocalDate?): String {
        val sb = StringBuilder("Faktura:\n").append(title.trim().ifBlank { "(bez tytułu)" })
        if (goods != null && goods > 0) {
            sb.append("\nKwota: ").append(Settlement.fmtZl(goods))
            if (delivery != null && delivery > 0) sb.append(" (+dostawa ").append(Settlement.fmtZl(delivery)).append(")")
        } else if (delivery != null && delivery > 0) sb.append("\nDostawa: ").append(Settlement.fmtZl(delivery))
        doc?.firma?.trim()?.takeIf { it.isNotEmpty() }?.let { sb.append("\nFirma: ").append(it) }
        doc?.nip?.takeIf { it.isNotEmpty() }?.let { sb.append("\nNIP: ").append(Nip.format(it)) }
        address?.trim()?.takeIf { it.isNotEmpty() }?.let { sb.append("\nAdres: ").append(it) }
        date?.let { sb.append("\nData: ").append(it.format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))) }
        return sb.toString()
    }

    /** Z zamówienia: kwota towaru (bez dostawy), dostawa, dokument, adres, data realizacji albo termin. */
    fun forOrder(o: Order, prices: Prices, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val goods = Stats.goodsAmount(o, prices).takeIf { it > 0 }
        val date = if (o.isCompleted) Settlement.doneInstant(o, zone)?.atZone(zone)?.toLocalDate()
            else o.due?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
        return text(o.title, goods, NotesFields.delivery(o.notes), NotesFields.doc(o.notes), NotesFields.address(o.notes), date ?: LocalDate.now())
    }

    fun isInvoice(o: Order): Boolean = NotesFields.doc(o.notes)?.kind == DocKind.INVOICE
}
