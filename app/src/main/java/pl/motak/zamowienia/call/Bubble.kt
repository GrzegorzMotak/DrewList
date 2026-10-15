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
            .setPriority(NotificationCompat.PRIORITY_MIN).setOngoing(true).setContentIntent(open).build()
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
            if (!Prefs(app).bubbleOn || !Settings.canDrawOverlays(app)) { stop(app); return }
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
    private var icon: View? = null
    private var iconLp: WindowManager.LayoutParams? = null
    private var card: View? = null
    private var trash: View? = null
    @Volatile private var hidden = false
    val isRunning: Boolean get() = icon != null

    private fun dp(ctx: Context, v: Int) = (v * ctx.resources.displayMetrics.density).toInt()
    private fun wm(ctx: Context) = ctx.applicationContext.getSystemService(WindowManager::class.java)
    private fun screenW(ctx: Context) = ctx.resources.displayMetrics.widthPixels
    private fun screenH(ctx: Context) = ctx.resources.displayMetrics.heightPixels
    private fun size(ctx: Context) = dp(ctx, Prefs(ctx).bubbleSizeDp.coerceIn(36, 80))
    private fun overlayLp(w: Int, h: Int) = WindowManager.LayoutParams(w, h,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT).apply { gravity = Gravity.TOP or Gravity.START }

    @SuppressLint("ClickableViewAccessibility")
    fun attach(ctx: Context) = main.post {
        val app = ctx.applicationContext
        if (icon != null || !Settings.canDrawOverlays(app)) return@post
        val s = size(app)
        val v = FrameLayout(app).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF1B1B1B.toInt()); setStroke(dp(app, 2), 0xFFFF8F00.toInt()) }
            elevation = dp(app, 8).toFloat()
            addView(ImageView(app).apply { setImageResource(R.mipmap.ic_launcher_round); scaleType = ImageView.ScaleType.CENTER_CROP },
                FrameLayout.LayoutParams(s - dp(app, 6), s - dp(app, 6), Gravity.CENTER))
            contentDescription = "DrewList"
        }
        val p = Prefs(app)
        val lp = overlayLp(s, s).apply {
            x = if (p.bubbleRight) screenW(app) - s else 0
            y = (p.bubbleY.takeIf { it >= 0 } ?: (screenH(app) / 3)).coerceIn(0, screenH(app) - s)
        }
        val slop = ViewConfiguration.get(app).scaledTouchSlop
        var dx = 0f; var dy = 0f; var sx = 0; var sy = 0; var moved = false; var longDone = false
        val longPress = Runnable { if (!moved) { longDone = true; hide(app, toast = true) } }
        v.setOnTouchListener { _, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { dx = e.rawX; dy = e.rawY; sx = lp.x; sy = lp.y; moved = false; longDone = false; main.postDelayed(longPress, 650) }
                MotionEvent.ACTION_MOVE -> {
                    if (!moved && (abs(e.rawX - dx) > slop || abs(e.rawY - dy) > slop)) { moved = true; main.removeCallbacks(longPress); collapse(); showTrash(app) }
                    if (moved) {
                        lp.x = (sx + (e.rawX - dx)).toInt().coerceIn(0, screenW(app) - s)
                        lp.y = (sy + (e.rawY - dy)).toInt().coerceIn(0, screenH(app) - s)
                        runCatching { wm(app).updateViewLayout(v, lp) }
                        highlightTrash(app, overTrash(app, e.rawX, e.rawY))
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    main.removeCallbacks(longPress)
                    if (moved) {
                        val drop = overTrash(app, e.rawX, e.rawY)
                        hideTrash(app)
                        if (drop) hide(app, toast = true)
                        else {
                            val right = lp.x + s / 2 > screenW(app) / 2
                            lp.x = if (right) screenW(app) - s else 0
                            runCatching { wm(app).updateViewLayout(v, lp) }
                            p.bubbleRight = right; p.bubbleY = lp.y
                        }
                    } else if (!longDone && e.actionMasked == MotionEvent.ACTION_UP) {
                        if (CallOverlay.isBubbleBanner) CallOverlay.close(app)
                        else if (card != null) collapse()
                        else runCatching { app.startActivity(Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)) }
                    }
                }
            }
            true
        }
        runCatching { wm(app).addView(v, lp); icon = v; iconLp = lp; hidden = false }
    }

    fun detach(ctx: Context) = main.post {
        val app = ctx.applicationContext
        collapse(); hideTrash(app)
        icon?.let { runCatching { wm(app).removeView(it) } }
        icon = null; iconLp = null
    }

    /** Ukryj do następnego połączenia / otwarcia aplikacji (usługa działa dalej). */
    fun hide(ctx: Context, toast: Boolean = false) = main.post {
        collapse(); icon?.visibility = View.GONE; hidden = true
        if (toast) android.widget.Toast.makeText(ctx.applicationContext, "Ikonka ukryta do następnego połączenia", android.widget.Toast.LENGTH_SHORT).show()
    }

    fun unhide(ctx: Context) = main.post { if (icon == null) attach(ctx) else { icon?.visibility = View.VISIBLE; hidden = false } }

    // ---- kosz „X” na dole podczas przeciągania
    private fun showTrash(ctx: Context) {
        if (trash != null) return
        val s = dp(ctx, 56)
        val t = TextView(ctx).apply {
            text = "✕"; textSize = 24f; gravity = Gravity.CENTER; setTextColor(0xFFFFFFFF.toInt())
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xCC444444.toInt()) }
        }
        val lp = overlayLp(s, s).apply { x = (screenW(ctx) - s) / 2; y = screenH(ctx) - s - dp(ctx, 72) }
        runCatching { wm(ctx).addView(t, lp); trash = t }
    }
    private fun trashCenter(ctx: Context): Pair<Float, Float> = (screenW(ctx) / 2f) to (screenH(ctx) - dp(ctx, 56) / 2f - dp(ctx, 72))
    private fun overTrash(ctx: Context, x: Float, y: Float): Boolean {
        if (trash == null) return false
        val (cx, cy) = trashCenter(ctx)
        return abs(x - cx) < dp(ctx, 60) && abs(y - cy) < dp(ctx, 60)
    }
    private fun highlightTrash(ctx: Context, on: Boolean) {
        ((trash?.background) as? GradientDrawable)?.setColor(if (on) 0xEED32F2F.toInt() else 0xCC444444.toInt())
    }
    private fun hideTrash(ctx: Context) { trash?.let { runCatching { wm(ctx).removeView(it) } }; trash = null }

    // ---- karta przy dzwonieniu
    /** Dzwoni klient (po filtrze SIM): rozwiń ikonkę w kartę obok niej. */
    fun expand(ctx: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?, onFail: () -> Unit = {}) = main.post {
        val app = ctx.applicationContext
        if (icon == null) attach(app)
        main.post { if (!showBanner(app, number, orders, history)) onFail() }
    }

    private fun diag(app: Context, text: String) {
        android.util.Log.d("DrewBubble", text)
        Prefs(app).bubbleDiag = java.time.LocalTime.now().withNano(0).toString() + " " + text
    }

    private val autoHide = Runnable { if (CallOverlay.isBubbleBanner) CallOverlay.hide(appRef ?: return@Runnable) }
    private var appRef: Context? = null

    /** v1.58: ten sam pasek co styl „mały pasek u góry”, ale obok ikonki. */
    private fun showBanner(app: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?): Boolean {
        collapse()
        val ic = icon ?: run { diag(app, "brak ikonki – pasek nie pokazany"); return false }
        ic.visibility = View.VISIBLE; hidden = false
        val ilp = iconLp ?: return false
        val p = Prefs(app)
        val s = size(app)
        val right = ilp.x + s / 2 > screenW(app) / 2
        val w = if (p.bubbleWide) screenW(app) - s - dp(app, 8) else minOf(dp(app, 300), screenW(app) - s - dp(app, 8))
        CallOverlay.anchor = CallOverlay.Anchor(right, ilp.x, ilp.y, s, w, p.bubbleAlpha.coerceIn(40, 100) / 100f)
        val ok = runCatching { CallOverlay.show(app, number, orders, afterCall = false, history = history, modeOverride = CallOverlay.MODE_BANNER, force = true) }
            .onFailure { diag(app, "błąd paska: ${it.message}") }.isSuccess && CallOverlay.isBubbleBanner
        if (!ok) return false
        val bl = CallOverlay.currentParams()
        diag(app, "pasek przy ikonce: x=${bl?.x} y=${bl?.y} szer=${bl?.width} (ikonka x=${ilp.x} y=${ilp.y}, ${if (right) "prawa" else "lewa"})")
        // czy system go nie ukrył (ekran połączenia przychodzącego potrafi ukrywać nakładki innych aplikacji)
        main.postDelayed({
            val v = CallOverlay.currentView()
            if (v != null && CallOverlay.isBubbleBanner) {
                val vis = v.windowVisibility == View.VISIBLE && v.isShown
                diag(app, (Prefs(app).bubbleDiag?.substringAfter(' ') ?: "") + if (vis) " • widoczny" else " • UKRYTY przez system (ekran połączenia)")
            }
        }, 1500)
        appRef = app
        main.removeCallbacks(autoHide)
        val min = p.bubbleAutoHideMin
        if (min > 0) main.postDelayed(autoHide, min * 60_000L)
        return true
    }

    /** Koniec rozmowy: zamknij pasek z ikonki, jeśli nie ma zostać. */
    fun onCallEnded(ctx: Context) = main.post {
        if (CallOverlay.isBubbleBanner && !Prefs(ctx).bubbleKeep) CallOverlay.hide(ctx.applicationContext)
    }

    fun collapse() {
        val c = card ?: return
        runCatching { c.context.applicationContext.getSystemService(WindowManager::class.java).removeView(c) }
        card = null
    }

    fun collapseAsync() = main.post { collapse() }

    private fun showCard(app: Context, number: String, orders: List<Order>, name: String?) {
        collapse()
        val ic = icon ?: return
        ic.visibility = View.VISIBLE; hidden = false
        val ilp = iconLp ?: return
        val s = size(app)
        val w = minOf(dp(app, 290), screenW(app) - s - dp(app, 24))
        val box = LinearLayout(app).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF2202124.toInt()); cornerRadius = dp(app, 18).toFloat(); setStroke(dp(app, 1), 0x55FFFFFF) }
            elevation = dp(app, 10).toFloat()
            setPadding(dp(app, 12), dp(app, 8), dp(app, 8), dp(app, 10))
        }
        val head = LinearLayout(app).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(TextView(app).apply {
            text = "📞 " + (name ?: PhoneUtils.pretty(number)); textSize = 15f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(0xFFFFFFFF.toInt()); maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        head.addView(TextView(app).apply {
            text = "✕"; textSize = 18f; setTextColor(0xFFFFFFFF.toInt()); setPadding(dp(app, 10), dp(app, 2), dp(app, 6), dp(app, 2))
            contentDescription = "Zamknij"; setOnClickListener { collapse() }
        })
        box.addView(head)
        fun line(t: String, color: Int, bold: Boolean = false, size: Float = 13f) = TextView(app).apply {
            text = t; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD; setPadding(0, dp(app, 3), 0, 0)
        }
        val list = LinearLayout(app).apply { orientation = LinearLayout.VERTICAL }
        Blacklist.get(app, number)?.let { list.addView(line(Blacklist.label(it), 0xFFFF6E6E.toInt(), true)) }
        val open = orders.filter { !it.isCompleted && !it.isCancelled }
        (open.ifEmpty { orders.take(1) }).firstOrNull { NotesFields.isVip(it.notes) }?.let { o ->
            list.addView(line("★ VIP" + (NotesFields.vipDesc(o.notes)?.let { " – $it" } ?: ""), 0xFF64B5F6.toInt(), true))
        }
        if (open.isEmpty()) list.addView(line(if (orders.isEmpty()) "Brak zamówień" else "Brak otwartych zamówień", 0xFFBDBDBD.toInt()))
        open.take(5).forEach { o ->
            list.addView(line(Format.summary(o), 0xFFFFFFFF.toInt(), size = 13.5f))
            val (t, late) = Format.dueStatus(o.due)
            list.addView(line("   $t", if (late) 0xFFFF6E6E.toInt() else 0xFFFFCC80.toInt(), late, 12.5f))
        }
        if (open.size > 5) list.addView(line("+${open.size - 5} więcej", 0xFFBDBDBD.toInt()))
        val maxH = (screenH(app) * 0.45f).toInt()
        box.addView(object : ScrollView(app) {
            override fun onMeasure(a: Int, b: Int) = super.onMeasure(a, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
        }.apply { addView(list) })
        box.setOnClickListener {
            collapse()
            runCatching { app.startActivity(MainActivity.intent(app, number, newOrder = open.isEmpty())) }
        }
        val right = ilp.x + s / 2 > screenW(app) / 2
        val lp = overlayLp(w, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            x = if (right) ilp.x - w - dp(app, 8) else ilp.x + s + dp(app, 8)
            val sb = dp(app, 32)
            y = ilp.y.coerceIn(sb, maxOf(sb, screenH(app) - maxH - dp(app, 140)))
        }
        runCatching { wm(app).addView(box, lp); card = box }
    }
}
