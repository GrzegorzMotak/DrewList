package pl.motak.zamowienia.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Lokalny rejestr zrealizowanych dostaw (statystyki). NIGDY nie jest synchronizowany z Google
 * i nie jest usuwany, gdy zadanie zniknie z Google Tasks. Cena zapisana w chwili realizacji.
 */
@Entity(tableName = "deliveries", indices = [Index("orderLocalId"), Index("remoteId"), Index("completedDate")])
data class Delivery(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val orderLocalId: Long,
    val remoteId: String?,
    val title: String,
    val mp: Double,
    val length: String,
    val pricePerMp: Double?,
    val amount: Double,
    /** yyyy-MM-dd (czas lokalny) */
    val completedDate: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Dao
interface DeliveryDao {
    @Query("SELECT * FROM deliveries ORDER BY completedDate DESC")
    fun observeAll(): Flow<List<Delivery>>

    @Query("SELECT * FROM deliveries WHERE orderLocalId = :localId OR (:remoteId IS NOT NULL AND remoteId = :remoteId) LIMIT 1")
    suspend fun find(localId: Long, remoteId: String?): Delivery?

    @Insert suspend fun insert(d: Delivery): Long
    @Update suspend fun update(d: Delivery)
    @Query("DELETE FROM deliveries WHERE id = :id") suspend fun delete(id: Long)
}

class DeliveryLog(context: Context) {
    private val dao = AppDatabase.get(context).deliveries()
    private val prefs = Prefs(context)

    /** Wywoływane po każdej zmianie zamówienia (w aplikacji lub z synchronizacji). */
    suspend fun onOrderState(o: Order) {
        if (o.localId == 0L) return
        val existing = dao.find(o.localId, o.remoteId)
        if (o.isCompleted && !o.deleted && !o.isCancelled) {
            val mp = Stats.mp(o.title)
            if (existing == null) {
                val price = Prices.from(prefs).forTitle(o.title)
                dao.insert(
                    Delivery(
                        orderLocalId = o.localId, remoteId = o.remoteId, title = o.title, mp = mp,
                        length = TitleParts.parse(o.title).length, pricePerMp = price,
                        amount = mp * (price ?: 0.0), completedDate = completionDate(o).toString(),
                    )
                )
            } else if (existing.title != o.title || existing.remoteId != o.remoteId || existing.orderLocalId != o.localId) {
                // korekta ilości – cena i data realizacji zostają z chwili realizacji
                dao.update(
                    existing.copy(
                        orderLocalId = o.localId, remoteId = o.remoteId ?: existing.remoteId, title = o.title, mp = mp,
                        length = TitleParts.parse(o.title).length, amount = mp * (existing.pricePerMp ?: 0.0),
                    )
                )
            }
        } else if ((!o.isCompleted || o.isCancelled) && !o.deleted && existing != null) {
            dao.delete(existing.id) // cofnięto realizację albo rezygnacja – nie liczy się do statystyk
        }
    }

    companion object {
        fun completionDate(o: Order, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
            NotesFields.completed(o.notes, zone)?.atZone(zone)?.toLocalDate()
                ?: o.completedAt?.let { runCatching { Instant.parse(it).atZone(zone).toLocalDate() }.getOrNull() }
                ?: o.due?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }
                ?: LocalDate.now(zone)
    }
}
