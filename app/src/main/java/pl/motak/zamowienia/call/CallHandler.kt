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

    // ---- sesja połączenia: jedno okno na rozmowę (v1.16)
    private val lock = Any()
    private var sessionNumber: String? = null
    private var sessionAt = 0L
    private var shownInSession = false
    @Volatile private var blockedNumber: String? = null
    @Volatile private var blockedAt = 0L
    private var unlockReceiver: android.content.BroadcastReceiver? = null

    fun onIncoming(context: Context, rawNumber: String?, source: String, subId: Int? = null, slot: Int? = null) {
        val ctx = context.applicationContext
        val n = PhoneUtils.normalize(rawNumber) ?: return
        val prefs = Prefs(ctx)
        val now = System.currentTimeMillis()
        // filtr kart SIM: połączenie na niewybranej karcie – żadnego okna, powiadomienia ani karty blokady
        if (!SimSupport.allowed(ctx, subId, slot)) {
            Log.d(TAG, "ignored: call on a SIM not selected (sub=$subId slot=$slot, $source)")
            val hadSession = synchronized(lock) { val h = sessionNumber == n; if (h) { sessionNumber = null; shownInSession = false }; h }
            blockedNumber = n; blockedAt = now
            if (hadSession) { // pierwsze źródło nie znało karty i już pokazało okno – schowaj je
                prefs.lastCallNumber = null
                scope.launch { CallOverlay.hide(ctx); LockCall.dismiss(ctx); Notifications.cancelLockCall(ctx) }
            }
            return
        }
        // to samo połączenie już odrzucone przez filtr (drugie źródło nie zna karty)
        if (subId != null || slot != null) blockedNumber = null // karta znana i dozwolona – to nowe połączenie
        if (blockedNumber == n && now - blockedAt < 10 * 60_000L) { Log.d(TAG, "ignored: blocked by SIM filter ($source)"); return }
        // Ten sam numer z dwóch źródeł (screening + PHONE_STATE) albo kolejne zmiany stanu (dzwoni → odebrane):
        // sesję rejestrujemy SYNCHRONICZNIE, zanim ruszy ładowanie danych – wcześniej sprawdzano dopiero
        // CallOverlay.isShowing, które jest prawdą dopiero po zapytaniach do bazy, więc oba źródła tworzyły okno.
        synchronized(lock) {
            if (sessionNumber == n && now - sessionAt < 10 * 60_000L) { Log.d(TAG, "duplicate from $source ignored"); return }
            sessionNumber = n; sessionAt = now; shownInSession = false
        }
        CallOverlay.userClosed = false
        prefs.lastCallNumber = rawNumber
        prefs.lastCallShownAt = now
        Log.d(TAG, "incoming from $source")
        scope.launch {
            val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(rawNumber) }
            val history = withContext(Dispatchers.IO) {
                CallOverlay.resolveName(ctx, rawNumber!!)
                ClientHistoryRepo(ctx).forPhone(rawNumber)
            }
            if (!sessionActive(n)) return@launch
            present(ctx, rawNumber!!, orders, afterCall = false, history = history)
            // szybkie pobranie zmian (max 3 s) i odświeżenie, jeśli coś się zmieniło
            if (!prefs.signedIn) return@launch
            val fresh = withTimeoutOrNull(3_000) {
                withContext(Dispatchers.IO) {
                    runCatching { SyncRepository(ctx).sync(quick = true) }
                    OrderRepository(ctx).findByPhone(rawNumber)
                }
            } ?: return@launch
            // nie nadpisuj okna, które użytkownik zamknął albo właśnie wypełnia
            if (sessionActive(n) && fresh != orders && !CallOverlay.userClosed && !CallOverlay.editing) {
                Log.d(TAG, "orders changed after quick sync – refresh")
                val h = withContext(Dispatchers.IO) { ClientHistoryRepo(ctx).forPhone(rawNumber) }
                present(ctx, rawNumber, fresh, afterCall = false, history = h)
            }
        }
    }

    fun isSessionActive(number: String): Boolean = PhoneUtils.normalize(number)?.let { sessionActive(it) } ?: false

    private fun sessionActive(n: String) = synchronized(lock) { sessionNumber == n }

    fun onCallEnded(context: Context) {
        val ctx = context.applicationContext
        val prefs = Prefs(ctx)
        val number = prefs.lastCallNumber
        prefs.lastCallNumber = null
        val wasShown: Boolean
        synchronized(lock) { wasShown = shownInSession; sessionNumber = null }
        blockedNumber = null
        unregisterUnlock(ctx)
        scope.launch {
            if (prefs.closeOverlayAfterCall) {
                CallOverlay.hide(ctx)
                LockCall.dismiss(ctx)
            } else {
                // okno (i karta pełnoekranowa) zostają do zamknięcia / zapisu; samo powiadomienie blokady znika, gdy okno nie jest otwarte
                if (!CallOverlay.isShowing) Notifications.cancelLockCall(ctx)
            }
            // „po rozmowie” tylko, gdy w trakcie rozmowy nic nie pokazano (i użytkownik niczego nie zamknął)
            if (!wasShown && !CallOverlay.userClosed && number != null && prefs.showAfterCall &&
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

    private fun unregisterUnlock(ctx: Context) {
        unlockReceiver?.let { runCatching { ctx.unregisterReceiver(it) } }
        unlockReceiver = null
    }

    /** Telefon odblokowany w trakcie rozmowy: zamiast powiadomienia z ekranu blokady pokaż nakładkę (jedno okno). */
    private fun registerUnlock(ctx: Context, number: String, orders: List<Order>, history: ClientHistory?) {
        unregisterUnlock(ctx)
        val n = PhoneUtils.normalize(number) ?: return
        val r = object : android.content.BroadcastReceiver() {
            override fun onReceive(c: Context, i: android.content.Intent) {
                unregisterUnlock(ctx)
                if (!sessionActive(n) || CallOverlay.userClosed || CallOverlay.isShowing) return
                Notifications.cancelLockCall(ctx)
                LockCallActivity.finishCurrent()
                presentWindow(ctx, number, orders, afterCall = false, history = history)
            }
        }
        unlockReceiver = r
        ctx.registerReceiver(r, android.content.IntentFilter(android.content.Intent.ACTION_USER_PRESENT))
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
        // zablokowany telefon: tylko powiadomienie / pełny ekran (bez nakładki – jedno okno); po odblokowaniu nakładka
        if (LockCall.isLocked(ctx) && LockCall.present(ctx, number, orders, history, afterCall)) {
            synchronized(lock) { shownInSession = true }
            if (mode != "notification" && !afterCall) registerUnlock(ctx, number, orders, history)
            return
        }
        presentWindow(ctx, number, orders, afterCall, history)
    }

    private fun presentWindow(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, history: ClientHistory?) {
        val mode = Prefs(ctx).callDisplay
        synchronized(lock) { shownInSession = true }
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
