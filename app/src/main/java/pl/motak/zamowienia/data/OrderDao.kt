package pl.motak.zamowienia.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface OrderDao {
    @Query("SELECT * FROM orders WHERE deleted = 0 ORDER BY CASE WHEN starred = 1 AND status = 'needsAction' THEN 0 ELSE 1 END, status ASC, CASE WHEN due IS NULL THEN 1 ELSE 0 END, due ASC, localUpdatedAt DESC")
    fun observeAll(): Flow<List<Order>>

    /** Główna lista: tylko do realizacji (zrealizowane mają osobny ekran). */
    @Query("SELECT * FROM orders WHERE deleted = 0 AND status = 'needsAction' ORDER BY CASE WHEN starred = 1 THEN 0 ELSE 1 END, CASE WHEN due IS NULL THEN 1 ELSE 0 END, due ASC, localUpdatedAt DESC")
    fun observeOpen(): Flow<List<Order>>

    @Query("SELECT * FROM orders WHERE localId = :id")
    suspend fun byId(id: Long): Order?

    @Query("SELECT * FROM orders WHERE remoteId = :remoteId LIMIT 1")
    suspend fun byRemoteId(remoteId: String): Order?

    @Query("SELECT * FROM orders WHERE deleted = 0 AND phones LIKE '%,' || :phone9 || ',%' ORDER BY status ASC, due ASC")
    suspend fun byPhone(phone9: String): List<Order>

    @Query("SELECT * FROM orders WHERE deleted = 0")
    suspend fun all(): List<Order>

    /** Zrealizowane od :since (ISO, UTC); null = wszystkie. Najnowsze najpierw. */
    @Query("SELECT * FROM orders WHERE deleted = 0 AND status = 'completed' AND (:since IS NULL OR completedAt >= :since) ORDER BY completedAt DESC")
    fun observeDone(since: String?): Flow<List<Order>>

    @Query("SELECT COUNT(*) FROM orders WHERE deleted = 0 AND status = 'completed' AND (:since IS NULL OR completedAt >= :since)")
    fun countDone(since: String?): Flow<Int>

    @Query("SELECT * FROM orders WHERE deleted = 0 AND status = 'completed' AND notes LIKE '%później%' ORDER BY completedAt DESC")
    fun observeUnpaidCandidates(): Flow<List<Order>>

    /** Zrealizowane z linią wpłaty albo „Zapłacono:” – źródło wirtualnych wierszy zaległości (także starszych niż zakres dat realizacji). */
    @Query("SELECT * FROM orders WHERE deleted = 0 AND status = 'completed' AND (notes LIKE '%Wpłata:%' OR notes LIKE '%wpłata:%' OR notes LIKE '%Zapłacono:%') ORDER BY completedAt DESC")
    fun observePaidNotes(): Flow<List<Order>>

    @Query("SELECT * FROM orders WHERE dirty = 1")
    suspend fun dirty(): List<Order>

    @Query("SELECT * FROM orders WHERE listId = :listId AND remoteId IS NOT NULL")
    suspend fun syncedInList(listId: String): List<Order>

    @Query("DELETE FROM orders WHERE dirty = 0 AND listId NOT IN (:listIds)")
    suspend fun deleteNotInLists(listIds: List<String>)

    @Insert
    suspend fun insert(order: Order): Long

    @Update
    suspend fun update(order: Order)

    @Delete
    suspend fun delete(order: Order)

    @Query("DELETE FROM orders")
    suspend fun clear()
}
