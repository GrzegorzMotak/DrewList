package pl.motak.zamowienia.ui

import androidx.compose.foundation.layout.height
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.res.vectorResource
import android.Manifest
import android.app.Activity
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Surface
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.automirrored.filled.ExitToApp
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import android.widget.Toast
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.motak.zamowienia.auth.GoogleAuth
import pl.motak.zamowienia.call.CallHandler
import pl.motak.zamowienia.data.OrderRepository

private fun granted(ctx: Context, p: String) =
    ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

@OptIn(ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: MainViewModel) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val scope = rememberCoroutineScope()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(msg) { msg?.let { snack.showSnackbar(it); vm.message(null) } }

    // odświeżanie statusów po powrocie z ustawień systemowych
    var tick by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) tick++ }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(p.signedIn) { if (p.signedIn && lists.isEmpty()) vm.loadLists() }

    val authLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            try {
                val r = GoogleAuth.resultFromIntent(ctx, res.data)
                if (r.accessToken != null) vm.onAuthorized() else vm.message("Brak tokenu dostępu")
            } catch (e: ApiException) {
                vm.message("Błąd autoryzacji (${e.statusCode}). Sprawdź konfigurację Google Cloud.")
            }
        } else vm.message("Logowanie anulowane")
    }
    val signIn: () -> Unit = {
        scope.launch {
            try {
                val r = GoogleAuth.authorize(activity)
                val pi = r.pendingIntent
                if (r.hasResolution() && pi != null) authLauncher.launch(IntentSenderRequest.Builder(pi.intentSender).build())
                else vm.onAuthorized()
            } catch (e: ApiException) {
                vm.message(
                    if (e.statusCode == 10) "Błąd konfiguracji (DEVELOPER_ERROR 10): sprawdź klienta OAuth Android – pakiet i SHA-1."
                    else "Błąd logowania (${e.statusCode}): ${e.message}"
                )
            } catch (e: Exception) {
                vm.message("Błąd logowania: ${e.message}")
            }
        }
    }

    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }

    Scaffold(
        topBar = {
            GlassTopBar("Ustawienia", { vm.screen.value = Screen.List },
                "DrewList " + appVersionName(androidx.compose.ui.platform.LocalContext.current) +
                    (p.email?.let { " • $it" } ?: ""))
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()),
        ) {
            // ---- konto
            CollapsibleSectionCard("Konto Google",
                if (p.signedIn) (p.email ?: "Zalogowano") else "Niezalogowano – dotknij, aby się zalogować",
                Icons.Default.AccountCircle, initiallyExpanded = !p.signedIn, iconColor = SectionColors.Blue) {
                if (p.signedIn) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.CheckCircle, null, tint = MaterialTheme.colorScheme.tertiary)
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text("Połączono z Google Tasks", style = MaterialTheme.typography.titleSmall)
                            p.email?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = signIn) { Text("Zaloguj ponownie") }
                        TextButton(onClick = { vm.signOut() }) {
                            Icon(Icons.AutoMirrored.Filled.ExitToApp, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Wyloguj")
                        }
                    }
                } else {
                    Text("Połącz z Google Tasks, aby pobierać i zapisywać zamówienia.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = signIn, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.AccountCircle, null)
                        Spacer(Modifier.width(8.dp))
                        Text("Zaloguj przez Google")
                    }
                }
            }

            // ---- listy
            if (p.signedIn) {
                val selNames = p.selectedLists.map { p.listNames[it] ?: lists.firstOrNull { l -> l.id == it }?.title ?: "Lista" }.sorted()
                CollapsibleSectionCard(
                    "Listy zadań",
                    when (selNames.size) {
                        0 -> "Brak zaznaczonych list"
                        else -> "${selNames.size} zsynchronizowane: " + selNames.joinToString(", ")
                    },
                    Icons.AutoMirrored.Filled.List, iconColor = SectionColors.Green,
                ) {
                    if (lists.isEmpty()) Text("Ładowanie list…", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    else Text("Synchronizowane są tylko zaznaczone listy (nowo zaznaczona pobiera się od razu, odznaczona znika z zakładek). ◉ = lista dla nowych zamówień.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    lists.forEach { l ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = if (l.id in p.selectedLists) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                            else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                                Checkbox(l.id in p.selectedLists, { vm.toggleList(l.id, it) })
                                Text(l.title ?: l.id, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                                RadioButton(p.defaultList == l.id, { vm.setDefaultList(l.id) })
                            }
                        }
                    }
                    TextButton(onClick = { vm.loadLists() }) {
                        Icon(Icons.Default.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Odśwież listy")
                    }
                }
                CollapsibleSectionCard("Synchronizacja",
                    (if (p.syncInterval == 1) "Co 1 min (tryb trasy)" else "Adaptacyjnie") +
                        (if (p.lastSync > 0) " • ostatnio " + SyncAgo.label(System.currentTimeMillis() - p.lastSync) else ""),
                    Icons.Default.Refresh, iconColor = SectionColors.Cyan) {
                    Text("Tryb:", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val minute = p.syncInterval == 1
                    @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(!minute, { vm.setInterval(15) }, label = { Text("Adaptacyjnie") })
                        FilterChip(minute, { vm.setInterval(1) }, label = { Text("Co 1 min (tryb trasy)") })
                    }
                    Text(
                        if (minute) "Tryb trasy: odświeżanie co minutę także w tle – więcej zużycia baterii i danych, stałe powiadomienie „Synchronizacja co minutę” (przycisk „Wyłącz”). Android 15 może ograniczyć to do 6 h na dobę – potem co 15 min. Włączaj na czas rozwózki."
                        else "Adaptacyjnie: przy otwarciu aplikacji i co minutę, gdy jest na ekranie; zmiany wysyłane od razu (bez sieci – ponawiane); przy połączeniu szybkie sprawdzenie zmian; w tle co ~15 min. Oszczędza baterię.",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (p.syncInterval == 1) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    FilledTonalButton(onClick = { vm.syncNow() }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text("Synchronizuj teraz")
                    }
                    OutlinedButton(onClick = { vm.fullSync() }, modifier = Modifier.fillMaxWidth()) {
                        Text("Pełna synchronizacja")
                    }
                    Text("Zwykle pobierane są tylko zmiany. Pełna pobiera całe listy od nowa (automatycznie raz na dobę).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            // ---- wygląd (tylko istniejące opcje: motyw, kolor akcentu, wielkość wierszy)
            CollapsibleSectionCard("Wygląd",
                (when (p.theme) { pl.motak.zamowienia.data.Prefs.THEME_LIGHT -> "Jasny"; pl.motak.zamowienia.data.Prefs.THEME_DARK -> "Ciemny"; else -> "Systemowy" }) +
                    " • " + AppPalettes.label(p.colorStyle) +
                    " • " + (when (p.tileSize) { "compact" -> "Kompaktowe"; "large" -> "Duże"; else -> "Normalne" }) +
                    (if (p.classicView) " • klasyczny: " + ClassicListStyles.label(p.classicListStyle) else ""),
                androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_palette),
                iconColor = pc(LocalAppPalette.current.accent)) {
                AppearanceOptions(p.theme, p.colorStyle, p.tileSize,
                    onTheme = { vm.prefs.theme = it }, onAccent = { vm.prefs.colorStyle = it }, onTile = { vm.prefs.tileSize = it })
                LabelsPlacement(p.labelsBottom) { vm.prefs.labelsBottom = it }
                Row(Modifier.fillMaxWidth().clickable { vm.prefs.classicView = !p.classicView }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Widok klasyczny", style = MaterialTheme.typography.bodyLarge)
                        Text("Prosta lista jak w Google Tasks: bez kolorów, ramek i etykiet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    androidx.compose.material3.Switch(checked = p.classicView, onCheckedChange = { vm.prefs.classicView = it })
                }
                if (p.classicView) {
                    ClassicListStylePicker(p.classicListStyle) { vm.prefs.classicListStyle = ClassicListStyles.norm(it) }
                }
            }

            // ---- lista: sposób oznaczania, wibracje
            CollapsibleSectionCard("Lista zamówień",
                doneModeLabel(p.doneMode) + " • " + (if (p.haptics) "wibracje" else "bez wibracji"),
                Icons.Default.CheckCircle, iconColor = SectionColors.Green) {
                ListBehaviorOptions(p.doneMode, p.haptics, onMode = { vm.prefs.doneMode = it }, onHaptics = { vm.prefs.haptics = it })
                var mapDone by remember { mutableStateOf(vm.prefs.mapAfterDone) }
                SwitchRow("Otwieraj mapę po oznaczeniu jako zrealizowane", mapDone) { mapDone = it; vm.prefs.mapAfterDone = it }
            }

            // ---- połączenia
            CollapsibleSectionCard("Połączenia",
                callDisplayLabel(p.callDisplay) + (if (p.showAfterCall && p.callDisplay != "off") " • info po rozmowie" else "") +
                    " • blokada: " + lockDisplayLabel(p.lockDisplay).lowercase(),
                Icons.Default.Phone, iconColor = SectionColors.Pink) {
                SectionLabel("Wyświetlanie przy połączeniu")
                CallDisplayPicker(p.callDisplay) { vm.prefs.callDisplay = it }
                SwitchRow("Informacja po zakończeniu rozmowy", p.showAfterCall) { vm.prefs.showAfterCall = it }
                SwitchRow("Pokaż także dla nieznanych numerów", p.showForUnknown) { vm.prefs.showForUnknown = it }
                SwitchRow("Zamknij okno po zakończeniu rozmowy", p.closeAfterCall) { vm.prefs.closeOverlayAfterCall = it }
                // v1.57: pływająca ikonka (jak Janosik)
                var bubble by remember { mutableStateOf(vm.prefs.bubbleOn) }
                var bubbleAsk by remember { mutableStateOf(false) }
                SwitchRow("Pływająca ikonka (przy dzwonieniu rozwija się w kartę klienta)", bubble) { on ->
                    if (on && !android.provider.Settings.canDrawOverlays(ctx)) { bubbleAsk = true; return@SwitchRow }
                    bubble = on; vm.prefs.bubbleOn = on
                    if (on) pl.motak.zamowienia.call.BubbleService.ensure(ctx, unhide = true) else pl.motak.zamowienia.call.BubbleService.stop(ctx)
                }
                if (bubble) {
                    SectionLabel("Pływająca ikonka")
                    var bBanner by remember { mutableStateOf(vm.prefs.bubbleBanner) }
                    var bKeep by remember { mutableStateOf(vm.prefs.bubbleKeep) }
                    var bAfter by remember { mutableStateOf(vm.prefs.bubbleWindowAfterAnswer) }
                    var bAuto by remember { mutableStateOf(vm.prefs.bubbleAutoHideMin) }
                    var bWide by remember { mutableStateOf(vm.prefs.bubbleWide) }
                    var bAlpha by remember { mutableStateOf(vm.prefs.bubbleAlpha) }
                    var bSize by remember { mutableStateOf(vm.prefs.bubbleSizeDp) }
                    var lastErr by remember { mutableStateOf(pl.motak.zamowienia.diag.DiagLog.lastError(ctx)) }
                    lastErr?.let { err ->
                        Text("Ostatni błąd:", style = androidx.compose.material3.MaterialTheme.typography.labelLarge, color = androidx.compose.ui.graphics.Color(0xFFD32F2F))
                        Text(err.take(700), style = androidx.compose.material3.MaterialTheme.typography.bodySmall)
                        androidx.compose.material3.TextButton(onClick = { pl.motak.zamowienia.diag.DiagLog.clearLastError(ctx); lastErr = null }) { Text("Wyczyść") }
                    }
                    SwitchRow("Pokaż pasek przy dzwonieniu", bBanner) { bBanner = it; vm.prefs.bubbleBanner = it }
                    SwitchRow("Zostaw pasek po rozmowie (do zamknięcia)", bKeep) { bKeep = it; vm.prefs.bubbleKeep = it }
                    SwitchRow("Po odebraniu otwórz także zwykłe okno", bAfter) { bAfter = it; vm.prefs.bubbleWindowAfterAnswer = it }
                    BubbleChoice("Zamknij pasek automatycznie", listOf(0 to "wył.", 1 to "1 min", 5 to "5 min", 15 to "15 min"), bAuto) { bAuto = it; vm.prefs.bubbleAutoHideMin = it }
                    BubbleChoice("Szerokość paska", listOf(0 to "wąski", 1 to "szeroki"), if (bWide) 1 else 0) { bWide = it == 1; vm.prefs.bubbleWide = bWide }
                    BubbleChoice("Przezroczystość paska", listOf(100 to "0%", 90 to "10%", 80 to "20%", 70 to "30%"), bAlpha) { bAlpha = it; vm.prefs.bubbleAlpha = it }
                    BubbleChoice("Rozmiar ikonki", listOf(40 to "mała", 52 to "średnia", 64 to "duża"), bSize) {
                        bSize = it; vm.prefs.bubbleSizeDp = it
                        pl.motak.zamowienia.call.BubbleService.stop(ctx); pl.motak.zamowienia.call.BubbleService.ensure(ctx, unhide = true)
                    }
                }
                if (bubbleAsk) androidx.compose.material3.AlertDialog(onDismissRequest = { bubbleAsk = false },
                    title = { Text("Zgoda na wyświetlanie nad aplikacjami") },
                    text = { Text("Pływająca ikonka jest stale widoczna na ekranie i przy połączeniu pokazuje kartę klienta. Android wymaga zgody „Wyświetlanie nad innymi aplikacjami”. Po włączeniu wróć i włącz przełącznik ponownie.") },
                    confirmButton = { androidx.compose.material3.TextButton(onClick = {
                        bubbleAsk = false
                        runCatching { ctx.startActivity(android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, android.net.Uri.parse("package:" + ctx.packageName)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    }) { Text("Otwórz ustawienia") } },
                    dismissButton = { androidx.compose.material3.TextButton(onClick = { bubbleAsk = false }) { Text("Anuluj") } })
                // sekcja SIM jest zawsze widoczna; lista kart odświeżana po powrocie z zezwoleń i przyciskiem „Odśwież”
                var simTick by remember { mutableIntStateOf(0) }
                val simPerm = remember(tick, simTick) { pl.motak.zamowienia.call.SimSupport.hasPermission(ctx) }
                val sims = remember(tick, simTick) { pl.motak.zamowienia.call.SimSupport.lite(ctx) }
                val modems = remember(tick, simTick) { pl.motak.zamowienia.call.SimSupport.modemCount(ctx) }
                var sel by remember { mutableStateOf(vm.prefs.simFilter) }
                SimSettingsSection(simPerm, sims, modems, sel, onChange = { sel = it; vm.prefs.simFilter = it }, onRefresh = { simTick++ },
                    onRequest = { permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS)) })
                if (sel.isNotEmpty()) {
                    var unk by remember { mutableStateOf(vm.prefs.simUnknownShow) }
                    Text("Gdy nie da się ustalić karty:", style = MaterialTheme.typography.bodyMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilterChip(selected = unk, onClick = { unk = true; vm.prefs.simUnknownShow = true }, label = { Text("pokaż") })
                        androidx.compose.material3.FilterChip(selected = !unk, onClick = { unk = false; vm.prefs.simUnknownShow = false }, label = { Text("nie pokazuj") })
                    }
                }
                key(tick, simTick) {
                    val last = vm.prefs.lastSimDiag
                    Text("Ostatnie połączenie: " + last.ifBlank { "brak danych – zadzwoń testowo na każdą kartę i dotknij „Odśwież”" },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SectionLabel("Przy zablokowanym telefonie")
                key(tick) {
                    LockDisplayOptions(p.lockDisplay, pl.motak.zamowienia.call.LockCall.canFullScreen(ctx),
                        onSelect = { vm.prefs.lockDisplay = it },
                        onGrantFullScreen = { runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.fullScreenSettingsIntent(ctx)) } },
                        onNotificationSettings = { runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.lockNotificationSettingsIntent(ctx)) } })
                }
                // diagnostyka ekranu blokady: stan zgód i kanału + test z opóźnieniem 5 s
                SectionLabel("Diagnostyka ekranu blokady")
                key(tick) {
                    pl.motak.zamowienia.call.LockDiag.status(ctx).forEach { r ->
                        Text((if (r.ok) "✓ " else "✗ ") + r.title + ": " + r.detail, style = MaterialTheme.typography.bodySmall,
                            color = if (r.ok) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                    }
                }
                if (android.os.Build.VERSION.SDK_INT >= 34 && !pl.motak.zamowienia.call.LockCall.canFullScreen(ctx)) {
                    OutlinedButton(onClick = { runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.fullScreenSettingsIntent(ctx)) } },
                        modifier = Modifier.fillMaxWidth()) { Text("Zezwól na powiadomienia pełnoekranowe") }
                }
                OutlinedButton(onClick = { runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.lockNotificationSettingsIntent(ctx)) } },
                    modifier = Modifier.fillMaxWidth()) { Text("Ustawienia powiadomień aplikacji") }
                OutlinedButton(onClick = {
                    pl.motak.zamowienia.call.LockDiag.scheduleTest(ctx, "600123456")
                    Toast.makeText(ctx, "Zablokuj telefon teraz – powiadomienie pojawi się za 5 sekund", Toast.LENGTH_LONG).show()
                }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Lock, null); Spacer(Modifier.width(8.dp)); Text("Test powiadomienia na ekranie blokady") }
                Text("Jeśli test się nie pokazuje: Ustawienia telefonu › Ekran blokady › Powiadomienia › „Pokaż zawartość” oraz nie wybieraj „Tylko ikony”; wyłącz „Ukryj ciche powiadomienia”.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                var testNumber by remember { mutableStateOf("600 123 456") }
                OutlinedTextField(testNumber, { testNumber = it }, label = { Text("Numer testowy") }, singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Phone, null) }, shape = MaterialTheme.shapes.small,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = {
                    scope.launch {
                        val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(testNumber) }
                        val history = withContext(Dispatchers.IO) { pl.motak.zamowienia.data.ClientHistoryRepo(ctx).forPhone(testNumber) }
                        CallHandler.present(ctx.applicationContext, testNumber, orders, afterCall = false, history = history, force = true)
                    }
                }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.PlayArrow, null); Spacer(Modifier.width(8.dp)); Text("Pokaż test") }
            }

            // ---- planowanie dostaw: limit mp, dni pracy, wyjątki
            CollapsibleSectionCard("Planowanie dostaw",
                "limit " + pl.motak.zamowienia.data.Stats.fmtNum(p.limit) + " mp/dzień • " +
                    listOf(1 to "pn", 2 to "wt", 3 to "śr", 4 to "cz", 5 to "pt", 6 to "so").filter { it.first in pl.motak.zamowienia.data.Capacity.parseWorkDays(p.workDays) }.joinToString(" ") { it.second },
                Icons.Default.DateRange, iconColor = SectionColors.Yellow) {
                Text("Podpowiedź „Wolny termin” szuka pierwszego dnia pracy, w którym zaplanowane mp + nowe zamówienie mieszczą się w limicie.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PriceField("Dzienny limit (mp)", p.dailyLimit.ifBlank { "25" }) { vm.prefs.dailyLimit = it }
                SwitchRow("Uwzględniaj święta (polskie dni wolne)", p.holidays) { vm.prefs.holidays = it }
                SectionLabel("Dni pracy")
                val wd = pl.motak.zamowienia.data.Capacity.parseWorkDays(p.workDays)
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1 to "Pn", 2 to "Wt", 3 to "Śr", 4 to "Cz", 5 to "Pt", 6 to "So").forEach { (n, label) ->
                        androidx.compose.material3.FilterChip(selected = n in wd,
                            onClick = { vm.prefs.workDays = pl.motak.zamowienia.data.Capacity.encodeWorkDays(if (n in wd) wd - n else wd + n) },
                            label = { Text(label) })
                    }
                    androidx.compose.material3.FilterChip(selected = false, enabled = false, onClick = {}, label = { Text("Nd – zawsze wolna") })
                }
                SectionLabel("Wyjątki (np. robocza sobota, święto)")
                val allOpen by vm.allOpen.collectAsStateWithLifecycle()
                var month by remember { mutableStateOf(java.time.YearMonth.now()) }
                MonthHeader(month, { month = it })
                androidx.compose.foundation.layout.Column(Modifier.swipeMonths(month) { month = it }) {
                    MonthGrid(month, null, allOpen, null, p.limit, { p.isWorking(it) }, holiday = { p.holidayName(it) },
                        onTap = { vm.toggleWorkingDay(it) }, onLong = { vm.toggleWorkingDay(it) })
                }
                LoadLegend()
                Text("Dotknij dzień, aby przełączyć: pracujemy / wolne (szary). To samo działa przez długie przytrzymanie w kalendarzu terminu.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // ---- samochody: przypomnienia o terminach
            CollapsibleSectionCard("Samochody", "przypomnienia: " + pl.motak.zamowienia.data.Reminders.parseLeads(vm.prefs.reminderLeads).joinToString(", ") { if (it == 0) "w dniu" else "$it d" },
                Icons.Default.DateRange, iconColor = SectionColors.Yellow) {
                androidx.compose.material3.FilledTonalButton(onClick = { vm.screen.value = Screen.Vehicles }, Modifier.fillMaxWidth()) { Text("Otwórz listę samochodów") }
                SectionLabel("Powiadamiaj (dni przed terminem, ok. 8:00)")
                var leads by remember { mutableStateOf(pl.motak.zamowienia.data.Reminders.parseLeads(vm.prefs.reminderLeads).toSet()) }
                androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pl.motak.zamowienia.data.Reminders.ALL_LEADS.sortedDescending().forEach { d ->
                        androidx.compose.material3.FilterChip(selected = d in leads,
                            onClick = {
                                leads = if (d in leads) leads - d else leads + d
                                vm.prefs.reminderLeads = pl.motak.zamowienia.data.Reminders.encodeLeads(leads)
                                pl.motak.zamowienia.call.ReminderScheduler.run(ctx)
                            },
                            label = { Text(if (d == 0) "w dniu terminu" else "$d dni") })
                    }
                }
                Text("Powiadomienia (kanał „Przypomnienia”) wymagają zgody na powiadomienia – sekcja Zgody poniżej. Baner na liście pokazuje terminy w ciągu 30 dni i po terminie.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // ---- dojazd: baza, progi dopłat, dostawca map
            DojazdSection(vm.prefs)

            // ---- rozliczenie gotówki (SMS do szefa)
            CollapsibleSectionCard("Rozliczenie", if (p.settlementNumber.isBlank()) "brak numeru SMS" else "SMS do ${p.settlementNumber}",
                Icons.Default.DateRange, iconColor = SectionColors.Yellow) {
                var num by remember { mutableStateOf(p.settlementNumber) }
                androidx.compose.material3.OutlinedTextField(num, { num = it; vm.prefs.settlementNumber = it.trim() },
                    label = { Text("Numer do rozliczeń (SMS)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                var sec by remember { mutableStateOf(vm.prefs.secretaryNumber) }
                androidx.compose.material3.OutlinedTextField(sec, { v -> sec = v.filter { it.isDigit() || it == '+' || it == ' ' }; vm.prefs.secretaryNumber = sec.trim() },
                    label = { Text("Numer sekretarki (WhatsApp)") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    supportingText = { Text("Do „Wyślij fakturę” – bez kierunkowego przyjmowany jest +48") },
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone))
                val ctxS = LocalContext.current
                val sims = remember { pl.motak.zamowienia.call.SmsSender.sims(ctxS) }
                if (sims.size > 1) {
                    SectionLabel("Karta SIM do wysyłki")
                    androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.FilterChip(selected = sims.none { it.subscriptionId == p.settlementSubId },
                            onClick = { vm.prefs.settlementSubId = -1 }, label = { Text("Pytaj za każdym razem") })
                        sims.forEach { s ->
                            androidx.compose.material3.FilterChip(selected = p.settlementSubId == s.subscriptionId,
                                onClick = { vm.prefs.settlementSubId = s.subscriptionId }, label = { Text(pl.motak.zamowienia.call.SmsSender.simLabel(s)) })
                        }
                    }
                }
                Text("Ekran „Rozliczenie” (przycisk na liście) liczy gotówkę od ostatniego rozliczenia i wysyła SMS.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            // ---- ceny
            CollapsibleSectionCard("Ceny (statystyki)",
                listOfNotNull(p.price.takeIf { it.isNotBlank() }?.let { "drewno $it zł/mp" },
                    p.pricePallet.takeIf { it.isNotBlank() }?.let { "paleta $it zł" }, p.priceScinki.takeIf { it.isNotBlank() }?.let { "ścinki $it zł/mp" }, p.pricePalletScinki.takeIf { it.isNotBlank() }?.let { "paleta ze ścinkami $it zł" },
                    p.price20.takeIf { it.isNotBlank() }?.let { "20cm: $it" }, p.price25.takeIf { it.isNotBlank() }?.let { "25cm: $it" }, p.price33.takeIf { it.isNotBlank() }?.let { "33cm: $it" })
                    .joinToString(" • ").ifBlank { "Brak ceny" },
                androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_money), iconColor = SectionColors.Yellow) {
                Text("Zarobek w statystykach = ilość × cena asortymentu (drewno: dla 20/25/33 cm, jeśli ustawiona) albo cena własna zamówienia (pole „Cena” w formularzu = całkowita kwota).",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                PriceField("Drewno – cena za 1 mp (zł)", p.price) { vm.prefs.price = it }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PriceField("20cm (opcj.)", p.price20, Modifier.weight(1f)) { vm.prefs.price20 = it }
                    PriceField("25cm (opcj.)", p.price25, Modifier.weight(1f)) { vm.prefs.price25 = it }
                    PriceField("33cm (opcj.)", p.price33, Modifier.weight(1f)) { vm.prefs.price33 = it }
                }
                PriceField("Palety – cena za 1 paletę (zł)", p.pricePallet) { vm.prefs.pricePallet = it }
                PriceField("Ścinki – cena za 1 mp (zł)", p.priceScinki) { vm.prefs.priceScinki = it }
                PriceField("Paleta ze ścinkami – cena za 1 paletę (zł)", p.pricePalletScinki) { vm.prefs.pricePalletScinki = it }
            }

            // ---- zgody (zwinięte; kolor zależny od braków)
            key(tick) {
                val rm = ctx.getSystemService(RoleManager::class.java)
                val pm = ctx.getSystemService(PowerManager::class.java)
                val okScreening = rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                val okOverlay = Settings.canDrawOverlays(ctx)
                val okContacts = granted(ctx, Manifest.permission.READ_CONTACTS)
                val okPhone = granted(ctx, Manifest.permission.READ_PHONE_STATE) && granted(ctx, Manifest.permission.READ_CALL_LOG)
                val okNotif = Build.VERSION.SDK_INT < 33 || granted(ctx, Manifest.permission.POST_NOTIFICATIONS)
                val okCall = granted(ctx, Manifest.permission.CALL_PHONE)
                val okBattery = pm.isIgnoringBatteryOptimizations(ctx.packageName)
                // wymagane (opcjonalne: kontakty, bezpośrednie dzwonienie)
                val okFsi = p.lockDisplay != "fullscreen" || pl.motak.zamowienia.call.LockCall.canFullScreen(ctx)
                val missing = listOf(okScreening, okOverlay, okPhone, okNotif, okBattery, okFsi, pl.motak.zamowienia.call.Notifications.blockReason(ctx) == null).count { !it }
                PermissionsSection(missing) {
                    PermRow("Identyfikacja połączeń", "Numer przed odebraniem (nie blokuje połączeń)", okScreening) {
                        roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                    }
                    PermRow("Wyświetlanie nad aplikacjami", "Okienko nad ekranem połączenia", okOverlay) {
                        ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                    }
                    val okSim = granted(ctx, Manifest.permission.READ_PHONE_STATE) && (Build.VERSION.SDK_INT < 26 || granted(ctx, Manifest.permission.READ_PHONE_NUMBERS))
                    PermRow("Karty SIM (odczyt listy i numerów)", "Wybór karty SIM dla aplikacji (opcjonalne)", okSim) {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS))
                    }
                    PermRow("Telefon i rejestr połączeń", "Zapasowe wykrywanie i info po rozmowie", okPhone) {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_NUMBERS))
                    }
                    if (Build.VERSION.SDK_INT >= 33) {
                        PermRow("Powiadomienia", "Gdy nakładka jest niedostępna", okNotif) {
                            permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                        }
                    }
                    PermRow("Bateria bez ograniczeń", "Zalecane na Samsungu", okBattery) {
                        try {
                            @Suppress("BatteryLife")
                            ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                        } catch (e: Exception) {
                            ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                        }
                    }
                    if (Build.VERSION.SDK_INT >= 34) {
                        PermRow("Pełny ekran przy blokadzie" + if (p.lockDisplay == "fullscreen") "" else " (opcjonalne)",
                            "Karta klienta nad ekranem blokady (Połączenia › Pełny ekran)", pl.motak.zamowienia.call.LockCall.canFullScreen(ctx)) {
                            runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.fullScreenSettingsIntent(ctx)) }
                        }
                    }
                    run {
                        val lockProblem = pl.motak.zamowienia.call.Notifications.blockReason(ctx)
                        PermRow("Powiadomienia na ekranie blokady", lockProblem?.let { "Problem: $it" } ?: "Kanał i zgody w porządku (test: Połączenia › Diagnostyka)", lockProblem == null) {
                            runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.lockNotificationSettingsIntent(ctx)) }
                        }
                    }
                    Text("Samsung S21 (One UI): aby widzieć klienta przy zablokowanym telefonie, włącz Ustawienia › Ekran blokady › Powiadomienia › „Pokaż zawartość” (oraz „Pokaż ikony i treść”).",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    PermRow("Kontakty (opcjonalne)", "Nazwa klienta z kontaktów na ekranie połączenia", okContacts) {
                        permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                    }
                    PermRow("Bezpośrednie dzwonienie (opcjonalne)", "Przycisk telefonu od razu łączy, bez ekranu wybierania", okCall) {
                        permLauncher.launch(arrayOf(Manifest.permission.CALL_PHONE))
                    }
                }
            }

            // ---- kopia danych, diagnostyka
            BackupSection(vm)
            DiagSection(vm)
            AboutSection()
            Spacer(Modifier.size(24.dp))
        }
    }
}

