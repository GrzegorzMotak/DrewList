package pl.motak.zamowienia.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.res.vectorResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material3.IconButton
import androidx.compose.ui.graphics.Color
import androidx.compose.material.icons.filled.Star
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import pl.motak.zamowienia.data.PhoneUtils

/** Panel „szkło”: półprzezroczyste szare tło + delikatna ramka, zaokrąglone rogi. */
@Composable
fun Modifier.glass(
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp),
    border: Color? = null, fill: Color? = null,
): Modifier {
    val p = LocalAppPalette.current
    return this.clip(shape).background(fill ?: pc(p.glass), shape)
        .border(1.dp, border ?: pc(p.glassBorder), shape)
}

/** Kolumna na panelu „szkło”. */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier, shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp),
    border: Color? = null, fill: Color? = null, onClick: (() -> Unit)? = null,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    Column(modifier.glass(shape, border, fill).let { if (onClick != null) it.clickable(onClick = onClick) else it }, content = content)
}

/** Kolorowa plakietka (tło tonalne). */
@Composable
fun TonalChip(text: String, fg: Color, bg: Color, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Row(
        modifier.clip(RoundedCornerShape(8.dp)).background(bg).padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(13.dp), tint = fg); Spacer(Modifier.width(4.dp)) }
        Text(text, style = MaterialTheme.typography.labelMedium, color = fg, maxLines = 1)
    }
}

/** Zgodność: plakietka obrysowana → teraz tonalna w kolorze [fg]. */
@Composable
fun OutlineChip(text: String, fg: Color, border: Color = fg, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    TonalChip(text, fg, fg.copy(alpha = 0.16f), icon, modifier)
}

@Composable
fun PayLaterBadge(modifier: Modifier = Modifier) {
    val p = LocalAppPalette.current
    TonalChip("Zapłaci później", pc(p.payFg), pc(p.payBg), androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_coin), modifier)
}

@Composable
fun StatusBadge(done: Boolean, modifier: Modifier = Modifier, cancelled: Boolean = false) {
    val p = LocalAppPalette.current
    when {
        cancelled -> TonalChip("Rezygnacja", pc(p.error), pc(p.errorBg), Icons.Default.Close, modifier)
        done -> TonalChip("Zrealizowane", pc(p.okFg), pc(p.okBg), Icons.Default.Check, modifier)
        else -> TonalChip("Do realizacji", pc(p.sub2), pc(p.glass), null, modifier)
    }
}

@Composable
fun PhoneChip(phone9: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(PhoneUtils.pretty(phone9)) },
        leadingIcon = { Icon(Icons.Default.Phone, "Zadzwoń", Modifier.size(AssistChipDefaults.IconSize)) },
        colors = AssistChipDefaults.assistChipColors(
            leadingIconContentColor = MaterialTheme.colorScheme.primary,
        ),
    )
}

@Composable
fun DueChip(text: String, overdue: Boolean, onClick: () -> Unit = {}) {
    AssistChip(
        onClick = onClick,
        label = { Text(text) },
        leadingIcon = { Icon(Icons.Default.DateRange, null, Modifier.size(AssistChipDefaults.IconSize)) },
        colors = if (overdue) AssistChipDefaults.assistChipColors(
            labelColor = MaterialTheme.colorScheme.error,
            leadingIconContentColor = MaterialTheme.colorScheme.error,
        ) else AssistChipDefaults.assistChipColors(leadingIconContentColor = MaterialTheme.colorScheme.secondary),
    )
}

/** Karta = panel „szkło” (bez cienia). */
@Composable
fun FlatCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(20.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) = GlassPanel(modifier, shape, onClick = onClick, content = content)

/** Kolory ikon sekcji ustawień (kolorowe kafelki). */
object SectionColors {
    val Blue = Color(0xFF5B9BFF); val Green = Color(0xFF4CC878); val Cyan = Color(0xFF3FC6D8)
    val Orange = Color(0xFFFF9F1C); val Yellow = Color(0xFFFFCA28); val Purple = Color(0xFFB388FF)
    val Red = Color(0xFFFF6B5E); val Gray = Color(0xFF9E9E9E); val Pink = Color(0xFFFF7EB6)
}

