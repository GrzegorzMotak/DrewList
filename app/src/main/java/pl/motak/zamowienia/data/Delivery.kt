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
    /** Numery klienta (",600123456,") – historia klienta przetrwa usunięcie zadania w Google. */
    @androidx.room.ColumnInfo(defaultValue = "''") val phones: String = "",
    /** Adres z zamówienia (podpowiedź dla stałego klienta). */
    @androidx.room.ColumnInfo(defaultValue = "NULL") val address: String? = null,
)

@Dao
interface DeliveryDao {
    @Query("SELECT * FROM deliveries ORDER BY completedDate DESC")
    fun observeAll(): Flow<List<Delivery>>

    @Query("SELECT * FROM deliveries WHERE orderLocalId = :localId OR (:remoteId IS NOT NULL AND remoteId = :remoteId) LIMIT 1")
    suspend fun find(localId: Long, remoteId: String?): Delivery?

    @Query("SELECT * FROM deliveries WHERE phones LIKE '%,' || :phone9 || ',%' ORDER BY completedDate DESC")
    suspend fun byPhone(phone9: String): List<Delivery>

    @Query("SELECT * FROM deliveries ORDER BY completedDate DESC")
    suspend fun all(): List<Delivery>

    @Query("SELECT * FROM deliveries WHERE address IS NULL OR phones = ''")
    suspend fun missingClientData(): List<Delivery>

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
                val prices = Prices.from(prefs)
                val price = prices.forTitle(o.title)
                dao.insert(
                    Delivery(
                        orderLocalId = o.localId, remoteId = o.remoteId, title = o.title, mp = mp,
                        length = TitleParts.parse(o.title).length, pricePerMp = price,
                        amount = if (NotesFields.isOffice(o.notes)) 0.0 else Stats.amount(o, prices), completedDate = completionDate(o).toString(),
                        phones = o.phones, address = NotesFields.address(o.notes),
                    )
                )
            } else if (existing.title != o.title || existing.remoteId != o.remoteId || existing.orderLocalId != o.localId ||
                existing.phones != o.phones || existing.address != NotesFields.address(o.notes)) {
                // korekta ilości – cena i data realizacji zostają z chwili realizacji
                dao.update(
                    existing.copy(
                        orderLocalId = o.localId, remoteId = o.remoteId ?: existing.remoteId, title = o.title, mp = mp,
                        length = TitleParts.parse(o.title).length, amount = mp * (existing.pricePerMp ?: 0.0),
                        phones = o.phones.ifBlank { existing.phones }, address = NotesFields.address(o.notes) ?: existing.address,
                    )
                )
            }
        } else if ((!o.isCompleted || o.isCancelled) && !o.deleted && existing != null) {
            dao.delete(existing.id) // cofnięto realizację albo rezygnacja – nie liczy się do statystyk
        }
    }

    /**
     * Jednorazowo (v1.10): usuwa duplikaty w rejestrze – wpisy bez id zadania Google, których zamówienie
     * już nie istnieje, a jest drugi wpis z tym samym tytułem, datą i numerem (powstawały po ponownym imporcie).
     * Zwraca liczbę usuniętych.
     */
    suspend fun removeDuplicates(orders: OrderDao): Int {
        val all = dao.all()
        var removed = 0
        val groups = all.groupBy { Triple(it.title.trim().lowercase(), it.completedDate, it.phones) }
        for ((_, list) in groups) {
            if (list.size < 2) continue
            val keep = list.firstOrNull { it.remoteId != null } ?: list.maxBy { it.id }
            for (d in list) {
                if (d.id == keep.id) continue
                val orphan = d.remoteId == null && orders.byId(d.orderLocalId) == null
                val sameTask = d.remoteId != null && d.remoteId == keep.remoteId
                if (orphan || sameTask) { dao.delete(d.id); removed++ }
            }
        }
        return removed
    }

    /** Jednorazowo (v1.8): uzupełnia numer i adres w starych wpisach statystyk z zamówień w bazie. */
    suspend fun backfillClientData(orders: OrderDao) {
        for (d in dao.missingClientData()) {
            val o = orders.byId(d.orderLocalId) ?: d.remoteId?.let { orders.byRemoteId(it) } ?: continue
            val upd = d.copy(phones = d.phones.ifBlank { o.phones }, address = d.address ?: NotesFields.address(o.notes))
            if (upd != d) dao.update(upd)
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
