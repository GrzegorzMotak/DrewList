package pl.motak.zamowienia.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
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

/** Mała obrysowana plakietka w stylu Google Tasks. */
@Composable
fun OutlineChip(text: String, fg: Color, border: Color = fg, icon: ImageVector? = null, modifier: Modifier = Modifier) {
    Surface(
        color = Color.Transparent, contentColor = fg, shape = RoundedCornerShape(6.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, border), modifier = modifier,
    ) {
        Row(Modifier.padding(horizontal = 7.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) { Icon(icon, null, Modifier.size(13.dp)); Spacer(Modifier.width(4.dp)) }
            Text(text, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
fun PayLaterBadge(modifier: Modifier = Modifier) {
    val p = LocalAppPalette.current
    OutlineChip("Zapłaci później", pc(p.payFg), pc(p.payBorder), modifier = modifier)
}

@Composable
fun StatusBadge(done: Boolean, modifier: Modifier = Modifier, cancelled: Boolean = false) {
    val p = LocalAppPalette.current
    when {
        cancelled -> OutlineChip("Rezygnacja", pc(p.error), icon = Icons.Default.Close, modifier = modifier)
        done -> OutlineChip("Zrealizowane", pc(p.okFg), icon = Icons.Default.Check, modifier = modifier)
        else -> OutlineChip("Do realizacji", pc(p.sub2), pc(p.line), modifier = modifier)
    }
}

@Composable
fun PhoneChip(phone9: String, onClick: () -> Unit) {
    AssistChip(
        onClick = onClick,
        label = { Text(PhoneUtils.pretty(phone9)) },
        leadingIcon = { Icon(Icons.Default.Phone, "Zadzwoń", Modifier.size(AssistChipDefaults.IconSize)) },
        colors = AssistChipDefaults.assistChipColors(
            leadingIconContentColor = MaterialTheme.colorScheme.tertiary,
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

/** Płaska karta (bez cienia) – tło surfaceContainer. */
@Composable
fun FlatCard(
    modifier: Modifier = Modifier, onClick: (() -> Unit)? = null,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    val colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    if (onClick != null) androidx.compose.material3.Card(onClick = onClick, modifier = modifier, shape = shape, colors = colors, content = content)
    else androidx.compose.material3.Card(modifier = modifier, shape = shape, colors = colors, content = content)
}

/** Sekcja (płaska, jak w Google Tasks): ikona, tytuł, treść, linia pod spodem. */
@Composable
fun SectionCard(title: String, icon: ImageVector, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon)
                Spacer(Modifier.width(20.dp))
                Text(title, style = MaterialTheme.typography.bodyLarge)
            }
            content()
        }
        androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }
}

/** Sekcja zwijana (domyślnie zwinięta); pod tytułem jednolinijkowe podsumowanie. Płaska, z linią. */
@Composable
fun CollapsibleSectionCard(
    title: String, summary: String, icon: ImageVector, modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false, summaryColor: Color = Color.Unspecified, content: @Composable () -> Unit,
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(initiallyExpanded) }
    Column(modifier.fillMaxWidth().animateContentSize()) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconBubble(icon)
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                Text(summary, style = MaterialTheme.typography.bodyMedium,
                    color = if (summaryColor != Color.Unspecified) summaryColor else MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(
                if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                if (open) "Zwiń" else "Rozwiń", tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (open) {
            Column(Modifier.padding(start = 60.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                content()
            }
        }
        androidx.compose.material3.HorizontalDivider(color = LocalAppPalette.current.line2.let { pc(it) })
    }
}

/** Ikona sekcji – zwykła szara ikona (bez kółka), jak w Google Tasks. */
@Composable
fun IconBubble(icon: ImageVector, size: Int = 24) {
    Icon(icon, null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(size.dp))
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
    contentDescription: String? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = container,
        contentColor = content,
        modifier = modifier.height(when (LocalTileSize.current) { TileSize.COMPACT -> 40.dp; TileSize.NORMAL -> 52.dp; TileSize.LARGE -> 64.dp }),
    ) {
        val ts = LocalTileSize.current
        Row(Modifier.padding(horizontal = if (ts == TileSize.COMPACT) 10.dp else 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription, Modifier.size(when (ts) { TileSize.COMPACT -> 18.dp; TileSize.NORMAL -> 22.dp; TileSize.LARGE -> 28.dp }))
            Spacer(Modifier.width(8.dp))
            Text(
                text, style = when (ts) {
                    TileSize.COMPACT -> MaterialTheme.typography.labelMedium
                    TileSize.NORMAL -> MaterialTheme.typography.labelLarge
                    TileSize.LARGE -> MaterialTheme.typography.titleMedium
                }, maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            )
        }
    }
}

/** Wiersz: telefon (dzwoń) + adres (nawiguj) – małe szare ikony z tekstem (styl Google Tasks), oba klikalne. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ContactRow(phone: String?, address: String?, modifier: Modifier = Modifier) {
    if (phone.isNullOrBlank() && address.isNullOrBlank()) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val ts = LocalTileSize.current
    val big = ts == TileSize.LARGE || LocalAppPalette.current.large
    val style = if (big) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodyMedium
    val iconSize = if (big) 18.dp else 16.dp
    val vpad = when (ts) { TileSize.COMPACT -> 3.dp; TileSize.NORMAL -> 5.dp; TileSize.LARGE -> 8.dp }
    androidx.compose.foundation.layout.FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        @Composable
        fun link(icon: ImageVector, text: String, desc: String, onClick: () -> Unit) {
            Row(
                Modifier.clip(RoundedCornerShape(6.dp)).clickable(onClickLabel = desc, onClick = onClick)
                    .padding(start = 2.dp, end = 10.dp, top = vpad, bottom = vpad),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(icon, desc, Modifier.size(iconSize), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(6.dp))
                Text(text, style = style, color = MaterialTheme.colorScheme.secondary)
            }
        }
        if (!phone.isNullOrBlank()) link(Icons.Default.Phone, PhoneUtils.short(phone), "Zadzwoń") { pl.motak.zamowienia.call.Actions.dial(ctx, phone) }
        if (!address.isNullOrBlank()) link(Icons.Default.LocationOn, address, "Nawiguj") { pl.motak.zamowienia.call.Actions.navigate(ctx, address) }
    }
}

/** Rząd dużych przycisków wyboru (np. 5mp | 10mp | Inne) – wygodny jedną ręką. */
@Composable
fun ChoiceRow(options: List<String>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            val sel = opt == selected
            val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, label = "choiceBg")
            val fg by animateColorAsState(if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(8.dp),
                color = bg, contentColor = fg,
                border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
            val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, label = "choiceBg")
            val fg by animateColorAsState(if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(8.dp), color = bg, contentColor = fg,
                border = if (sel) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        val bg by animateColorAsState(if (active) MaterialTheme.colorScheme.primary else Color.Transparent, label = "fieldBg")
        val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        Surface(
            shape = RoundedCornerShape(8.dp), color = bg, contentColor = fg,
            border = if (active) null else androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
    if (starred) Icon(Icons.Default.Star, "Usuń gwiazdkę", tint = MaterialTheme.colorScheme.primary, modifier = modifier)
    else Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_star_border), "Dodaj gwiazdkę",
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun StarButton(starred: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) { StarIcon(starred) }
}
