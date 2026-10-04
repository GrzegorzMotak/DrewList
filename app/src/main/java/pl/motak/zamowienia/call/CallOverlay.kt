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

/**
 * Okno nakładki (TYPE_APPLICATION_OVERLAY) nad ekranem połączenia przychodzącego.
 * Zbudowane na klasycznych View – działa bez Activity i bez Compose lifecycle.
 */
object CallOverlay {
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main + pl.motak.zamowienia.diag.DiagLog.handler)

    val isShowing: Boolean get() = root != null


    fun hide(context: Context) {
        val v = root ?: return
        try { wm(context).removeView(v) } catch (_: Exception) { }
        root = null
        params = null
    }

    private fun wm(context: Context) = context.applicationContext.getSystemService(WindowManager::class.java)

    private fun dp(ctx: Context, v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    fun show(context: Context, number: String, orders: List<Order>, afterCall: Boolean, history: ClientHistory? = null) {
        val app = context.applicationContext
        hide(app)
        val ctx = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault_DayNight)
        // nazwa z kontaktów pobrana wcześniej w tle (bez zapytań na wątku UI)
        val view = buildView(ctx, number, orders, afterCall, nameOverride = cachedName(number), history = history)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            // dolny arkusz (bottom sheet) jak w Google Tasks
            gravity = Gravity.BOTTOM or Gravity.START
            x = 0
            y = 0
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        wm(app).addView(view, lp)
        root = view
        params = lp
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
        lp.y = dp(ctx, 24)
        ((v as? ViewGroup)?.getChildAt(0)?.background as? GradientDrawable)?.cornerRadius = dp(ctx, 28).toFloat()
        (v as? ViewGroup)?.setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0)
        try { wm(ctx).updateViewLayout(v, lp) } catch (_: Exception) { }
    }

    /** ScrollView z maksymalną wysokością (formularz w nakładce). */
    private class MaxHeightScrollView(ctx: Context, private val maxH: Int) : ScrollView(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(maxH, View.MeasureSpec.AT_MOST))
        }
    }

    /**
     * Kolory nakładki = paleta aplikacji (Ustawienia → Wygląd → Kolor) w wersji jasnej / ciemnej
     * wg motywu (Jasny / Ciemny / Systemowy). Styl Google Tasks: płaskie sekcje, cienkie linie, jeden akcent.
     */
    private class Pal(val dark: Boolean, style: String) {
        val p = pl.motak.zamowienia.ui.AppPalettes.get(style, dark)
        private fun i(v: Long) = v.toInt()
        val surface = if (dark) i(p.s1) else 0xFFFFFFFF.toInt()
        val text = i(p.text)
        val sub = i(p.sub)
        val sub2 = i(p.sub2)
        val primary = i(p.accent)
        val onPrimary = i(p.onAccent)
        val tonal = if (dark) i(p.s3) else if (p.s1 == 0xFFFFFFFF) i(p.s3) else i(p.s1)
        val onTonal = i(p.text)
        val doneBg = i(p.okBg)
        val doneFg = i(p.okFg)
        val input = surface
        val divider = if (dark) i(p.s3) else i(p.line)
        val outline = if (dark) i(p.s3) else i(p.line)
        val payFg = i(p.payFg)
        val payBorder = i(p.payBorder)
        val error = i(p.error)
        val errorBg = i(p.errorBg)
        val avatarBg = if (dark) i(p.s3) else i(p.s2)
    }

    private fun pal(ctx: Context) = Pal(isDark(ctx), pl.motak.zamowienia.data.Prefs(ctx).colorStyle)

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
    private fun isDark(ctx: Context) = pl.motak.zamowienia.data.Prefs(ctx).isDark(
        (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES)

    /** Nazwa z kontaktów (jeśli jest uprawnienie READ_CONTACTS). */
    @Volatile private var nameCache: Pair<String, String?>? = null

    /** Wywoływać w tle (Dispatchers.IO) przed show(). */
    fun resolveName(ctx: Context, number: String) {
        val n = PhoneUtils.normalize(number) ?: return
        if (nameCache?.first == n) return
        nameCache = n to contactName(ctx, number)
    }

    private fun cachedName(number: String): String? =
        nameCache?.takeIf { it.first == PhoneUtils.normalize(number) }?.second

    fun contactName(ctx: Context, number: String): String? = try {
        if (ctx.checkSelfPermission(android.Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) null
        else ctx.contentResolver.query(
            Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
            arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null
        )?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
    } catch (e: Exception) { null }

    private fun rounded(ctx: Context, color: Int, radiusDp: Int, strokeColor: Int? = null) = GradientDrawable().apply {
        cornerRadius = dp(ctx, radiusDp).toFloat()
        setColor(color)
        if (strokeColor != null) setStroke(dp(ctx, 1), strokeColor)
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
    internal fun buildView(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean, nameOverride: String? = null, history: ClientHistory? = null): View {
        val pal = pal(ctx)
        val pad = dp(ctx, 16)
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(pal.surface)
                cornerRadii = FloatArray(8) { i -> if (i < 4) dp(ctx, 28).toFloat() else 0f }
            }
            elevation = dp(ctx, 16).toFloat()
            clipToOutline = true
            setPadding(0, 0, 0, dp(ctx, 20)) // miejsce nad paskiem nawigacji
        }
        outer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // ---- uchwyt + nagłówek (przeciągalny)
        val handleWrap = android.widget.FrameLayout(ctx).apply { setPadding(0, dp(ctx, 10), 0, dp(ctx, 4)) }
        handleWrap.addView(View(ctx).apply { background = rounded(ctx, pal.sub, 2); alpha = 0.5f },
            android.widget.FrameLayout.LayoutParams(dp(ctx, 32), dp(ctx, 4), Gravity.CENTER_HORIZONTAL))
        card.addView(handleWrap)
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(pad, dp(ctx, 4), dp(ctx, 8), dp(ctx, 12))
        }
        val name = nameOverride
        val initials = name?.split(' ')?.filter { it.isNotBlank() }?.take(2)?.joinToString("") { it.take(1).uppercase() }
        val avatar = android.widget.FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(pal.avatarBg) }
        }
        if (!initials.isNullOrBlank()) avatar.addView(TextView(ctx).apply {
            text = initials; textSize = 16f; gravity = Gravity.CENTER; setTextColor(pal.primary)
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }, android.widget.FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        else avatar.addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_phone, pal.primary, 20),
            android.widget.FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER))
        header.addView(avatar, LinearLayout.LayoutParams(dp(ctx, 40), dp(ctx, 40)))
        val texts = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 12), 0, 0, 0)
        }
        texts.addView(TextView(ctx).apply {
            text = ctx.getString(pl.motak.zamowienia.R.string.app_name).uppercase() + " • " + (if (afterCall) "PO ROZMOWIE" else "POŁĄCZENIE PRZYCHODZĄCE")
            textSize = 11f
            letterSpacing = 0.08f
            setTextColor(pal.sub)
        })
        texts.addView(TextView(ctx).apply {
            text = name ?: PhoneUtils.pretty(number)
            textSize = 20f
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
            text = (if (name != null) PhoneUtils.pretty(number) + " • " else "") + count
            textSize = 13f
            setTextColor(pal.sub)
        })
        header.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = android.widget.FrameLayout(ctx).apply {
            contentDescription = "Zamknij"
            background = rounded(ctx, android.graphics.Color.TRANSPARENT, 20)
            setOnClickListener { hide(ctx) }
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_close, pal.sub, 22),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER))
        }
        header.addView(close, LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 44)))
        card.addView(header)

        // przeciąganie arkusza (uchwyt / nagłówek) w pionie
        var downY = 0f
        var startY = 0
        val drag = View.OnTouchListener { _, e ->
            val lp = params ?: return@OnTouchListener false
            val bottom = lp.gravity and Gravity.VERTICAL_GRAVITY_MASK == Gravity.BOTTOM
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    val dy = (e.rawY - downY).toInt()
                    lp.y = (if (bottom) startY - dy else startY + dy).coerceAtLeast(0)
                    root?.let { try { wm(ctx).updateViewLayout(it, lp) } catch (_: Exception) { } }
                    true
                }
                else -> false
            }
        }
        header.setOnTouchListener(drag)
        handleWrap.setOnTouchListener(drag)

        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 0)
        }
        card.addView(body)

        // ---- historia klienta (zawsze, także bez otwartych zamówień)
        val historyBlock = history?.let { historyView(ctx, it, pal) }
        historyBlock?.let { body.addView(it) }
        var ordersBlock: View? = null

        // ---- zamówienia
        if (orders.isNotEmpty()) {
            val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            orders.forEach { o ->
                list.addView(orderView(ctx, o, pal) { action ->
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
                            }
                        }
                        val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                        val h = withContext(Dispatchers.IO) { ClientHistoryRepo(app).forPhone(number) }
                        show(app, number, updated, afterCall, h)
                    }
                })
            }
            list.addView(divider(ctx, pal), 0)
            val scroll = ScrollView(ctx).apply { addView(list) }
            val maxH = (ctx.resources.displayMetrics.heightPixels * 0.40).toInt()
            body.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                if (orders.size > 2) maxH else ViewGroup.LayoutParams.WRAP_CONTENT))
            ordersBlock = scroll
        } else {
            body.addView(TextView(ctx).apply {
                text = "Brak zamówień dla tego numeru. Nowe zamówienie:"
                textSize = 15f
                setTextColor(pal.sub)
                setPadding(pad, dp(ctx, 12), pad, dp(ctx, 8))
            })
        }

        // ---- pełny formularz dodawania (jak w aplikacji), przewijany
        val quick = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, dp(ctx, 4), pad, dp(ctx, 4))
        }
        val formScroll = MaxHeightScrollView(ctx, (ctx.resources.displayMetrics.heightPixels * 0.5).toInt()).apply {
            addView(quick)
            visibility = if (orders.isEmpty()) View.VISIBLE else View.GONE
            isFillViewport = false
        }
        // przyciski wyboru: ilość i długość + pole "Inne" w tym samym rzędzie
        val fields = mutableListOf<EditText>()
        fun choiceRow(options: List<String>): Pair<LinearLayout, () -> String> {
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
            return row to { field.text.toString().trim().ifBlank { sel } }
        }
        var doSaveRef: (() -> Unit)? = null
        fun label(t: String) = TextView(ctx).apply {
            text = t; textSize = 12.5f; setTextColor(pal.sub)
            setPadding(dp(ctx, 2), dp(ctx, 4), 0, dp(ctx, 4))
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
        quick.addView(label("Ilość"))
        val (amountRow, amountValue) = choiceRow(TitleParts.AMOUNTS)
        quick.addView(amountRow)
        quick.addView(label("Długość"))
        val (lengthRow, lengthValue) = choiceRow(TitleParts.LENGTHS)
        quick.addView(lengthRow)

        var repeatTitle: String? = null
        history?.last?.title?.takeIf { it.isNotBlank() }?.let { t ->
            val rep = pill(ctx, "↻ Powtórz: $t", pal.surface, pal.primary).apply { gravity = Gravity.CENTER_VERTICAL or Gravity.START; setPadding(dp(ctx, 4), 0, 0, 0) }
            rep.setOnClickListener { repeatTitle = t; doSaveRef?.invoke() }
            quick.addView(rep, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 48)).apply { bottomMargin = dp(ctx, 8) })
        }

        // telefon (numer dzwoniącego), adres (stały klient), uwagi
        val phoneField = input("Telefon", InputType.TYPE_CLASS_PHONE).apply { setText(PhoneUtils.pretty(number)) }
        quick.addView(label("Telefon")); quick.addView(phoneField, fieldLp())
        val addressField = input("Adres", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_WORDS or InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS)
        val addressHint = TextView(ctx).apply { textSize = 12f; setTextColor(pal.sub); visibility = View.GONE; setPadding(dp(ctx, 4), 0, 0, dp(ctx, 6)) }
        var autoAddress: String? = null
        fun suggestAddress(h: ClientHistory?) {
            val a = h?.lastAddress ?: return
            if (addressField.text.isNullOrBlank() || addressField.text.toString() == autoAddress) {
                addressField.setText(a); autoAddress = a
                addressHint.text = "Stały klient – adres z poprzedniego zamówienia"; addressHint.visibility = View.VISIBLE
            }
        }
        suggestAddress(history)
        phoneField.setOnFocusChangeListener { _, has ->
            if (!has) scope.launch {
                val h = withContext(Dispatchers.IO) { ClientHistoryRepo(ctx.applicationContext).forPhone(phoneField.text.toString()) }
                suggestAddress(h)
            }
        }
        quick.addView(label("Adres")); quick.addView(addressField, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        quick.addView(addressHint)
        val notesField = input("Uwagi", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, multi = true)
        quick.addView(label("Uwagi")); quick.addView(notesField, fieldLp())

        // termin: Dziś / Jutro / kalendarz (wbudowany – okno dialogowe nie działa pewnie nad połączeniem)
        quick.addView(label("Termin"))
        var due: java.time.LocalDate? = null
        val dueRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, 0, 0, dp(ctx, 8)) }
        val dueToday = pill(ctx, "Dziś", pal.tonal, pal.onTonal)
        val dueTomorrow = pill(ctx, "Jutro", pal.tonal, pal.onTonal)
        val duePick = pill(ctx, "📅 Data", pal.tonal, pal.onTonal)
        val calendar = android.widget.DatePicker(ctx).apply { visibility = View.GONE; minDate = System.currentTimeMillis() - 86_400_000L }
        fun refreshDue() {
            val today = java.time.LocalDate.now()
            listOf(dueToday to (due == today), dueTomorrow to (due == today.plusDays(1)),
                duePick to (due != null && due != today && due != today.plusDays(1))).forEach { (v, on) ->
                v.background = rounded(ctx, if (on) pal.primary else pal.surface, 8, if (on) null else pal.outline)
                v.setTextColor(if (on) pal.onPrimary else pal.onTonal)
            }
            duePick.text = if (due != null && due != today && due != today.plusDays(1)) "📅 " + due!!.format(java.time.format.DateTimeFormatter.ofPattern("dd.MM")) else "📅 Data"
        }
        dueToday.setOnClickListener { val d = java.time.LocalDate.now(); due = if (due == d) null else d; calendar.visibility = View.GONE; refreshDue() }
        dueTomorrow.setOnClickListener { val d = java.time.LocalDate.now().plusDays(1); due = if (due == d) null else d; calendar.visibility = View.GONE; refreshDue() }
        duePick.setOnClickListener { calendar.visibility = if (calendar.visibility == View.VISIBLE) View.GONE else View.VISIBLE }
        calendar.setOnDateChangedListener { _, y, m, d -> due = java.time.LocalDate.of(y, m + 1, d); refreshDue() }
        listOf(dueToday, dueTomorrow, duePick).forEachIndexed { i, v ->
            dueRow.addView(v, LinearLayout.LayoutParams(0, dp(ctx, 48), 1f).apply { if (i > 0) leftMargin = dp(ctx, 8) })
        }
        quick.addView(dueRow)
        quick.addView(calendar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { gravity = Gravity.CENTER_HORIZONTAL })
        refreshDue()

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
        quick.addView(starPill, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, dp(ctx, 44)).apply { bottomMargin = dp(ctx, 8) })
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
        fields += listOf(phoneField, addressField, notesField)

        val save = pill(ctx, "Zapisz zamówienie", pal.primary, pal.onPrimary)
        quick.addView(save, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 52)))
        body.addView(formScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        fields.forEach { f ->
            f.setOnTouchListener { v, e ->
                if (e.action == MotionEvent.ACTION_UP) {
                    // klawiatura: okno nakładki przyjmuje fokus, przesuwamy je do góry
                    setFocusable(ctx, true)
                    moveTop(ctx)
                    v.requestFocus()
                    v.post { ctx.getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }
                }
                false
            }
        }

        val doSave = {
            val t = repeatTitle ?: TitleParts(
                TitleParts.normalizeAmount(amountValue()), TitleParts.normalizeLength(lengthValue())
            ).title
            if (t.isEmpty()) {
                fields.first().error = "Wybierz ilość / długość"
                formScroll.smoothScrollTo(0, 0)
            } else {
                save.isEnabled = false
                save.alpha = 0.5f
                val phone = phoneField.text.toString().trim().ifBlank { number }
                val order = Order(
                    title = t,
                    notes = NotesFields.withAddress(notesField.text.toString().trim(), addressField.text.toString().trim().ifBlank { null }),
                    due = Format.dueToRfc(due),
                    starred = starred,
                    listId = listId,
                )
                scope.launch {
                    val app = ctx.applicationContext
                    val repo = OrderRepository(app)
                    withContext(Dispatchers.IO) { repo.save(order, phone) } // zapis + natychmiastowa synchronizacja
                    fields.forEach { ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it.windowToken, 0) }
                    setFocusable(ctx, false)
                    val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                    val h = withContext(Dispatchers.IO) { ClientHistoryRepo(app).forPhone(number) }
                    show(app, number, updated, afterCall, h)
                }
            }
        }
        doSaveRef = { doSave() }
        save.setOnClickListener { doSave() }

        // ---- przyciski
        body.addView(divider(ctx, pal))
        val buttons = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(pad, dp(ctx, 10), pad, 0)
        }
        val btnLp = { LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { leftMargin = dp(ctx, 8) } }
        if (orders.isNotEmpty()) {
            buttons.addView(pill(ctx, "+ Nowe", pal.surface, pal.primary).apply {
                setOnClickListener {
                    // pełny formularz zamiast listy zamówień
                    formScroll.visibility = View.VISIBLE
                    ordersBlock?.visibility = View.GONE
                    historyBlock?.visibility = View.GONE
                    visibility = View.GONE
                    moveTop(ctx)
                }
            }, btnLp())
        }
        buttons.addView(pill(ctx, "Otwórz aplikację", if (orders.isEmpty()) pal.surface else pal.primary,
            if (orders.isEmpty()) pal.primary else pal.onPrimary).apply {
            setOnClickListener {
                hide(ctx)
                ctx.startActivity(MainActivity.intent(ctx, number, newOrder = orders.isEmpty()))
            }
        }, btnLp())
        body.addView(buttons)
        return outer
    }

    /** Podsumowanie klienta + rozwijana lista ostatnich ~5 zamówień (płaska sekcja z linią u góry). */
    private fun historyView(ctx: Context, h: ClientHistory, pal: Pal): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10))
        }
        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(divider(ctx, pal))
        wrap.addView(box)
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_hist, pal.sub, 16))
        val headText = TextView(ctx).apply {
            text = if (h.isEmpty) "Nowy klient – brak historii" else "Historia: " + h.summary()
            textSize = 14f
            setTextColor(pal.sub2)
            setPadding(dp(ctx, 8), 0, 0, 0)
        }
        head.addView(headText, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(head)
        if (!h.isEmpty) {
            h.unpaidLabel()?.let { u ->
                box.addView(TextView(ctx).apply {
                    text = u
                    textSize = 14f
                    setTextColor(pal.payFg)
                    setPadding(dp(ctx, 24), dp(ctx, 4), 0, 0)
                })
            }
            h.lastLabel()?.let { l ->
                box.addView(TextView(ctx).apply {
                    text = l
                    textSize = 14f
                    setTextColor(pal.text)
                    setPadding(dp(ctx, 24), dp(ctx, 2), 0, 0)
                })
            }
            val list = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                setPadding(dp(ctx, 24), dp(ctx, 4), 0, 0)
            }
            h.entries.take(5).forEach { e ->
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
            val toggle = TextView(ctx).apply {
                text = "Ostatnie zamówienia ▾"
                textSize = 14f
                setTextColor(pal.primary)
                setPadding(dp(ctx, 24), dp(ctx, 6), 0, dp(ctx, 2))
                setOnClickListener {
                    val open = list.visibility != View.VISIBLE
                    list.visibility = if (open) View.VISIBLE else View.GONE
                    text = if (open) "Ostatnie zamówienia ▴" else "Ostatnie zamówienia ▾"
                }
            }
            box.addView(toggle)
            box.addView(list)
            historyExpandForTest?.let { if (it) toggle.performClick() }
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
    private fun chip(ctx: Context, label: String, fg: Int, border: Int = fg) = TextView(ctx).apply {
        text = label
        textSize = 12f
        setTextColor(fg)
        background = rounded(ctx, android.graphics.Color.TRANSPARENT, 6, border)
        setPadding(dp(ctx, 7), dp(ctx, 1), dp(ctx, 7), dp(ctx, 2))
    }

    internal enum class OverlayAction { COMPLETE, REOPEN, CANCEL, UNCANCEL, DELETE, PAY_LATER, PAID }

    private fun orderView(ctx: Context, o: Order, pal: Pal, onAction: (OverlayAction) -> Unit): View {
        val cancelled = o.isCancelled
        val errBg = pal.errorBg
        val errFg = pal.error
        // wiersz: kółko | treść | gwiazdka ⋮
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(ctx, 4), dp(ctx, 4), dp(ctx, 4), dp(ctx, 10))
        }
        val circle = android.widget.FrameLayout(ctx).apply {
            contentDescription = if (o.isCompleted) "Przywróć" else "Oznacz jako zrealizowane"
            val d = dp(ctx, 20)
            val dot = View(ctx).apply {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    when {
                        cancelled -> setStroke(dp(ctx, 2), pal.error)
                        o.isCompleted -> setColor(pal.primary)
                        else -> setStroke(dp(ctx, 2), pal.sub)
                    }
                }
            }
            addView(dot, android.widget.FrameLayout.LayoutParams(d, d, Gravity.CENTER))
            if (o.isCompleted && !cancelled) addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_check, pal.onPrimary, 14),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14), Gravity.CENTER))
            if (cancelled) addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_close, pal.error, 14),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 14), dp(ctx, 14), Gravity.CENTER))
            setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(if (o.isCompleted) OverlayAction.REOPEN else OverlayAction.COMPLETE) }
        }
        row.addView(circle, LinearLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48)))
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(ctx, 12), 0, 0)
        }
        row.addView(box, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (o.starred) row.addView(android.widget.FrameLayout(ctx).apply {
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_star, pal.primary, 20),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 20), dp(ctx, 20), Gravity.CENTER))
        }, LinearLayout.LayoutParams(dp(ctx, 36), dp(ctx, 48)))
        val more = android.widget.FrameLayout(ctx).apply {
            contentDescription = "Więcej"
            background = rounded(ctx, android.graphics.Color.TRANSPARENT, 24)
            addView(icon(ctx, pl.motak.zamowienia.R.drawable.ic_ov_more, pal.sub, 22),
                android.widget.FrameLayout.LayoutParams(dp(ctx, 22), dp(ctx, 22), Gravity.CENTER))
        }
        row.addView(more, LinearLayout.LayoutParams(dp(ctx, 44), dp(ctx, 48)))
        box.addView(TextView(ctx).apply {
            text = o.title.ifBlank { "(bez tytułu)" }
            textSize = 17f
            setTextColor(if (o.isCompleted) pal.sub else pal.text)
            if (o.isCompleted) paintFlags = paintFlags or android.graphics.Paint.STRIKE_THRU_TEXT_FLAG
        })
        val preview = Format.notesPreview(o.notes)
        if (preview.isNotBlank()) {
            box.addView(TextView(ctx).apply {
                text = preview // całe uwagi (nakładka jest przewijana)
                textSize = 14f
                setTextColor(pal.sub)
                setPadding(0, dp(ctx, 2), 0, 0)
            })
        }
        // ---- telefon / adres: małe szare ikony z tekstem, klikalne (dzwoń / nawiguj)
        val phone = o.phones.trim(',').split(',').firstOrNull { it.isNotBlank() }
        val address = NotesFields.address(o.notes)
        fun link(res: Int, label: String, onClick: () -> Unit) = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ctx, 6), dp(ctx, 14), dp(ctx, 6))
            addView(icon(ctx, res, pal.sub, 16))
            addView(TextView(ctx).apply {
                text = label; textSize = 14f; setTextColor(pal.sub2); setPadding(dp(ctx, 6), 0, 0, 0)
            })
            isClickable = true
            setOnClickListener { onClick() }
        }
        if (phone != null || address != null) {
            val links = android.widget.LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            if (phone != null) line.addView(link(pl.motak.zamowienia.R.drawable.ic_ov_phone, PhoneUtils.short(phone)) { Actions.dial(ctx, phone) })
            if (address != null) {
                // pełny adres – zawijany, bez skracania
                val a = link(pl.motak.zamowienia.R.drawable.ic_ov_pin, address) { hide(ctx); Actions.navigate(ctx, address) }
                if (phone != null && address.length > 22) { links.addView(line); links.addView(a) } else { line.addView(a); links.addView(line) }
            } else links.addView(line)
            box.addView(links)
        }
        // ---- plakietki (bez "Do realizacji")
        val chips = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(ctx, 4), 0, 0)
        }
        fun addChip(v: View) = chips.addView(v, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { rightMargin = dp(ctx, 6) })
        Format.due(o.due)?.let { d -> addChip(chip(ctx, "📅 $d", pal.sub2, pal.outline)) }
        if (cancelled) addChip(chip(ctx, "✕ Rezygnacja", pal.error))
        if (o.isCompleted) {
            (NotesFields.completed(o.notes) ?: o.completedAt?.let { runCatching { java.time.Instant.parse(it) }.getOrNull() })?.let { t ->
                addChip(chip(ctx, (if (cancelled) "✕ " else "✓ ") + t.atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("dd.MM HH:mm")),
                    pal.sub2, pal.outline))
            }
        }
        if (NotesFields.isPayLater(o.notes) && !cancelled) addChip(chip(ctx, "Zapłaci później", pal.payFg, pal.payBorder))
        if (chips.childCount > 0) box.addView(chips)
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
            setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(if (o.isCompleted) OverlayAction.REOPEN else OverlayAction.COMPLETE) }
        }, full())
        if (!cancelled) {
            val later = NotesFields.isPayLater(o.notes)
            menu.addView(pill(ctx, if (later) "💰  Zapłacono" else "💰  Zapłaci później", pal.tonal, pal.onTonal).apply {
                setOnClickListener { isEnabled = false; alpha = 0.5f; onAction(if (later) OverlayAction.PAID else OverlayAction.PAY_LATER) }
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
        box.addView(menu)
        box.addView(confirm)

        val wrap = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        wrap.addView(row)
        wrap.addView(divider(ctx, pal))
        wrap.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        return wrap
    }
}