/** Wygląd: motyw, kolor akcentu, wielkość wierszy (wspólne dla ekranu i zrzutów). */
@Composable
fun AppearanceOptions(theme: String, accent: String, tile: String, onTheme: (String) -> Unit, onAccent: (String) -> Unit, onTile: (String) -> Unit) {
    SectionLabel("Motyw")
    SegRow(listOf(
        pl.motak.zamowienia.data.Prefs.THEME_LIGHT to "Jasny",
        pl.motak.zamowienia.data.Prefs.THEME_DARK to "Ciemny",
        pl.motak.zamowienia.data.Prefs.THEME_SYSTEM to "Systemowy",
    ), theme, onTheme)
    SectionLabel("Kolor akcentu")
    ColorStylePicker(accent, onAccent)
    SectionLabel("Wielkość wierszy")
    SegRow(listOf("compact" to "Kompaktowe", "normal" to "Normalne", "large" to "Duże"), tile, onTile)
}


/** v1.78: wygląd widoku klasycznego – dropdown tylko przy włączonym widoku klasycznym. */
@Composable
fun ClassicListStylePicker(selected: String, onSelect: (String) -> Unit) {
    val pal = LocalAppPalette.current
    var open by remember { mutableStateOf(false) }
    val cur = ClassicListStyles.norm(selected)
    SectionLabel("Wygląd widoku klasycznego")
    Box(Modifier.fillMaxWidth()) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(11.dp)
        Row(
            Modifier.fillMaxWidth().height(44.dp).clip(shape).background(pc(pal.glass))
                .border(1.dp, pc(if (open) pal.accent else pal.glassBorder), shape)
                .clickable { open = true }.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(ClassicListStyles.label(cur), Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Wybierz styl", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        androidx.compose.material3.DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            modifier = Modifier.fillMaxWidth(0.92f),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            ClassicListStyles.ids.forEach { id ->
                androidx.compose.material3.DropdownMenuItem(
                    text = {
                        Text(
                            ClassicListStyles.label(id),
                            fontWeight = if (id == cur) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                        )
                    },
                    onClick = { open = false; onSelect(id) },
                    trailingIcon = {
                        if (id == cur) Icon(Icons.Default.Check, null, tint = pc(pal.accent))
                    },
                )
            }
        }
    }
    Text(
        "Cztery nowoczesne style upraszczają wygląd listy; wszystkie funkcje zamówień zostają. „Dotychczasowy” = obecny widok klasyczny.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** Rząd przycisków-segmentów na panelu szkła (wybrany = akcent). */
@Composable
fun SegRow(options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    val pal = LocalAppPalette.current
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        options.forEach { (k, label) ->
            val sel = k == selected
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(11.dp)
            androidx.compose.foundation.layout.Box(
                Modifier.weight(1f).height(38.dp).clip(shape).background(pc(if (sel) pal.accent else pal.glass))
                    .border(1.dp, pc(if (sel) pal.accent else pal.glassBorder), shape).clickable { onSelect(k) },
                contentAlignment = Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1,
                    color = if (sel) pc(pal.onAccent) else MaterialTheme.colorScheme.onSurface)
            }
        }
    }
}