/** Sekcja ustawień: panel „szkło” z kolorową ikoną i tytułem. */
@Composable
fun SectionCard(title: String, icon: ImageVector, modifier: Modifier = Modifier, iconColor: Color = Color.Unspecified, content: @Composable () -> Unit) {
    GlassPanel(modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 13.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon, color = iconColor)
                Spacer(Modifier.width(14.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/** Sekcja zwijana (domyślnie zwinięta) na panelu „szkło”; pod tytułem jednolinijkowe podsumowanie. */
@Composable
fun CollapsibleSectionCard(
    title: String, summary: String, icon: ImageVector, modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false, summaryColor: Color = Color.Unspecified, iconColor: Color = Color.Unspecified,
    content: @Composable () -> Unit,
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(initiallyExpanded) }
    val p = LocalAppPalette.current
    GlassPanel(
        modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).animateContentSize(),
        border = if (open) pc(p.accentBorder).copy(alpha = 0.55f) else null,
    ) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBubble(icon, color = iconColor)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall,
                    color = if (summaryColor != Color.Unspecified) summaryColor else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                if (open) "Zwiń" else "Rozwiń", tint = if (open) pc(p.accentText) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (open) {
            Column(Modifier.padding(start = 66.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
    }
}

/** Etykieta w treści sekcji (kolor akcentu, wersaliki). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium.copy(letterSpacing = androidx.compose.ui.unit.TextUnit(0.6f, androidx.compose.ui.unit.TextUnitType.Sp)),
        color = pc(LocalAppPalette.current.accentText), modifier = modifier)
}

/** Ikona sekcji – kolorowy kafelek (38 dp) z ikoną. */
@Composable
fun IconBubble(icon: ImageVector, size: Int = 21, color: Color = Color.Unspecified) {
    val c = if (color != Color.Unspecified) color else pc(LocalAppPalette.current.accent)
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(c.copy(alpha = 0.16f)), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = c, modifier = Modifier.size(size.dp))
    }
}

/** Duża "ilustracja" pustego stanu – stos polan narysowany kształtami. */
@Composable
fun EmptyState(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier.size(140.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val log = androidx.compose.ui.graphics.SolidColor(MaterialTheme.colorScheme.surfaceContainerHighest)
                Box(Modifier.width(50.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(log))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.width(44.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(log))
                    Box(Modifier.width(44.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(log))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    repeat(3) { Box(Modifier.width(30.dp).height(16.dp).clip(RoundedCornerShape(8.dp)).background(log)) }
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(6.dp))
        Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/** Duży przycisk-kafel (min. 52 dp) – wygodny w trasie. */
enum class TileSize { COMPACT, NORMAL, LARGE;
    companion object {
        fun of(s: String) = when (s) { "compact" -> COMPACT; "large" -> LARGE; else -> NORMAL }
    }
}

/** Wielkość kafelków zamówień (Ustawienia → Wygląd). */
val LocalTileSize = androidx.compose.runtime.staticCompositionLocalOf { TileSize.NORMAL }

@Composable
fun ActionTile(
    icon: ImageVector, text: String, container: androidx.compose.ui.graphics.Color,
    content: androidx.compose.ui.graphics.Color, onClick: () -> Unit, modifier: Modifier = Modifier,
    contentDescription: String? = null, iconTint: Color = Color.Unspecified, border: Color? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(13.dp),
        color = container,
        contentColor = content,
        border = border?.let { androidx.compose.foundation.BorderStroke(1.dp, it) },
        modifier = modifier.height(when (LocalTileSize.current) { TileSize.COMPACT -> 38.dp; TileSize.NORMAL -> 44.dp; TileSize.LARGE -> 56.dp }),
    ) {
        val ts = LocalTileSize.current
        Row(Modifier.padding(horizontal = if (ts == TileSize.COMPACT) 10.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription, Modifier.size(when (ts) { TileSize.COMPACT -> 17.dp; TileSize.NORMAL -> 19.dp; TileSize.LARGE -> 24.dp }),
                tint = if (iconTint != Color.Unspecified) iconTint else androidx.compose.material3.LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
            Text(
                text, style = when (ts) {
                    TileSize.COMPACT -> MaterialTheme.typography.labelMedium
                    TileSize.NORMAL -> MaterialTheme.typography.labelLarge.copy(fontSize = androidx.compose.ui.unit.TextUnit(14.5f, androidx.compose.ui.unit.TextUnitType.Sp))
                    TileSize.LARGE -> MaterialTheme.typography.titleMedium
                }, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

/** Duże przyciski: telefon (wypełniony akcentem) + adres (antracyt, ikona w kolorze akcentu). */
@Composable
fun ContactRow(phone: String?, address: String?, modifier: Modifier = Modifier) {
    if (phone.isNullOrBlank() && address.isNullOrBlank()) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val p = LocalAppPalette.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!phone.isNullOrBlank()) ActionTile(
            Icons.Default.Phone, PhoneUtils.short(phone), pc(p.accent), pc(p.onAccent),
            onClick = { pl.motak.zamowienia.call.Actions.dial(ctx, phone) },
            modifier = Modifier.weight(1f), contentDescription = "Zadzwoń", border = pc(p.accent),
        )
        if (!address.isNullOrBlank()) ActionTile(
            Icons.Default.LocationOn, address, pc(p.anth), pc(p.onAnth),
            onClick = { pl.motak.zamowienia.call.Actions.navigate(ctx, address) },
            modifier = Modifier.weight(if (phone.isNullOrBlank()) 1f else 1.35f), contentDescription = "Nawiguj",
            iconTint = pc(p.accent), border = Color.White.copy(alpha = 0.10f),
        )
    }
}

/** Rząd dużych przycisków wyboru (np. 5mp | 10mp | Inne) – wygodny jedną ręką. */
@Composable
fun ChoiceRow(options: List<String>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            val sel = opt == selected
            val bg by animateColorAsState(if (sel) pc(LocalAppPalette.current.accent) else pc(LocalAppPalette.current.glass), label = "choiceBg")
            val fg by animateColorAsState(if (sel) pc(LocalAppPalette.current.onAccent) else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(11.dp),
                color = bg, contentColor = fg,
                border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, pc(LocalAppPalette.current.glassBorder)),
                modifier = Modifier.weight(1f).height(48.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sel) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)) }
                        Text(opt, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
    }
}

/**
 * Rząd przycisków (np. 5mp | 10mp) + pole "Inne" tej samej wielkości w tym samym rzędzie.
 * Pisanie w polu odznacza przyciski; dotknięcie przycisku czyści pole.
 */
@Composable
fun ChoiceRowWithField(
    options: List<String>, selected: String?, custom: String, unit: String,
    onSelect: (String) -> Unit, onCustom: (String) -> Unit, modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 48.dp,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            val sel = opt == selected && custom.isBlank()
            val bg by animateColorAsState(if (sel) pc(LocalAppPalette.current.accent) else pc(LocalAppPalette.current.glass), label = "choiceBg")
            val fg by animateColorAsState(if (sel) pc(LocalAppPalette.current.onAccent) else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(11.dp), color = bg, contentColor = fg,
                border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, pc(LocalAppPalette.current.glassBorder)),
                modifier = Modifier.weight(1f).height(height),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sel) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)) }
                        Text(opt, style = MaterialTheme.typography.titleSmall)
                    }
                }
            }
        }
        val active = custom.isNotBlank()
        val bg by animateColorAsState(if (active) pc(LocalAppPalette.current.accent) else pc(LocalAppPalette.current.glass), label = "fieldBg")
        val fg = if (active) pc(LocalAppPalette.current.onAccent) else MaterialTheme.colorScheme.onSurface
        Surface(
            shape = RoundedCornerShape(11.dp), color = bg, contentColor = fg,
            border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, pc(LocalAppPalette.current.glassBorder)),
            modifier = Modifier.weight(1f).height(height),
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 8.dp)) {
                if (custom.isEmpty()) {
                    Text("Inne", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.text.BasicTextField(
                        value = custom, onValueChange = onCustom, singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(color = fg, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
                        cursorBrush = androidx.compose.ui.graphics.SolidColor(fg),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    if (custom.isNotBlank() && custom.trim().matches(Regex("""\d+([.,]\d+)?"""))) {
                        Text(unit, style = MaterialTheme.typography.titleMedium, color = fg)
                    }
                }
            }
        }
    }
}

/** Gwiazdka jak w Google Tasks (pełna = priorytet). */
@Composable
fun StarIcon(starred: Boolean, modifier: Modifier = Modifier) {
    if (starred) Icon(Icons.Default.Star, "Usuń gwiazdkę", tint = pc(LocalAppPalette.current.accent), modifier = modifier)
    else Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_star_border), "Dodaj gwiazdkę",
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun StarButton(starred: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) { StarIcon(starred) }
}

/** Górny pasek podekranów: panel „szkło” z przyciskiem Wstecz, tytułem i podtytułem. */
@Composable
fun GlassTopBar(
    title: String, onBack: () -> Unit, subtitle: String? = null,
    actions: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit = {},
) {
    val p = LocalAppPalette.current
    Column(Modifier.background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
        GlassPanel(Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), shape = RoundedCornerShape(22.dp)) {
            Row(Modifier.padding(horizontal = 10.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(pc(p.glass))
                        .border(1.dp, pc(p.glassBorder), RoundedCornerShape(12.dp)).clickable(onClickLabel = "Wstecz", onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) { Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.ArrowBack, "Wstecz", Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurface) }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                    actions()
                }
            }
        }
    }
}
