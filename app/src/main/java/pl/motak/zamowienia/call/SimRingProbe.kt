package pl.motak.zamowienia.call

import android.annotation.SuppressLint
import android.content.Context
import android.os.Build
import android.telephony.PhoneStateListener
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import pl.motak.zamowienia.data.SimRing

/**
 * v1.51: karta połączenia z nasłuchu stanu KAŻDEJ karty osobno (TelephonyManager.createForSubscriptionId).
 * Po rejestracji system od razu zgłasza bieżący stan karty, więc karta w stanie „dzwoni” = karta tego połączenia.
 * Działa także, gdy rozgłoszenie PHONE_STATE (Samsung) nie zawiera numeru karty. Wymaga READ_PHONE_STATE.
 */
object SimRingProbe {
    @SuppressLint("MissingPermission")
    suspend fun ringingSub(ctx: Context, timeoutMs: Long = 800): Int? {
        if (!SimSupport.hasPermission(ctx)) return null
        val subs = runCatching { SimSupport.active(ctx).map { it.subscriptionId } }.getOrDefault(emptyList())
        if (subs.size < 2) return null
        val base = ctx.getSystemService(TelephonyManager::class.java) ?: return null
        val states = java.util.concurrent.ConcurrentHashMap<Int, Int>()
        val done = CompletableDeferred<Unit>()
        fun report(sub: Int, state: Int) {
            states[sub] = state
            if (SimRing.pick(states, subs.size) != null || states.size == subs.size) done.complete(Unit)
        }
        val cleanups = ArrayList<() -> Unit>()
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        for (sub in subs) runCatching {
            val tm = base.createForSubscriptionId(sub)
            if (Build.VERSION.SDK_INT >= 31) {
                val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
                    override fun onCallStateChanged(state: Int) = report(sub, state)
                }
                tm.registerTelephonyCallback(ctx.mainExecutor, cb)
                cleanups += { runCatching { tm.unregisterTelephonyCallback(cb) } }
            } else {
                main.post {
                    @Suppress("DEPRECATION")
                    val l = object : PhoneStateListener() {
                        @Deprecated("API < 31") override fun onCallStateChanged(state: Int, phoneNumber: String?) = report(sub, state)
                    }
                    @Suppress("DEPRECATION") tm.listen(l, PhoneStateListener.LISTEN_CALL_STATE)
                    @Suppress("DEPRECATION") cleanups += { runCatching { tm.listen(l, PhoneStateListener.LISTEN_NONE) } }
                }
            }
        }.onFailure { android.util.Log.w("SimRingProbe", "listen $sub", it) }
        withTimeoutOrNull(timeoutMs) { done.await() }
        main.post { cleanups.toList().forEach { it() } }
        return SimRing.pick(states, subs.size)
    }
}
