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
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimHit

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

    fun onIncoming(context: Context, rawNumber: String?, source: String, hit: SimHit = SimHit(source = source)) {
        val ctx = context.applicationContext
        val n = PhoneUtils.normalize(rawNumber) ?: return
        val prefs = Prefs(ctx)
        val now = System.currentTimeMillis()
        val decision = SimSupport.decide(ctx, hit)
        val filterOn = prefs.simFilter.isNotEmpty()
        // diagnostyka: wynik ze źródłem, które ustaliło kartę, nie nadpisuje go późniejsze źródło bez karty
        if (decision != SimFilter.Decision.UNKNOWN || !hit.isEmpty || synchronized(lock) { diagNumber != n }) {
            synchronized(lock) { diagNumber = n }
            runCatching { SimSupport.recordLast(ctx, hit, decision) }
        }
        // filtr kart SIM: połączenie na niewybranej karcie – żadnego okna, powiadomienia ani karty blokady
        if (decision == SimFilter.Decision.BLOCK) { block(ctx, n, now, hit, decision); return }
        if (decision == SimFilter.Decision.UNKNOWN && filterOn) {
            // v1.51: karta nieznana (Samsung: PHONE_STATE bez numeru karty) – NIC nie pokazujemy, dopóki nie ustalimy karty
            // z nasłuchu stanu każdej karty osobno (max 0,8 s); dopiero potem ustawienie „Karta nieustalona” (domyślnie: nie pokazuj)
            scope.launch {
                val sub = SimRingProbe.ringingSub(ctx, PROBE_MS)
                val hit2 = if (sub != null) hit.copy(subId = sub, source = hit.source + "+nasłuch kart") else hit.copy(source = hit.source + "+nasłuch: brak")
                val d2 = if (sub != null) SimSupport.decide(ctx, hit2) else SimFilter.Decision.UNKNOWN
                synchronized(lock) { diagNumber = n }
                runCatching { SimSupport.recordLast(ctx, hit2, d2) }
                if (lastEndedAt >= now) return@launch // rozmowa już się skończyła
                if (d2 == SimFilter.Decision.UNKNOWN && synchronized(lock) { sessionNumber == n }) return@launch // inne źródło już ustaliło kartę
                if (d2 != SimFilter.Decision.ALLOW && blockedNumber == n && System.currentTimeMillis() - blockedAt < 10 * 60_000L) return@launch
                if (pl.motak.zamowienia.data.SimRing.show(d2, prefs.simUnknownShow)) start(ctx, rawNumber!!, n, hit2.source, known = d2 == SimFilter.Decision.ALLOW)
                else block(ctx, n, now, hit2, d2)
            }
            return
        }
        start(ctx, rawNumber!!, n, source, known = decision == SimFilter.Decision.ALLOW && !hit.isEmpty)
    }

    private const val PROBE_MS = 800L

    private fun block(ctx: Context, n: String, now: Long, hit: SimHit, decision: SimFilter.Decision) {
        Log.d(TAG, "ignored: call on a SIM not selected ($hit, $decision)")
        val hadSession = synchronized(lock) { val h = sessionNumber == n; if (h) { sessionNumber = null; shownInSession = false; ringData = null }; h }
        blockedNumber = n; blockedAt = now
        if (hadSession) { // inne źródło już pokazało okno – schowaj wszystko
            Prefs(ctx).lastCallNumber = null
            scope.launch { CallOverlay.hide(ctx); LockCall.dismiss(ctx); Notifications.cancelLockCall(ctx); Notifications.cancelCallInfo(ctx) }
        }
    }
    private var diagNumber: String? = null
    @Volatile private var lastEndedAt = 0L

    private fun start(ctx: Context, rawNumber: String, n: String, source: String, known: Boolean) {
        val prefs = Prefs(ctx)
        val now = System.currentTimeMillis()
        // to samo połączenie już odrzucone przez filtr (drugie źródło nie zna karty)
        if (known) blockedNumber = null // karta znana i dozwolona – to nowe połączenie
        if (blockedNumber == n && now - blockedAt < 10 * 60_000L) { Log.d(TAG, "ignored: blocked by SIM filter ($source)"); return }
        // Ten sam numer z dwóch źródeł (screening + PHONE_STATE) albo kolejne zmiany stanu (dzwoni → odebrane):
        // sesję rejestrujemy SYNCHRONICZNIE, zanim ruszy ładowanie danych – wcześniej sprawdzano dopiero
        // CallOverlay.isShowing, które jest prawdą dopiero po zapytaniach do bazy, więc oba źródła tworzyły okno.
        // v1.48: drugie połączenie (oczekujące) w trakcie rozmowy – okno i formularz zostają przy pierwszym numerze;
        // nowy numer tylko jako krótka podpowiedź. Sesja kończy się dopiero po IDLE (onCallEnded).
        val other = synchronized(lock) { sessionNumber?.takeIf { it != n && now - sessionAt < 3 * 60 * 60_000L && lastEndedAt < sessionAt } }
        if (other != null) {
            Log.d(TAG, "second call ignored during active call ($source)")
            scope.launch {
                runCatching {
                    val name = CallOverlay.contactNameCached(rawNumber)
                    android.widget.Toast.makeText(ctx, "Drugie połączenie: " + (name ?: PhoneUtils.short(rawNumber)), android.widget.Toast.LENGTH_LONG).show()
                }
            }
            return
        }
        synchronized(lock) {
            if (sessionNumber == n && now - sessionAt < 10 * 60_000L) { Log.d(TAG, "duplicate from $source ignored"); return }
            sessionNumber = n; sessionAt = now; shownInSession = false; answered = false
        }
        CallOverlay.userClosed = false
        prefs.lastCallNumber = rawNumber
        prefs.lastCallShownAt = now
        Log.d(TAG, "incoming from $source")
        scope.launch {
            val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(rawNumber) }
            // v1.51: nazwa z kontaktów max 0,8 s – okno ma się pokazać jeszcze w trakcie dzwonienia
            withTimeoutOrNull(800) { withContext(Dispatchers.IO) { CallOverlay.resolveName(ctx, rawNumber!!) } }
            val history = withContext(Dispatchers.IO) { ClientHistoryRepo(ctx).forPhone(rawNumber) }
            if (!sessionActive(n)) return@launch
            synchronized(lock) { ringData = Triple(rawNumber!!, orders, history) }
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

    /** Dane bieżącego połączenia – do pokazania okna po odebraniu, gdy w trakcie dzwonienia się nie udało. */
    private var ringData: Triple<String, List<Order>, ClientHistory?>? = null
    /** v1.56: połączenie odebrane (OFFHOOK) – dopiero wtedy okno nakładki. */
    @Volatile private var answered = false

    /** OFFHOOK (odebrane): okno już jest – usuń zapasowe powiadomienie; nie ma (np. system je ukrył / błąd) – pokaż teraz. */
    fun onAnswered(context: Context) {
        val ctx = context.applicationContext
        val data = synchronized(lock) { answered = true; ringData?.takeIf { sessionNumber == PhoneUtils.normalize(it.first) } } ?: return
        scope.launch {
            // v1.56: w trakcie dzwonienia tylko powiadomienie; po odebraniu – okno jak przed v1.51
            // v1.58: pasek z ikonki zostaje; zwykłe okno po odebraniu tylko gdy włączone w ustawieniach
            if (CallOverlay.isBubbleBanner) {
                Notifications.cancelCallInfo(ctx)
                if (!Prefs(ctx).bubbleWindowAfterAnswer) return@launch
                CallOverlay.anchor = null
                presentWindow(ctx, data.first, data.second, afterCall = false, history = data.third)
                return@launch
            }
            if (CallOverlay.isShowing) { Notifications.cancelCallInfo(ctx); return@launch }
            if (CallOverlay.userClosed || LockCall.isLocked(ctx)) return@launch
            Log.d(TAG, "answered – show window")
            present(ctx, data.first, data.second, afterCall = false, history = data.third)
        }
    }

    fun isSessionActive(number: String): Boolean = PhoneUtils.normalize(number)?.let { sessionActive(it) } ?: false

    private fun sessionActive(n: String) = synchronized(lock) { sessionNumber == n }

    fun onCallEnded(context: Context) {
        val ctx = context.applicationContext
        val prefs = Prefs(ctx)
        val number = prefs.lastCallNumber
        prefs.lastCallNumber = null
        val wasBlocked = number != null && blockedNumber == PhoneUtils.normalize(number)
        val wasShown: Boolean
        synchronized(lock) { wasShown = shownInSession; sessionNumber = null; diagNumber = null; ringData = null; answered = false }
        lastEndedAt = System.currentTimeMillis()
        blockedNumber = null
        unregisterUnlock(ctx)
        scope.launch {
            Notifications.cancelCallInfo(ctx) // zapasowe powiadomienie z czasu dzwonienia
            Bubble.onCallEnded(ctx)
            if (prefs.closeOverlayAfterCall) {
                CallOverlay.hide(ctx)
                LockCall.dismiss(ctx)
            } else {
                // okno (i karta pełnoekranowa) zostają do zamknięcia / zapisu; samo powiadomienie blokady znika, gdy okno nie jest otwarte
                if (!CallOverlay.isShowing) Notifications.cancelLockCall(ctx)
            }
            // „po rozmowie” tylko, gdy w trakcie rozmowy nic nie pokazano (i użytkownik niczego nie zamknął)
            if (!wasBlocked && !wasShown && !CallOverlay.userClosed && number != null && prefs.showAfterCall &&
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
                if (!sessionActive(n) || CallOverlay.userClosed) return
                Notifications.cancelLockCall(ctx)
                LockCallActivity.finishCurrent()
                if (CallOverlay.isShowing) return // okno pokazane już w trakcie dzwonienia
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
            if (mode != "notification" && !afterCall) {
                registerUnlock(ctx, number, orders, history)
            }
            return
        }
        // v1.56: w trakcie dzwonienia (przed odebraniem) tylko powiadomienie heads-up – bez okna nakładki
        val bubbleMode = !afterCall && prefs.bubbleOn && prefs.bubbleBanner && Settings.canDrawOverlays(ctx)
        if (bubbleMode && (force || !answered)) {
            // v1.58/1.59: tryb pływającej ikonki – pasek przy ikonce zamiast zwykłego okna / paska u góry;
            // powiadomienie systemowe ciche (bez wyskakiwania), chyba że w ustawieniach włączono inaczej
            synchronized(lock) { shownInSession = true }
            Log.d(TAG, "bubble mode: expand at icon (running=${Bubble.isRunning})")
            if (!Bubble.isRunning) BubbleService.ensure(ctx)
            val name = CallOverlay.contactNameCached(number)
            Notifications.showCallInfo(ctx, number, orders, afterCall = false, name = name, quiet = !prefs.bubbleHeadsUp)
            Bubble.expand(ctx, number, orders, history, onFail = {
                Log.w(TAG, "bubble banner failed – heads-up fallback")
                Notifications.showCallInfo(ctx, number, orders, afterCall = false, name = name)
            })
            return
        }
        if (!afterCall && !answered && !force) {
            synchronized(lock) { shownInSession = true }
            Notifications.showCallInfo(ctx, number, orders, afterCall = false, name = CallOverlay.contactNameCached(number))
            return
        }
        if (!afterCall) Notifications.cancelCallInfo(ctx)
        presentWindow(ctx, number, orders, afterCall, history)
    }

    private fun presentWindow(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, history: ClientHistory?) {
        CallOverlay.anchor = null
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