/** Wybór koloru akcentu: próbki (kółko) z nazwą; wybrany – ramka w kolorze akcentu. */
@Composable
fun ColorStylePicker(selected: String, onSelect: (String) -> Unit) {
    val dark = isDarkTheme()
    val pal = LocalAppPalette.current
    val sel0 = AppPalettes.norm(selected)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        AppPalettes.ids.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { id ->
                    val c = pc(AppPalettes.swatch(id, dark))
                    val sel = id == sel0
                    val shape = androidx.compose.foundation.shape.RoundedCornerShape(11.dp)
                    Row(
                        Modifier.weight(1f).height(40.dp).clip(shape).background(if (sel) c.copy(alpha = 0.14f) else pc(pal.glass))
                            .border(if (sel) 2.dp else 1.dp, if (sel) c else pc(pal.glassBorder), shape).clickable { onSelect(id) }
                            .padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.foundation.layout.Box(Modifier.size(16.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
                        Spacer(Modifier.width(8.dp))
                        Text(AppPalettes.label(id), style = MaterialTheme.typography.labelLarge, maxLines = 1,
                            color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
    }
}

internal fun lockDisplayLabel(m: String) = when (m) {
    "fullscreen" -> "Pełny ekran"
    "off" -> "Nic"
    else -> "Powiadomienie"
}

/** Połączenia › Przy zablokowanym telefonie (+ zgoda na pełny ekran, wskazówka Samsung). */
@Composable
fun LockDisplayOptions(mode: String, canFullScreen: Boolean, onSelect: (String) -> Unit,
                       onGrantFullScreen: () -> Unit, onNotificationSettings: () -> Unit) {
    val pal = LocalAppPalette.current
    RadioCards(listOf(
        Triple("notification", "Powiadomienie", "Na ekranie blokady: klient, zamówienie, mp i adres; przyciski Zadzwoń / Nawiguj / Otwórz."),
        Triple("fullscreen", "Pełny ekran", "Karta klienta od dołu ekranu nad ekranem blokady (górna część zostaje dla połączenia)."),
        Triple("off", "Nic", "Przy zablokowanym telefonie nic nie pokazuj."),
    ), mode, onSelect)
    if (mode == "fullscreen" && !canFullScreen) {
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
        Column(Modifier.fillMaxWidth().clip(shape).background(pc(pal.errorBg)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Brak zgody „Powiadomienia pełnoekranowe” (Android 14+) – zamiast karty pokaże się powiadomienie.",
                style = MaterialTheme.typography.bodySmall, color = pc(pal.error))
            androidx.compose.foundation.layout.Box(Modifier.clip(shape).background(pc(pal.accent)).clickable(onClick = onGrantFullScreen).padding(horizontal = 14.dp, vertical = 9.dp)) {
                Text("Zezwól na pełny ekran", style = MaterialTheme.typography.labelLarge, color = pc(pal.onAccent))
            }
        }
    }
    if (mode != "off") {
        Text("Samsung (One UI): włącz treść powiadomień na ekranie blokady – Ustawienia › Ekran blokady › Powiadomienia › „Pokaż zawartość”.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("Ustawienia powiadomień aplikacji ›", style = MaterialTheme.typography.labelLarge, color = pc(pal.accentText),
            modifier = Modifier.clickable(onClick = onNotificationSettings).padding(vertical = 4.dp))
    }
}

internal fun doneModeLabel(m: String) = when (m) {
    "circle" -> "Kółko (checklista)"
    "swipe" -> "Przesunięcie"
    else -> "Kółko i przesunięcie"
}

/** Lista zamówień: sposób oznaczania jako zrealizowane + wibracje. */
@Composable
fun ListBehaviorOptions(mode: String, haptics: Boolean, onMode: (String) -> Unit, onHaptics: (Boolean) -> Unit) {
    SectionLabel("Sposób oznaczania jako zrealizowane")
    RadioCards(listOf(
        Triple("circle", "Kółko (checklista)", "Dotknij kółka przy zamówieniu. Przesunięcie w prawo wyłączone."),
        Triple("swipe", "Przesunięcie", "Przesuń zamówienie w prawo (60% szerokości). Kółko ukryte."),
        Triple("both", "Oba", "Kółko albo przesunięcie w prawo."),
    ), mode, onMode)
    Text("Przesunięcie w lewo zawsze otwiera edycję.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    SwitchRow("Wibracje (zrealizowane, Cofnij)", haptics, onHaptics)
}

internal fun callDisplayLabel(m: String) = when (m) {
    "center" -> "Okienko na środku"
    "banner" -> "Pasek u góry"
    "notification" -> "Tylko powiadomienie"
    "off" -> "Wyłączone"
    else -> "Panel od dołu"
}

/** Wybór sposobu wyświetlania przy połączeniu (lista opcji z opisem). */
@Composable
fun CallDisplayPicker(selected: String, onSelect: (String) -> Unit) {
    val opts = listOf(
        "sheet" to "Pełny panel z zamówieniami, historią i formularzem",
        "center" to "To samo, jako karta na środku ekranu",
        "banner" to "Mały pasek: klient, zamówienie, telefon / adres; dotknij = pełny panel",
        "notification" to "Powiadomienie z podsumowaniem; dotknięcie otwiera aplikację",
        "off" to "Nic nie wyświetlaj przy połączeniu",
    )
    RadioCards(opts.map { Triple(it.first, callDisplayLabel(it.first), it.second) }, selected, onSelect)
}

/** Lista wyboru jako karty z radiem: (klucz, tytuł, opis). */
@Composable
fun RadioCards(opts: List<Triple<String, String, String>>, selected: String, onSelect: (String) -> Unit) {
    val pal = LocalAppPalette.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        opts.forEach { (k, title, desc) ->
            val sel = k == selected
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(13.dp)
            Row(
                Modifier.fillMaxWidth().clip(shape).background(pc(if (sel) pal.accentSoft else pal.glass))
                    .border(1.dp, pc(if (sel) pal.accentBorder else pal.glassBorder), shape).clickable { onSelect(k) }
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(sel, { onSelect(k) }, Modifier.size(24.dp),
                    colors = androidx.compose.material3.RadioButtonDefaults.colors(selectedColor = pc(pal.accent)))
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = if (sel) pc(pal.accentText) else MaterialTheme.colorScheme.onSurface)
                    Text(desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** O aplikacji: wersja, autor, kontakt (dotknięcie = e-mail), pakiet. */
@Composable
fun AboutSection(initiallyExpanded: Boolean = false, versionOverride: String? = null) {
    val ctx = LocalContext.current
    val info = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0) }.getOrNull() }
    val version = versionOverride ?: (info?.versionName ?: "?") + (info?.let { " (" + androidx.core.content.pm.PackageInfoCompat.getLongVersionCode(it) + ")" } ?: "")
    CollapsibleSectionCard("O aplikacji", "DrewList $version • Grzegorz Motak", Icons.Default.Info, initiallyExpanded = initiallyExpanded, iconColor = SectionColors.Gray) {
        AboutLine("Wersja", version)
        AboutLine("Autor", "Grzegorz Motak")
        AboutLine("Kontakt", ABOUT_EMAIL, link = true) {
            val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$ABOUT_EMAIL"))
                .putExtra(Intent.EXTRA_SUBJECT, "DrewList $version")
            runCatching { ctx.startActivity(i) }
        }
        AboutLine("Pakiet", ctx.packageName)
    }
}

const val ABOUT_EMAIL = "motakgrzegorz@gmail.com"

@Composable
private fun AboutLine(label: String, value: String, link: Boolean = false, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.width(84.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium,
            color = if (link) pc(LocalAppPalette.current.accentText) else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
internal fun PriceField(label: String, value: String, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    var text by remember(value) { mutableStateOf(value) }
    OutlinedTextField(
        text, { v -> val f = v.filter { it.isDigit() || it == ',' || it == '.' }; text = f; onChange(f) },
        modifier = modifier, label = { Text(label) }, singleLine = true, shape = MaterialTheme.shapes.small,
        suffix = { Text("zł") },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
}

@Composable
private fun PermRow(title: String, subtitle: String, ok: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Icon(
            if (ok) Icons.Default.CheckCircle else Icons.Default.Warning, null,
            tint = if (ok) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(26.dp)
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (!ok) FilledTonalButton(onClick = onGrant) { Text("Nadaj") }
    }
}

@Composable
internal fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        val pal = LocalAppPalette.current
        Switch(value, onChange, colors = androidx.compose.material3.SwitchDefaults.colors(
            checkedTrackColor = pc(pal.accent), checkedThumbColor = pc(pal.onAccent), checkedBorderColor = pc(pal.accent)))
    }
}

/** Zwijana sekcja „Zgody”: czerwonawa z ostrzeżeniem gdy brakuje, zielonkawa gdy wszystko OK. */
@Composable
fun PermissionsSection(missing: Int, content: @Composable () -> Unit) {
    var open by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    val ok = missing == 0
    val pal = LocalAppPalette.current
    val fg = if (ok) pc(pal.okFg) else pc(pal.error)
    GlassPanel(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).animateContentSize(),
        border = if (ok) null else fg.copy(alpha = 0.5f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            IconBubble(if (ok) androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_shield) else Icons.Default.Warning,
                color = fg)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("Zgody", style = MaterialTheme.typography.titleMedium)
                Text(if (ok) "Wszystko OK" else "Brakuje ${zgod(missing)}", style = MaterialTheme.typography.bodySmall, color = fg)
            }
            Icon(if (open) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown, if (open) "Zwiń" else "Rozwiń",
                tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (open) Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 2.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) { content() }
    }
}

/** 1 zgody, 2-4 zgód… (Brakuje 1 zgody / 2 zgód / 5 zgód) */
private fun zgod(n: Int) = if (n == 1) "1 zgody" else "$n zgód"

/** Ustawienia → Kopia danych: CSV (Excel), pełna kopia JSON, import, kopia tygodniowa do folderu. */
@Composable
private fun BackupSection(vm: MainViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val mgr = remember { pl.motak.zamowienia.backup.BackupManager(ctx) }
    val prefs = vm.prefs
    var folder by remember { mutableStateOf(prefs.backupFolder) }
    var last by remember { mutableStateOf(prefs.lastBackup) }
    fun run(ok: String, block: suspend () -> Unit) {
        scope.launch {
            try { block(); vm.message(ok) } catch (e: Exception) { vm.message("Błąd: ${e.message ?: e.javaClass.simpleName}") }
        }
    }
    val csvStats = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { run("Zapisano statystyki (CSV)") { mgr.write(it, mgr.deliveriesCsv()) } }
    }
    val csvOrders = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        uri?.let { run("Zapisano zamówienia (CSV)") { mgr.write(it, mgr.ordersCsv()) } }
    }
    val jsonOut = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { run("Zapisano pełną kopię") { mgr.write(it, mgr.json()); prefs.lastBackup = System.currentTimeMillis(); last = prefs.lastBackup } }
    }
    val jsonIn = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { u ->
            scope.launch {
                try {
                    val n = mgr.importJson(u)
                    vm.message(if (n == 0) "Statystyki już aktualne – nic nie dodano" else "Przywrócono $n wpisów statystyk")
                } catch (e: Exception) { vm.message("Nie udało się wczytać kopii: ${e.message}") }
            }
        }
    }
    val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            ctx.contentResolver.takePersistableUriPermission(uri,
                android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.backupFolder = uri.toString(); folder = prefs.backupFolder
            pl.motak.zamowienia.backup.BackupWorker.schedule(ctx)
            run("Kopia tygodniowa włączona – pierwsza kopia zapisana") { mgr.backupToFolder(); last = prefs.lastBackup }
        }
    }
    CollapsibleSectionCard(
        "Kopia danych",
        if (last > 0) "Ostatnia kopia: " + java.time.Instant.ofEpochMilli(last).atZone(java.time.ZoneId.systemDefault())
            .format(java.time.format.DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm")) else "Brak kopii",
        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_backup), iconColor = SectionColors.Purple,
    ) {
        Text("Statystyki są tylko w telefonie – zrób kopię (np. na Dysk Google albo do Pobranych).",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { csvStats.launch(pl.motak.zamowienia.backup.BackupManager.fileName("DrewList_statystyki", "csv")) }, Modifier.weight(1f)) { Text("Statystyki CSV") }
            OutlinedButton(onClick = { csvOrders.launch(pl.motak.zamowienia.backup.BackupManager.fileName("DrewList_zamowienia", "csv")) }, Modifier.weight(1f)) { Text("Zamówienia CSV") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = { jsonOut.launch(pl.motak.zamowienia.backup.BackupManager.fileName()) }, Modifier.weight(1f)) { Text("Pełna kopia") }
            OutlinedButton(onClick = {
                scope.launch {
                    runCatching { mgr.shareIntent() }.onSuccess {
                        ctx.startActivity(android.content.Intent.createChooser(it, "Udostępnij kopię"))
                        prefs.lastBackup = System.currentTimeMillis(); last = prefs.lastBackup
                    }.onFailure { vm.message("Błąd: ${it.message}") }
                }
            }, Modifier.weight(1f)) { Text("Udostępnij") }
        }
        OutlinedButton(onClick = { jsonIn.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }, Modifier.fillMaxWidth()) {
            Text("Przywróć statystyki z kopii")
        }
        Text("CSV otwiera się w Excelu (średniki, polskie znaki). Przywracanie dodaje tylko brakujące wpisy statystyk.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        androidx.compose.material3.HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Automatyczna kopia co tydzień", style = MaterialTheme.typography.bodyLarge)
                Text(folder?.let { "Folder: " + (android.net.Uri.parse(it).lastPathSegment?.substringAfterLast(':')?.ifBlank { null } ?: "wybrany") } ?: "Wyłączona",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            androidx.compose.material3.Switch(folder != null, { on ->
                if (on) pickFolder.launch(null) else {
                    folder?.let { f -> runCatching { ctx.contentResolver.releasePersistableUriPermission(android.net.Uri.parse(f),
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } }
                    prefs.backupFolder = null; folder = null
                    pl.motak.zamowienia.backup.BackupWorker.schedule(ctx)
                }
            })
        }
        if (folder != null) TextButton(onClick = { run("Kopia zapisana w folderze") { if (!mgr.backupToFolder()) error("brak dostępu do folderu"); last = prefs.lastBackup } }) {
            Text("Zrób kopię teraz")
        }
    }
}

