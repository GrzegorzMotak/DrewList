package pl.motak.zamowienia.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** Zamówienie = zadanie Google Tasks. */
@androidx.compose.runtime.Immutable
@Entity(tableName = "orders", indices = [Index("remoteId"), Index("listId")])
data class Order(
    @PrimaryKey(autoGenerate = true) val localId: Long = 0,
    val remoteId: String? = null,
    val listId: String = "",
    val title: String = "",
    val notes: String = "",
    /** RFC3339, np. 2026-10-10T00:00:00.000Z (Google Tasks przechowuje tylko datę). */
    val due: String? = null,
    /** "needsAction" lub "completed" */
    val status: String = STATUS_OPEN,
    val remoteUpdated: String? = null,
    /** Data ukończenia z Google Tasks (RFC3339) lub lokalna chwila odhaczenia. */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val completedAt: String? = null,
    /** Chwila dodania (Instant ISO) – z linii "Dodano:" albo z pierwszego importu z Google. */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val createdAt: String? = null,
    /** Gwiazdka (priorytet) – w Google zapisywana jako linia "Gwiazdka: tak" w notatkach. */
    @androidx.room.ColumnInfo(defaultValue = "0") val starred: Boolean = false,
    /** Znormalizowane numery (ostatnie 9 cyfr) w postaci ",600123456,500111222," */
    val phones: String = "",
    val dirty: Boolean = false,
    val deleted: Boolean = false,
    val localUpdatedAt: Long = System.currentTimeMillis(),
) {
    val isCompleted: Boolean get() = status == STATUS_DONE

    companion object {
        const val STATUS_OPEN = "needsAction"
        const val STATUS_DONE = "completed"
    }
}
