package pl.motak.zamowienia

import android.app.Application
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
    }
}
