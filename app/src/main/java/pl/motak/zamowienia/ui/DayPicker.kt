package pl.motak.zamowienia.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Stats
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Kolory obciążenia dnia: zielony < 50%, pomarańczowy 50–99%, czerwony ≥ 100%, szary = dzień wolny. */
object LoadColors {
    val green = Color(0xFF4CAF50)
    val orange = Color(0xFFFF9800)
    val red = Color(0xFFF44336)
    val gray = Color(0xFF8A8A8A)
    fun of(load: Double, limit: Double, working: Boolean): Color = when {
        !working -> gray
        load >= limit - 1e-9 && load > 0 -> red
        load >= limit * 0.5 -> orange
        else -> green
    }
}

/** Mała kropka koloru obciążenia (chip „Wolny termin”, nagłówki dni). */
@Composable
fun LoadDot(color: Color, size: androidx.compose.ui.unit.Dp = 9.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

/** Siatka miesiąca z kolorowaniem obciążenia. [onTap] – wybór dnia, [onLong] – przełączenie dzień pracy / wolny. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MonthGrid(
    month: YearMonth, selected: LocalDate?, orders: List<Order>, excludeId: Long?, limit: Double,
    isWorking: (LocalDate) -> Boolean, onTap: (LocalDate) -> Unit, onLong: (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val first = month.atDay(1)
    val lead = first.dayOfWeek.value - 1
    Row(Modifier.fillMaxWidth()) {
        listOf("Pn", "Wt", "Śr", "Cz", "Pt", "So", "Nd").forEach {
            Text(it, Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val cells = lead + month.lengthOfMonth()
    val rows = (cells + 6) / 7
    for (r in 0 until rows) {
        Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (c in 0 until 7) {
                val n = r * 7 + c - lead + 1
                if (n < 1 || n > month.lengthOfMonth()) { Spacer(Modifier.weight(1f)); continue }
                val d = month.atDay(n)
                val working = isWorking(d)
                val load = Capacity.load(orders, d, excludeId)
                val col = LoadColors.of(load, limit, working)
                val shape = RoundedCornerShape(8.dp)
                Box(
                    Modifier.weight(1f).aspectRatio(0.9f).clip(shape)
                        .background(col.copy(alpha = if (working) 0.28f else 0.14f))
                        .then(if (d == selected) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, shape)
                              else if (d == today) Modifier.border(1.dp, MaterialTheme.colorScheme.onSurfaceVariant, shape) else Modifier)
                        .combinedClickable(onClick = { onTap(d) }, onLongClick = { onLong(d) }),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("$n", style = MaterialTheme.typography.bodyMedium,
                            color = if (working) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                        if (load > 0) Text(Stats.fmtNum(load), fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
fun LoadLegend(modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        listOf(LoadColors.green to "lekko", LoadColors.orange to ">50%", LoadColors.red to "pełny", LoadColors.gray to "wolne").forEach { (c, t) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                LoadDot(c, 8.dp); Spacer(Modifier.width(4.dp))
                Text(t, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Wybór terminu: kalendarz z obciążeniem dni; dotknięcie = wybór, długie przytrzymanie = dzień pracy / wolny. */
@Composable
fun DayPickerDialog(
    initial: LocalDate?, orders: List<Order>, excludeId: Long?, limit: Double,
    isWorking: (LocalDate) -> Boolean, onPick: (LocalDate) -> Unit, onToggleWorking: (LocalDate) -> Unit, onDismiss: () -> Unit,
) {
    var month by remember { mutableStateOf(YearMonth.from(initial ?: LocalDate.now())) }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(month.month.getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, java.util.Locale.forLanguageTag("pl-PL")).replaceFirstChar { it.uppercase() } + " " + month.year,
                    Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                IconButton(onClick = { month = month.minusMonths(1) }) { Icon(Icons.Default.KeyboardArrowUp, "Poprzedni miesiąc") }
                IconButton(onClick = { month = month.plusMonths(1) }) { Icon(Icons.Default.KeyboardArrowDown, "Następny miesiąc") }
            }
        },
        text = {
            Column {
                MonthGrid(month, initial, orders, excludeId, limit, isWorking, onTap = { onPick(it) }, onLong = onToggleWorking)
                Spacer(Modifier.size(10.dp))
                LoadLegend()
                Text("Dotknij dzień = wybierz • przytrzymaj = dzień pracy / wolny • liczba = zaplanowane mp (limit ${Stats.fmtNum(limit)})",
                    Modifier.padding(top = 6.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } },
    )
}
