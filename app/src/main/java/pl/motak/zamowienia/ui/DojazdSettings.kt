package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.data.DeliveryCar
import pl.motak.zamowienia.data.Dojazd
import pl.motak.zamowienia.data.DistanceFactory
import pl.motak.zamowienia.data.Prefs

/** Ustawienia „Dojazd”: adres bazy (współrzędne), progi dopłat osobno dla małego i dużego auta, dostawca map, odległość na kafelkach. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DojazdSection(prefs: Prefs, initiallyExpanded: Boolean = false) {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var address by remember { mutableStateOf(prefs.baseAddress) }
    var saved by remember { mutableStateOf(prefs.baseLat.isNotBlank() && prefs.baseLon.isNotBlank()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val smallTiers = remember {
        mutableStateListOf<Pair<String, String>>().also { l ->
            Dojazd.parseTiers(prefs.distTiersSmall).forEach { l.add(fmt(it.maxKm) to fmt(it.surcharge)) }
        }
    }
    val largeTiers = remember {
        mutableStateListOf<Pair<String, String>>().also { l ->
            Dojazd.parseTiers(prefs.distTiersLarge).forEach { l.add(fmt(it.maxKm) to fmt(it.surcharge)) }
        }
    }
    var provider by remember { mutableStateOf(prefs.distProvider) }
    var key by remember { mutableStateOf(prefs.googleKey) }
    var showKm by remember { mutableStateOf(prefs.showKm) }
    fun saveTiers(list: List<Pair<String, String>>): String = Dojazd.encodeTiers(list.mapNotNull { (k, z) ->
        val km = k.replace(',', '.').toDoubleOrNull(); val zl = (z.ifBlank { "0" }).replace(',', '.').toDoubleOrNull()
        if (km != null && km > 0 && zl != null && zl >= 0) pl.motak.zamowienia.data.Tier(km, zl) else null
    })
    CollapsibleSectionCard("Dojazd", if (saved) "baza: ${address.ifBlank { "zapisana" }}" else "ustaw adres bazy",
        Icons.Default.LocationOn, initiallyExpanded = initiallyExpanded, iconColor = SectionColors.Green) {
        SectionLabel("Adres bazy (skąd liczymy km)")
        OutlinedTextField(address, { address = it; saved = false }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("np. Rynek 1, Kraków") }, shape = MaterialTheme.shapes.small)
        Row(verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.FilledTonalButton(enabled = !busy && address.isNotBlank(), onClick = {
                busy = true; status = "Szukam…"
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { DistanceFactory.provider(prefs).geocode(address.trim()) }.getOrNull() }
                    if (r != null) {
                        prefs.baseAddress = address.trim(); prefs.baseLat = r.lat.toString(); prefs.baseLon = r.lon.toString()
                        saved = true; status = "Zapisano: %.5f, %.5f".format(java.util.Locale.US, r.lat, r.lon)
                    } else status = "Nie znaleziono adresu albo brak internetu"
                    busy = false
                }
            }) { Text("Znajdź i zapisz") }
            status?.let { Text("  $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        SectionLabel("Dopłaty za dojazd – małe auto (do 5 mp)")
        Text("do ile km – ile zł dopłaty (0 zł = w cenie). Powyżej ostatniego progu: wpis ręczny.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TiersEditor(smallTiers) { prefs.distTiersSmall = saveTiers(smallTiers) }
        SectionLabel("Dopłaty za dojazd – duże auto (do 10 mp)")
        Text("te same zasady; zamówienie ponad 10 mp: ostrzeżenie i propozycja według tej tabeli.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TiersEditor(largeTiers) { prefs.distTiersLarge = saveTiers(largeTiers) }
        SectionLabel("Auto do dostaw")
        Text("małe auto – do 5 mp, duże auto – do 10 mp. W formularzu zamówienia wybierasz auto osobno; propozycja dopłaty bierze tabelę wybranego auta.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        var defVeh by remember { mutableStateOf(prefs.defaultVehicle) }
        var vWarn by remember { mutableStateOf(prefs.vehicleWarn) }
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DeliveryCar.values().forEach { v ->
                FilterChip(selected = defVeh == v.key, onClick = { defVeh = v.key; prefs.defaultVehicle = v.key }, label = { Text(v.label) })
            }
        }
        Text("Domyślne auto dla nowych zamówień", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SwitchRow("Ostrzegaj, gdy zamówienie jest większe niż auto", vWarn) { vWarn = it; prefs.vehicleWarn = it }
        SectionLabel("Dostawca map")
        androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = provider == "osm", onClick = { provider = "osm"; prefs.distProvider = "osm" }, label = { Text("OpenStreetMap") })
            FilterChip(selected = provider == "google", onClick = { provider = "google"; prefs.distProvider = "google" }, label = { Text("Google") })
        }
        if (provider == "google") OutlinedTextField(key, { key = it; prefs.googleKey = it }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("Klucz API Google (Geocoding + Distance Matrix)") }, shape = MaterialTheme.shapes.small)
        Text("OpenStreetMap: Nominatim (1 zapytanie/s) + OSRM, wyniki zapisywane lokalnie. Gdy trasy nie da się ustalić, pokazujemy odległość „w linii prostej”. Brak internetu = brak chipa, bez błędów.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        SwitchRow("Pokazuj km na kafelkach", showKm) { showKm = it; prefs.showKm = it }
    }
}

@Composable
private fun TiersEditor(tiers: SnapshotStateList<Pair<String, String>>, onSave: () -> Unit) {
    tiers.forEachIndexed { i, (k, z) ->
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(k, { tiers[i] = it to z; onSave() }, Modifier.weight(1f), singleLine = true,
                label = { Text("do (km)") }, shape = MaterialTheme.shapes.small, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            OutlinedTextField(z, { tiers[i] = k to it; onSave() }, Modifier.weight(1f), singleLine = true,
                label = { Text("zł") },
                shape = MaterialTheme.shapes.small, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            IconButton(onClick = { tiers.removeAt(i); onSave() }) { Icon(Icons.Default.Close, "Usuń próg") }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = { tiers.add("" to "0") }) { Text("+ Dodaj próg") }
        Text("powyżej: ręcznie", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun fmt(d: Double) = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()
