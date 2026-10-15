package pl.motak.zamowienia.sync

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.R
import pl.motak.zamowienia.auth.NotSignedInException
import pl.motak.zamowienia.data.Prefs

/**
 * Synchronizacja:
 *  - aplikacja na ekranie (każdy tryb): synchronizacja przy otwarciu/powrocie i pętla co 60 s,
 *  - w tle "Adaptacyjnie": WorkManager co 15 min (+ natychmiastowe wysłanie zmian, przy połączeniu szybkie pobranie),
 *  - w tle "Co 1 min (tryb trasy)": usługa pierwszoplanowa (dataSync) z cichym powiadomieniem.
 * WorkManager działa zawsze jako zabezpieczenie (limit dataSync na Androidzie 15, restart telefonu).
 */
object MinuteSync {
    private const val TAG = "MinuteSync"
    const val INTERVAL = 1
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + pl.motak.zamowienia.diag.DiagLog.handler)
    private var fgLoop: Job? = null

    fun isMinuteMode(ctx: Context): Boolean {
        val p = Prefs(ctx)
        return p.signedIn && p.syncIntervalMinutes == INTERVAL
    }

    /** Wywołać po zmianie interwału / logowaniu / wylogowaniu. */
    fun apply(ctx: Context) {
        val app = ctx.applicationContext
        if (Prefs(app).paused) { app.stopService(Intent(app, MinuteSyncService::class.java)); stopForegroundLoop(); return }
        if (Prefs(app).signedIn) SyncWorker.schedulePeriodic(app, replace = true)
        val visible = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
        if (Prefs(app).signedIn && visible) startForegroundLoop(app) else stopForegroundLoop()
        if (isMinuteMode(app)) {
            startService(app)
        } else {
            app.stopService(Intent(app, MinuteSyncService::class.java))
        }
    }

    /** Rejestracja obserwatora cyklu życia procesu (w Application.onCreate). */
    fun install(ctx: Context) {
        val app = ctx.applicationContext
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (!Prefs(app).signedIn || Prefs(app).paused) return
                startForegroundLoop(app) // synchronizacja od razu po otwarciu + co 60 s
                if (isMinuteMode(app)) startService(app) // start dozwolony, bo aplikacja jest widoczna
            }
            override fun onStop(owner: LifecycleOwner) = stopForegroundLoop()
        })
    }

    private fun startService(app: Context) {
        try {
            app.startForegroundService(Intent(app, MinuteSyncService::class.java))
        } catch (e: Exception) {
            // np. ForegroundServiceStartNotAllowedException – zostaje WorkManager co 15 min
            Log.w(TAG, "cannot start FGS", e)
        }
    }

    private fun startForegroundLoop(app: Context) {
        if (fgLoop?.isActive == true) return
        fgLoop = scope.launch { loop(app, firstAfterMs = 10_000L) { Prefs(app).signedIn } }
    }

    private fun stopForegroundLoop() {
        fgLoop?.cancel()
        fgLoop = null
    }

    fun hasNetwork(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Wspólna pętla: co 60 s, przy błędach wydłuża przerwę (do 15 min). */
    suspend fun loop(app: Context, firstAfterMs: Long = 50_000L, shouldRun: () -> Boolean) {
        var backoff = 60_000L
        var minGap = firstAfterMs
        while (kotlin.coroutines.coroutineContext.isActive && shouldRun()) {
            val prefs = Prefs(app)
            val sinceLast = System.currentTimeMillis() - prefs.lastSync
            if (!hasNetwork(app)) {
                delay(60_000L)
                continue
            }
            if (sinceLast >= minGap) {
                try {
                    SyncRepository(app).sync()
                    backoff = 60_000L
                } catch (e: NotSignedInException) {
                    return
                } catch (e: Exception) {
                    backoff = (backoff * 2).coerceAtMost(15 * 60_000L)
                    Log.w(TAG, "sync error, backoff ${backoff / 1000}s", e)
                }
            }
            minGap = 50_000L
            delay(backoff)
        }
    }

    fun ensureChannel(ctx: Context) {
        ctx.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(MinuteSyncService.CHANNEL, ctx.getString(pl.motak.zamowienia.R.string.app_name) + ": synchronizacja w tle", NotificationManager.IMPORTANCE_MIN).apply {
                description = "Stałe powiadomienie trybu synchronizacji co minutę"
                setShowBadge(false)
            }
        )
    }
}

class MinuteSyncService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + pl.motak.zamowienia.diag.DiagLog.handler)
    private var loop: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            // "Wyłącz" z powiadomienia: wróć do 15 min
            Prefs(this).syncIntervalMinutes = 15
            MinuteSync.apply(this)
            stopSelfSafely()
            return START_NOT_STICKY
        }
        if (Prefs(this).paused) { stopSelfSafely(); return START_NOT_STICKY }
        try {
            ServiceCompat.startForeground(
                this, NOTIF_ID, notification(),
                if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
            )
        } catch (e: Exception) {
            Log.w("MinuteSyncService", "startForeground failed", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!MinuteSync.isMinuteMode(this)) { stopSelfSafely(); return START_NOT_STICKY }
        if (loop?.isActive != true) {
            loop = scope.launch {
                MinuteSync.loop(applicationContext) { MinuteSync.isMinuteMode(applicationContext) }
                stopSelfSafely()
            }
        }
        return START_STICKY
    }

    /** Android 15: limit 6 h/dobę dla dataSync – kończymy, zostaje WorkManager co 15 min. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        Log.w("MinuteSyncService", "dataSync time limit reached – fallback to WorkManager")
        stopSelfSafely()
    }

    @Deprecated("Deprecated in Java")
    override fun onTimeout(startId: Int) {
        stopSelfSafely()
    }

    private fun stopSelfSafely() {
        loop?.cancel()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun notification(): Notification {
        MinuteSync.ensureChannel(this)
        val open = PendingIntent.getActivity(
            this, 10, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        val stop = PendingIntent.getService(
            this, 11, Intent(this, MinuteSyncService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Synchronizacja co minutę")
            .setContentText("Zamówienia są odświeżane z Google Tasks")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(open)
            .addAction(0, "Wyłącz", stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val CHANNEL = "sync_minute"
        const val NOTIF_ID = 2001
        const val ACTION_STOP = "pl.motak.zamowienia.STOP_MINUTE_SYNC"
    }
}
