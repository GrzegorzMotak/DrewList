package pl.motak.zamowienia.call

import androidx.compose.ui.text.withStyle
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Call
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.data.CallerVip
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.ClientHistoryRepo
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.isPayLater
import pl.motak.zamowienia.data.OrderRepository
import pl.motak.zamowienia.data.PhoneUtils
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.Stats
import pl.motak.zamowienia.ui.ContactRow
import pl.motak.zamowienia.ui.GlassPanel
import pl.motak.zamowienia.ui.LocalAppPalette
import pl.motak.zamowienia.ui.StatTile
import pl.motak.zamowienia.ui.TonalChip
import pl.motak.zamowienia.ui.VipBadge
import pl.motak.zamowienia.ui.ZamowieniaTheme
import pl.motak.zamowienia.ui.pc
import java.lang.ref.WeakReference

/**
 * Karta klienta na ekranie blokady (pełnoekranowe powiadomienie przy połączeniu).
 * Okno od dołu ekranu; górna część zostaje dla ekranu połączenia (dotyk przechodzi dalej).
 */
class LockCallActivity : ComponentActivity() {
    companion object {
        private const val EXTRA_NUMBER = "number"
        private var current: WeakReference<LockCallActivity>? = null
        fun intent(ctx: Context, number: String): Intent = Intent(ctx, LockCallActivity::class.java)
            .putExtra(EXTRA_NUMBER, number)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        fun finishCurrent() { current?.get()?.finish(); current = null }
    }

    private var number by mutableStateOf("")
    private var orders by mutableStateOf<List<Order>>(emptyList())
    private var history by mutableStateOf<ClientHistory?>(null)
    private var name by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = WeakReference(this)
        setShowWhenLocked(true)
        setTurnScreenOn(true)
        window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        window.setGravity(Gravity.BOTTOM)
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL)
        load(intent)
        val prefs = Prefs(this)
        val sysDark = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
        setContent {
            ZamowieniaTheme(dark = prefs.isDark(sysDark), style = prefs.colorStyle) {
              androidx.compose.runtime.CompositionLocalProvider(pl.motak.zamowienia.ui.LocalLabelsBottom provides prefs.labelsBottom) {
                LockCallContent(
                    number = number, name = name, orders = orders, history = history,
                    onClose = { finish() },
                    onOpen = { unlockThen { startActivity(MainActivity.intent(this, number, newOrder = orders.none { !it.isCompleted && !it.isCancelled })); finish() } },
                    onDial = { p -> unlockThen { Actions.dial(this, p) } },
                    onNavigate = { a -> unlockThen { Actions.navigate(this, a); finish() } },
                    onStar = { o ->
                        // zapis + synchronizacja od razu, bez odblokowywania
                        orders = orders.map { if (it.localId == o.localId) it.copy(starred = !o.starred) else it }
                        lifecycleScope.launch { withContext(Dispatchers.IO) { OrderRepository(this@LockCallActivity).setStarred(o, !o.starred) } }
                    },
                )
              }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        load(intent)
    }

    override fun onDestroy() {
        if (current?.get() === this) current = null
        super.onDestroy()
    }

    private fun load(i: Intent) {
        val n = i.getStringExtra(EXTRA_NUMBER) ?: return finish()
        number = n
        name = CallOverlay.contactNameCached(n)
        lifecycleScope.launch {
            val o = withContext(Dispatchers.IO) { OrderRepository(this@LockCallActivity).findByPhone(n) }
            val h = withContext(Dispatchers.IO) {
                CallOverlay.resolveName(this@LockCallActivity, n)
                ClientHistoryRepo(this@LockCallActivity).forPhone(n)
            }
            orders = o; history = h; name = CallOverlay.contactNameCached(n)
        }
    }

    /** Akcja wymagająca odblokowania (nawigacja, aplikacja, dzwonienie). */
    private fun unlockThen(action: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (km?.isKeyguardLocked != true) { action(); return }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { action() }
        })
    }
}

