package pl.motak.zamowienia.call

import android.content.Context
import android.provider.Settings
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs

/** Wspólna logika dla CallScreeningService i odbiornika PHONE_STATE. */
object CallHandler {
    private const val TAG = "CallHandler"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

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
            present(ctx, rawNumber!!, orders, afterCall = false)
        }
    }

    fun onCallEnded(context: Context) {
        val ctx = context.applicationContext
        val prefs = Prefs(ctx)
        val number = prefs.lastCallNumber
        prefs.lastCallNumber = null
        scope.launch {
            CallOverlay.hide(ctx)
            if (number != null && prefs.showAfterCall &&
                System.currentTimeMillis() - prefs.lastCallShownAt < 3 * 60 * 60 * 1000L
            ) {
                val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(number) }
                present(ctx, number, orders, afterCall = true)
            }
        }
    }

    fun present(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean) {
        val prefs = Prefs(ctx)
        if (prefs.overlayEnabled && Settings.canDrawOverlays(ctx)) {
            try {
                CallOverlay.show(ctx, number, orders, afterCall)
                return
            } catch (e: Exception) {
                Log.w(TAG, "overlay failed", e)
            }
        }
        Notifications.showCallInfo(ctx, number, orders, afterCall)
    }
}
