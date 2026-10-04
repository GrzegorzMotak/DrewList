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

@Composable
fun PayLaterBadge(modifier: Modifier = Modifier) {
    // bursztynowa plakietka – widoczna w obu motywach
    val dark = isDarkTheme()
    Surface(
        color = if (dark) Color(0xFF4A3500) else Color(0xFFFFE08A),
        contentColor = if (dark) Color(0xFFFFD36E) else Color(0xFF5A4000),
        shape = RoundedCornerShape(50), modifier = modifier,
    ) {
        Text("Zapłaci później", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
fun StatusBadge(done: Boolean, modifier: Modifier = Modifier, cancelled: Boolean = false) {
    val c = LocalStatusColors.current
    val bg by animateColorAsState(if (cancelled) MaterialTheme.colorScheme.errorContainer else if (done) c.doneBg else c.openBg, label = "badgeBg")
    val fg by animateColorAsState(if (cancelled) MaterialTheme.colorScheme.onErrorContainer else if (done) c.doneFg else c.openFg, label = "badgeFg")
    Surface(color = bg, contentColor = fg, shape = RoundedCornerShape(50), modifier = modifier) {
        Row(Modifier.padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (cancelled) {
                Icon(Icons.Default.Close, null, Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            } else if (done) {
                Icon(Icons.Default.Check, null, Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
            } else {
                Box(Modifier.size(8.dp).clip(CircleShape).background(fg))
                Spacer(Modifier.width(6.dp))
            }
            Text(if (cancelled) "Rezygnacja" else if (done) "Zrealizowane" else "Do realizacji", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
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

/** Karta sekcji z ikoną w kółku i tytułem. */
@Composable
fun SectionCard(title: String, icon: ImageVector, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    ElevatedCard(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon)
                Spacer(Modifier.width(12.dp))
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

/** Sekcja zwijana (domyślnie zwinięta); w nagłówku podsumowanie. */
@Composable
fun CollapsibleSectionCard(
    title: String, summary: String, icon: ImageVector, modifier: Modifier = Modifier,
    initiallyExpanded: Boolean = false, content: @Composable () -> Unit,
) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(initiallyExpanded) }
    ElevatedCard(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large) {
        Column(Modifier.animateContentSize()) {
            Row(
                Modifier.fillMaxWidth().clickable { open = !open }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconBubble(icon)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(
                    if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    if (open) "Zwiń" else "Rozwiń", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (open) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    content()
                }
            }
        }
    }
}

@Composable
fun IconBubble(icon: ImageVector, size: Int = 36) {
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size((size * 0.55).dp))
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
                val log = Brush.horizontalGradient(listOf(Wood.Oak, Wood.Amber, Wood.Oak))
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

/** Wiersz: telefon (dzwoń) + adres (nawiguj). */
@Composable
fun ContactRow(phone: String?, address: String?, modifier: Modifier = Modifier) {
    if (phone.isNullOrBlank() && address.isNullOrBlank()) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!phone.isNullOrBlank()) {
            ActionTile(
                Icons.Default.Phone, PhoneUtils.short(phone),
                MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer,
                onClick = { pl.motak.zamowienia.call.Actions.dial(ctx, phone) },
                contentDescription = "Zadzwoń",
            )
        }
        if (!address.isNullOrBlank()) {
            ActionTile(
                Icons.Default.LocationOn, address,
                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer,
                onClick = { pl.motak.zamowienia.call.Actions.navigate(ctx, address) },
                contentDescription = "Nawiguj",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

/** Rząd dużych przycisków wyboru (np. 5mp | 10mp | Inne) – wygodny jedną ręką. */
@Composable
fun ChoiceRow(options: List<String>, selected: String?, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            val sel = opt == selected
            val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "choiceBg")
            val fg by animateColorAsState(if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(16.dp),
                color = bg, contentColor = fg,
                modifier = Modifier.weight(1f).height(56.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sel) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)) }
                        Text(opt, style = MaterialTheme.typography.titleMedium)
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
    height: androidx.compose.ui.unit.Dp = 56.dp,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { opt ->
            val sel = opt == selected && custom.isBlank()
            val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "choiceBg")
            val fg by animateColorAsState(if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface, label = "choiceFg")
            Surface(
                onClick = { onSelect(opt) },
                shape = RoundedCornerShape(16.dp), color = bg, contentColor = fg,
                modifier = Modifier.weight(1f).height(height),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sel) { Icon(Icons.Default.Check, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)) }
                        Text(opt, style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        }
        val active = custom.isNotBlank()
        val bg by animateColorAsState(if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh, label = "fieldBg")
        val fg = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        Surface(
            shape = RoundedCornerShape(16.dp), color = bg, contentColor = fg,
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
    if (starred) Icon(Icons.Default.Star, "Usuń gwiazdkę", tint = Color(0xFFE0A100), modifier = modifier)
    else Icon(androidx.compose.ui.res.painterResource(pl.motak.zamowienia.R.drawable.ic_star_border), "Dodaj gwiazdkę",
        tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

@Composable
fun StarButton(starred: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) { StarIcon(starred) }
}
