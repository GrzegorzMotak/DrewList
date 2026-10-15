package pl.motak.zamowienia

import android.app.Application
import kotlinx.coroutines.launch
import pl.motak.zamowienia.call.Notifications
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.sync.SyncWorker

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        pl.motak.zamowienia.diag.DiagLog.init(this, BuildConfigCompat.versionName(this))
        Notifications.createChannels(this)
        pl.motak.zamowienia.call.ReminderScheduler.createChannel(this)
        val prefs = Prefs(this)
        val migrated = prefs.migrateSyncModeV16()
        pl.motak.zamowienia.sync.MinuteSync.install(this)
        if (!prefs.paused) { // v1.61: „Wyłącz aplikację” – nic w tle do ponownego otwarcia
            pl.motak.zamowienia.call.ReminderScheduler.run(this)
            if (prefs.signedIn) SyncWorker.schedulePeriodic(this, replace = migrated)
            pl.motak.zamowienia.backup.BackupWorker.schedule(this)
        }
        if (!prefs.getFlag("stats_dedupe_v110")) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + pl.motak.zamowienia.diag.DiagLog.handler).launch {
                val db = pl.motak.zamowienia.data.AppDatabase.get(this@App)
                val n = pl.motak.zamowienia.data.DeliveryLog(this@App).removeDuplicates(db.orders())
                pl.motak.zamowienia.diag.DiagLog.info("stats", "Usunięto duplikaty w rejestrze cen: $n")
                prefs.setFlag("stats_dedupe_v110")
            }
        }
        if (!prefs.clientDataBackfilled) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + pl.motak.zamowienia.diag.DiagLog.handler).launch {
                runCatching {
                    val db = pl.motak.zamowienia.data.AppDatabase.get(this@App)
                    pl.motak.zamowienia.data.DeliveryLog(this@App).backfillClientData(db.orders())
                    prefs.clientDataBackfilled = true
                }
            }
        }
    }
}

/** versionName bez BuildConfig (wyłączony w projekcie). */
object BuildConfigCompat {
    fun versionName(ctx: android.content.Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "?"
}
