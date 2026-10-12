package pl.motak.zamowienia.call

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import pl.motak.zamowienia.data.Prefs

/** Diagnostyka powiadomień na ekranie blokady (Ustawienia › Połączenia, Zgody, przewodnik). */
object LockDiag {
    data class Row(val title: String, val detail: String, val ok: Boolean)

    /** Czysta logika: czy ustawienia kanału pozwalają pokazać powiadomienie na ekranie blokady. null = OK. */
    fun channelProblem(importance: Int, lockscreenVisibility: Int): String? = when {
        importance == NotificationManager.IMPORTANCE_NONE -> "kanał jest wyłączony"
        importance < NotificationManager.IMPORTANCE_HIGH -> "ważność kanału jest za niska (${importanceLabel(importance)})"
        lockscreenVisibility == android.app.Notification.VISIBILITY_SECRET -> "kanał ukrywa powiadomienia na ekranie blokady"
        else -> null
    }

    fun importanceLabel(i: Int) = when (i) {
        NotificationManager.IMPORTANCE_NONE -> "wyłączona"
        NotificationManager.IMPORTANCE_MIN -> "minimalna"
        NotificationManager.IMPORTANCE_LOW -> "niska"
        NotificationManager.IMPORTANCE_DEFAULT -> "domyślna"
        NotificationManager.IMPORTANCE_HIGH -> "wysoka"
        else -> "najwyższa"
    }

    fun visibilityLabel(v: Int) = when (v) {
        android.app.Notification.VISIBILITY_PUBLIC -> "pełna treść"
        android.app.Notification.VISIBILITY_PRIVATE -> "ukryta treść"
        android.app.Notification.VISIBILITY_SECRET -> "ukryte"
        else -> "wg ustawień systemu"
    }

    fun status(ctx: Context): List<Row> {
        val prefs = Prefs(ctx)
        val rows = mutableListOf<Row>()
        val appOn = NotificationManagerCompat.from(ctx).areNotificationsEnabled()
        val permOk = Build.VERSION.SDK_INT < 33 || ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.POST_NOTIFICATIONS) == android.content.pm.PackageManager.PERMISSION_GRANTED
        rows += Row("Powiadomienia", if (appOn && permOk) "włączone" else "WYŁĄCZONE – bez tego nic się nie pokaże", appOn && permOk)
        if (Build.VERSION.SDK_INT >= 34) {
            val fsi = LockCall.canFullScreen(ctx)
            val need = prefs.lockDisplay == "fullscreen"
            rows += Row("Powiadomienia pełnoekranowe", if (fsi) "dozwolone" else if (need) "BRAK ZGODY – zamiast karty będzie powiadomienie" else "brak zgody (potrzebna tylko dla trybu „Pełny ekran”)", fsi || !need)
        }
        val ch = Notifications.lockChannel(ctx)
        if (ch == null) rows += Row("Kanał ekranu blokady", "brak kanału", false)
        else {
            val prob = channelProblem(ch.importance, ch.lockscreenVisibility)
            rows += Row("Kanał ekranu blokady", "ważność: ${importanceLabel(ch.importance)}, treść: ${visibilityLabel(ch.lockscreenVisibility)}" + (prob?.let { " – $it" } ?: ""), prob == null)
        }
        val bat = ctx.getSystemService(PowerManager::class.java)?.isIgnoringBatteryOptimizations(ctx.packageName) == true
        rows += Row("Bateria", if (bat) "bez ograniczeń" else "z ograniczeniami – Samsung może usypiać aplikację i połączenia nie zostaną wykryte", bat)
        val sel = prefs.simFilter
        val simOk = true
        rows += Row("Filtr kart SIM", if (sel.isEmpty()) "wszystkie karty" else "tylko wybrane karty (${sel.size}) – połączenia na innej karcie są pomijane", simOk)
        if (sel.isNotEmpty()) rows += Row("Karta nieustalona", if (prefs.simUnknownShow) "pokazuj" else "nie pokazuj", true)
        prefs.lastSimDiag.takeIf { it.isNotBlank() }?.let { rows += Row("Ostatnie połączenie", it, !it.contains("nieustalona")) }
        val mode = prefs.lockDisplay
        rows += Row("Tryb przy blokadzie", when (mode) { "fullscreen" -> "pełny ekran"; "off" -> "WYŁĄCZONY – nic się nie pokaże"; else -> "powiadomienie" }, mode != "off")
        val cd = prefs.callDisplay
        rows += Row("Wyświetlanie przy połączeniu", if (cd == "off") "WYŁĄCZONE – przy połączeniu nic się nie pokaże" else "włączone", cd != "off")
        return rows
    }

    /** Test: po [delayMs] wysyła powiadomienie na ekran blokady (czas na zablokowanie telefonu). */
    fun scheduleTest(ctx: Context, number: String, delayMs: Long = 5_000) {
        val app = ctx.applicationContext
        Handler(Looper.getMainLooper()).postDelayed({
            Notifications.showLockCall(app, number, emptyList(), null, "Test: Jan Kowalski", afterCall = false,
                fullScreen = Prefs(app).lockDisplay == "fullscreen" && LockCall.canFullScreen(app), test = true)
        }, delayMs)
    }
}
