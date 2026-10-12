package pl.motak.zamowienia.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CallLog
import java.time.LocalDate
import java.time.ZoneId

/** Wpis z dziennika połączeń. */
data class CallEntry(val number: String, val type: Type, val atMs: Long, val name: String? = null, val accountId: String? = null, val sim: String? = null) {
    enum class Type { INCOMING, OUTGOING, MISSED }
}

/** Numer po zgrupowaniu: ile razy dzwonił, ostatnie połączenie i status zamówień. */
data class CallRow(
    val number: String, val name: String?, val count: Int, val last: CallEntry, val status: Status, val openOrders: List<Order>,
) {
    enum class Status { OPEN, HISTORY, NONE }
}

object CallsToday {
    fun hasPermission(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED

    /** Połączenia z danego dnia (najnowsze pierwsze) z dziennika systemowego. */
    fun read(ctx: Context, day: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CallEntry> {
        if (!hasPermission(ctx)) return emptyList()
        val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val out = mutableListOf<CallEntry>()
        runCatching {
            ctx.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.TYPE, CallLog.Calls.DATE, CallLog.Calls.CACHED_NAME, CallLog.Calls.PHONE_ACCOUNT_ID),
                "${CallLog.Calls.DATE} >= ? AND ${CallLog.Calls.DATE} < ?", arrayOf("$from", "$to"), "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val num = c.getString(0)?.takeIf { it.isNotBlank() } ?: continue
                    val type = when (c.getInt(1)) {
                        CallLog.Calls.INCOMING_TYPE -> CallEntry.Type.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallEntry.Type.OUTGOING
                        CallLog.Calls.MISSED_TYPE, CallLog.Calls.REJECTED_TYPE, CallLog.Calls.BLOCKED_TYPE -> CallEntry.Type.MISSED
                        else -> continue
                    }
                    out += CallEntry(num, type, c.getLong(2), c.getString(3)?.takeIf { it.isNotBlank() }, c.getString(4))
                }
            }
        }
        return out
    }

    /** Czy zamówienie ma dany (znormalizowany) numer – także drugi numer z kolumny phones. */
    fun hasNumber(o: Order, norm: String): Boolean =
        PhoneUtils.fromColumn(o.phones).any { PhoneUtils.normalize(it) == norm }

    /**
     * Grupuje połączenia po znormalizowanym numerze (liczba połączeń, ostatnie) i ustala status:
     * OPEN – jest otwarte zamówienie, HISTORY – tylko zrealizowane, NONE – brak. Numery bez cyfr (prywatne) pomija.
     */
    fun group(calls: List<CallEntry>, orders: List<Order>): List<CallRow> {
        val live = orders.filter { !it.deleted && !it.isCancelled }
        return calls.mapNotNull { c -> PhoneUtils.normalize(c.number)?.let { it to c } }
            .groupBy({ it.first }, { it.second })
            .map { (norm, cs) ->
                val last = cs.maxBy { it.atMs }
                val mine = live.filter { hasNumber(it, norm) }
                val open = mine.filter { !it.isCompleted }
                CallRow(
                    number = norm, name = cs.firstNotNullOfOrNull { it.name }, count = cs.size, last = last,
                    status = when { open.isNotEmpty() -> CallRow.Status.OPEN; mine.isNotEmpty() -> CallRow.Status.HISTORY; else -> CallRow.Status.NONE },
                    openOrders = open,
                )
            }
            .sortedByDescending { it.last.atMs }
    }

    /** Podpowiedź z ostatniego zamówienia: (asortyment, długość) do automatycznego wypełnienia formularza. */
    fun prefillFrom(title: String, assortment: Assortment): Pair<Assortment, String> =
        assortment to OrderTitle.parse(title, assortment).length
}
