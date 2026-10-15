package pl.motak.zamowienia

import android.app.ActivityManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.widget.Toast
import pl.motak.zamowienia.data.Prefs

/**
 * v1.61: „Wyłącz aplikację” – zatrzymuje wszystko w tle (ikonka, połączenia, synchronizacja, kopie, przypomnienia)
 * do ponownego otwarcia aplikacji.
 */
object AppControl {
    fun isPaused(ctx: Context) = Prefs(ctx).paused

    fun pause(ctx: Context) {
        val app = ctx.applicationContext
        Prefs(app).paused = true
        runCatching { pl.motak.zamowienia.call.BubbleService.stop(app) }
        runCatching { pl.motak.zamowienia.call.CallOverlay.hide(app) }
        runCatching { pl.motak.zamowienia.call.LockCall.dismiss(app) }
        runCatching { app.stopService(Intent(app, pl.motak.zamowienia.sync.MinuteSyncService::class.java)) }
        runCatching { androidx.work.WorkManager.getInstance(app).cancelAllWork() }
        runCatching { pl.motak.zamowienia.call.ReminderScheduler.cancelAll(app) }
        runCatching { app.getSystemService(NotificationManager::class.java).cancelAll() }
        runCatching { app.getSystemService(ActivityManager::class.java).appTasks.forEach { it.finishAndRemoveTask() } }
        pl.motak.zamowienia.diag.DiagLog.info("app", "Aplikacja wyłączona przez użytkownika")
    }

    /** Otwarcie aplikacji po wyłączeniu: przywróć pracę w tle. */
    fun resumeIfPaused(ctx: Context): Boolean {
        val app = ctx.applicationContext
        val p = Prefs(app)
        if (!p.paused) return false
        p.paused = false
        startBackground(app)
        Toast.makeText(app, "DrewList włączony", Toast.LENGTH_SHORT).show()
        pl.motak.zamowienia.diag.DiagLog.info("app", "Aplikacja włączona ponownie")
        return true
    }

    fun startBackground(app: Context) {
        val p = Prefs(app)
        runCatching { pl.motak.zamowienia.call.ReminderScheduler.run(app) }
        if (p.signedIn) runCatching { pl.motak.zamowienia.sync.SyncWorker.schedulePeriodic(app, replace = true) }
        runCatching { pl.motak.zamowienia.sync.MinuteSync.apply(app) }
        runCatching { pl.motak.zamowienia.backup.BackupWorker.schedule(app) }
        runCatching { pl.motak.zamowienia.call.BubbleService.ensure(app, unhide = true) }
    }
}

/** Akcja „Wyłącz aplikację” w powiadomieniu „DrewList działa”. */
class PauseReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { AppControl.pause(context) }
}