/** Diagnostyka: log błędów / zawieszeń zapisywany w telefonie – do wysłania przy problemach. */
@Composable
private fun DiagSection(vm: MainViewModel) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var size by remember { mutableStateOf(pl.motak.zamowienia.diag.DiagLog.size()) }
    CollapsibleSectionCard(
        "Diagnostyka",
        if (size > 0) "Log błędów: ${(size + 1023) / 1024} KB" else "Log błędów pusty",
        androidx.compose.ui.graphics.vector.ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_bug), iconColor = SectionColors.Red,
    ) {
        Text("Aplikacja zapisuje w telefonie awarie, błędy synchronizacji i zawieszenia ekranu. " +
            "Gdy coś się zawiesza, wyślij log – pomoże znaleźć przyczynę.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(onClick = {
                val i = pl.motak.zamowienia.diag.DiagLog.shareIntent(ctx)
                if (i == null) vm.message("Log jest pusty") else ctx.startActivity(android.content.Intent.createChooser(i, "Wyślij log błędów"))
            }, Modifier.weight(1f)) { Text("Wyślij log błędów") }
            OutlinedButton(onClick = { pl.motak.zamowienia.diag.DiagLog.clear(); size = 0; vm.message("Log wyczyszczony") }, Modifier.weight(1f)) {
                Text("Wyczyść")
            }
        }
    }
}

