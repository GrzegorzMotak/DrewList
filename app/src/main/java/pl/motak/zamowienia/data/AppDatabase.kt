package pl.motak.zamowienia.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [Order::class, Delivery::class, Vehicle::class, StockDeduction::class], version = 7, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun orders(): OrderDao
    abstract fun deliveries(): DeliveryDao
    abstract fun vehicles(): VehicleDao
    abstract fun stockDeductions(): StockDeductionDao

    companion object {
        /** v1 -> v2: kolumna completedAt (dane zachowane). */
        val MIGRATION_1_2 = object : androidx.room.migration.Migration(1, 2) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN completedAt TEXT DEFAULT NULL")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `deliveries` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`orderLocalId` INTEGER NOT NULL, `remoteId` TEXT, `title` TEXT NOT NULL, `mp` REAL NOT NULL, " +
                        "`length` TEXT NOT NULL, `pricePerMp` REAL, `amount` REAL NOT NULL, `completedDate` TEXT NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_orderLocalId` ON `deliveries` (`orderLocalId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_remoteId` ON `deliveries` (`remoteId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_deliveries_completedDate` ON `deliveries` (`completedDate`)")
            }
        }

        @Volatile private var instance: AppDatabase? = null
        /** v2 -> v3: kolumna createdAt (data dodania). */
        val MIGRATION_2_3 = object : androidx.room.migration.Migration(2, 3) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN createdAt TEXT DEFAULT NULL")
            }
        }

        /** v3 -> v4: kolumna starred (gwiazdka); odtwarzana z notatek. */
        val MIGRATION_3_4 = object : androidx.room.migration.Migration(3, 4) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE orders ADD COLUMN starred INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE orders SET starred = 1 WHERE lower(notes) LIKE '%gwiazdka:%tak%'")
            }
        }

        /** v4 -> v5: numer i adres klienta w statystykach (historia klienta, kopia danych). */
        val MIGRATION_4_5 = object : androidx.room.migration.Migration(4, 5) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE deliveries ADD COLUMN phones TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE deliveries ADD COLUMN address TEXT DEFAULT NULL")
                db.execSQL("UPDATE deliveries SET phones = COALESCE((SELECT o.phones FROM orders o WHERE o.localId = deliveries.orderLocalId), '')")
            }
        }

        /** v5 -> v6: tabela samochodów (przeglądy, tachograf, OC); istniejące dane bez zmian. */
        val MIGRATION_5_6 = object : androidx.room.migration.Migration(5, 6) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `vehicles` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`plate` TEXT NOT NULL, `inspection` TEXT, `tacho` TEXT, `oc` TEXT, `notes` TEXT NOT NULL)")
            }
        }

        /** v6 -> v7: księga odjęć magazynu (idempotentne odejmowanie palet). */
        val MIGRATION_6_7 = object : androidx.room.migration.Migration(6, 7) {
            override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `stock_deductions` (`orderKey` TEXT NOT NULL, `localId` INTEGER NOT NULL, " +
                        "`remoteId` TEXT, `stockKey` TEXT NOT NULL, `qty` REAL NOT NULL, `appliedAt` INTEGER NOT NULL, " +
                        "`baseline` INTEGER NOT NULL, PRIMARY KEY(`orderKey`))"
                )
            }
        }

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "zamowienia.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                .build().also { instance = it }
        }
    }
}
