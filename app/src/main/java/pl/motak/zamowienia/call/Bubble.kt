package pl.motak.zamowienia.call

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.R
import pl.motak.zamowienia.data.Blacklist
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.isCancelled
import kotlin.math.abs

/**
 * v1.57: „Pływająca ikonka” (jak Janosik). Usługa pierwszoplanowa z cichym powiadomieniem „DrewList działa”
 * i okrągłą ikonką nad innymi aplikacjami. Przy dzwonieniu ikonka rozwija się w małą kartę obok siebie.
 */
class BubbleService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Pływająca ikonka", NotificationManager.IMPORTANCE_MIN).apply {
            description = "Stałe powiadomienie, gdy pływająca ikonka jest włączona"; setShowBadge(false)
        })
        val open = PendingIntent.getActivity(this, 40, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification).setContentTitle("DrewList działa")
            .setContentText("Pływająca ikonka – informacja o dzwoniącym kliencie")
            .setPriority(NotificationCompat.PRIORITY_MIN).setOngoing(true).setContentIntent(open)
            .addAction(0, "Wyłącz aplikację", PendingIntent.getBroadcast(this, 41, Intent(this, pl.motak.zamowienia.PauseReceiver::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            .build()
        runCatching {
            ServiceCompat.startForeground(this, NOTIF_ID, n,
                if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0)
        }.onFailure { stopSelf(); return }
        Bubble.attach(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_UNHIDE) Bubble.unhide(this)
        return START_STICKY
    }

    override fun onDestroy() { Bubble.detach(this); super.onDestroy() }

    companion object {
        const val CHANNEL = "bubble"
        const val NOTIF_ID = 4711
        const val ACTION_UNHIDE = "pl.motak.zamowienia.BUBBLE_UNHIDE"

        /** Włącz/odśwież (z aplikacji lub po restarcie). unhide = pokaż ikonkę, jeśli była ukryta. */
        fun ensure(ctx: Context, unhide: Boolean = false) {
            val app = ctx.applicationContext
            if (!Prefs(app).bubbleOn || Prefs(app).paused || !Settings.canDrawOverlays(app)) { stop(app); return }
            runCatching {
                app.startForegroundService(Intent(app, BubbleService::class.java).apply { if (unhide) action = ACTION_UNHIDE })
            }
        }

        fun stop(ctx: Context) { runCatching { ctx.applicationContext.stopService(Intent(ctx.applicationContext, BubbleService::class.java)) } }
    }
}

/** Uruchomienie usługi ikonki po restarcie telefonu / aktualizacji. */
class BubbleBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { BubbleService.ensure(context, unhide = true) }
}

object Bubble {
    private val main = Handler(Looper.getMainLooper())
    /** Jedno okno: [ikonka][pasek] albo [pasek][ikonka] (strona wg krawędzi). */
    private var root: LinearLayout? = null
    private var icon: View? = null
    private var content: FrameLayout? = null
    private var lp: WindowManager.LayoutParams? = null
    private var trash: View? = null
    @Volatile private var dragging = false
    @Volatile private var hidden = false
    @Volatile var isExpanded = false; private set
    private var right = true
    private var collapsedY = 0
    private var appRef: Context? = null
    private var cur: Triple<String, List<Order>, pl.motak.zamowienia.data.ClientHistory?>? = null
    val isRunning: Boolean get() = root != null

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun wm(ctx: Context) = ctx.applicationContext.getSystemService(WindowManager::class.java)
    private fun screenW(ctx: Context) = ctx.resources.displayMetrics.widthPixels
    private fun screenH(ctx: Context) = ctx.resources.displayMetrics.heightPixels
    private fun size(ctx: Context) = dp(ctx, Prefs(ctx).bubbleSizeDp.coerceIn(36, 80))
    private fun overlayLp() = WindowManager.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    private fun update(app: Context) {
        val r = root ?: return; val l = lp ?: return
        if (!r.isAttachedToWindow) return
        try { wm(app).updateViewLayout(r, l) } catch (e: Exception) { guard("updateViewLayout", e) }
    }

    /** v1.60: błąd w ikonce nie zamyka aplikacji – zapis do logu i „Ostatni błąd”. */
    internal fun guard(where: String, e: Throwable) {
        android.util.Log.w("DrewBubble", where, e)
        pl.motak.zamowienia.diag.DiagLog.error("bubble", "Pływająca ikonka: $where", e)
        appRef?.let { pl.motak.zamowienia.diag.DiagLog.saveLastError(it, "Pływająca ikonka: $where", e) }
    }

    private fun bannerWidth(app: Context): Int {
        val s = size(app)
        return if (Prefs(app).bubbleWide) screenW(app) - s - dp(app, 4) else minOf(dp(app, 300), screenW(app) - s - dp(app, 4))
    }

    /** Ułożenie: ikonka przy krawędzi, pasek do środka ekranu. */
    // v1.60: nigdy w trakcie obsługi dotyku (usuwanie widoku, który właśnie dostaje zdarzenie, wywracało aplikację)
    private fun arrange(app: Context) { main.post { try { doArrange(app) } catch (e: Exception) { guard("arrange", e) } } }

