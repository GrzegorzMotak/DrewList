package pl.motak.zamowienia

import android.app.Application
import kotlinx.coroutines.launch
import pl.motak.zamowienia.call.Notifications
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.sync.SyncWorker

class App : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        val prefs = Prefs(this)
        val migrated = prefs.migrateSyncModeV16()
        if (prefs.signedIn) SyncWorker.schedulePeriodic(this, replace = migrated)
        pl.motak.zamowienia.sync.MinuteSync.install(this)
        pl.motak.zamowienia.backup.BackupWorker.schedule(this)
        if (!prefs.clientDataBackfilled) {
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    val db = pl.motak.zamowienia.data.AppDatabase.get(this@App)
                    pl.motak.zamowienia.data.DeliveryLog(this@App).backfillClientData(db.orders())
                    prefs.clientDataBackfilled = true
                }
            }
        }
    }
}
