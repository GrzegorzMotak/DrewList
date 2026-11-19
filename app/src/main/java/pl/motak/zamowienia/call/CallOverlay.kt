package pl.motak.zamowienia.call

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.provider.ContactsContract
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.view.ContextThemeWrapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.ClientHistoryRepo
import pl.motak.zamowienia.data.HistoryEntry
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.TitleParts
import pl.motak.zamowienia.data.Assortment
import pl.motak.zamowienia.data.OrderTitle
import pl.motak.zamowienia.data.PayMode
import pl.motak.zamowienia.data.Stats

/**
 * Okno nakładki (TYPE_APPLICATION_OVERLAY) nad ekranem połączenia przychodzącego.
 * Zbudowane na klasycznych View – działa bez Activity i bez Compose lifecycle.
 */
object CallOverlay {
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + pl.motak.zamowienia.diag.DiagLog.handler)

    val isShowing: Boolean get() = root != null

    /** Użytkownik zamknął okno (X) – nie pokazuj go ponownie w tej rozmowie. */
    @Volatile var userClosed = false
    /** Użytkownik wypełnia formularz – odświeżenia w tle nie mogą nadpisać okna. */
    @Volatile var editing = false
    private var shownNorm: String? = null

    /** Zamknięcie przyciskiem X. */
    fun close(context: Context) { userClosed = true; hide(context) }

    /** v1.58: pasek z pływającej ikonki – położenie obok ikonki (null = zwykły pasek u góry). */
    data class Anchor(val right: Boolean, val iconX: Int, val iconY: Int, val iconSize: Int, val widthPx: Int, val alpha: Float)
    @Volatile var anchor: Anchor? = null
    /** Okno to pasek z ikonki (nie zwykłe okno połączenia). */
    val isBubbleBanner: Boolean get() = root != null && anchor != null && mode == MODE_BANNER


    fun hide(context: Context) {
        val v = root ?: return
        try { wm(context).removeView(v) } catch (_: Exception) { }
        root = null
        params = null
    }

    private fun wm(context: Context) = context.applicationContext.getSystemService(WindowManager::class.java)

    private fun dp(ctx: Context, v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    /** Tryby wyświetlania (Ustawienia → Połączenia → „Wyświetlanie przy połączeniu”). */
    const val MODE_SHEET = "sheet"
    const val MODE_CENTER = "center"
    const val MODE_BANNER = "banner"

    /** Aktualny tryb okna (do przeciągania / przesuwania przy formularzu). */
    private var mode: String = MODE_SHEET

    fun show(context: Context, number: String, orders: List<Order>, afterCall: Boolean, history: ClientHistory? = null, modeOverride: String? = null, force: Boolean = false) {
        val app = context.applicationContext
        val norm = PhoneUtils.normalize(number)
        // to samo okno dla tego samego numeru: nie twórz drugiego i nie kasuj wpisanych danych
        if (!force && root != null && shownNorm == norm && editing) return
        val keepBanner = modeOverride == null && anchor != null && mode == MODE_BANNER && root != null
        hide(app)
        editing = false
        shownNorm = norm
        val ctx = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault_DayNight)
        val m = (if (keepBanner) MODE_BANNER else null) ?: modeOverride ?: pl.motak.zamowienia.data.Prefs(app).callDisplay.takeIf { it == MODE_CENTER || it == MODE_BANNER } ?: MODE_SHEET
        mode = m
        // nazwa z kontaktów pobrana wcześniej w tle (bez zapytań na wątku UI)
        val built = if (m == MODE_BANNER) buildBanner(ctx, number, orders, afterCall, cachedName(number), history)
        else buildView(ctx, number, orders, afterCall, nameOverride = cachedName(number), history = history, mode = m)
        // v1.54: w trakcie dzwonienia okno u góry (pod paskiem stanu), max ~45% ekranu i przewijane –
        // nie zasłania przycisków Odbierz/Odrzuć na dole ekranu połączenia (Samsung)
        val ringing = !afterCall && isRinging(app)
        val view = if (ringing && m != MODE_BANNER) {
            if (m == MODE_SHEET) styleAsCard(ctx, built)
            MaxHeightScrollView(ctx, (app.resources.displayMetrics.heightPixels * 0.45f).toInt()).apply {
                isFillViewport = false; overScrollMode = View.OVER_SCROLL_NEVER
                addView(built, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        } else built
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            when {
                ringing && m != MODE_BANNER -> { gravity = Gravity.TOP or Gravity.START; y = statusBar(app) + dp(app, 8) }
                m == MODE_CENTER -> { gravity = Gravity.CENTER; y = 0 }
                m == MODE_BANNER && anchor != null -> {
                    val an = anchor!!
                    val sw = app.resources.displayMetrics.widthPixels; val sh = app.resources.displayMetrics.heightPixels
                    gravity = Gravity.TOP or Gravity.START
                    width = an.widthPx.coerceAtMost(sw)
                    x = (if (an.right) an.iconX - width - dp(app, 4) else an.iconX + an.iconSize + dp(app, 4)).coerceIn(0, maxOf(0, sw - width))
                    // na wysokości ikonki, ale nie w dolnej części ekranu (przyciski Odbierz/Odrzuć)
                    y = an.iconY.coerceIn(statusBar(app) + dp(app, 4), maxOf(statusBar(app) + dp(app, 4), (sh * 0.62f).toInt() - dp(app, 90)))
                    alpha = an.alpha
                }
                m == MODE_BANNER -> { gravity = Gravity.TOP or Gravity.START; y = statusBar(app) + dp(app, 6) }
                else -> { gravity = Gravity.BOTTOM or Gravity.START; y = 0 } // panel od dołu
            }
            if (!(m == MODE_BANNER && anchor != null)) x = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        wm(app).addView(view, lp)
        root = view
        params = lp
    }

    /** Telefon dzwoni (przed odebraniem) – bez dodatkowych uprawnień. */
    internal fun isRinging(ctx: Context): Boolean =
        runCatching { ctx.getSystemService(android.media.AudioManager::class.java).mode == android.media.AudioManager.MODE_RINGTONE }.getOrDefault(false) ||
            runCatching { @Suppress("DEPRECATION") (ctx.getSystemService(android.telephony.TelephonyManager::class.java).callState == android.telephony.TelephonyManager.CALL_STATE_RINGING) }.getOrDefault(false)

    /** Arkusz (od dołu) jako karta u góry: zaokrąglone rogi i marginesy jak w moveTop. */
    private fun styleAsCard(ctx: Context, v: View) {
        ((v as? ViewGroup)?.getChildAt(0)?.background as? GradientDrawable)?.cornerRadius = dp(ctx, 28).toFloat()
        (v as? ViewGroup)?.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0)
        (v as? ViewGroup)?.getChildAt(0)?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, dp(ctx, 12)) }
    }

    private fun statusBar(ctx: Context): Int {
        val id = ctx.resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) ctx.resources.getDimensionPixelSize(id) else dp(ctx, 24)
    }

    private fun setFocusable(ctx: Context, focusable: Boolean) {
        val v = root ?: return
        val lp = params ?: return
        lp.flags = if (focusable) lp.flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()
        else lp.flags or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        try { wm(ctx).updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    /** Przy formularzu: nakładka u góry ekranu, żeby klawiatura jej nie zasłaniała (arkusz → karta u góry). */
    private fun moveTop(ctx: Context) {
        val v = root ?: return
        val lp = params ?: return
        if (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.TOP) return
        lp.gravity = Gravity.TOP or Gravity.START
        lp.y = statusBar(ctx) + dp(ctx, 4)
        ((v as? ViewGroup)?.getChildAt(0)?.background as? GradientDrawable)?.cornerRadius = dp(ctx, 28).toFloat()
        (v as? ViewGroup)?.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0)
        (v as? ViewGroup)?.getChildAt(0)?.let { it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, dp(ctx, 12)) }
        try { wm(ctx).updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    /** TextView w jednej linii bez wielokropka: zmniejsza czcionkę (do 70%), aż tekst się zmieści. */
    private class FitTextView(ctx: Context) : TextView(ctx) {
        private var base = 0f
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            if (base == 0f) base = textSize
            val avail = MeasureSpec.getSize(widthMeasureSpec) - compoundPaddingLeft - compoundPaddingRight
            if (MeasureSpec.getMode(widthMeasureSpec) != MeasureSpec.UNSPECIFIED && avail > 0) {
                var size = base
                paint.textSize = size
                while (paint.measureText(text.toString()) > avail && size > base * 0.7f) { size -= base * 0.04f; paint.textSize = size }
                if (size != textSize) setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size)
            }
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        }
    }

    /** ScrollView z maksymalną wysokością (formularz w nakładce). */
    private class MaxHeightScrollView(ctx: Context, private val maxH: Int) : ScrollView(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val available = View.MeasureSpec.getSize(heightMeasureSpec).takeIf { it > 0 } ?: maxH
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(minOf(maxH, available), View.MeasureSpec.AT_MOST))
        }
    }

    /**
     * Kolory nakładki = paleta aplikacji (styl „glass”, akcent z Ustawień → Wygląd) w wersji jasnej / ciemnej
     * wg motywu (Jasny / Ciemny / Systemowy). Półprzezroczyste kolory zmieszane z tłem panelu (nieprzezroczyste).
     */
    private class Pal(val dark: Boolean, style: String) {
        val p = pl.motak.zamowienia.ui.AppPalettes.get(style, dark)
        private fun i(v: Long) = v.toInt()
        /** Kolor ARGB z kanałem alfa nałożony na nieprzezroczyste tło. */
        private fun over(fg: Long, bg: Int): Int {
            val a = ((fg shr 24) and 0xFF).toInt() / 255f
            fun ch(sh: Int) = (((fg shr sh) and 0xFF).toInt() * a + ((bg shr sh) and 0xFF) * (1 - a)).toInt().coerceIn(0, 255)
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }
        val sheet = i(p.bg)
        val glass = over(p.glass, sheet)
        val glassBorder = over(p.glassBorder, sheet)
        val tile = over(p.tile, glass)
        val surface = glass
        val text = i(p.text)
        val sub = i(p.sub)
        val sub2 = i(p.sub2)
        val primary = i(p.accent)
        val onPrimary = i(p.onAccent)
        val accentText = i(p.accentText)
        val accentSoft = over(p.accentSoft, sheet)
        val accentBorder = over(p.accentBorder, sheet)
        val anth = i(p.anth)
        val onAnth = i(p.onAnth)
        val tonal = over(p.glass, glass)
        val onTonal = i(p.text)
        val doneBg = over(p.okBg, glass)
        val doneFg = i(p.okFg)
        val input = glass
        val divider = glassBorder
        val outline = glassBorder
        val payFg = i(p.payFg)
        val payBg = over(p.payBg, glass)
        val infoFg = i(p.infoFg)
        val infoBg = over(p.infoBg, glass)
        val payBorder = i(p.payFg)
        val error = i(p.error)
        val errorBg = over(p.errorBg, glass)
        val avatarBg = i(p.accent)
        val phoneLine = i(p.phoneLine)
        val phoneFill = over(p.phoneFill, glass)
        val addrLine = i(p.addrLine)
        val addrFill = over(p.addrFill, glass)
    }

    private fun pal(ctx: Context) = Pal(isDark(ctx), styleForTest ?: pl.motak.zamowienia.data.Prefs(ctx).colorStyle)

    /** Tylko do zrzutów ekranu (Paparazzi nie zapisuje SharedPreferences). */
    @androidx.annotation.VisibleForTesting internal var styleForTest: String? = null
    @androidx.annotation.VisibleForTesting internal var darkForTest: Boolean? = null
    @androidx.annotation.VisibleForTesting internal var labelsBottomForTest: Boolean? = null

    /** Ikona wektorowa podbarwiona. */
    private fun icon(ctx: Context, res: Int, color: Int, sizeDp: Int = 18) = android.widget.ImageView(ctx).apply {
        setImageDrawable(androidx.core.content.ContextCompat.getDrawable(ctx, res)?.mutate()?.apply { setTint(color) })
        layoutParams = LinearLayout.LayoutParams(dp(ctx, sizeDp), dp(ctx, sizeDp))
    }

    private fun divider(ctx: Context, pal: Pal) = View(ctx).apply {
        setBackgroundColor(pal.divider)
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1))
    }

    /** Motyw nakładki = ustawienie motywu aplikacji (Systemowy → tryb nocny telefonu). */
    private fun isDark(ctx: Context) = darkForTest ?: pl.motak.zamowienia.data.Prefs(ctx).isDark(
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

    /** Nazwa z kontaktów (jeśli jest uprawnienie READ_CONTACTS). */
    @Volatile private var nameCache: Pair<String, String?>? = null

    /** Wywoływać w tle (Dispatchers.IO) przed show(). */
    fun resolveName(ctx: Context, number: String) {
        val n = PhoneUtils.normalize(number) ?: return
        if (nameCache?.first == n) return
        nameCache = n to contactName(ctx, number)
    }

    fun contactNameCached(number: String): String? = cachedName(number)

    private fun cachedName(number: String): String? =
        nameCache?.takeIf { it.first == PhoneUtils.normalize(number) }?.second

    fun contactName(ctx: Context, number: String): String? = try {
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) null
        else ctx.contentResolver.query(
            Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) { null }

    private fun rounded(ctx: Context, color: Int, radiusDp: Int, strokeColor: Int? = null, strokeDp: Float = 1f) = GradientDrawable().apply {
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setColor(color)
        if (strokeColor != null) setStroke((strokeDp * ctx.resources.displayMetrics.density).toInt().coerceAtLeast(1), strokeColor)
    }

    private fun pill(ctx: Context, label: String, bg: Int, fg: Int): TextView = TextView(ctx).apply {
        text = label
        setTextColor(fg)
        textSize = 15f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER
        setPadding(dp(ctx, 18), dp(ctx, 10), dp(ctx, 18), dp(ctx, 10))
        background = rounded(ctx, bg, 20)
        isClickable = true
        isFocusable = true
    }

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    internal fun buildView(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, nameOverride: String? = null, history: ClientHistory? = null, mode: String = MODE_SHEET): View {
        val pal = pal(ctx)
        val pad = dp(ctx, 16)
        val center = mode == MODE_CENTER
        val callerVip = pl.motak.zamowienia.data.CallerVip.of(orders, history)
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            if (center) setPadding(dp(ctx, 12), 0, dp(ctx, 12), 0) else setPadding(0, 0, 0, 0)
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(if (callerVip != null) callerVip.color.tintOver(pal.sheet, 0.22f) else pal.sheet)
                cornerRadii = FloatArray(8) { i -> if (i < 4 || center) dp(ctx, 28).toFloat() else 0f }
                setStroke(dp(ctx, if (callerVip != null) 2 else 1), if (callerVip != null) callerVip.color.argbInt else pal.glassBorder)
            }
            elevation = dp(ctx, 16).toFloat()
            clipToOutline = true
            setPadding(0, 0, 0, dp(ctx, if (center) 12 else 20)) // miejsce nad paskiem nawigacji
        }
        outer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- uchwyt + nagłówek (przeciągalny)
        val handleWrap = android.widget.FrameLayout(ctx).apply { setPadding(0, dp(ctx, 10), 0, dp(ctx, 4)) }
        handleWrap.addView(View(ctx).apply { background = rounded(ctx, pal.sub, 2); alpha = 0.5f },
            android.widget.FrameLayout.LayoutParams(dp(ctx, 32), dp(ctx, 4), Gravity.CENTER_HORIZONTAL))
        card.addView(handleWrap)
        blacklistBanner(ctx, number)?.let { card.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(ctx, 12); rightMargin = dp(ctx, 12); bottomMargin = dp(ctx, 8) }) }
        val headPanel = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (callerVip != null) rounded(ctx, callerVip.color.tintOver(pal.sheet, 0.32f), 22, callerVip.color.argbInt, 2f)
                else rounded(ctx, pal.glass, 22, pal.glassBorder)
            setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 12), dp(ctx, 12))
        }
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val name = nameOverride
        val initials = name?.split(' ')?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.take(1).uppercase() }
        val avatar = android.widget.FrameLayout(ctx).apply { background = rounded(ctx, if (callerVip != null) callerVip.color.argbInt else pal.avatarBg, 14) }
        if (!initials.isNullOrBlank()) avatar.addView(TextView(ctx).apply {
            text = initials; textSize = 16f; gravity = Gravity.CENTER; setTextColor(if (callerVip != null) callerVip.color.fgInt else pal.onPrimary)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        else avatar.addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_phone, if (callerVip != null) callerVip.color.fgInt else pal.onPrimary, 22),
            android.widget.FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER))
        header.addView(avatar, LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 12), 0, 0, 0)
        }
        texts.addView(TextView(ctx).apply {
            text = ctx.getString(pl.motak.zamowienia.R.string.app_name).uppercase() + " • " + (if (afterCall) "PO ROZMOWIE" else "POŁĄCZENIE")
            textSize = 10.5f
            letterSpacing = 0.09f
            setTextColor(pal.accentText)
        })
        texts.addView(TextView(ctx).apply {
            text = name ?: PhoneUtils.pretty(number)
            textSize = 19f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setTextColor(pal.text)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        })
        texts.addView(TextView(ctx).apply {
            val count = when (orders.size) {
                0 -> "brak zamówień"
                1 -> "1 zamówienie"
                in 2..4 -> "${orders.size} zamówienia"
                else -> "${orders.size} zamówień"
            }
            val regular = history != null && history.doneCount > 0
            text = (if (name != null) PhoneUtils.short(number) + " • " else "") + (if (regular) "stały klient • " else "") + count
            textSize = 12.5f
            setTextColor(pal.sub)
        })
        header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = android.widget.FrameLayout(ctx).apply {
            contentDescription = "Zamknij"
            background = rounded(ctx, pal.tonal, 12, pal.glassBorder)
            setOnClickListener { close(ctx) }
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_close, pal.text, 20),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER))
        }
        header.addView(close, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)))
        headPanel.addView(header)
        if (callerVip != null) headPanel.addView(vipBadge(ctx, callerVip), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 8) })
        // kafelki: zamówienia / mp łącznie / rezygnacje (z historii klienta)
        if (history != null && !history.isEmpty) {
            val tiles = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(ctx, 10), 0, 0) }
            fun tile(v: String, l: String, c: Int, first: Boolean) = tiles.addView(LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = rounded(ctx, pal.tile, 14, pal.glassBorder)
                setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 7))
                addView(TextView(ctx).apply { text = v; textSize = 18f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); setTextColor(c) })
                addView(FitTextView(ctx).apply { text = l; textSize = 11f; setTextColor(pal.sub); isSingleLine = true },
                    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { if (!first) leftMargin = dp(ctx, 8) })
            tile("${history.doneCount + history.openCount}", "zamówienia", pal.text, true)
            tile(pl.motak.zamowienia.data.Stats.fmtMp(history.totalMp).removeSuffix(" mp"), "mp łącznie", pal.accentText, false)
            if (history.unpaidCount > 0) tile("${history.unpaidCount}", "do zapłaty", pal.payFg, false)
            else tile("${history.cancelledCount}", "rezygnacje", if (history.cancelledCount > 0) pal.error else pal.sub, false)
            headPanel.addView(tiles)
        }
        card.addView(headPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = dp(ctx, 12); rightMargin = dp(ctx, 12); bottomMargin = dp(ctx, 4)
        })

        // przeciąganie arkusza (uchwyt / nagłówek) w pionie
        var downY = 0f
        var startY = 0
        val drag = View.OnTouchListener { _, e ->
            val lp = params ?: return@OnTouchListener false
            val bottom = lp.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM
            val centered = lp.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.CENTER_VERTICAL
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - downY).toInt()
                    lp.y = if (centered) startY + dy else (if (bottom) startY - dy else startY + dy).coerceAtLeast(0)
                    root?.let { try { wm(ctx).updateViewLayout(it, lp) } catch (_: Exception) { } }
                    true
                }
                else -> false
            }
        }
        headPanel.setOnTouchListener(drag)
        header.setOnTouchListener(drag)
        handleWrap.setOnTouchListener(drag)

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        card.addView(body)

        // ---- historia klienta (zawsze, także bez otwartych zamówień)
        val openOrders = orders.filter { !it.isCompleted && !it.isCancelled }
        val pastOrders = orders.filter { it.isCompleted || it.isCancelled }
        var historyBlock: View? = null
        var ordersBlock: View? = null

        // ---- zamówienia
        fun rowFor(o: Order): View = orderView(ctx, o, pal) { action ->
                    scope.launch {
                        val app = ctx.applicationContext
                        val repo = OrderRepository(app)
                        withContext(Dispatchers.IO) {
                            when (action) {
                                OverlayAction.COMPLETE -> repo.setCompleted(o, true)
                                OverlayAction.REOPEN -> repo.setCompleted(o, false)
                                OverlayAction.CANCEL -> repo.setCancelled(o, true)
                                OverlayAction.UNCANCEL -> repo.setCancelled(o, false)
                                OverlayAction.DELETE -> repo.delete(o)
                                OverlayAction.PAY_LATER -> repo.setPayLater(o, true)
                                OverlayAction.PAID -> repo.setPayLater(o, false)
                                OverlayAction.STAR -> repo.setStarred(o, !o.starred)
                                OverlayAction.OFFICE -> repo.setPayMode(o, pl.motak.zamowienia.data.PayMode.OFFICE)
                                OverlayAction.CASH -> repo.setPayMode(o, pl.motak.zamowienia.data.PayMode.CASH)
                            }
                        }
                        val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                        val h = withContext(Dispatchers.IO) { ClientHistoryRepo(app).forPhone(number) }
                        show(app, number, updated, afterCall, h, force = true)
                    }
                }
        if (openOrders.isNotEmpty()) {
            val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            openOrders.forEach { o -> list.addView(rowFor(o)) }
            val scroll = ScrollView(ctx).apply { addView(list) }
            val maxH = (ctx.resources.displayMetrics.heightPixels * 0.40).toInt()
            body.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                if (openOrders.size > 2) maxH else ViewGroup.LayoutParams.WRAP_CONTENT))
            ordersBlock = scroll
        } else {
            body.addView(TextView(ctx).apply {
                text = "Brak otwartych zamówień dla tego numeru. Nowe zamówienie:"
                textSize = 15f
                setTextColor(pal.sub)
                setPadding(pad, dp(ctx, 12), pad, dp(ctx, 8))
            })
        }
        // ---- historia klienta + zrealizowane/anulowane: zwinięte „Historia (N) ▾”
        if (history != null || pastOrders.isNotEmpty()) {
            historyBlock = historyView(ctx, history, pal, pastOrders.map { rowFor(it) })
            body.addView(historyBlock)
        }

        // ---- pełny formularz dodawania (jak w aplikacji), przewijany
        val quick = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(ctx, 4), pad, dp(ctx, 4))
        }
        val formScroll = MaxHeightScrollView(ctx, (ctx.resources.displayMetrics.heightPixels * 0.35).toInt()).apply {
            addView(quick)
            visibility = if (orders.isEmpty()) View.VISIBLE else View.GONE
            isFillViewport = false
        }
        // przyciski wyboru: ilość i długość + pole "Inne" w tym samym rzędzie
        var refreshWarehouseUi: () -> Unit = {}
        val fields = mutableListOf<EditText>()
        fun choiceRow(options: List<String>): Triple<LinearLayout, () -> String, (String) -> Unit> {
            var sel = ""
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
            val pills = mutableListOf<TextView>()
            val field = EditText(ctx).apply {
                hint = "Inne"
                setHintTextColor(pal.sub)
                setTextColor(pal.text)
                textSize = 15f
                gravity = Gravity.CENTER
                inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
                imeOptions = EditorInfo.IME_ACTION_DONE
                isSingleLine = true
                background = rounded(ctx, pal.input, 8, pal.outline)
                setPadding(dp(ctx, 6), 0, dp(ctx, 6), 0)
            }
            fun refresh() {
                pills.forEachIndexed { i, v ->
                    val on = options[i] == sel && field.text.isNullOrBlank()
                    v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
                    v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
                }
                refreshWarehouseUi()
                val active = !field.text.isNullOrBlank()
                field.background = rounded(ctx, if (active) pal.primary else pal.input, 8, if (active) null else pal.outline)
                field.setTextColor(if (active) pal.onPrimary else pal.text)
            }
            options.forEachIndexed { i, opt ->
                val v = pill(ctx, opt, pal.tonal, pal.onTonal).apply {
                    setOnClickListener {
                        sel = if (sel == opt && field.text.isNullOrBlank()) "" else opt
                        field.setText("")
                        refresh()
                    }
                }
                pills += v
                row.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { if (i > 0) leftMargin = dp(ctx, 8) })
            }
            field.addTextChangedListener(object : android.text.TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun afterTextChanged(s: android.text.Editable?) {
                    if (!s.isNullOrBlank()) sel = ""
                    refresh()
                }
            })
            row.addView(field, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { leftMargin = dp(ctx, 8) })
            fields += field
            refresh()
            val setter = { v: String ->
                if (v in options) { sel = v; field.setText("") }
                else { sel = ""; field.setText(v.filter { it.isDigit() || it == '.' || it == ',' }) }
                refresh()
            }
            return Triple(row, { field.text.toString().trim().ifBlank { sel } }, setter)
        }
        var doSaveRef: (() -> Unit)? = null
        fun label(t: String) = TextView(ctx).apply {
            text = t; textSize = 12.5f; setTextColor(pal.sub)
            setPadding(dp(ctx, 2), dp(ctx, 4), 0, dp(ctx, 4))
        }

        /** Ilość palet: rząd 1–4, pod spodem pole „Inne” (nie 5 ciasnych kolumn). */
        fun palQtyPicker(): Triple<LinearLayout, () -> String, (String) -> Unit> {
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val (row, get, set) = choiceRow(TitleParts.PAL_QTY)
            // choiceRow kładzie 1–4 i Inne w jednym rzędzie — rozdziel: przyciski i pole „Inne” jeden pod drugim.
            val field = row.getChildAt(row.childCount - 1)
            row.removeView(field)
            box.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val inneLabel = label("Inne (szt.)")
            box.addView(inneLabel)
            box.addView(field, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)).apply { bottomMargin = dp(ctx, 8) })
            return Triple(box, get, set)
        }
        fun input(hintText: String, type: Int, multi: Boolean = false) = EditText(ctx).apply {
            hint = hintText
            setHintTextColor(pal.sub)
            setTextColor(pal.text)
            textSize = 16f
            inputType = type
            if (multi) { minLines = 2; maxLines = 5; gravity = Gravity.TOP or Gravity.START; isSingleLine = false }
            else { isSingleLine = true; imeOptions = EditorInfo.IME_ACTION_NEXT }
            background = rounded(ctx, pal.input, 8, pal.outline)
            setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
            minHeight = dp(ctx, 48)
        }
        val fieldLp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) } }
        // ---- asortyment: Drewno / Palety / Ścinki / Inne (każdy z własnymi polami)
        var assortment = Assortment.DREWNO
        val aRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        val aPills = Assortment.values().map { a -> a to pill(ctx, a.label, pal.tonal, pal.onTonal).apply { textSize = 14f; setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0) } }
        fun vgroup() = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val gDrewno = vgroup(); val gPal = vgroup(); val gScinki = vgroup(); val gInne = vgroup()
        fun refreshAssortment() {
            aPills.forEach { (a, v) ->
                val on = a == assortment
                v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
                v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
            }
            gDrewno.visibility = if (assortment == Assortment.DREWNO) View.VISIBLE else View.GONE
            gPal.visibility = if (assortment == Assortment.PALETY) View.VISIBLE else View.GONE
            gScinki.visibility = if (assortment == Assortment.SCINKI) View.VISIBLE else View.GONE
            gInne.visibility = if (assortment == Assortment.INNE) View.VISIBLE else View.GONE
            refreshWarehouseUi()
        }
        aPills.forEachIndexed { i, (a, v) ->
            v.setOnClickListener { assortment = a; refreshAssortment() }
            aRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f).apply { if (i > 0) leftMargin = dp(ctx, 6) })
        }
        quick.addView(label("Asortyment")); quick.addView(aRow)
        // Drewno: ilość (mp) + długość (cm)
        gDrewno.addView(label("Ilość"))
        val (amountRow, amountValue, amountSet) = choiceRow(TitleParts.AMOUNTS)
        gDrewno.addView(amountRow)
        gDrewno.addView(label("Długość"))
        val (lengthRow, lengthValue, lengthSet) = choiceRow(TitleParts.LENGTHS)
        gDrewno.addView(lengthRow)
        // „Drobno rąbane” – przełącznik pod długością
        var fine = false
        var coarse = false
        val finePill = pill(ctx, "Drobno rąbane", pal.surface, pal.onTonal)
        val coarsePill = pill(ctx, "Grubo rąbane", pal.surface, pal.onTonal)
        fun refreshFine() {
            listOf(Triple(finePill, fine, "Drobno rąbane"), Triple(coarsePill, coarse, "Grubo rąbane")).forEach { (v, on, t) ->
                v.text = if (on) "✓ $t" else t
                v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
                v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
            }
        }
        finePill.setOnClickListener { fine = !fine; if (fine) coarse = false; refreshFine() }
        coarsePill.setOnClickListener { coarse = !coarse; if (coarse) fine = false; refreshFine() }
        refreshFine()
        val splitRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        splitRow.addView(finePill, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f))
        splitRow.addView(coarsePill, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f).apply { leftMargin = dp(ctx, 8) })
        gDrewno.addView(splitRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
        // Palety: ilość 1–4 + Inne, pod spodem Suche/Mokre, potem dostępne rodzaje/długości
        gPal.addView(label("Ilość palet"))
        val (palQtyRow, palQtyValue, palQtySet) = palQtyPicker()
        gPal.addView(palQtyRow)
        gPal.addView(label("Rodzaj"))
        var dry = "suche"
        var palletLength = ""
        var palletWoodKind = ""
        var palletScinki = false
        val dryPills = listOf("suche" to "Suche", "mokre" to "Mokre").map { (k, l) -> k to pill(ctx, l, pal.surface, pal.onTonal) }
        fun refreshDry() = dryPills.forEach { (k, v) ->
            val on = k == dry
            v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
            v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
        }
        val dryRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        dryPills.forEachIndexed { i, (k, v) ->
            v.setOnClickListener {
                if (dry != k) {
                    dry = k
                    palletWoodKind = ""
                    palletScinki = false
                    palletLength = ""
                }
                refreshDry(); refreshWarehouseUi()
            }
            dryRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { if (i > 0) leftMargin = dp(ctx, 6) })
        }
        refreshDry()
        gPal.addView(dryRow)
        val palletTypeChoices = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        gPal.addView(palletTypeChoices, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
        var palletTypeSignature: String? = null

        // Ścinki: ilość (mp)
        gScinki.addView(label("Ilość ścinek (mp)"))
        val (amount2Row, amount2Value, amount2Set) = choiceRow(TitleParts.AMOUNTS)
        gScinki.addView(amount2Row)
        // Inne: opis + ilość + jednostka (pisane z klawiatury)
        gInne.addView(label("Opis (co zamawia)"))
        val descField = input("Opis", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE, multi = true)
        gInne.addView(descField, fieldLp())
        val qtyRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val iqtyField = input("Ilość", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        val iunitField = input("Jednostka (np. szt., worki)", InputType.TYPE_CLASS_TEXT)
        qtyRow.addView(iqtyField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(ctx, 8) })
        qtyRow.addView(iunitField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.4f))
        gInne.addView(qtyRow, fieldLp())
        listOf(gDrewno, gPal, gScinki, gInne).forEach { quick.addView(it) }
        fields += listOf(descField, iqtyField, iunitField)
        refreshAssortment()

        // VIP, cena własna, płatność
        var vip = false
        var vipColorSel = pl.motak.zamowienia.data.VipColor.of(history?.entries?.firstOrNull { it.vip }?.vipColor?.key) ?: pl.motak.zamowienia.data.VipColor.ORANGE
        val vipPill = pill(ctx, "VIP", pal.surface, pal.onTonal)
        fun refreshVip() {
            vipPill.text = if (vip) "✓ VIP" else "VIP"
            vipPill.background = rounded(ctx, pal.surface, 8, if (vip) vipColorSel.argbInt else pal.outline, if (vip) 1.5f else 1f)
            vipPill.setTextColor(if (vip) vipColorSel.argbInt else pal.onTonal)
        }
        var vipDescView: View? = null
        var vipColorRowRef: View? = null
        vipPill.setOnClickListener { vip = !vip; refreshVip(); vipDescView?.visibility = if (vip) View.VISIBLE else View.GONE; vipColorRowRef?.visibility = if (vip) View.VISIBLE else View.GONE }
        refreshVip()
        // opis VIP (np. „teść”) – tylko gdy VIP włączony
        val vipDescField = input("Opis", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        vipDescField.setText(history?.entries?.firstOrNull { it.vip }?.vipDesc.orEmpty())
        // wybór koloru etykiety VIP (per klient)
        val vipColorRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 6)) }
        val colorPills = pl.motak.zamowienia.data.VipColor.values().map { c ->
            c to pill(ctx, c.label.take(4) + ".", pal.surface, pal.onTonal).apply {
                contentDescription = c.label; textSize = 12f; maxLines = 1
            }
        }
        fun refreshColors() {
            colorPills.forEach { (c, v) ->
                val sel = c == vipColorSel
                v.background = if (sel) rounded(ctx, c.argbInt, 8) else rounded(ctx, pal.surface, 8, c.argbInt, 1.5f)
                v.setTextColor(if (sel) c.fgInt else c.argbInt)
            }
            refreshVip()
        }
        colorPills.forEach { (c, v) ->
            v.setOnClickListener { vipColorSel = c; refreshColors() }
            vipColorRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 36), 1f).apply { if (c != pl.motak.zamowienia.data.VipColor.ORANGE) leftMargin = dp(ctx, 4) })
        }
        refreshColors()
        vipColorRow.visibility = if (vip) View.VISIBLE else View.GONE
        vipColorRowRef = vipColorRow
        vipDescView = vipDescField
        vipDescField.visibility = if (vip) View.VISIBLE else View.GONE
        val priceField = input("Cena (zł) – całkowita kwota, opcjonalnie", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        fields += priceField
        val deliveryField = input("wpisz albo wstaw propozycję", InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        fields += deliveryField
        var vehicleSel: pl.motak.zamowienia.data.DeliveryCar? = null
        val vehiclePill = TextView(ctx)
        var payMode = PayMode.CASH

        // v1.66: usunięto „Uzupełnij” / auto-wypełnianie z ostatniego zamówienia
        val addressFieldRef = arrayOfNulls<EditText>(1)
        val phoneFieldRef = arrayOfNulls<EditText>(1)
        val notesFieldRef = arrayOfNulls<EditText>(1)
        if (orders.isNotEmpty()) {
            quick.addView(label("Bieżące zamówienia klienta"))
            orders.take(3).forEach { o ->
                val addr = NotesFields.address(o.notes)
                val info = pill(ctx, "● ${o.title.ifBlank { "(bez tytułu)" }}" + (addr?.let { " • $it" } ?: ""), pal.surface, pal.primary).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(ctx, 8), 0, dp(ctx, 4), 0)
                    maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                    background = rounded(ctx, pal.surface, 8, pal.outline)
                    isClickable = false; isFocusable = false
                }
                quick.addView(info, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44)).apply { bottomMargin = dp(ctx, 6) })
            }
        }

        // telefon (numer dzwoniącego), adres (stały klient), uwagi
        val phoneField = input("Telefon (kilka numerów po przecinku)", InputType.TYPE_CLASS_PHONE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS).apply { setText(PhoneUtils.pretty(number)) }
        // „+” obok pola: kolejne pola (klawiatura jak w głównym), max 4; pierwsze pole = podstawowe
        fun multiRows(primary: EditText, hintBase: String, type: Int, max: Int, onChange: (() -> Unit)? = null): Triple<LinearLayout, () -> List<String>, (String) -> Unit> {
            val extras = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val fields = mutableListOf<EditText>()
            val plus = pill(ctx, "+", pal.surface, pal.primary).apply {
                background = rounded(ctx, pal.surface, 8, pal.primary); gravity = Gravity.CENTER; textSize = 20f; setPadding(0, 0, 0, 0)
            }
            fun refreshPlus() { plus.alpha = if (fields.size + 1 < max) 1f else 0.4f }
            fun watch(et: EditText) {
                if (onChange == null) return
                et.addTextChangedListener(object : android.text.TextWatcher {
                    override fun afterTextChanged(s: android.text.Editable?) { onChange() }
                    override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
                    override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
                })
            }
            watch(primary)
            fun addRow(text: String = "", focus: Boolean = true) {
                if (fields.size + 1 >= max) return
                val et = input("$hintBase ${fields.size + 2}", type).apply { setText(text) }
                watch(et)
                val rm = pill(ctx, "×", pal.surface, pal.sub).apply { gravity = Gravity.CENTER; textSize = 20f; setPadding(0, 0, 0, 0) }
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                row.addView(et, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                row.addView(rm, LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)).apply { leftMargin = dp(ctx, 6) })
                rm.setOnClickListener { fields.remove(et); extras.removeView(row); refreshPlus(); onChange?.invoke() }
                fields.add(et); extras.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 6) })
                refreshPlus()
                if (focus) et.requestFocus()
            }
            plus.setOnClickListener { addRow() }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            (primary.parent as? ViewGroup)?.removeView(primary)
            top.addView(primary, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            top.addView(plus, LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)).apply { leftMargin = dp(ctx, 6) })
            val box = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            box.addView(top); box.addView(extras)
            refreshPlus()
            return Triple(box, { fields.map { it.text.toString().trim() }.filter { it.isNotEmpty() } }, { t: String -> addRow(t, focus = false) })
        }
        var scheduleAddrSugg: () -> Unit = {}
        val (phoneBox, extraPhones, _) = multiRows(phoneField, "Telefon", InputType.TYPE_CLASS_PHONE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 4, onChange = { scheduleAddrSugg() })
        quick.addView(label("Telefon")); quick.addView(phoneBox, fieldLp())
        val addressField = input("Adres", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)
        val addressHint = TextView(ctx).apply { textSize = 12f; setTextColor(pal.sub); visibility = View.GONE; setPadding(dp(ctx, 4), 0, 0, dp(ctx, 6)) }
        // v1.66: bez auto-wypełniania adresu – tylko podpowiedź tekstowa
        history?.lastAddress?.takeIf { addressField.text.isNullOrBlank() }?.let { a ->
            addressHint.text = "Ostatni adres: $a"; addressHint.visibility = View.VISIBLE
        }
        phoneField.setOnFocusChangeListener { _, has ->
            if (!has) scope.launch {
                val h = withContext(Dispatchers.IO) { ClientHistoryRepo(ctx.applicationContext).forPhone(phoneField.text.toString()) }
                val a = h?.lastAddress
                if (!a.isNullOrBlank() && addressField.text.isNullOrBlank()) {
                    addressHint.text = "Ostatni adres: $a"; addressHint.visibility = View.VISIBLE
                }
            }
        }
        addressFieldRef[0] = addressField
        phoneFieldRef[0] = phoneField
        val (addressBox, extraAddresses, _) = multiRows(addressField, "Adres", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS, 4)
        val addrSuggBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        var suggestOrders: List<Order>? = null
        val suggHandler = android.os.Handler(android.os.Looper.getMainLooper())
        var suggJob: Runnable? = null
        fun renderAddrSugg(visible: List<String>) {
            addrSuggBox.removeAllViews()
            if (visible.isEmpty()) { addrSuggBox.visibility = View.GONE; return }
            addressHint.visibility = View.GONE
            addrSuggBox.visibility = View.VISIBLE
            addrSuggBox.background = rounded(ctx, pal.surface, 8, pal.outline)
            visible.forEachIndexed { i, a ->
                if (i > 0) addrSuggBox.addView(View(ctx).apply { setBackgroundColor(pal.outline) }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1))
                addrSuggBox.addView(TextView(ctx).apply {
                    text = a
                    textSize = 16f
                    setTextColor(pal.text)
                    setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10))
                    minHeight = dp(ctx, 48)
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        val next = pl.motak.zamowienia.data.AddressSuggestions.applyToMain(addressField.text.toString(), a)
                        addressField.setText(next)
                        addressField.setSelection(next.length)
                    }
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
        scheduleAddrSugg = {
            suggJob?.let { suggHandler.removeCallbacks(it) }
            val job = Runnable {
                val phones = (listOf(phoneField.text.toString()) + extraPhones()).joinToString(", ")
                scope.launch {
                    val list = withContext(Dispatchers.Default) {
                        val src = suggestOrders ?: withContext(Dispatchers.IO) {
                            pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().all()
                        }.also { suggestOrders = it }
                        pl.motak.zamowienia.data.AddressSuggestions.fromOrders(src, phones)
                    }
                    val now = addressField.text.toString()
                    renderAddrSugg(pl.motak.zamowienia.data.AddressSuggestions.visible(list, now))
                }
            }
            suggJob = job
            suggHandler.postDelayed(job, 300)
        }
        scope.launch {
            suggestOrders = withContext(Dispatchers.IO) { pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().all() }
            scheduleAddrSugg()
        }
        quick.addView(label("Adres")); quick.addView(addressBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        quick.addView(addrSuggBox, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 4); bottomMargin = dp(ctx, 4) })
        quick.addView(addressHint)
        // ---- dojazd: odległość od bazy i dopłata (wyszukiwanie z opóźnieniem, w tle; błędy po cichu)
        var overlayKm: Double? = null
        var overlayApprox = false
        var overlayFee: pl.motak.zamowienia.data.Fee? = null
        val titleNow = arrayOf<() -> String>({ "" })
        val distView = TextView(ctx).apply { textSize = 13f; setTextColor(pal.sub); visibility = View.GONE; setPadding(dp(ctx, 2), dp(ctx, 4), 0, dp(ctx, 2)) }
        val distBtn = pill(ctx, "Dodaj dopłatę do ceny", pal.surface, pal.primary).apply { visibility = View.GONE; background = rounded(ctx, pal.surface, 8, pal.primary) }
        val proposalView = TextView(ctx).apply { textSize = 14f; setTextColor(pal.text); visibility = View.GONE; setPadding(dp(ctx, 2), dp(ctx, 6), 0, dp(ctx, 2)) }
        val insertBtn = pill(ctx, "Wstaw", pal.surface, pal.primary).apply { visibility = View.GONE; background = rounded(ctx, pal.surface, 8, pal.primary) }
        var refreshProposal: () -> Unit = {}
        quick.addView(distView); quick.addView(distBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 36)))
        val distHandler = android.os.Handler(android.os.Looper.getMainLooper())
        var distJob: Runnable? = null
        val distPrefs = pl.motak.zamowienia.data.Prefs(ctx)
        distBtn.setOnClickListener {
            return@setOnClickListener
            @Suppress("UNREACHABLE_CODE") val fee = overlayFee as? pl.motak.zamowienia.data.Fee.Surcharge ?: return@setOnClickListener
            val def = pl.motak.zamowienia.data.Dojazd.defaultTotal(titleNow[0](), pl.motak.zamowienia.data.Prices.from(distPrefs))
            val np = pl.motak.zamowienia.data.Dojazd.applySurcharge(priceField.text.toString(), def, fee.amount)
            if (np != null) priceField.setText(np)
            else notesFieldRef[0]?.let { nf -> nf.setText((nf.text.toString().trim() + "\n" + pl.motak.zamowienia.data.Dojazd.surchargeNote(fee.amount)).trim()) }
            distBtn.visibility = View.GONE
            distView.text = distView.text.toString().replace("dopłata", "dopłata (dodano)")
        }
        addressField.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) {
                scheduleAddrSugg()
                distJob?.let { distHandler.removeCallbacks(it) }
                overlayKm = null; overlayApprox = false; overlayFee = null; distView.visibility = View.GONE; distBtn.visibility = View.GONE
                proposalView.visibility = View.GONE; insertBtn.visibility = View.GONE
                val a = s?.toString()?.trim().orEmpty()
                if (a.length < 6) return
                val job = Runnable {
                    val svc = pl.motak.zamowienia.data.DistanceFactory.create(ctx, distPrefs)
                    kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main).launch {
                        val r = svc.cached(a) ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { svc.lookup(a) }
                        if (r != null && addressField.text.toString().trim() == a) {
                            overlayKm = r.km; overlayApprox = r.approx
                            distBtn.visibility = View.GONE
                            refreshProposal()
                        }
                    }
                }
                distJob = job; distHandler.postDelayed(job, 900)
            }
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        })
        val notesField = input("Uwagi", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, multi = true)
        notesFieldRef[0] = notesField
        quick.addView(label("Uwagi")); quick.addView(notesField, fieldLp())
        // ostrzeżenie o kliencie (podpowiedź z historii: lokalny wpis albo najnowsze notatki), edytowalne; puste = brak
        val warningField = input("Ostrzeżenie (opcjonalnie), np. nie płaci", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        warningField.setText(pl.motak.zamowienia.data.Blacklist.get(ctx, number)?.reason ?: history?.entries?.firstNotNullOfOrNull { it.warning }.orEmpty())
        val orderNoteField = input("Notatka do zamówienia (opcjonalnie)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        quick.addView(label("📝 Notatka do zamówienia")); quick.addView(orderNoteField, fieldLp())
        quick.addView(label("⚠ Ostrzeżenie")); quick.addView(warningField, fieldLp())

        // termin: Dziś / Jutro / kalendarz (wbudowany – okno dialogowe nie działa pewnie nad połączeniem)
        var due: java.time.LocalDate? = null
        var warnedOffDay: java.time.LocalDate? = null
        // v1.48: kalendarz z obciążeniem dni (kolory jak w aplikacji + mp + przeważająca długość) zamiast systemowego DatePicker
        val calendar = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val calOrders = arrayOf<List<Order>>(emptyList())
        val calDoneDays = arrayOf<Set<java.time.LocalDate>>(emptySet())
        var calMonth = java.time.YearMonth.now()
        val onCalPick = arrayOf<(java.time.LocalDate) -> Unit>({ })
        fun toArgb(c: androidx.compose.ui.graphics.Color): Int = android.graphics.Color.argb((c.alpha * 255).toInt(), (c.red * 255).toInt(), (c.green * 255).toInt(), (c.blue * 255).toInt())
        fun renderCal() {
            calendar.removeAllViews()
            val cp = pl.motak.zamowienia.data.Prefs(ctx)
            val limit = pl.motak.zamowienia.data.Capacity.parseLimit(cp.dailyLimit)
            val wd = pl.motak.zamowienia.data.Capacity.parseWorkDays(cp.workDays)
            val ov = pl.motak.zamowienia.data.Capacity.parseOverrides(cp.dayOverrides)
            val loads = pl.motak.zamowienia.data.Capacity.loadByDay(calOrders[0])
            val lens = pl.motak.zamowienia.data.Capacity.lengthsByDay(calOrders[0])
            val dark = (ctx.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val today = java.time.LocalDate.now()
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            fun nav(t: String, d: Long) = TextView(ctx).apply {
                text = t; textSize = 22f; gravity = Gravity.CENTER; setTextColor(pal.accentText)
                setOnClickListener { calMonth = calMonth.plusMonths(d); renderCal() }
            }
            head.addView(nav("‹", -1), LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 44)))
            head.addView(TextView(ctx).apply {
                text = pl.motak.zamowienia.ui.monthTitle(calMonth); textSize = 17f; gravity = Gravity.CENTER; setTextColor(pal.text)
                typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f))
            head.addView(nav("›", 1), LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 44)))
            calendar.addView(head)
            val names = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd").forEach { names.addView(TextView(ctx).apply { text = it; textSize = 13f; gravity = Gravity.CENTER; setTextColor(pal.sub) }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)) }
            calendar.addView(names)
            val lead = calMonth.atDay(1).dayOfWeek.value - 1
            val len = calMonth.lengthOfMonth()
            val rows = (lead + len + 6) / 7
            for (r in 0 until rows) {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                for (c in 0 until 7) {
                    val n = r * 7 + c - lead + 1
                    val lp = LinearLayout.LayoutParams(0, dp(ctx, 62), 1f).apply { setMargins(dp(ctx, 2), dp(ctx, 2), dp(ctx, 2), dp(ctx, 2)) }
                    if (n < 1 || n > len) { row.addView(View(ctx), lp); continue }
                    val d = calMonth.atDay(n)
                    val working = pl.motak.zamowienia.data.Capacity.isWorking(d, wd, ov, cp.holidays)
                    val load = loads[d] ?: 0.0
                    val col = pl.motak.zamowienia.ui.LoadColors.of(load, limit, working)
                    val allDone = d in calDoneDays[0]
                    val bg = if (allDone) toArgb(col.copy(alpha = 0.28f)) else toArgb(pl.motak.zamowienia.ui.LoadColors.cellBg(col, dark))
                    val fg = if (allDone) pal.sub else toArgb(pl.motak.zamowienia.ui.LoadColors.cellFg(col, dark))
                    val past = d.isBefore(today)
                    val cell = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                        background = rounded(ctx, bg, 10, if (d == due) pal.primary else if (d == today) fg else null, if (d == due) 4f else 2f)
                        alpha = if (past) 0.4f else 1f
                        addView(TextView(ctx).apply { text = "$n"; textSize = 17f; gravity = Gravity.CENTER; setTextColor(fg); typeface = Typeface.create("sans-serif", if (working) Typeface.BOLD else Typeface.NORMAL)
                            if (cp.holidays && pl.motak.zamowienia.data.Holidays.name(d) != null) paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG })
                        if (load > 0) addView(TextView(ctx).apply { text = Stats.fmtNum(load); textSize = 11f; gravity = Gravity.CENTER; setTextColor(fg); isSingleLine = true })
                        pl.motak.zamowienia.data.Capacity.dominantLength(lens[d])?.let { L -> addView(TextView(ctx).apply { text = L; textSize = 9.5f; gravity = Gravity.CENTER; setTextColor(fg); isSingleLine = true }) }
                        if (!past) setOnClickListener { onCalPick[0](d) }
                    }
                    row.addView(cell, lp)
                }
                calendar.addView(row)
            }
        }
        // wyraźny kafel „Wybierz datę” (ok. 80 dp, zawsze tło i obramowanie akcentu)
        val dueTile = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
            isClickable = true
            minimumHeight = dp(ctx, 80)
        }
        val dueCaption = TextView(ctx).apply { text = "Termin"; textSize = 15f; setTextColor(pal.sub) }
        val dueText = TextView(ctx).apply { textSize = 21f; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD) }
        val dueHint = TextView(ctx).apply { text = "dotknij, aby wybrać"; textSize = 13f; setTextColor(pal.sub) }
        dueTile.addView(dueCaption); dueTile.addView(dueText); dueTile.addView(dueHint)
        val quickPills = pl.motak.zamowienia.ui.DateLabels.quick(java.time.LocalDate.now()).map { (l, d) ->
            Triple(l.replace("tygodnie", "tyg.").replace("tydzień", "tydz.").replace("miesiąc", "mies."), d, pill(ctx, l.replace("tygodnie", "tyg.").replace("tydzień", "tydz.").replace("miesiąc", "mies."), pal.tonal, pal.onTonal).apply {
                textSize = 13f; setPadding(dp(ctx, 2), 0, dp(ctx, 2), 0)
            })
        }
        fun refreshDue() {
            val d = due
            val gold = pl.motak.zamowienia.ui.DueMark.GOLD.toInt()
            val bg = android.graphics.Color.argb(
                255,
                ((android.graphics.Color.red(pal.sheet) * 0.80 + 0xD4 * 0.20).toInt()).coerceIn(0, 255),
                ((android.graphics.Color.green(pal.sheet) * 0.80 + 0xA0 * 0.20).toInt()).coerceIn(0, 255),
                ((android.graphics.Color.blue(pal.sheet) * 0.80 + 0x17 * 0.20).toInt()).coerceIn(0, 255),
            )
            dueTile.background = rounded(ctx, bg, 14, gold, pl.motak.zamowienia.ui.DueMark.BORDER_DP)
            dueText.text = d?.let { "📅  " + pl.motak.zamowienia.ui.DateLabels.long(it) } ?: "📅  Wybierz datę"
            dueText.setTextColor(if (pal.dark) pl.motak.zamowienia.ui.DueMark.GOLD_TEXT_DARK.toInt() else pl.motak.zamowienia.ui.DueMark.GOLD_TEXT.toInt())
            dueHint.visibility = if (d != null) View.GONE else View.VISIBLE
            quickPills.forEach { (_, qd, v) ->
                val on = d == qd
                v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
                v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
            }
        }
        dueTile.setOnClickListener {
            if (calendar.visibility != View.VISIBLE) {
                // kalendarz otwiera się na bieżącym wyborze
                val sel = due ?: java.time.LocalDate.now()
                calMonth = java.time.YearMonth.from(sel)
                renderCal()
                calendar.visibility = View.VISIBLE
            } else calendar.visibility = View.GONE
        }
        onCalPick[0] = { d -> due = d; renderCal(); refreshDue() }
        quick.addView(dueTile, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
        val dueRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        quickPills.forEachIndexed { i, (_, qd, v) ->
            v.setOnClickListener { due = if (due == qd) null else qd; calendar.visibility = View.GONE; refreshDue() }
            dueRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { if (i > 0) leftMargin = dp(ctx, 5) })
        }
        quick.addView(dueRow)
        quick.addView(calendar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
        refreshDue()

        // najbliższa wolna data (limit mp na dzień, dni pracy z Ustawień)
        val planPrefs = pl.motak.zamowienia.data.Prefs(ctx)
        val freePill = pill(ctx, "", pal.surface, pal.primary).apply {
            visibility = View.GONE; textSize = 13.5f; maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(ctx, 12), 0, dp(ctx, 8), 0)
            background = rounded(ctx, pal.surface, 10, pal.outline)
        }
        var allOpenOrders: List<Order> = emptyList()
        var freeDate: java.time.LocalDate? = null
        fun currentTitle(): String = when (assortment) {
            Assortment.DREWNO -> OrderTitle(assortment, TitleParts.normalizeAmount(amountValue()), TitleParts.normalizeLength(lengthValue()), fine = fine, coarse = coarse)
            Assortment.PALETY -> OrderTitle(assortment, length = TitleParts.normalizeLength(palletLength), palQty = palQtyValue(), dry = dry, woodKind = palletWoodKind, palScinki = palletScinki)
            Assortment.SCINKI -> OrderTitle(assortment, amount = TitleParts.normalizeAmount(amount2Value()))
            Assortment.INNE -> OrderTitle(assortment, desc = descField.text.toString(), qty = iqtyField.text.toString(), unit = iunitField.text.toString())
        }.title
        titleNow[0] = { currentTitle() }
        var warehouseOrders: List<Order> = emptyList()
        var warehouseStock = emptyMap<pl.motak.zamowienia.data.StockId, pl.motak.zamowienia.data.StockEntry>()
        var warehouseAvail = emptyMap<pl.motak.zamowienia.data.StockId, Double?>()
        var warehouseKnown = emptySet<String>()
        var warehouseCacheReady = false
        fun ensureWarehouseCache() {
            if (warehouseCacheReady) return
            val warehouse = pl.motak.zamowienia.data.Warehouse
            warehouseStock = warehouse.load(ctx)
            warehouseAvail = warehouse.availableForForm(ctx, warehouseOrders, null)
            warehouseKnown = warehouse.knownWoodNorms(warehouseStock)
            warehouseCacheReady = true
        }
        fun refreshPalletStocks() {
            if (assortment != Assortment.PALETY) return
            ensureWarehouseCache()
            val warehouse = pl.motak.zamowienia.data.Warehouse
            val available = warehouseAvail
            val known = warehouseKnown
            val titleNowPal = OrderTitle(Assortment.PALETY, length = TitleParts.normalizeLength(palletLength), palQty = palQtyValue().ifBlank { "1" }, dry = dry, woodKind = palletWoodKind, palScinki = palletScinki).title
            val currentId = warehouse.stockId(titleNowPal, known)
            val choices = warehouse.palletChoices(available, dry == "mokre", currentId)
            val sig = dry + "|" + currentId?.key.orEmpty() + "|" + choices.joinToString { it.id.key + ":" + it.free }
            if (sig == palletTypeSignature) return
            palletTypeSignature = sig
            palletTypeChoices.removeAllViews()
            if (choices.isEmpty()) {
                palletTypeChoices.addView(TextView(ctx).apply {
                    text = "Brak stanu"
                    textSize = 15f
                    setTextColor(pal.sub)
                    setPadding(dp(ctx, 2), dp(ctx, 4), 0, dp(ctx, 8))
                })
                return
            }
            choices.chunked(2).forEach { rowItems ->
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                rowItems.forEachIndexed { i, ch ->
                    val sel = currentId?.key == ch.id.key
                    val countTxt = warehouse.tileLabel(ch.free)
                    val color = when {
                        sel -> pal.onPrimary
                        warehouse.level(ch.free) == 2 -> pal.error
                        warehouse.level(ch.free) == 1 -> 0xFFE08300.toInt()
                        else -> pal.onTonal
                    }
                    val cell = LinearLayout(ctx).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        background = rounded(ctx, if (sel) pal.primary else pal.surface, 11, if (sel) null else pal.outline)
                        alpha = if (ch.exhausted && !sel) 0.45f else 1f
                        setPadding(dp(ctx, 10), 0, dp(ctx, 8), 0)
                        isClickable = true
                        isFocusable = true
                        contentDescription = ch.label + ", dostępne " + countTxt
                        setOnClickListener {
                            if (sel) {
                                palletWoodKind = ""; palletScinki = false; palletLength = ""
                            } else {
                                palletWoodKind = ch.woodKind
                                palletScinki = ch.scinki
                                palletLength = ch.length
                                dry = if (ch.wet) "mokre" else "suche"
                                if (palQtyValue().isBlank()) palQtySet("1")
                                refreshDry()
                            }
                            palletTypeSignature = null
                            refreshWarehouseUi()
                        }
                    }
                    cell.addView(TextView(ctx).apply {
                        text = ch.label
                        textSize = 17f
                        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                        setTextColor(if (sel) pal.onPrimary else pal.onTonal)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { rightMargin = dp(ctx, 6) })
                    val countBg = android.graphics.Color.argb(
                        if (sel) 56 else 46,
                        android.graphics.Color.red(color),
                        android.graphics.Color.green(color),
                        android.graphics.Color.blue(color),
                    )
                    cell.addView(TextView(ctx).apply {
                        text = countTxt
                        textSize = 15f
                        typeface = Typeface.DEFAULT_BOLD
                        setTextColor(color)
                        background = rounded(ctx, countBg, 50)
                        setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3))
                    }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    val lp = if (rowItems.size == 1) {
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 60))
                    } else {
                        LinearLayout.LayoutParams(0, dp(ctx, 60), 1f).apply { if (i > 0) leftMargin = dp(ctx, 8) }
                    }
                    row.addView(cell, lp)
                }
                palletTypeChoices.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
            }
        }
        refreshWarehouseUi = { refreshPalletStocks() }
        // Room + wersja magazynu po synchronizacji: obserwuj tylko przez czas obecności formularza.
        var stockJob: kotlinx.coroutines.Job? = null
        quick.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                stockJob?.cancel()
                stockJob = scope.launch {
                    withContext(Dispatchers.IO) { pl.motak.zamowienia.data.Warehouse.ensureLedger(ctx) }
                    kotlinx.coroutines.flow.combine(
                        pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().observeAll(),
                        pl.motak.zamowienia.data.Warehouse.version,
                    ) { orders, _ -> orders }
                        .map { orders ->
                            val warehouse = pl.motak.zamowienia.data.Warehouse
                            val doc = warehouse.loadDoc(ctx)
                            val stock = doc.entries()
                            Triple(orders, stock, warehouse.availableForForm(orders, stock, null, doc.ledger) to warehouse.knownWoodNorms(stock))
                        }
                        .flowOn(Dispatchers.Default)
                        .collect { (orders, stock, availKnown) ->
                            warehouseOrders = orders
                            warehouseStock = stock
                            warehouseAvail = availKnown.first
                            warehouseKnown = availKnown.second
                            warehouseCacheReady = true
                            refreshPalletStocks()
                        }
                }
            }
            override fun onViewDetachedFromWindow(v: View) { stockJob?.cancel(); stockJob = null }
        })
        fun refreshFree() {
            if (assortment == Assortment.PALETY) refreshPalletStocks()

            val limit = pl.motak.zamowienia.data.Capacity.parseLimit(planPrefs.dailyLimit)
            val wd = pl.motak.zamowienia.data.Capacity.parseWorkDays(planPrefs.workDays)
            val ov = pl.motak.zamowienia.data.Capacity.parseOverrides(planPrefs.dayOverrides)
            val mp = pl.motak.zamowienia.data.Capacity.mpOf(currentTitle())
            val f = pl.motak.zamowienia.data.Capacity.firstFree(allOpenOrders, mp, limit, working = { pl.motak.zamowienia.data.Capacity.isWorking(it, wd, ov, planPrefs.holidays) })
            freeDate = f?.date
            if (f == null) { freePill.visibility = View.GONE; return }
            val color = pl.motak.zamowienia.ui.LoadColors.of(f.used + mp, limit, true).let { android.graphics.Color.argb((it.alpha * 255).toInt(), (it.red * 255).toInt(), (it.green * 255).toInt(), (it.blue * 255).toInt()) }
            val sp = android.text.SpannableStringBuilder("●  ")
            sp.setSpan(android.text.style.ForegroundColorSpan(color), 0, 1, 0)
            sp.append("Wolny termin: ${pl.motak.zamowienia.ui.DateLabels.short(f.date)} (zajęte ${Stats.fmtNum(f.used)}/${Stats.fmtNum(limit)} mp)")
            freePill.text = sp
            freePill.visibility = View.VISIBLE
        }
        freePill.setOnClickListener { freeDate?.let { due = it; calendar.visibility = View.GONE; refreshDue() } }
        quick.addView(freePill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44)).apply { bottomMargin = dp(ctx, 8) })
        scope.launch {
            warehouseOrders = withContext(Dispatchers.IO) { pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().all() }
            allOpenOrders = withContext(Dispatchers.IO) { pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().all().filter { !it.isCompleted } }
            calOrders[0] = allOpenOrders
            calDoneDays[0] = withContext(Dispatchers.IO) {
                val openDays = allOpenOrders.mapNotNull { Format.dueDate(it.due) }.toSet()
                pl.motak.zamowienia.data.AppDatabase.get(ctx.applicationContext).orders().all()
                    .filter { it.isCompleted && !it.deleted && !it.isCancelled }
                    .mapNotNull { pl.motak.zamowienia.data.OrderGroups.completedAt(it) }.toSet() - openDays
            }
            if (calendar.visibility == View.VISIBLE) renderCal()
            refreshFree()
        }
        // ilość zmienia się w różnych polach – odświeżaj podpowiedź, dopóki formularz jest w oknie
        var wasAttached = false
        val freeTick = object : Runnable {
            override fun run() {
                if (quick.isAttachedToWindow) wasAttached = true else if (wasAttached) return
                refreshFree(); quick.postDelayed(this, 1000)
            }
        }
        quick.postDelayed(freeTick, 600)

        // gwiazdka + lista (gdy kilka)
        val prefs = pl.motak.zamowienia.data.Prefs(ctx)
        var starred = false
        val starPill = pill(ctx, "☆ Gwiazdka", pal.surface, pal.onTonal).apply { background = rounded(ctx, pal.surface, 8, pal.outline) }
        starPill.setOnClickListener {
            starred = !starred
            starPill.text = if (starred) "★ Gwiazdka" else "☆ Gwiazdka"
            starPill.background = rounded(ctx, pal.surface, 8, if (starred) pal.primary else pal.outline)
            starPill.setTextColor(if (starred) pal.primary else pal.onTonal)
        }
        val starVipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        starVipRow.addView(starPill, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f))
        quick.addView(starVipRow)
        // przycisk VIP po lewej, obok niego pole „Opis VIP” (wypełnia resztę wiersza; widoczne gdy VIP włączony)
        val vipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        vipRow.addView(vipPill, LinearLayout.LayoutParams(dp(ctx, 96), dp(ctx, 44)))
        vipDescField.hint = "Opis"
        vipRow.addView(vipDescField, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f).apply { leftMargin = dp(ctx, 8) })
        quick.addView(vipRow)
        quick.addView(vipColorRow)
        quick.addView(label("Cena (zł)")); quick.addView(priceField, fieldLp())
        // dostawa (transport) i auto: małe do 5 mp / duże do 10 mp
        run {
            val dp0 = pl.motak.zamowienia.data.Prefs(ctx)
            val defV = pl.motak.zamowienia.data.DeliveryCar.of(dp0.defaultVehicle) ?: pl.motak.zamowienia.data.DeliveryCar.SMALL
            val warnView = TextView(ctx).apply { textSize = 13f; setTextColor(pal.error); visibility = View.GONE; setPadding(dp(ctx, 2), dp(ctx, 2), 0, dp(ctx, 4)) }
            fun refreshVeh() {
                val cur = vehicleSel ?: defV
                vehiclePill.text = "🚚  " + cur.label + "  (zmień)"
                val w = if (dp0.vehicleWarn) pl.motak.zamowienia.data.DeliveryCar.warning(pl.motak.zamowienia.data.Capacity.mpOf(currentTitle()), cur) else null
                warnView.text = w?.let { "⚠ $it" }.orEmpty(); warnView.visibility = if (w != null) View.VISIBLE else View.GONE
            }
            vehiclePill.apply {
                gravity = Gravity.CENTER; textSize = 15f; setTextColor(pal.onTonal); background = rounded(ctx, pal.surface, 8, pal.outline)
                setOnClickListener { vehicleSel = if ((vehicleSel ?: defV) == pl.motak.zamowienia.data.DeliveryCar.SMALL) pl.motak.zamowienia.data.DeliveryCar.LARGE else pl.motak.zamowienia.data.DeliveryCar.SMALL; refreshVeh(); refreshProposal() }
            }
            quick.addView(label("Dostawa, zł")); quick.addView(deliveryField, fieldLp())
            quick.addView(vehiclePill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 44)).apply { bottomMargin = dp(ctx, 4) })
            quick.addView(warnView)
            quick.addView(proposalView)
            quick.addView(insertBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 40)).apply { bottomMargin = dp(ctx, 8) })
            refreshProposal = {
                val km = overlayKm
                if (km == null) {
                    overlayFee = null
                    distView.visibility = View.GONE
                    proposalView.visibility = View.GONE
                    insertBtn.visibility = View.GONE
                } else {
                    val sel = vehicleSel ?: defV
                    val car = pl.motak.zamowienia.data.Dojazd.feeCar(pl.motak.zamowienia.data.Capacity.mpOf(currentTitle()), sel)
                    val fee = pl.motak.zamowienia.data.Dojazd.feeFor(km, pl.motak.zamowienia.data.Dojazd.parseTiers(distPrefs.distTiersFor(car)))
                    overlayFee = fee
                    distView.text = "📍 " + pl.motak.zamowienia.data.Dojazd.chipText(km, overlayApprox, fee)
                    distView.visibility = View.VISIBLE
                    val label = pl.motak.zamowienia.data.Dojazd.proposalLabel(fee, car, km)
                    if (label != null) {
                        proposalView.text = label
                        proposalView.visibility = View.VISIBLE
                        insertBtn.visibility = View.VISIBLE
                    } else {
                        proposalView.visibility = View.GONE
                        insertBtn.visibility = View.GONE
                    }
                }
            }
            insertBtn.setOnClickListener {
                val t = pl.motak.zamowienia.data.Dojazd.deliveryText(overlayFee)
                if (t.isNotBlank()) deliveryField.setText(t)
            }
            refreshVeh()
            refreshProposal()
            val tick = object : Runnable { override fun run() { if (!quick.isAttachedToWindow) return; refreshVeh(); refreshProposal(); quick.postDelayed(this, 900) } }
            quick.post(tick)
        }
        // cena orientacyjna (ilość × cena z Ustawień) z przyciskiem wstawienia do pola Cena
        val estView = TextView(ctx).apply { textSize = 13f; setTextColor(pal.sub); visibility = View.GONE; setPadding(dp(ctx, 2), dp(ctx, 2), 0, dp(ctx, 2)) }
        val estBtn = pill(ctx, "Wstaw do ceny", pal.surface, pal.primary).apply { visibility = View.GONE; background = rounded(ctx, pal.surface, 8, pal.primary) }
        quick.addView(estView); quick.addView(estBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 36)).apply { bottomMargin = dp(ctx, 8) })
        var estTotal = 0.0
        fun refreshEst() {
            val e = Stats.estimate(currentTitle(), pl.motak.zamowienia.data.Prices.from(distPrefs))
            if (e == null) { estView.visibility = View.GONE; estBtn.visibility = View.GONE; return }
            estTotal = e.second
            estView.text = "Cena orientacyjna: " + e.first; estView.visibility = View.VISIBLE
            val totalTxt = Stats.compactNum(Stats.fmtNum(e.second))
            estBtn.visibility = if (priceField.text.toString() == totalTxt) View.GONE else View.VISIBLE
        }
        estBtn.setOnClickListener { priceField.setText(Stats.compactNum(Stats.fmtNum(estTotal))); refreshEst() }
        var estAttached = false
        val estTick = object : Runnable {
            override fun run() {
                if (quick.isAttachedToWindow) estAttached = true else if (estAttached) return
                refreshEst(); quick.postDelayed(this, 700)
            }
        }
        quick.postDelayed(estTick, 500)
        var listId = prefs.defaultList ?: prefs.selectedLists.firstOrNull().orEmpty()
        val lists = prefs.selectedLists.map { it to (prefs.listNames[it] ?: "Lista") }.sortedBy { it.second.lowercase() }
        if (lists.size > 1) {
            quick.addView(label("Lista"))
            val listRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
            val listPills = lists.map { (id, name) -> id to pill(ctx, name, pal.tonal, pal.onTonal) }
            fun refreshLists() = listPills.forEach { (id, v) ->
                v.background = rounded(ctx, if (id == listId) pal.primary else pal.surface, 8, if (id == listId) null else pal.outline)
                v.setTextColor(if (id == listId) pal.onPrimary else pal.onTonal)
            }
            listPills.forEachIndexed { i, (id, v) ->
                v.setOnClickListener { listId = id; refreshLists() }
                listRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f).apply { if (i > 0) leftMargin = dp(ctx, 8) })
            }
            refreshLists()
            quick.addView(listRow)
        }
        // dokument: Brak / Paragon / Faktura (+ NIP z sumą kontrolną i nazwa firmy)
        quick.addView(label("Dokument"))
        var docKind: pl.motak.zamowienia.data.DocKind? = null
        val nipField = input("NIP (10 cyfr, spacje i myślniki dozwolone)", InputType.TYPE_CLASS_PHONE)
        val firmaField = input("Nazwa firmy (opcjonalnie)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS)
        fields += listOf(nipField, firmaField)
        val docPills = listOf<Pair<pl.motak.zamowienia.data.DocKind?, TextView>>(
            null to pill(ctx, "Brak", pal.surface, pal.onTonal),
            pl.motak.zamowienia.data.DocKind.RECEIPT to pill(ctx, "Paragon", pal.surface, pal.onTonal),
            pl.motak.zamowienia.data.DocKind.INVOICE to pill(ctx, "Faktura", pal.surface, pal.onTonal),
        )
        fun refreshDoc() {
            docPills.forEach { (k, v) ->
                val sel = k == docKind
                v.background = rounded(ctx, pal.surface, 8, if (sel) 0xFFFF9800.toInt() else pal.outline, if (sel) 1.5f else 1f)
                v.setTextColor(if (sel) 0xFFFF9800.toInt() else pal.onTonal)
            }
            val inv = docKind == pl.motak.zamowienia.data.DocKind.INVOICE
            nipField.visibility = if (inv) View.VISIBLE else View.GONE
            (nipField.parent as? View)?.visibility = nipField.visibility
            firmaField.visibility = if (inv) View.VISIBLE else View.GONE
        }
        val docRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        docPills.forEachIndexed { i, (k, v) ->
            v.setOnClickListener { docKind = k; nipField.error = null; refreshDoc() }
            docRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 44), 1f).apply { if (i > 0) leftMargin = dp(ctx, 8) })
        }
        quick.addView(docRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 8) })
        // NIP + „Pobierz dane” (Biała lista MF): nazwa firmy i adres (gdy pusty)
        val nipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val nipBtn = pill(ctx, "Pobierz dane", pal.surface, pal.primary).apply { background = rounded(ctx, pal.surface, 8, pal.primary); gravity = Gravity.CENTER; setPadding(dp(ctx, 10), 0, dp(ctx, 10), 0) }
        nipBtn.setOnClickListener {
            val raw = nipField.text.toString()
            if (!pl.motak.zamowienia.data.Nip.isValid(raw)) { nipField.error = "Niepoprawny NIP (suma kontrolna)"; return@setOnClickListener }
            nipBtn.isEnabled = false; nipBtn.text = "…"
            scope.launch {
                val r = withContext(Dispatchers.IO) { pl.motak.zamowienia.data.NipLookup.fetch(raw) }
                nipBtn.isEnabled = true; nipBtn.text = "Pobierz dane"
                when (r) {
                    is pl.motak.zamowienia.data.NipLookup.Result.Found -> {
                        firmaField.setText(r.company.name)
                        if (addressField.text.isNullOrBlank()) r.company.address?.let { addressField.setText(it) }
                        android.widget.Toast.makeText(ctx, "Pobrano: " + r.company.name, android.widget.Toast.LENGTH_SHORT).show()
                    }
                    is pl.motak.zamowienia.data.NipLookup.Result.NotFound -> android.widget.Toast.makeText(ctx, "Nie znaleziono NIP w wykazie MF", android.widget.Toast.LENGTH_LONG).show()
                    is pl.motak.zamowienia.data.NipLookup.Result.Error -> android.widget.Toast.makeText(ctx, r.message, android.widget.Toast.LENGTH_LONG).show()
                }
            }
        }
        nipRow.addView(nipField, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        nipRow.addView(nipBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 48)).apply { leftMargin = dp(ctx, 6) })
        quick.addView(nipRow, fieldLp()); quick.addView(firmaField, fieldLp())
        refreshDoc()
        // v1.66: usunięto auto-uzupełnianie formularza z ostatniego zamówienia
        // forma płatności (na dole): rozwijana lista – gotówka przy odbiorze / zapłaci później / zapłacone w biurze
        quick.addView(label("Forma płatności"))
        val payHead = TextView(ctx).apply {
            textSize = 15f; setTextColor(pal.text); gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 14), 0, dp(ctx, 14), 0); background = rounded(ctx, pal.surface, 10, pal.outline)
        }
        val payList = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        fun refreshPay() { payHead.text = payMode.label + "  ▾" }
        PayMode.values().forEach { m ->
            payList.addView(pill(ctx, m.label, pal.tonal, pal.onTonal).apply {
                textSize = 14f; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(ctx, 14), 0, dp(ctx, 14), 0)
                setOnClickListener { payMode = m; refreshPay(); payList.visibility = View.GONE }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 42)).apply { topMargin = dp(ctx, 4) })
        }
        payHead.setOnClickListener { payList.visibility = if (payList.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        refreshPay()
        quick.addView(payHead, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)))
        quick.addView(payList, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 10) })
        fields += listOf(phoneField, addressField, notesField, warningField, vipDescField, orderNoteField)

        val save = pill(ctx, "Zapisz zamówienie", pal.primary, pal.onPrimary)
        val saveFooter = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(ctx, 4), pad, dp(ctx, 4))
            visibility = formScroll.visibility
            addView(save, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 52)))
            addView(pill(ctx, "Zamknij", pal.tonal, pal.sub).apply {
                setOnClickListener { close(ctx) }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)))
        }
        body.addView(formScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fields.forEach { f ->
            f.setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_UP) {
                    editing = true
                    // klawiatura: okno nakładki przyjmuje fokus, przesuwamy je do góry
                    setFocusable(ctx, true)
                    moveTop(ctx)
                    v.requestFocus()
                    v.post { ctx.getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }
                }
                false
            }
        }

        val doSave = saveAction@{
            if (!save.isEnabled) return@saveAction
            val t = when (assortment) {
                Assortment.DREWNO -> OrderTitle(assortment, TitleParts.normalizeAmount(amountValue()), TitleParts.normalizeLength(lengthValue()), fine = fine, coarse = coarse)
                Assortment.PALETY -> OrderTitle(assortment, length = TitleParts.normalizeLength(palletLength), palQty = palQtyValue(), dry = dry, woodKind = palletWoodKind, palScinki = palletScinki)
                Assortment.SCINKI -> OrderTitle(assortment, amount = TitleParts.normalizeAmount(amount2Value()))
                Assortment.INNE -> OrderTitle(assortment, desc = descField.text.toString(), qty = iqtyField.text.toString(), unit = iunitField.text.toString())
            }.title
            if (t.isEmpty()) {
                if (assortment == Assortment.DREWNO) fields.first().error = "Wybierz ilość / długość"
                else android.widget.Toast.makeText(ctx.applicationContext, "Uzupełnij ilość / opis", android.widget.Toast.LENGTH_SHORT).show()
                formScroll.smoothScrollTo(0, 0)
            } else if (docKind == pl.motak.zamowienia.data.DocKind.INVOICE && nipField.text.isNotBlank() && !pl.motak.zamowienia.data.Nip.isValid(nipField.text.toString())) {
                nipField.error = "Niepoprawny NIP (suma kontrolna)"
                formScroll.smoothScrollTo(0, nipField.top)
            } else if (due != null && warnedOffDay != due && Format.dueToRfc(due) != null && run {
                    val wd = pl.motak.zamowienia.data.Capacity.parseWorkDays(planPrefs.workDays)
                    val ov = pl.motak.zamowienia.data.Capacity.parseOverrides(planPrefs.dayOverrides)
                    val d = due!!
                    val hn = if (planPrefs.holidays) pl.motak.zamowienia.data.Holidays.name(d) else null
                    pl.motak.zamowienia.data.Holidays.warning(d, pl.motak.zamowienia.data.Capacity.isWorking(d, wd, ov, planPrefs.holidays), hn)?.also {
                        warnedOffDay = d
                        save.text = "Zapisz mimo to"
                        android.widget.Toast.makeText(ctx.applicationContext, it.replace(" Zapisać mimo to?", " Dotknij „Zapisz mimo to”, aby potwierdzić."), android.widget.Toast.LENGTH_LONG).show()
                    } != null
                }) {
                // ostrzeżenie o dniu wolnym: drugie dotknięcie zapisuje
            } else {
                save.isEnabled = false
                save.alpha = 0.5f
                val phone = (listOf(phoneField.text.toString().trim().ifBlank { number }) + extraPhones()).joinToString(", ")
                val addrText = NotesFields.joinAddresses(listOf(addressField.text.toString()) + extraAddresses()).ifBlank { null }
                val warningText = warningField.text.toString()
                val order = Order(
                    title = t,
                    notes = NotesFields.applyPayMode("", NotesFields.withAddress(
                        NotesFields.withExtra(notesField.text.toString().trim(), vip, priceField.text.toString(), assortment == Assortment.INNE, overlayKm?.let { pl.motak.zamowienia.data.Dojazd.kmInt(it) },
                            docKind?.let { k -> pl.motak.zamowienia.data.DocInfo(k, pl.motak.zamowienia.data.Nip.digits(nipField.text.toString()).takeIf { it.isNotEmpty() }, firmaField.text.toString().trim().ifEmpty { null }) },
                            delivery = deliveryField.text.toString().takeIf { it.isNotBlank() },
                            vehicle = vehicleSel ?: (pl.motak.zamowienia.data.DeliveryCar.of(pl.motak.zamowienia.data.Prefs(ctx).defaultVehicle) ?: pl.motak.zamowienia.data.DeliveryCar.SMALL).takeIf { deliveryField.text.toString().isNotBlank() }, vipDesc = vipDescField.text.toString(), vipColor = vipColorSel, note = orderNoteField.text.toString()), addrText), payMode),
                    due = Format.dueToRfc(due),
                    starred = starred,
                    listId = listId,
                )
                scope.launch {
                    val app = ctx.applicationContext
                    val repo = OrderRepository(app)
                    withContext(Dispatchers.IO) { repo.save(order, phone, warning = warningText) } // zapis + natychmiastowa synchronizacja
                    fields.forEach { ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
                    setFocusable(ctx, false)
                    android.widget.Toast.makeText(app, Format.savedText(t, addrText, order.due), android.widget.Toast.LENGTH_LONG).show()
                    val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                    val h = withContext(Dispatchers.IO) { ClientHistoryRepo(app).forPhone(number) }
                    show(app, number, updated, afterCall, h, force = true)
                }
            }
        }
        doSaveRef = { doSave() }
        save.setOnClickListener { doSave() }

        // ---- przyciski
        val buttons = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(dp(ctx, 12), dp(ctx, 6), dp(ctx, 12), 0)
        }
        var firstBtn = true
        val btnLp = { w: Float -> LinearLayout.LayoutParams(0, dp(ctx, 48), w).apply { if (!firstBtn) leftMargin = dp(ctx, 8); firstBtn = false } }
        if (orders.isNotEmpty()) {
            buttons.addView(pill(ctx, "+  Nowe", pal.accentSoft, pal.accentText).apply {
                background = rounded(ctx, pal.accentSoft, 14, pal.accentBorder)
                setOnClickListener {
                    // pełny formularz zamiast listy zamówień
                    editing = true
                    formScroll.visibility = View.VISIBLE
                    saveFooter.visibility = View.VISIBLE
                    ordersBlock?.visibility = View.GONE
                    historyBlock?.visibility = View.GONE
                    visibility = View.GONE
                    moveTop(ctx)
                }
            }, btnLp(1f))
        }
        buttons.addView(pill(ctx, "Otwórz aplikację", if (orders.isEmpty()) pal.accentSoft else pal.primary,
            if (orders.isEmpty()) pal.accentText else pal.onPrimary).apply {
            background = if (orders.isEmpty()) rounded(ctx, pal.accentSoft, 14, pal.accentBorder) else rounded(ctx, pal.primary, 14)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            setOnClickListener {
                hide(ctx)
                ctx.startActivity(MainActivity.intent(ctx, number, newOrder = orders.none { !it.isCompleted && !it.isCancelled }))
            }
        }, btnLp(1.4f))
        body.addView(buttons)
        body.addView(saveFooter)
        return outer
    }

    /**
     * Pasek u góry (tryb „Pasek u góry”): nazwa, tytuł pierwszego otwartego zamówienia, małe przyciski
     * telefon / adres. Dotknięcie paska = pełny panel.
     */
    @SuppressLint("SetTextI18n")
    /** Czerwony baner z tekstem ostrzeżenia (null, gdy numer nie jest na liście). */
    /** Etykieta „★ VIP” + opis – ten sam układ co na kafelkach zamówień. */
    internal fun vipBadge(ctx: Context, vip: pl.motak.zamowienia.data.CallerVip): View = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        addView(TextView(ctx).apply {
            text = vip.badge; textSize = 16f
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setTextColor(vip.color.argbInt)
        })
        vip.desc?.let { d ->
            addView(TextView(ctx).apply {
                text = d; textSize = 12f
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(0xFFFF9800.toInt())
                background = rounded(ctx, 0x2EFF9800, 8)
                setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 3))
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 3) })
        }
    }

    internal fun blacklistBanner(ctx: Context, number: String): View? {
        val e = pl.motak.zamowienia.data.Blacklist.get(ctx, number) ?: return null
        return LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(ctx, 0xFFD84315.toInt(), 14)
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
            contentDescription = "Ostrzeżenie"
            addView(TextView(ctx).apply {
                text = "⚠ " + e.reason.replace('\n', ' ').trim().ifBlank { "(bez opisu)" }; textSize = 16f; setTextColor(0xFFFFFFFF.toInt())
                typeface = Typeface.create("sans-serif", Typeface.BOLD)
                maxLines = Int.MAX_VALUE // ostrzeżenie zawsze w całości
            })
        }
    }

    /** v1.59: pasek osadzony w pływającej ikonce – zamknięcie / odświeżenie obsługuje ikonka. */
    interface BannerHost { fun closeBanner(); fun refresh(orders: List<Order>); fun detachForWindow() }

    internal fun buildBanner(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, nameOverride: String? = null, history: ClientHistory? = null, host: BannerHost? = null): View {
        val pal = pal(ctx)
        val vip = pl.motak.zamowienia.data.CallerVip.of(orders, history)
        val outer = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 10), 0, dp(ctx, 10), 0) }
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = if (vip != null) rounded(ctx, vip.color.tintOver(pal.sheet, 0.28f), 22, vip.color.argbInt, 2f)
                else rounded(ctx, pal.sheet, 22, pal.glassBorder)
            elevation = dp(ctx, 12).toFloat()
            setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 8), dp(ctx, 10))
            contentDescription = "Rozwiń"
        }
        blacklistBanner(ctx, number)?.let { outer.addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { bottomMargin = dp(ctx, 6) }) }
        outer.addView(bar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val name = nameOverride
        val initials = name?.split(' ')?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.take(1).uppercase() }
        val avatar = android.widget.FrameLayout(ctx).apply { background = rounded(ctx, if (vip != null) vip.color.argbInt else pal.avatarBg, 12) }
        if (!initials.isNullOrBlank()) avatar.addView(TextView(ctx).apply {
            text = initials; textSize = 14f; gravity = Gravity.CENTER; setTextColor(if (vip != null) vip.color.fgInt else pal.onPrimary)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        else avatar.addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_phone, if (vip != null) vip.color.fgInt else pal.onPrimary, 18),
            android.widget.FrameLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18), Gravity.CENTER))
        bar.addView(avatar, LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 38)))
        val openOrders = orders.filter { !it.isCompleted && !it.isCancelled }
        val first = openOrders.firstOrNull()
        val texts = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 10), 0, dp(ctx, 6), 0) }
        texts.addView(TextView(ctx).apply {
            text = (name ?: PhoneUtils.short(number)) + if (afterCall) "  • po rozmowie" else ""
            textSize = 15.5f; setTextColor(pal.text); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        })
        texts.addView(TextView(ctx).apply {
            text = when {
                first != null -> first.title.ifBlank { "(bez tytułu)" } + if (openOrders.size > 1) "  (+${openOrders.size - 1})" else ""
                history != null && !history.isEmpty -> history.lastLabel() ?: "Brak otwartych zamówień"
                else -> "Brak zamówień – dotknij, aby dodać"
            }
            textSize = 13f; setTextColor(if (first != null) pal.accentText else pal.sub); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        })
        // etykieta VIP jak na kafelkach (także gdy VIP jest tylko w historii, bez otwartego zamówienia)
        if (vip != null) texts.addView(vipBadge(ctx, vip), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 2) })
        first?.let { NotesFields.doc(it.notes)?.label }?.let { t ->
            texts.addView(TextView(ctx).apply {
                text = t; textSize = 12f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                setTextColor(0xFFFF9800.toInt()); background = rounded(ctx, 0x2EFF9800, 8); setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 3))
                maxLines = 2; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 2) })
        }
        // v1.55: termin każdego otwartego zamówienia (zaległe na czerwono)
        openOrders.take(4).forEach { o ->
            val (t, late) = Format.dueStatus(o.due)
            texts.addView(TextView(ctx).apply {
                text = (if (openOrders.size > 1) o.title.ifBlank { "(bez tytułu)" }.take(22) + ": " else "") + t
                textSize = 12.5f; setTextColor(if (late) pal.error else pal.sub); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                if (late) typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            })
        }
        bar.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun mini(res: Int, desc: String, bg: Int, fg: Int, stroke: Int?, onClick: () -> Unit) = android.widget.FrameLayout(ctx).apply {
            contentDescription = desc
            background = rounded(ctx, bg, 12, stroke, 1.5f)
            addView(icon(ctx, res, fg, 18), android.widget.FrameLayout.LayoutParams(dp(ctx, 18), dp(ctx, 18), Gravity.CENTER))
            setOnClickListener { onClick() }
        }
        val miniLp = { LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)).apply { leftMargin = dp(ctx, 6) } }
        val address = first?.let { NotesFields.address(it.notes) }
        // gwiazdka zamiast „Zadzwoń” (klient i tak dzwoni): przełącza gwiazdkę pierwszego otwartego zamówienia
        if (first != null) bar.addView(mini(pl.motak.zamowienia.R.drawable.ic_ov_star, if (first.starred) "Usuń gwiazdkę" else "Dodaj gwiazdkę",
            pal.tonal, if (first.starred) pal.primary else pal.sub, if (first.starred) pal.primary else pal.glassBorder) {
            scope.launch {
                val app = ctx.applicationContext
                val repo = OrderRepository(app)
                withContext(Dispatchers.IO) { repo.setStarred(first, !first.starred) }
                val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                if (host != null) host.refresh(updated) else show(app, number, updated, afterCall, history, force = true)
            }
        }, miniLp())
        if (address != null) bar.addView(mini(pl.motak.zamowienia.R.drawable.ic_ov_pin, "Nawiguj", pal.addrFill, pal.addrLine, pal.addrLine) { if (host != null) host.closeBanner() else hide(ctx); Actions.navigate(ctx, address) }, miniLp())
        bar.addView(mini(pl.motak.zamowienia.R.drawable.ic_ov_close, "Zamknij", pal.tonal, pal.sub, pal.glassBorder) { if (host != null) host.closeBanner() else close(ctx) }, miniLp())
        bar.setOnClickListener {
            val app = ctx.applicationContext
            host?.detachForWindow()
            show(app, number, orders, afterCall, history, modeOverride = MODE_SHEET, force = true)
            moveTop(app)
        }
        return outer
    }

    /** Podsumowanie klienta + rozwijana lista ostatnich ~5 zamówień (płaska sekcja z linią u góry). */
    private fun historyView(ctx: Context, h: ClientHistory?, pal: Pal, pastRows: List<View> = emptyList()): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
        }
        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 4)) }
        box.background = rounded(ctx, pal.glass, 20, pal.glassBorder)
        wrap.addView(box)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_hist, pal.accentText, 16))
        val headText = TextView(ctx).apply {
            val n = maxOf(h?.entries?.count { it.kind != HistoryEntry.Kind.OPEN } ?: 0, pastRows.size)
            text = if ((h == null || h.isEmpty) && pastRows.isEmpty()) "Nowy klient – brak historii"
                else "Historia ($n)" + (h?.takeIf { !it.isEmpty }?.let { " • " + it.summary() } ?: "")
            textSize = 14f
            setTextColor(pal.sub2)
            setPadding(dp(ctx, 8), 0, 0, 0)
        }
        head.addView(headText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)
        if ((h != null && !h.isEmpty) || pastRows.isNotEmpty()) {
            // domyślnie zwinięte: widać tylko podsumowanie; dotknięcie nagłówka rozwija szczegóły
            val details = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
            h?.unpaidLabel()?.let { u ->
                details.addView(TextView(ctx).apply {
                    text = u
                    textSize = 14f
                    setTextColor(pal.payFg)
                    setPadding(dp(ctx, 24), dp(ctx, 4), 0, 0)
                })
            }
            h?.lastLabel()?.let { l ->
                details.addView(TextView(ctx).apply {
                    text = l
                    textSize = 14f
                    setTextColor(pal.text)
                    setPadding(dp(ctx, 24), dp(ctx, 2), 0, 0)
                })
            }
            val list = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(ctx, 24), dp(ctx, 4), 0, 0)
            }
            h?.entries?.filter { it.kind != HistoryEntry.Kind.OPEN }?.take(5)?.forEach { e ->
                list.addView(TextView(ctx).apply {
                    val mark = when (e.kind) { HistoryEntry.Kind.DONE -> "✓"; HistoryEntry.Kind.CANCELLED -> "✕"; HistoryEntry.Kind.OPEN -> "○" }
                    text = "$mark  " + (e.date?.let { ClientHistory.fmt(it) + "   " } ?: "") + e.title.ifBlank { "(bez tytułu)" } +
                        (if (e.kind == HistoryEntry.Kind.CANCELLED) " (rezygnacja)" else "") +
                        (if (e.payLater && e.kind != HistoryEntry.Kind.CANCELLED) " – do zapłaty" else "") +
                        (e.paidDate?.let { " – zapłacono " + ClientHistory.fmt(it) } ?: "")
                    textSize = 14f
                    setTextColor(if (e.kind == HistoryEntry.Kind.CANCELLED) pal.sub else pal.text)
                    if (e.kind == HistoryEntry.Kind.CANCELLED) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
                    setPadding(0, dp(ctx, 3), 0, dp(ctx, 3))
                })
            }
            details.addView(list)
            pastRows.forEach { details.addView(it) }
            val arrow = TextView(ctx).apply { text = "▾"; textSize = 16f; setTextColor(pal.accentText); setPadding(dp(ctx, 8), 0, 0, 0) }
            head.addView(arrow)
            box.addView(details)
            head.isClickable = true
            head.setOnClickListener {
                val open = details.visibility != View.VISIBLE
                details.visibility = if (open) View.VISIBLE else View.GONE
                arrow.text = if (open) "▴" else "▾"
            }
            historyExpandForTest?.let { if (it) head.performClick() }
        }
        return wrap.also {
            it.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
    }

    /** Tylko do zrzutów ekranu (Paparazzi): rozwiń listę historii. */
    @androidx.annotation.VisibleForTesting internal var historyExpandForTest: Boolean? = null

    private fun actionPill(ctx: Context, label: String, bg: Int, fg: Int) = TextView(ctx).apply {
        text = label
        textSize = 15f
        setTypeface(typeface, Typeface.BOLD)
        setTextColor(fg)
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
        background = rounded(ctx, bg, 14)
        setPadding(dp(ctx, 14), 0, dp(ctx, 14), 0)
        isClickable = true
        isFocusable = true
    }

    /** Mała obrysowana plakietka (styl Google Tasks). */
    private fun chip(ctx: Context, label: String, fg: Int, bg: Int) = TextView(ctx).apply {
        text = label
        textSize = 12f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(fg)
        background = rounded(ctx, bg, 8)
        setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 3))
    }

    /** Wibracja (jeśli włączona w Ustawieniach). */
    private fun buzz(v: View) {
        if (!pl.motak.zamowienia.data.Prefs(v.context).haptics) return
        v.performHapticFeedback(if (android.os.Build.VERSION.SDK_INT >= 30) android.view.HapticFeedbackConstants.CONFIRM else android.view.HapticFeedbackConstants.LONG_PRESS)
    }

    internal enum class OverlayAction { COMPLETE, REOPEN, CANCEL, UNCANCEL, DELETE, PAY_LATER, PAID, OFFICE, CASH, STAR }

    private fun orderView(ctx: Context, o: Order, pal: Pal, onAction: (OverlayAction) -> Unit): View {
        val cancelled = o.isCancelled
        val errBg = pal.errorBg
        val errFg = pal.error
        // wiersz: kółko | treść | gwiazdka ⋮
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(ctx, 2), dp(ctx, 0), dp(ctx, 2), dp(ctx, 2))
        }
        // pod wierszem, na całą szerokość karty: telefon | adres, plakietki, menu
        val below = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 12), 0, dp(ctx, 12), dp(ctx, 9))
        }
        val circle = android.widget.FrameLayout(ctx).apply {
            contentDescription = if (o.isCompleted) "Przywróć" else "Oznacz jako zrealizowane"
            val d = dp(ctx, 20)
            val dot = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    when {
                        cancelled -> setStroke(dp(ctx, 2), pal.error)
                        o.isCompleted -> setColor(pal.doneFg)
                        else -> setStroke(dp(ctx, 2), pal.sub)
                    }
                }
            }
            addView(dot, android.widget.FrameLayout.LayoutParams(d, d, Gravity.CENTER))
            if (o.isCompleted && !cancelled) addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_check, pal.onPrimary, 14),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14), Gravity.CENTER))
            if (cancelled) addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_close, pal.error, 14),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14), Gravity.CENTER))
            setOnClickListener { buzz(this); isEnabled = false; alpha = 0.5f; onAction(if (o.isCompleted) OverlayAction.REOPEN else OverlayAction.COMPLETE) }
        }
        // tryb "Przesunięcie": bez kółka (w nakładce oznaczanie przez menu ⋮)
        if (pl.motak.zamowienia.data.Prefs(ctx).doneMode == "swipe") row.addView(View(ctx), LinearLayout.LayoutParams(dp(ctx, 12), dp(ctx, 42)))
        else row.addView(circle, LinearLayout.LayoutParams(dp(ctx, 42), dp(ctx, 42)))
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(ctx, 9), 0, 0)
        }
        row.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        // gwiazdka: dotknięcie włącza / wyłącza („Gwiazdka: tak” – zamówienie na górze listy), zapis i synchronizacja od razu
        val starCol = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        starCol.addView(android.widget.FrameLayout(ctx).apply {
            contentDescription = if (o.starred) "Usuń gwiazdkę" else "Dodaj gwiazdkę"
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_star, if (o.starred) pal.primary else pal.sub, 22).apply { alpha = if (o.starred) 1f else 0.45f },
                android.widget.FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER))
            setOnClickListener { buzz(this); isEnabled = false; alpha = 0.5f; onAction(OverlayAction.STAR) }
        }, LinearLayout.LayoutParams(dp(ctx, 38), dp(ctx, 42)))
        // odległość od bazy pod gwiazdką („30 km”): z linii „Km:”, z cache albo liczona w tle
        val prefsKm = pl.motak.zamowienia.data.Prefs(ctx)
        if (prefsKm.showKm) {
            val kmView = TextView(ctx).apply { textSize = 11f; setTextColor(pal.sub); gravity = Gravity.CENTER; visibility = View.GONE }
            fun showKm(km: Int) { kmView.text = pl.motak.zamowienia.data.Dojazd.tileText(km); kmView.visibility = View.VISIBLE }
            val addr = NotesFields.address(o.notes)
            val fromNotes = NotesFields.km(o.notes)
            if (fromNotes != null) showKm(fromNotes)
            else if (addr != null && !o.isCompleted) {
                val svc = pl.motak.zamowienia.data.DistanceFactory.create(ctx, prefsKm)
                val c = svc.cached(addr)
                if (c != null) showKm(pl.motak.zamowienia.data.Dojazd.kmInt(c.km))
                else kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main).launch {
                    val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { svc.lookup(addr) }
                    if (r != null) showKm(pl.motak.zamowienia.data.Dojazd.kmInt(r.km))
                }
            }
            starCol.addView(kmView, LinearLayout.LayoutParams(dp(ctx, 38), ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        row.addView(starCol, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val more = android.widget.FrameLayout(ctx).apply {
            contentDescription = "Więcej"
            background = rounded(ctx, android.graphics.Color.TRANSPARENT, 24)
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_more, pal.sub, 22),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER))
        }
        row.addView(more, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 42)))
        // tytuł (pogrubiony) + uwagi (zwykłe, jaśniejsze) w jednym tekście: „5mp 25cm Uwagi”
        val preview = Format.notesPreview(o.notes).replace('\n', ' ')
        box.addView(TextView(ctx).apply {
            val t = o.title.ifBlank { "(bez tytułu)" }
            val sp = android.text.SpannableStringBuilder(t)
            val titleColor = if (o.isCompleted) pal.sub else pal.text
            sp.setSpan(android.text.style.StyleSpan(Typeface.BOLD), 0, t.length, 0)
            sp.setSpan(android.text.style.ForegroundColorSpan(titleColor), 0, t.length, 0)
            if (o.isCompleted) sp.setSpan(android.text.style.StrikethroughSpan(), 0, t.length, 0)
            if (preview.isNotBlank()) {
                val st = sp.length
                sp.append(" • ").append(preview)
                sp.setSpan(android.text.style.StyleSpan(Typeface.BOLD), st, sp.length, 0)
                sp.setSpan(android.text.style.ForegroundColorSpan(titleColor), st, sp.length, 0)
            }
            text = sp
            textSize = 15f
        })
        // ---- telefon (wypełniony akcentem) / adres (antracyt, ikona w kolorze akcentu): duże przyciski
        val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
        val address = NotesFields.address(o.notes)
        // fit = jedna linia bez wielokropka (czcionka zmniejsza się przy wąskim przycisku); inaczej do 2 linii
        fun bigButton(res: Int, label: String, bg: Int, fg: Int, iconColor: Int, stroke: Int?, fit: Boolean, onClick: () -> Unit) = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(ctx, bg, 13, stroke, 1.5f)
            setPadding(dp(ctx, 12), dp(ctx, 3), dp(ctx, 10), dp(ctx, 3))
            minimumHeight = dp(ctx, 40)
            addView(icon(ctx, res, iconColor, 18))
            addView(android.widget.Space(ctx), LinearLayout.LayoutParams(dp(ctx, 8), 1))
            addView((if (fit) FitTextView(ctx) else TextView(ctx)).apply {
                text = label; textSize = 15f; setTextColor(fg)
                typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                gravity = Gravity.CENTER_VERTICAL
                if (fit) { maxLines = 1; isSingleLine = true } else { maxLines = 2; ellipsize = TextUtils.TruncateAt.END; setLineSpacing(0f, 1.05f) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            isClickable = true
            setOnClickListener { onClick() }
        }
        val numbers = PhoneUtils.fromColumn(o.phones)
        if (address != null) {
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(ctx, 4), 0, 0) }
            val othersBox = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE; setPadding(0, dp(ctx, 4), 0, 0) }
            val dialInOverlay = false
            if (phone != null && dialInOverlay) { // v1.46: bez „Zadzwoń” w oknie połączenia
                val pb = bigButton(pl.motak.zamowienia.R.drawable.ic_ov_phone, PhoneUtils.short(phone), pal.phoneFill, pal.text, pal.phoneLine, pal.phoneLine, true) { Actions.dial(ctx, phone) }
                if (numbers.size > 1) {
                    val more = TextView(ctx).apply {
                        text = "+${numbers.size - 1} ▾"; textSize = 13f; setTextColor(pal.phoneLine)
                        setPadding(dp(ctx, 8), dp(ctx, 8), dp(ctx, 2), dp(ctx, 8))
                        setOnClickListener {
                            val open = othersBox.visibility != View.VISIBLE
                            othersBox.visibility = if (open) View.VISIBLE else View.GONE
                            text = "+${numbers.size - 1} " + if (open) "▴" else "▾"
                        }
                    }
                    pb.addView(more)
                    numbers.drop(1).forEach { n ->
                        othersBox.addView(TextView(ctx).apply {
                            text = "☎  " + PhoneUtils.short(n); textSize = 15f; setTextColor(pal.text)
                            gravity = Gravity.CENTER_VERTICAL
                            setPadding(dp(ctx, 14), 0, dp(ctx, 14), 0)
                            background = rounded(ctx, pal.phoneFill, 12, pal.phoneLine, 1f)
                            setOnClickListener { Actions.dial(ctx, n) }
                        }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 40)).apply { bottomMargin = dp(ctx, 4) })
                    }
                }
                line.addView(pb, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            }
            if (address != null) line.addView(bigButton(pl.motak.zamowienia.R.drawable.ic_ov_pin, address, pal.addrFill, pal.text, pal.addrLine, pal.addrLine, false) { hide(ctx); Actions.navigate(ctx, address) },
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            below.addView(line, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            below.addView(othersBox)
        }
        // ---- plakietki (bez "Do realizacji")
        val chips = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ctx, 10), 0, 0)
        }
        fun addChip(v: View) = chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(ctx, 6) })
        if (!o.isCompleted && !cancelled) Format.dueStatus(o.due).let { (t, late) ->
            addChip(chip(ctx, t, if (late) pal.error else pal.sub2, if (late) pal.errorBg else pal.tonal))
        } else Format.due(o.due)?.let { d -> addChip(chip(ctx, "📅 $d", pal.sub2, pal.tonal)) }
        if (cancelled) addChip(chip(ctx, "✕ Rezygnacja", pal.error, pal.errorBg))
        if (o.isCompleted) {
            (NotesFields.completed(o.notes) ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() })?.let { t ->
                addChip(chip(ctx, (if (cancelled) "✕ " else "✓ ") + t.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm")),
                    if (cancelled) pal.error else pal.doneFg, if (cancelled) pal.errorBg else pal.doneBg))
            }
        }
        // etykiety VIP i ceny obok siebie: u góry (nad ilością) albo na dole (obok daty) wg Ustawień › Wygląd
        run {
            val vipNow = NotesFields.isVip(o.notes); val priceNow = NotesFields.price(o.notes); val docNow = NotesFields.doc(o.notes); val delNow = NotesFields.delivery(o.notes)
            if (!vipNow && priceNow == null && docNow == null && delNow == null) return@run
            val orange = 0xFFFF9800.toInt()
            fun vipView() = TextView(ctx).apply {
                // v1.62: nagłówek „★ VIP” pogrubiony w kolorze VIP (bez tła), opis pod spodem jak dane faktury
                text = "★ VIP"; textSize = 16f; typeface = Typeface.create("sans-serif", Typeface.BOLD)
                setTextColor(NotesFields.vipColor(o.notes).argbInt)
            }
            // v1.62: opis VIP jak dane faktury (ten sam chip co dokument)
            val vipDescNow = NotesFields.vipDesc(o.notes)?.trim()?.takeIf { it.isNotEmpty() && vipNow }
            fun vipDescView() = chip(ctx, vipDescNow.orEmpty(), orange, 0x2EFF9800)
            fun priceView() = chip(ctx, pl.motak.zamowienia.data.Settlement.fmtZl(priceNow ?: 0.0), orange, 0x2EFF9800)
            fun delView() = chip(ctx, NotesFields.deliveryLabel(delNow ?: 0.0), orange, 0x2EFF9800)
            fun docView() = chip(ctx, docNow!!.label, orange, 0x2EFF9800).apply {
                docNow.nip?.let { nip -> setOnClickListener {
                    (ctx.getSystemService(android.content.ClipboardManager::class.java)).setPrimaryClip(android.content.ClipData.newPlainText("NIP", nip))
                    android.widget.Toast.makeText(ctx.applicationContext, "Skopiowano NIP " + pl.motak.zamowienia.data.Nip.format(nip), android.widget.Toast.LENGTH_SHORT).show()
                } }
            }
            val bottom = labelsBottomForTest ?: pl.motak.zamowienia.data.Prefs(ctx).labelsBottom
            val lp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(ctx, 8) } }
            if (bottom) {
                if (vipNow) addChip(LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(vipView())
                    if (vipDescNow != null) addView(vipDescView(), LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(ctx, 3) })
                    layoutParams = lp()
                })
                if (docNow != null) addChip(docView())
                if (priceNow != null) addChip(priceView())
                if (delNow != null) addChip(delView())
            } else {
                // kolejno: VIP, dokument, cena + dostawa – każda grupa w osobnej linii, nic nie jest ucinane
                val rowTop = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dp(ctx, 4)) }
                fun line() = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(0, 0, 0, dp(ctx, 4)) }
                if (vipNow) rowTop.addView(line().also { it.addView(vipView(), lp()) })
                if (vipDescNow != null) rowTop.addView(line().also { it.addView(vipDescView(), lp()) })
                if (docNow != null) rowTop.addView(line().also { it.addView(docView(), lp()) })
                if (priceNow != null || delNow != null) rowTop.addView(line().also { l -> if (priceNow != null) l.addView(priceView(), lp()); if (delNow != null) l.addView(delView(), lp()) })
                box.addView(rowTop, 0)
            }
        }
        if (NotesFields.isPayLater(o.notes) && !cancelled) addChip(chip(ctx, "Zapłaci później", pal.payFg, pal.payBg))
        if (NotesFields.isOffice(o.notes) && !cancelled) addChip(chip(ctx, "Biuro", pal.infoFg, pal.infoBg))
        if (chips.childCount > 0) below.addView(chips)
        // ---- menu ⋮ (rozwijane w karcie – PopupMenu nie działa pewnie w oknie nakładki)
        val menu = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(ctx, 10), 0, 0)
            visibility = View.GONE
        }
        val confirm = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(ctx, 10), 0, 0)
            visibility = View.GONE
        }
        val full = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 46)).apply { bottomMargin = dp(ctx, 4) } }
        fun askConfirm(question: String, yes: String, action: OverlayAction) {
            confirm.removeAllViews()
            confirm.addView(TextView(ctx).apply {
                text = question; textSize = 15f; setTypeface(typeface, Typeface.BOLD); setTextColor(pal.text)
                setPadding(dp(ctx, 2), 0, 0, dp(ctx, 8))
            })
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(pill(ctx, "Anuluj", pal.tonal, pal.onTonal).apply {
                setOnClickListener { confirm.visibility = View.GONE; menu.visibility = View.VISIBLE }
            }, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f))
            row.addView(pill(ctx, yes, errFg, errBg).apply {
                setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(action) }
            }, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { leftMargin = dp(ctx, 8) })
            confirm.addView(row)
            menu.visibility = View.GONE
            confirm.visibility = View.VISIBLE
        }
        menu.addView(pill(ctx, "✏️  Edytuj", pal.tonal, pal.onTonal).apply {
            setOnClickListener { hide(ctx); ctx.startActivity(MainActivity.editIntent(ctx, o.localId)) }
        }, full())
        menu.addView(pill(ctx, if (o.isCompleted) "↺  Przywróć do realizacji" else "✓  Oznacz jako zrealizowane", pal.tonal, pal.onTonal).apply {
            setOnClickListener { buzz(this); isEnabled = false; alpha = 0.5f; onAction(if (o.isCompleted) OverlayAction.REOPEN else OverlayAction.COMPLETE) }
        }, full())
        if (!cancelled) {
            val later = NotesFields.isPayLater(o.notes)
            menu.addView(pill(ctx, if (later) "💰  Zapłacono" else "💰  Zapłaci później", pal.tonal, pal.onTonal).apply {
                setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(if (later) OverlayAction.PAID else OverlayAction.PAY_LATER) }
            }, full())
        }
        if (!cancelled) {
            val office = NotesFields.isOffice(o.notes)
            menu.addView(pill(ctx, if (office) "🏢  Cofnij: zapłacone w biurze" else "🏢  Zapłacone w biurze", pal.tonal, pal.onTonal).apply {
                setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(if (office) OverlayAction.CASH else OverlayAction.OFFICE) }
            }, full())
        }
        if (cancelled) {
            menu.addView(pill(ctx, "↺  Cofnij rezygnację", pal.tonal, pal.onTonal).apply {
                setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(OverlayAction.UNCANCEL) }
            }, full())
        } else {
            menu.addView(pill(ctx, "✕  Zrezygnował", errBg, errFg).apply {
                setOnClickListener { askConfirm("Klient zrezygnował? (nie liczy się do statystyk)", "Tak, zrezygnował", OverlayAction.CANCEL) }
            }, full())
        }
        menu.addView(pill(ctx, "🗑  Usuń", errBg, errFg).apply {
            setOnClickListener { askConfirm("Usunąć zamówienie? (także z Google Tasks)", "Usuń", OverlayAction.DELETE) }
        }, full())
        more.setOnClickListener {
            val open = menu.visibility == View.VISIBLE || confirm.visibility == View.VISIBLE
            confirm.visibility = View.GONE
            menu.visibility = if (open) View.GONE else View.VISIBLE
        }
        below.addView(menu)
        below.addView(confirm)
        if (below.childCount == 2 && menu.visibility == View.GONE) below.setPadding(dp(ctx, 14), 0, dp(ctx, 14), dp(ctx, 8))

        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(ctx, 12), dp(ctx, 4), dp(ctx, 12), dp(ctx, 4)) }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = if (NotesFields.isVip(o.notes)) rounded(ctx, pal.glass, 20, NotesFields.vipColor(o.notes).argbInt, 1.5f) else if (NotesFields.price(o.notes) != null) rounded(ctx, pal.glass, 20, 0xFFD84315.toInt(), 1.5f) else rounded(ctx, pal.glass, 20, pal.glassBorder)
            if (!o.isCompleted) NotesFields.note(o.notes)?.let { n ->
                addView(TextView(ctx).apply {
                    text = "📝 $n"; textSize = 16f; setTextColor(0xFF3E2723.toInt())
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = rounded(ctx, 0xFFFFD54F.toInt(), 16)
                    setPadding(dp(ctx, 12), dp(ctx, 4), dp(ctx, 12), dp(ctx, 4))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(ctx, 12); rightMargin = dp(ctx, 12); topMargin = dp(ctx, 10) })
            }
            pl.motak.zamowienia.data.PartialDelivery.label(o.notes, o.title)?.let { lg ->
                addView(TextView(ctx).apply {
                    text = "🚚 $lg"; textSize = 14f; setTextColor(0xFF0D47A1.toInt())
                    typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
                    background = rounded(ctx, 0xFFBBDEFB.toInt(), 14)
                    setPadding(dp(ctx, 12), dp(ctx, 4), dp(ctx, 12), dp(ctx, 4))
                }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(ctx, 12); rightMargin = dp(ctx, 12); topMargin = dp(ctx, 8) })
            }
            addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(below, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        wrap.addView(card)
        wrap.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return wrap
    }
}
