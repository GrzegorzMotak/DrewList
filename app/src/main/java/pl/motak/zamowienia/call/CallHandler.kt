package pl.motak.zamowienia.call

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import pl.motak.zamowienia.sync.SyncRepository
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.ClientHistoryRepo
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs

/** Wspólna logika dla CallScreeningService i odbiornika PHONE_STATE. */
object CallHandler {
    private const val TAG = "CallHandler"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + pl.motak.zamowienia.diag.DiagLog.handler)

    fun onIncoming(context: Context, rawNumber: String?, source: String) {
        val ctx = context.applicationContext
        val n = PhoneUtils.normalize(rawNumber) ?: return
        val prefs = Prefs(ctx)
        val now = System.currentTimeMillis()
        // ten sam numer z dwóch źródeł (screening + PHONE_STATE) – pokaż raz
        if (PhoneUtils.normalize(prefs.lastCallNumber) == n && now - prefs.lastCallShownAt < 30_000 && CallOverlay.isShowing) return
        prefs.lastCallNumber = rawNumber
        prefs.lastCallShownAt = now
        Log.d(TAG, "incoming from $source")
        scope.launch {
            val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(rawNumber) }
            val history = withContext(Dispatchers.IO) {
                CallOverlay.resolveName(ctx, rawNumber!!)
                ClientHistoryRepo(ctx).forPhone(rawNumber)
            }
            present(ctx, rawNumber!!, orders, afterCall = false, history = history)
            // szybkie pobranie zmian (max 3 s) i odświeżenie, jeśli coś się zmieniło
            if (!prefs.signedIn) return@launch
            val fresh = withTimeoutOrNull(3_000) {
                withContext(Dispatchers.IO) {
                    runCatching { SyncRepository(ctx).sync(quick = true) }
                    OrderRepository(ctx).findByPhone(rawNumber)
                }
            } ?: return@launch
            val stillRinging = PhoneUtils.normalize(prefs.lastCallNumber) == n
            if (stillRinging && fresh != orders) {
                Log.d(TAG, "orders changed after quick sync – refresh")
                val h = withContext(Dispatchers.IO) { ClientHistoryRepo(ctx).forPhone(rawNumber) }
                present(ctx, rawNumber, fresh, afterCall = false, history = h)
            }
        }
    }

    fun onCallEnded(context: Context) {
        val ctx = context.applicationContext
        val prefs = Prefs(ctx)
        val number = prefs.lastCallNumber
        prefs.lastCallNumber = null
        scope.launch {
            CallOverlay.hide(ctx)
            LockCall.dismiss(ctx)
            if (number != null && prefs.showAfterCall &&
                System.currentTimeMillis() - prefs.lastCallShownAt < 3 * 60 * 60 * 1000L
            ) {
                val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(number) }
                val history = withContext(Dispatchers.IO) {
                    CallOverlay.resolveName(ctx, number)
                    ClientHistoryRepo(ctx).forPhone(number)
                }
                present(ctx, number, orders, afterCall = true, history = history)
            }
        }
    }

    /**
     * Wyświetlenie informacji wg ustawienia „Wyświetlanie przy połączeniu”.
     * [force] – test z Ustawień (pokazuje także przy „Wyłączone” / dla nieznanych numerów).
     */
    fun present(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, history: ClientHistory? = null, force: Boolean = false) {
        val prefs = Prefs(ctx)
        val mode = prefs.callDisplay
        if (!force) {
            if (mode == "off") return
            val unknown = orders.isEmpty() && (history == null || history.isEmpty)
            if (unknown && !prefs.showForUnknown) return
        }
        // zablokowany telefon: nakładka nie jest widoczna nad ekranem blokady → powiadomienie / pełny ekran;
        // nakładka i tak startuje (pokaże się po odblokowaniu w trakcie rozmowy)
        val locked = LockCall.isLocked(ctx)
        val lockShown = locked && LockCall.present(ctx, number, orders, history, afterCall)
        if (locked && afterCall && lockShown) return
        if (mode == "notification" && lockShown) return
        if (mode != "notification" && Settings.canDrawOverlays(ctx)) {
            try {
                CallOverlay.show(ctx, number, orders, afterCall, history, modeOverride = if (mode == "off") CallOverlay.MODE_SHEET else null)
                return
            } catch (e: Exception) {
                Log.w(TAG, "overlay failed", e)
            }
        }
        Notifications.showCallInfo(ctx, number, orders, afterCall, CallOverlay.contactNameCached(number))
    }
}
