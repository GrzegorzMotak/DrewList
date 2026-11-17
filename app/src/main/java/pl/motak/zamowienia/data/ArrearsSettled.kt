package pl.motak.zamowienia.data

import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Wirtualny wiersz na liście Zrealizowane: wpłata / rozliczenie zaległości
 * w dniu zapłaty (nie w dniu realizacji). Nie jest zadaniem Google i nie wchodzi do kas/mp/palet.
 */
data class ArrearsSettled(
    val orderId: Long,
    val paidOn: LocalDate,
    val realized: LocalDate,
    val amount: Double,
    val cash: Boolean,
    val who: String,
) {
    /** „gotówka” (saszetka) albo „biuro”. */
    val destLabel: String get() = if (cash) "gotówka" else "biuro"

    /** „Rozliczone zaległości: Jan Kowalski — 3 000 zł — gotówka”. */
    fun line(): String = "Rozliczone zaległości: $who — " + Settlement.fmtZl(amount) + " — " + destLabel

    /** „zam. z 12.11”. */
    fun orderDateLabel(): String = "zam. z " + realized.format(DM)

    companion object {
        private val DM = DateTimeFormatter.ofPattern("dd.MM")

        fun defaultWho(o: Order): String {
            PhoneUtils.fromColumn(o.phones).firstOrNull()?.let { return PhoneUtils.pretty(it) }
            NotesFields.address(o.notes)?.trim()?.takeIf { it.isNotBlank() }?.let {
                return if (it.length <= 24) it else it.take(23).trimEnd() + "…"
            }
            return o.title.trim().ifBlank { "(bez nazwy)" }
        }

        /** Data realizacji (linia „Zrealizowano:” albo znacznik Google) – bez zgadywania z terminu. */
        fun realizedDate(o: Order, zone: ZoneId = ZoneId.systemDefault()): LocalDate? =
            OrderGroups.completedAt(o, zone)

        /**
         * Wpłaty, które dają osobny wiersz: rata albo pozostała kwota po „Zapłacono”,
         * gdy data realizacji jest wcześniejsza niż dzień zapłaty.
         */
        fun list(
            orders: List<Order>,
            prices: Prices,
            zone: ZoneId = ZoneId.systemDefault(),
            nameOf: (Order) -> String = { defaultWho(it) },
        ): List<ArrearsSettled> {
            val out = mutableListOf<ArrearsSettled>()
            val seen = orders.filter { it.isCompleted && !it.deleted && !it.isCancelled }
                .distinctBy { it.remoteId ?: "local:${it.localId}" }
            for (o in seen) {
                val realized = realizedDate(o, zone) ?: continue
                val who = nameOf(o).ifBlank { defaultWho(o) }
                for (p in Installments.list(o.notes, zone)) {
                    val paidOn = p.at.atZone(zone).toLocalDate()
                    if (realized.isBefore(paidOn) && p.amount > 0.005) {
                        out += ArrearsSettled(o.localId, paidOn, realized, p.amount, p.cash, who)
                    }
                }
                if (!o.isPayLater) {
                    val paidOn = NotesFields.paidAt(o.notes, zone)?.atZone(zone)?.toLocalDate() ?: continue
                    if (!realized.isBefore(paidOn)) continue
                    val amount = Math.max(0.0, Math.round((Stats.amount(o, prices) - Installments.paid(o.notes)) * 100) / 100.0)
                    if (amount > 0.005) {
                        out += ArrearsSettled(o.localId, paidOn, realized, amount, !NotesFields.isOffice(o.notes), who)
                    }
                }
            }
            return out.sortedWith(compareBy({ it.paidOn }, { it.realized }, { it.orderId }, { it.amount }))
        }

        /** Jak zakres ekranu Zrealizowane: [days] dni wstecz od [today], null = bez limitu. */
        fun inWindow(entries: List<ArrearsSettled>, today: LocalDate, days: Int?): List<ArrearsSettled> {
            if (days == null) return entries
            val from = today.minusDays((days - 1).toLong())
            return entries.filter { !it.paidOn.isBefore(from) }
        }

        data class Day(
            val key: String,
            val title: String,
            val date: LocalDate?,
            val orders: List<Order>,
            val arrears: List<ArrearsSettled>,
        )

        /** Dokłada wirtualne wiersze do grup „Zrealizowane – …”; w razie potrzeby tworzy dzień tylko z wpłat. */
        fun mergeDays(
            groups: List<OrderGroup>,
            arrears: List<ArrearsSettled>,
            today: LocalDate,
        ): List<Day> {
            val byPaid = arrears.groupBy { it.paidOn }
            val used = mutableSetOf<LocalDate?>()
            val days = mutableListOf<Day>()
            for (g in groups) {
                if (!g.key.startsWith("done")) continue
                val date = parseDoneKey(g.key)
                used += date
                days += Day(g.key, g.title, date, g.orders, date?.let { byPaid[it] }.orEmpty())
            }
            for ((d, items) in byPaid) {
                if (d in used) continue
                days += Day("done$d", OrderGroups.doneTitle(d, today), d, emptyList(), items)
            }
            return days.sortedByDescending { it.date ?: LocalDate.MIN }
        }

        internal fun parseDoneKey(key: String): LocalDate? {
            if (key == "donenull") return null
            if (!key.startsWith("done")) return null
            return runCatching { LocalDate.parse(key.removePrefix("done")) }.getOrNull()
        }
    }
}