/** Treść karty (bezstanowa – także do zrzutów ekranu). */
@Composable
fun LockCallContent(
    number: String, name: String?, orders: List<Order>, history: ClientHistory?,
    onClose: () -> Unit, onOpen: () -> Unit, onDial: (String) -> Unit, onNavigate: (String) -> Unit,
    onStar: (Order) -> Unit = {},
) {
    val p = LocalAppPalette.current
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val vip = androidx.compose.runtime.remember(orders, history) { CallerVip.of(orders, history) }
    val sheetBg = if (vip != null) Color(vip.color.tintOver(p.bg.toInt(), 0.22f)) else MaterialTheme.colorScheme.background
    val sheetBorder = if (vip != null) Color(vip.color.argb) else pc(p.glassBorder)
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
    Column(
        Modifier.fillMaxWidth().clip(sheet).background(sheetBg)
            .border(if (vip != null) 2.dp else 1.dp, sheetBorder, sheet).navigationBarsPadding().padding(bottom = 12.dp),
    ) {
        Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(36.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(pc(p.sub2)))
        }
        pl.motak.zamowienia.ui.rememberBlacklistEntry(listOf(number))?.let {
            pl.motak.zamowienia.ui.BlacklistBanner(it, Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp))
        }
        if (vip != null) VipBadge(Modifier.padding(horizontal = 16.dp).padding(bottom = 8.dp), desc = vip.desc, color = vip.color)
        // nagłówek: avatar, klient, kafelki
        GlassPanel(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            border = if (vip != null) Color(vip.color.argb) else null,
            fill = if (vip != null) Color(vip.color.tintOver(p.bg.toInt(), 0.32f)) else null,
            borderWidth = if (vip != null) 2.dp else 1.dp,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val initials = (name ?: "").split(' ').filter { it.isNotBlank() }.take(2).joinToString("") { it.take(1).uppercase() }
                    Box(Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(if (vip != null) Color(vip.color.argb) else pc(p.accent)), contentAlignment = Alignment.Center) {
                        if (initials.isNotBlank()) Text(initials, color = if (vip != null) Color(vip.color.fgArgb) else pc(p.onAccent), fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        else Icon(androidx.compose.material.icons.Icons.Filled.Call, null, tint = if (vip != null) Color(vip.color.fgArgb) else pc(p.onAccent))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("DREWLIST • DZWONI", style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.sp), color = pc(p.accentText))
                        Text(name ?: PhoneUtils.pretty(number), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val regular = history != null && history.doneCount > 0
                        Text(listOfNotNull(if (name != null) PhoneUtils.short(number) else null, if (regular) "stały klient" else null,
                            pl.motak.zamowienia.data.ClientHistory.plural(orders.size, "zamówienie", "zamówienia", "zamówień")).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Box(Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pc(p.glass)).border(1.dp, pc(p.glassBorder), RoundedCornerShape(12.dp))
                        .clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Close, "Zamknij")
                    }
                }
                if (history != null && !history.isEmpty) {
                    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatTile("${history.doneCount + history.openCount}", "zamówienia", MaterialTheme.colorScheme.onSurface, Modifier.weight(1f))
                        StatTile(Stats.fmtMp(history.totalMp).removeSuffix(" mp"), "mp łącznie", pc(p.accentText), Modifier.weight(1f))
                        if (history.unpaidCount > 0) StatTile("${history.unpaidCount}", "do zapłaty", pc(p.payFg), Modifier.weight(1f))
                        else StatTile("${history.cancelledCount}", "rezygnacje", if (history.cancelledCount > 0) pc(p.error) else MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    }
                }
            }
        }
        // zamówienia (otwarte najpierw)
        val openList = orders.filter { !it.isCompleted && !it.isCancelled }
        val pastList = orders.filter { it.isCompleted || it.isCancelled }
        var showPast by androidx.compose.runtime.remember { mutableStateOf(false) }
        val sorted = openList + if (showPast) pastList else emptyList()
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()).padding(top = 9.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (openList.isEmpty()) GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                Text("Brak otwartych zamówień dla tego numeru", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            sorted.forEachIndexed { idx, o ->
                if (idx == openList.size) HistToggle(pastList.size, true) { showPast = false }
                val vipCard = NotesFields.isVip(o.notes)
                val cardPrice = NotesFields.price(o.notes)
                val cardDoc = NotesFields.doc(o.notes)
                val cardOutline = if (vipCard) androidx.compose.ui.graphics.Color(NotesFields.vipColor(o.notes).argb) else if (cardPrice != null) pl.motak.zamowienia.ui.PriceRed else null
                GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp), border = cardOutline, borderWidth = if (cardOutline != null) 1.5.dp else 1.dp) {
                    Column(Modifier.padding(14.dp)) {
                        val prev = Format.notesPreview(o.notes).replace('\n', ' ')
                        val lblBottom = pl.motak.zamowienia.ui.LocalLabelsBottom.current
                        if (!o.isCompleted) NotesFields.note(o.notes)?.let { pl.motak.zamowienia.ui.NoteLabel(it, Modifier.padding(bottom = 4.dp)) }
                        pl.motak.zamowienia.data.PartialDelivery.label(o.notes, o.title)?.let { pl.motak.zamowienia.ui.DeliveryLogLabel(it, Modifier.padding(bottom = 4.dp)) }
                        if (!lblBottom) pl.motak.zamowienia.ui.VipPriceRow(vipCard, cardPrice, Modifier.padding(bottom = 4.dp), cardDoc, NotesFields.delivery(o.notes), null, vipDesc = NotesFields.vipDesc(o.notes), vipColor = NotesFields.vipColor(o.notes))
                        Row(verticalAlignment = Alignment.Top) {
                        Box(Modifier.weight(1f)) {
                        val tc = if (o.isCompleted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                        Text(androidx.compose.ui.text.buildAnnotatedString {
                            withStyle(androidx.compose.ui.text.SpanStyle(color = tc, fontWeight = FontWeight.SemiBold,
                                textDecoration = if (o.isCompleted) androidx.compose.ui.text.style.TextDecoration.LineThrough else null)) { append(o.title.ifBlank { "(bez tytułu)" }) }
                            if (prev.isNotBlank()) withStyle(androidx.compose.ui.text.SpanStyle(color = tc, fontWeight = FontWeight.SemiBold)) { append(" • "); append(prev) }
                        }, style = MaterialTheme.typography.titleMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).clickable { onStar(o) }, contentAlignment = Alignment.Center) {
                                pl.motak.zamowienia.ui.StarIcon(o.starred)
                            }
                            pl.motak.zamowienia.ui.KmLabel(o, 0.dp)
                        }
                        }
                        val address = NotesFields.address(o.notes)
                        ContactRow(null, address, Modifier.padding(top = 10.dp), onDial = onDial, onNavigate = onNavigate)
                        val chips = buildList {
                            Format.due(o.due)?.let { add(Triple(it, pc(p.sub), pc(p.glass))) }
                            if (o.isCancelled) add(Triple("Rezygnacja", pc(p.error), pc(p.errorBg)))
                            else if (o.isCompleted) add(Triple("Zrealizowane", pc(p.okFg), pc(p.okBg)))
                            if (o.isPayLater && !o.isCancelled) add(Triple("Zapłaci później", pc(p.payFg), pc(p.payBg)))
                            if (NotesFields.isOffice(o.notes) && !o.isCancelled) add(Triple("Biuro", pc(p.infoFg), pc(p.infoBg)))
                        }
                        if (chips.isNotEmpty() || (lblBottom && (vipCard || cardPrice != null || cardDoc != null))) Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            chips.take(1).forEach { (t, fg, bg) -> TonalChip(t, fg, bg) }
                            if (lblBottom) { if (vipCard) pl.motak.zamowienia.ui.VipBadge(desc = NotesFields.vipDesc(o.notes), color = NotesFields.vipColor(o.notes)); cardPrice?.let { pl.motak.zamowienia.ui.PriceChip(it) }; cardDoc?.let { pl.motak.zamowienia.ui.DocChip(it) } }
                            chips.drop(1).forEach { (t, fg, bg) -> TonalChip(t, fg, bg) }
                        }
                    }
                }
            }
            if (pastList.isNotEmpty() && !showPast) HistToggle(pastList.size, false) { showPast = true }
        }
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Lock, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.width(6.dp))
            Text("Nawigacja i aplikacja otworzą się po odblokowaniu", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val shape = RoundedCornerShape(13.dp)
            Box(Modifier.weight(1f).height(48.dp).clip(shape).background(pc(p.glass)).border(1.dp, pc(p.glassBorder), shape).clickable(onClick = onClose),
                contentAlignment = Alignment.Center) { Text("Zamknij", style = MaterialTheme.typography.titleSmall) }
            Box(Modifier.weight(1.4f).height(48.dp).clip(shape).background(pc(p.accent)).clickable(onClick = onOpen),
                contentAlignment = Alignment.Center) { Text("Otwórz aplikację", style = MaterialTheme.typography.titleSmall, color = pc(p.onAccent)) }
        }
    }
    }
}


@Composable
private fun HistToggle(n: Int, open: Boolean, onClick: () -> Unit) {
    Text("Historia ($n) " + if (open) "▴" else "▾",
        Modifier.fillMaxWidth().padding(horizontal = 12.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(horizontal = 6.dp, vertical = 10.dp),
        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
