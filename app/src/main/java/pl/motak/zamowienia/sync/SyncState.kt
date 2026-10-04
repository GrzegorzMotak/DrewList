package pl.motak.zamowienia.sync

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Stan synchronizacji przyrostowej (osobny plik preferencji, żeby nie odświeżać UI):
 *  - kursor na listę = najnowszy czas `updated` z serwera (nie zegar telefonu),
 *  - czas ostatniej pełnej synchronizacji.
 */
class SyncState(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("sync_state", Context.MODE_PRIVATE)

    fun cursor(listId: String): Instant? =
        sp.getString("cursor_$listId", null)?.let { runCatching { Instant.parse(it) }.getOrNull() }

    fun setCursor(listId: String, t: Instant) = sp.edit().putString("cursor_$listId", t.toString()).apply()

    var lastFull: Long
        get() = sp.getLong("last_full", 0)
        set(v) = sp.edit().putLong("last_full", v).apply()

    /** Wymusza pełną synchronizację przy następnym razie (logowanie, zmiana list). */
    fun reset() = sp.edit().clear().apply()

    fun resetList(listId: String) = sp.edit().remove("cursor_$listId").apply()

    companion object {
        /** Zapas czasu przy updatedMin (opóźnienia serwera / równoległe zmiany). */
        const val OVERLAP_MS = 3 * 60_000L

        /** Pełna co dobę: po 24 h albo pierwsza po 03:00 danego dnia. */
        fun fullDue(lastFull: Long, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()): Boolean {
            if (lastFull <= 0) return true
            if (now - lastFull >= 24 * 3600_000L) return true
            val today3 = LocalDate.now(zone).atTime(LocalTime.of(3, 0)).atZone(zone).toInstant().toEpochMilli()
            return now >= today3 && lastFull < today3
        }

        /** Kursor do zapytania: zapisany minus zapas. */
        fun updatedMin(cursor: Instant): String = cursor.minusMillis(OVERLAP_MS).toString()
    }
}