    private fun doArrange(app: Context) {
        val r = root ?: return; val ic = icon ?: return; val c = content ?: return; val l = lp ?: return
        val s = size(app)
        val wantIconFirst = !right
        val ok = r.childCount == 2 && (r.getChildAt(0) === ic) == wantIconFirst
        if (!ok) {
            r.removeAllViews()
            val icLp = LinearLayout.LayoutParams(s, s)
            val cLp = LinearLayout.LayoutParams(bannerWidth(app), ViewGroup.LayoutParams.WRAP_CONTENT)
            if (right) { r.addView(c, cLp); r.addView(ic, icLp) } else { r.addView(ic, icLp); r.addView(c, cLp) }
        } else (c.layoutParams as? LinearLayout.LayoutParams)?.let { if (it.width != bannerWidth(app)) { it.width = bannerWidth(app); c.layoutParams = it } }
        c.visibility = if (isExpanded) View.VISIBLE else View.GONE
        val total = s + if (isExpanded) bannerWidth(app) else 0
        l.x = pl.motak.zamowienia.data.BubbleGeom.snapX(right, total, screenW(app))
        l.y = pl.motak.zamowienia.data.BubbleGeom.clamp(l.y, if (isExpanded) (r.height.takeIf { it > 0 } ?: s) else s, screenH(app))
        update(app)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(ctx: Context) = main.post {
        val app = ctx.applicationContext
        appRef = app
        if (root != null || !Settings.canDrawOverlays(app)) return@post
        val s = size(app)
        val p = Prefs(app)
        right = p.bubbleRight
        val ic = FrameLayout(app).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1B1B1B.toInt()); setStroke(dp(app, 2), 0xFFFF8F00.toInt()) }
            elevation = dp(app, 8).toFloat()
            addView(ImageView(app).apply { setImageResource(R.mipmap.ic_launcher_round); scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(s - dp(app, 6), s - dp(app, 6), Gravity.CENTER))
            contentDescription = "DrewList"
        }
        val r = LinearLayout(app).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val c = FrameLayout(app)
        val l = overlayLp().apply { y = (p.bubbleY.takeIf { it >= 0 } ?: (screenH(app) / 3)).coerceIn(0, screenH(app) - s) }
        collapsedY = l.y
        val slop = ViewConfiguration.get(app).scaledTouchSlop
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false; var longDone = false
        val longPress = Runnable { if (!moved && !isExpanded) { longDone = true; hide(app, toast = true) } }
        ic.setOnTouchListener { _, e ->
          try {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = l.x; sy = l.y; moved = false; longDone = false; main.postDelayed(longPress, 650) }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (abs(e.rawX - dx) > slop || abs(e.rawY - dy) > slop)) { moved = true; main.removeCallbacks(longPress); if (!isExpanded) main.post { if (dragging) showTrash(app) }; dragging = true }
                    if (moved) {
                        val w = r.width.takeIf { it > 0 } ?: s
                        l.x = pl.motak.zamowienia.data.BubbleGeom.clamp(sx + (e.rawX - dx), w, screenW(app))
                        l.y = pl.motak.zamowienia.data.BubbleGeom.clamp(sy + (e.rawY - dy), r.height.takeIf { it > 0 } ?: s, screenH(app))
                        update(app)
                        highlightTrash(overTrash(app, e.rawX, e.rawY))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    dragging = false
                    if (moved) {
                        val drop = !isExpanded && overTrash(app, e.rawX, e.rawY)
                        main.post { hideTrash(app) }
                        if (drop) hide(app, toast = true)
                        else {
                            // strona wg położenia ikonki (palca); ikonka zostaje przy krawędzi
                            right = pl.motak.zamowienia.data.BubbleGeom.isRight(e.rawX, screenW(app))
                            p.bubbleRight = right; p.bubbleY = l.y; collapsedY = l.y
                            arrange(app)
                        }
                    } else if (!longDone && e.actionMasked == MotionEvent.ACTION_UP) {
                        if (isExpanded) main.post { collapse(app) }
                        else runCatching { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
                    }
                }
            }
          } catch (ex: Exception) { guard("drag", ex) }
            true
        }
        root = r; icon = ic; content = c; lp = l
        runCatching { wm(app).addView(r, l); hidden = false }.onFailure { root = null; icon = null; content = null; lp = null; return@post }
        arrange(app)
    }

    fun detach(ctx: Context) = main.post {
        val app = ctx.applicationContext
        hideTrash(app)
        root?.let { if (it.isAttachedToWindow) runCatching { wm(app).removeView(it) } }
        root = null; icon = null; content = null; lp = null; isExpanded = false
    }

    /** Ukryj do następnego połączenia / otwarcia aplikacji (usługa działa dalej). */
    fun hide(ctx: Context, toast: Boolean = false) = main.post {
        val app = ctx.applicationContext
        if (isExpanded) collapse(app)
        dragging = false; hideTrash(app)
        root?.visibility = View.GONE; hidden = true
        if (toast) android.widget.Toast.makeText(app, "Ikonka ukryta do następnego połączenia", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun unhide(ctx: Context) = main.post { if (root == null) attach(ctx) else { root?.visibility = View.VISIBLE; hidden = false } }

    // ---- kosz „X” na dole podczas przeciągania
    private fun showTrash(ctx: Context) {
        if (trash != null || !dragging || isExpanded) return
        val s = dp(ctx, 56)
        val t = TextView(ctx).apply {
            text = "✕"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC444444.toInt()) }
        }
        val l = WindowManager.LayoutParams(s, s, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START; x = (screenW(ctx) - s) / 2; y = screenH(ctx) - s - dp(ctx, 72) }
        try { wm(ctx).addView(t, l); trash = t } catch (e: Exception) { guard("trash", e) }
    }
    private fun overTrash(ctx: Context, x: Float, y: Float): Boolean {
        if (trash == null) return false
        val cx = screenW(ctx) / 2f; val cy = screenH(ctx) - dp(ctx, 56) / 2f - dp(ctx, 72)
        return abs(x - cx) < dp(ctx, 60) && abs(y - cy) < dp(ctx, 60)
    }
    private fun highlightTrash(on: Boolean) { ((trash?.background) as? GradientDrawable)?.setColor(if (on) 0xEED32F2F.toInt() else 0xCC444444.toInt()) }
    // v1.65: usuwaj zawsze (także gdy okno jeszcze się nie podpięło) – wcześniej przezroczysty „X” potrafił zostać na stałe
    private fun hideTrash(ctx: Context) {
        val t = trash ?: return; trash = null
        t.visibility = View.GONE
        runCatching { wm(ctx).removeViewImmediate(t) }.onFailure { runCatching { wm(ctx).removeView(t) } }
    }

    // ---- rozwinięcie w pasek (ten sam co styl „mały pasek u góry”)
    private val host = object : CallOverlay.BannerHost {
        override fun closeBanner() { appRef?.let { a -> main.post { collapse(a) } } }
        override fun refresh(orders: List<Order>) { val a = appRef ?: return; val c = cur ?: return; main.post { fill(a, c.first, orders, c.third); cur = Triple(c.first, orders, c.third) } }
        override fun detachForWindow() { appRef?.let { a -> main.post { collapse(a) } } }
    }

    private fun fill(app: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?) {
        val c = content ?: return
        c.removeAllViews()
        val ctx = android.view.ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault_DayNight)
        val v = CallOverlay.buildBanner(ctx, number, orders, afterCall = false, nameOverride = CallOverlay.contactNameCached(number), history = history, host = host)
        (v as? ViewGroup)?.setPadding(dp(app, 4), 0, dp(app, 4), 0)
        c.addView(v, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        c.alpha = Prefs(app).bubbleAlpha.coerceIn(40, 100) / 100f
    }

    /** Dzwoni klient (po filtrze SIM): ikonka rozwija się w pasek. */
    fun expand(ctx: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?) = main.post {
        val app = ctx.applicationContext
        appRef = app
        if (root == null) attach(app)
        main.post {
            val r = root ?: return@post
            val l = lp ?: return@post
            r.visibility = View.VISIBLE; hidden = false
            cur = Triple(number, orders, history)
            fill(app, number, orders, history)
            val wasExpanded = isExpanded
            isExpanded = true
            if (!wasExpanded) collapsedY = l.y
            // na wysokości ikonki, ale nie przy dole ekranu (przyciski Odbierz/Odrzuć)
            l.y = pl.motak.zamowienia.data.BubbleGeom.expandedY(collapsedY, screenH(app), dp(app, 28), dp(app, 90))
            arrange(app)
            if (!wasExpanded) content?.let { c ->
                c.pivotX = if (right) bannerWidth(app).toFloat() else 0f
                c.scaleX = 0.2f; c.alpha = 0f
                c.animate().scaleX(1f).alpha(Prefs(app).bubbleAlpha.coerceIn(40, 100) / 100f).setDuration(220).start()
            }
            main.removeCallbacks(autoHide)
            val min = Prefs(app).bubbleAutoHideMin
            if (min > 0) main.postDelayed(autoHide, min * 60_000L)
        }
    }

    private val autoHide = Runnable { appRef?.let { collapse(it) } }

    /** Zwinięcie do ikonki w tym samym miejscu. */
    fun collapse(ctx: Context) {
        val app = ctx.applicationContext
        if (!isExpanded) return
        val c = content
        val finish = {
            isExpanded = false
            c?.removeAllViews()
            lp?.y = collapsedY
            arrange(app)
        }
        if (c != null && c.visibility == View.VISIBLE) {
            c.pivotX = if (right) c.width.toFloat() else 0f
            c.animate().scaleX(0.2f).alpha(0f).setDuration(160).withEndAction { try { finish() } catch (e: Exception) { guard("collapse", e) } }.start()
        } else finish()
        main.removeCallbacks(autoHide)
    }

    fun collapseAsync(ctx: Context) = main.post { collapse(ctx) }

    /** Koniec rozmowy: zwiń, jeśli pasek nie ma zostać. */
    fun onCallEnded(ctx: Context) = main.post {
        if (isExpanded && !Prefs(ctx).bubbleKeep) collapse(ctx)
    }
}
