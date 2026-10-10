package pl.motak.zamowienia.call

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.isPayLater

/** Informacja o dzwoniącym przy zablokowanym telefonie (powiadomienie / pełny ekran). */
object LockCall {
    const val MODE_NOTIFICATION = "notification"
    const val MODE_FULLSCREEN = "fullscreen"
    const val MODE_OFF = "off"

    /** Zablokowany ekran LUB wygaszony ekran – wtedy nakładka nie jest widoczna, więc pokazujemy powiadomienie. */
    fun isLocked(ctx: Context): Boolean =
        ctx.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true ||
            ctx.getSystemService(android.os.PowerManager::class.java)?.isInteractive == false

    /** Android 14+: zgoda „Powiadomienia pełnoekranowe” (USE_FULL_SCREEN_INTENT). Starsze – zawsze. */
    fun canFullScreen(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 34 || ctx.getSystemService(NotificationManager::class.java)?.canUseFullScreenIntent() == true

    /** Ekran systemowy do nadania zgody na pełny ekran. */
    fun fullScreenSettingsIntent(ctx: Context): Intent =
        if (Build.VERSION.SDK_INT >= 34)
            Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:${ctx.packageName}"))
        else lockNotificationSettingsIntent(ctx)

    /** Ustawienia powiadomień aplikacji (m.in. widoczność na ekranie blokady). */
    fun lockNotificationSettingsIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)

    /** Najważniejsze zamówienie do pokazania: pierwsze niezrealizowane, inaczej najnowsze. */
    fun mainOrder(orders: List<Order>): Order? = orders.firstOrNull { !it.isCompleted && !it.isCancelled } ?: orders.firstOrNull()

    /**
     * Pokazuje informację na ekranie blokady wg ustawienia. Zwraca true, gdy coś pokazano.
     * „Pełny ekran” bez zgody → powiadomienie.
     */
    fun present(ctx: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?, afterCall: Boolean): Boolean {
        val mode = pl.motak.zamowienia.data.Prefs(ctx).lockDisplay
        if (mode == MODE_OFF) return false
        val full = mode == MODE_FULLSCREEN && !afterCall && canFullScreen(ctx)
        Notifications.showLockCall(ctx, number, orders, history, CallOverlay.contactNameCached(number), afterCall, fullScreen = full)
        return true
    }

    /** Koniec rozmowy: usuń powiadomienie i zamknij kartę pełnoekranową. */
    fun dismiss(ctx: Context) {
        Notifications.cancelLockCall(ctx)
        LockCallActivity.finishCurrent()
    }
}