/** Nazwa wersji aplikacji (np. "1.12"). */
internal fun appVersionName(ctx: android.content.Context): String =
    runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()


/** Sekcja „Karta SIM dla aplikacji” – zawsze widoczna: zgoda / liczba kart / wybór kart + „Odśwież”. */
@Composable
fun SimSettingsSection(
    permission: Boolean, sims: List<pl.motak.zamowienia.data.SimLite>, modems: Int, selected: Set<String>,
    onChange: (Set<String>) -> Unit, onRefresh: () -> Unit, onRequest: () -> Unit,
) {
    val st = pl.motak.zamowienia.data.SimSection.state(permission, sims.size)
    SectionLabel("Karta SIM dla aplikacji")
    Text(pl.motak.zamowienia.data.SimSection.info(st, sims.size, modems), style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    if (st == pl.motak.zamowienia.data.SimSection.State.NO_PERMISSION) {
        androidx.compose.material3.FilledTonalButton(onClick = onRequest, Modifier.fillMaxWidth()) { Text("Zezwól na odczyt kart SIM") }
    }
    if (st == pl.motak.zamowienia.data.SimSection.State.MULTI) SimPicker(sims, selected, onChange)
    else if (sims.isNotEmpty()) sims.forEach { Text("• " + it.label, style = MaterialTheme.typography.bodyLarge) }
    androidx.compose.material3.OutlinedButton(onClick = onRefresh, Modifier.fillMaxWidth()) { Text("Odśwież") }
}

/** „Karta SIM dla aplikacji”: Wszystkie (domyślnie) albo wybrane karty – dla połączeń na pozostałych nie pokazujemy okna, powiadomień ani karty blokady. */
@Composable
fun SimPicker(sims: List<pl.motak.zamowienia.data.SimLite>, selected: Set<String>, onChange: (Set<String>) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(emptySet()) }, verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Checkbox(checked = selected.isEmpty(), onCheckedChange = { onChange(emptySet()) })
        Text("Wszystkie karty", style = MaterialTheme.typography.bodyLarge)
    }
    sims.forEach { s ->
        Row(Modifier.fillMaxWidth().clickable { onChange(pl.motak.zamowienia.data.SimFilter.toggle(selected, s, sims)) }, verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.Checkbox(checked = pl.motak.zamowienia.data.SimFilter.isChecked(selected, s, sims),
                onCheckedChange = { onChange(pl.motak.zamowienia.data.SimFilter.toggle(selected, s, sims)) })
            Text(s.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        }
    }
    Text("Połączenia na niewybranej karcie: bez okna, powiadomienia, karty na ekranie blokady i wyróżnienia w dzienniku. Zachowanie, gdy karty nie da się ustalić, wybierasz poniżej.",
        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}


/** „Etykiety VIP i ceny”: u góry (nad ilością drewna) albo na dole kafelka (obok daty). */
@Composable
fun LabelsPlacement(bottom: Boolean, onChange: (Boolean) -> Unit) {
    SectionLabel("Etykiety VIP i ceny")
    listOf(false to "U góry (nad ilością drewna)", true to "Na dole kafelka (obok daty)").forEach { (b, label) ->
        Row(Modifier.fillMaxWidth().clickable { onChange(b) }, verticalAlignment = Alignment.CenterVertically) {
            androidx.compose.material3.RadioButton(selected = bottom == b, onClick = { onChange(b) })
            Text(label, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

/** v1.58: wybór jednej z kilku opcji (pływająca ikonka). */
@Composable
internal fun BubbleChoice(label: String, options: List<Pair<Int, String>>, value: Int, onPick: (Int) -> Unit) {
    androidx.compose.foundation.layout.Column(Modifier.padding(vertical = 4.dp)) {
        Text(label, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
        androidx.compose.foundation.layout.Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)) {
            options.forEach { (v, t) ->
                if (v == value) androidx.compose.material3.Button(onClick = { onPick(v) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)) { Text(t) }
                else androidx.compose.material3.OutlinedButton(onClick = { onPick(v) }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)) { Text(t) }
            }
        }
    }
}
