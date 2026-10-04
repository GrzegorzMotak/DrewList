package pl.motak.zamowienia.call

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import android.widget.Button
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
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils

/**
 * Okno nakładki (TYPE_APPLICATION_OVERLAY) nad ekranem połączenia przychodzącego.
 * Zbudowane na klasycznych View – działa bez Activity i bez Compose lifecycle.
 */
object CallOverlay {
    private var root: View? = null
    private var params: WindowManager.LayoutParams? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    val isShowing: Boolean get() = root != null

    private val BROWN = Color.parseColor("#5D4037")
    private val CARD = Color.parseColor("#FFF8E1")

    fun hide(context: Context) {
        val v = root ?: return
        try { wm(context).removeView(v) } catch (_: Exception) { }
        root = null
        params = null
    }

    private fun wm(context: Context) = context.applicationContext.getSystemService(WindowManager::class.java)

    private fun dp(ctx: Context, v: Int) =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ctx.resources.displayMetrics).toInt()

    fun show(context: Context, number: String, orders: List<Order>, afterCall: Boolean) {
        val app = context.applicationContext
        hide(app)
        val ctx = ContextThemeWrapper(app, android.R.style.Theme_DeviceDefault_Light)
        val view = buildView(ctx, number, orders, afterCall)
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = dp(ctx, 90)
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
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

    @SuppressLint("ClickableViewAccessibility", "SetTextI18n")
    private fun buildView(ctx: Context, number: String, orders: List<Order>, afterCall: Boolean): View {
        val pad = dp(ctx, 12)
        val outer = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(ctx, 8), 0, dp(ctx, 8), 0)
        }
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 16).toFloat()
                setColor(Color.WHITE)
                setStroke(dp(ctx, 2), BROWN)
            }
            elevation = dp(ctx, 8).toFloat()
            setPadding(pad, pad, pad, pad)
        }
        outer.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        // nagłówek (przeciągalny)
        val header = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(ctx).apply {
            text = (if (afterCall) "Po rozmowie: " else "📞 Dzwoni: ") + PhoneUtils.pretty(number)
            setTextColor(BROWN)
            setTypeface(typeface, Typeface.BOLD)
            textSize = 18f
        }
        header.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val close = TextView(ctx).apply {
            text = "✕"
            textSize = 22f
            setTextColor(BROWN)
            setPadding(pad, 0, 0, 0)
            setOnClickListener { hide(ctx) }
        }
        header.addView(close)
        card.addView(header)

        var downY = 0f
        var startY = 0
        header.setOnTouchListener { _, e ->
            val lp = params ?: return@setOnTouchListener false
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = lp.y; true }
                MotionEvent.ACTION_MOVE -> {
                    lp.y = (startY + (e.rawY - downY)).toInt().coerceAtLeast(0)
                    root?.let { try { wm(ctx).updateViewLayout(it, lp) } catch (_: Exception) { } }
                    true
                }
                else -> false
            }
        }

        // lista zamówień
        if (orders.isNotEmpty()) {
            val subtitle = TextView(ctx).apply {
                text = "Zamówienia (${orders.size}):"
                setTextColor(Color.DKGRAY)
                setPadding(0, dp(ctx, 4), 0, dp(ctx, 4))
            }
            card.addView(subtitle)
            val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            orders.forEach { o -> list.addView(orderView(ctx, o)) }
            val scroll = ScrollView(ctx).apply { addView(list) }
            val maxH = (ctx.resources.displayMetrics.heightPixels * 0.40).toInt()
            card.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                if (orders.size > 2) maxH else ViewGroup.LayoutParams.WRAP_CONTENT))
        } else {
            card.addView(TextView(ctx).apply {
                text = "Brak zamówień dla tego numeru"
                textSize = 16f
                setTextColor(Color.DKGRAY)
                setPadding(0, dp(ctx, 6), 0, dp(ctx, 6))
            })
        }

        // szybkie dodawanie
        val quick = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = if (orders.isEmpty()) View.VISIBLE else View.GONE
        }
        val input = EditText(ctx).apply {
            hint = "np. 10mp 25cm"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_DONE
            isSingleLine = true
        }
        val save = Button(ctx).apply { text = "Zapisz" }
        quick.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        quick.addView(save)
        card.addView(quick)

        input.setOnTouchListener { v, e ->
            if (e.action == MotionEvent.ACTION_UP) {
                setFocusable(ctx, true)
                v.requestFocus()
                v.post { ctx.getSystemService(InputMethodManager::class.java).showSoftInput(v, 0) }
            }
            false
        }

        val doSave = {
            val t = input.text.toString().trim()
            if (t.isEmpty()) {
                input.error = "Wpisz tytuł"
            } else {
                save.isEnabled = false
                scope.launch {
                    val app = ctx.applicationContext
                    val repo = OrderRepository(app)
                    withContext(Dispatchers.IO) { repo.quickAdd(t, number) }
                    ctx.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(input.windowToken, 0)
                    setFocusable(ctx, false)
                    val updated = withContext(Dispatchers.IO) { repo.findByPhone(number) }
                    show(app, number, updated, afterCall)
                }
            }
        }
        save.setOnClickListener { doSave() }
        input.setOnEditorActionListener { _, id, _ -> if (id == EditorInfo.IME_ACTION_DONE) { doSave(); true } else false }

        // przyciski
        val buttons = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
        }
        if (orders.isNotEmpty()) {
            buttons.addView(Button(ctx).apply {
                text = "+ Nowe"
                setOnClickListener {
                    quick.visibility = View.VISIBLE
                    visibility = View.GONE
                }
            })
        }
        buttons.addView(Button(ctx).apply {
            text = "Otwórz aplikację"
            setOnClickListener {
                hide(ctx)
                ctx.startActivity(MainActivity.intent(ctx, number, newOrder = orders.isEmpty()))
            }
        })
        card.addView(buttons)
        return outer
    }

    private fun orderView(ctx: Context, o: Order): View {
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(ctx, 10).toFloat()
                setColor(if (o.isCompleted) Color.parseColor("#EEEEEE") else CARD)
            }
            setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8))
        }
        box.addView(TextView(ctx).apply {
            text = o.title.ifBlank { "(bez tytułu)" }
            textSize = 18f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.BLACK)
        })
        val meta = buildString {
            append(Format.status(o))
            Format.due(o.due)?.let { append(" • termin: ").append(it) }
        }
        box.addView(TextView(ctx).apply {
            text = meta
            setTextColor(if (o.isCompleted) Color.GRAY else Color.parseColor("#2E7D32"))
        })
        if (o.notes.isNotBlank()) {
            box.addView(TextView(ctx).apply {
                text = o.notes
                maxLines = 4
                ellipsize = TextUtils.TruncateAt.END
                setTextColor(Color.DKGRAY)
            })
        }
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.bottomMargin = dp(ctx, 6)
        box.layoutParams = lp
        return box
    }
}
