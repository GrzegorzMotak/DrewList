package pl.motak.zamowienia.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/**
 * Zastosowane odjęcie wolnych palet dla jednego zamówienia (klucz synchro / lokalny).
 * Dzięki temu ponowne pobranie z Google nie odejmuje drugi raz.
 * Wpis bazowy ([baseline] = true) oznacza zamówienie otwarte w chwili „Ustaw stan”
 * — stan już je uwzględnia, więc nie odejmujemy go ponownie.
 */
@Entity(tableName = "stock_deductions")
data class StockDeduction(
    @PrimaryKey val orderKey: String,
    val localId: Long = 0,
    val remoteId: String? = null,
    val stockKey: String,
    val qty: Double,
    val appliedAt: Long,
    val baseline: Boolean = false,
)

@Dao
interface StockDeductionDao {
    @Query("SELECT * FROM stock_deductions")
    suspend fun all(): List<StockDeduction>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: StockDeduction)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(rows: List<StockDeduction>)

    @Query("DELETE FROM stock_deductions WHERE orderKey = :key")
    suspend fun deleteKey(key: String)

    @Query("DELETE FROM stock_deductions WHERE stockKey = :stockKey")
    suspend fun deleteStock(stockKey: String)

    @Query("DELETE FROM stock_deductions")
    suspend fun clear()
}
