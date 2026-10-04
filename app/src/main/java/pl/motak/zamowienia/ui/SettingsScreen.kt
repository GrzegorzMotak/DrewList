package pl.motak.zamowienia.ui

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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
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

@OptIn(ExperimentalMaterial3Api::class)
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
            TopAppBar(
                title = { Text("Ustawienia") },
                navigationIcon = { IconButton(onClick = { vm.screen.value = Screen.List }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Wstecz") } }
            )
        },
        snackbarHost = { SnackbarHost(snack) }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // ---- konto
            Section("Konto Google") {
                if (p.signedIn) {
                    Text("Zalogowano" + (p.email?.let { ": $it" } ?: ""))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = signIn) { Text("Zaloguj ponownie") }
                        OutlinedButton(onClick = { vm.signOut() }) { Text("Wyloguj") }
                    }
                } else {
                    Text("Połącz z Google Tasks, aby pobierać i zapisywać zamówienia.")
                    Button(onClick = signIn) { Text("Zaloguj przez Google") }
                }
            }

            // ---- listy
            if (p.signedIn) {
                Section("Listy zadań (zamówienia)") {
                    if (lists.isEmpty()) Text("Ładowanie list…")
                    Text("✓ = synchronizuj,  ◉ = domyślna dla nowych zamówień", style = MaterialTheme.typography.bodySmall)
                    lists.forEach { l ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(l.id in p.selectedLists, { vm.toggleList(l.id, it) })
                            RadioButton(p.defaultList == l.id, { vm.setDefaultList(l.id) })
                            Text(l.title ?: l.id)
                        }
                    }
                    OutlinedButton(onClick = { vm.loadLists() }) { Text("Odśwież listy") }
                }
                Section("Synchronizacja automatyczna") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(15, 30, 60, 180).forEach { m ->
                            FilterChip(p.syncInterval == m, { vm.setInterval(m) }, label = { Text(if (m < 60) "$m min" else "${m / 60} h") })
                        }
                    }
                    Button(onClick = { vm.syncNow() }) { Text("Synchronizuj teraz") }
                }
            }

            // ---- uprawnienia
            key(tick) {
            Section("Uprawnienia (wymagane do działania przy połączeniach)") {
                val rm = ctx.getSystemService(RoleManager::class.java)
                val roleHeld = rm.isRoleHeld(RoleManager.ROLE_CALL_SCREENING)
                PermRow("1. Aplikacja do identyfikacji / filtrowania połączeń (numer przed odebraniem)", roleHeld) {
                    roleLauncher.launch(rm.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING))
                }
                PermRow("2. Wyświetlanie nad innymi aplikacjami (nakładka)", Settings.canDrawOverlays(ctx)) {
                    ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}")))
                }
                PermRow("3. Kontakty (żeby działało też dla numerów zapisanych w kontaktach)", granted(ctx, Manifest.permission.READ_CONTACTS)) {
                    permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                }
                PermRow("4. Telefon i rejestr połączeń (zapasowe wykrywanie + info po rozmowie)",
                    granted(ctx, Manifest.permission.READ_PHONE_STATE) && granted(ctx, Manifest.permission.READ_CALL_LOG)) {
                    permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG))
                }
                if (Build.VERSION.SDK_INT >= 33) {
                    PermRow("5. Powiadomienia (gdy nakładka niedostępna)", granted(ctx, Manifest.permission.POST_NOTIFICATIONS)) {
                        permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
                    }
                }
                val pm = ctx.getSystemService(PowerManager::class.java)
                PermRow("6. Bez ograniczeń baterii (zalecane na Samsungu)", pm.isIgnoringBatteryOptimizations(ctx.packageName)) {
                    try {
                        @Suppress("BatteryLife")
                        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
                    } catch (e: Exception) {
                        ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
            }

            }

            // ---- zachowanie
            Section("Zachowanie przy połączeniu") {
                SwitchRow("Pokazuj nakładkę nad ekranem połączenia", p.overlayEnabled) { vm.prefs.overlayEnabled = it }
                SwitchRow("Pokazuj informację po zakończeniu rozmowy", p.showAfterCall) { vm.prefs.showAfterCall = it }
                var testNumber by remember { mutableStateOf("600 123 456") }
                OutlinedTextField(testNumber, { testNumber = it }, label = { Text("Numer testowy") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                OutlinedButton(onClick = {
                    scope.launch {
                        val orders = withContext(Dispatchers.IO) { OrderRepository(ctx).findByPhone(testNumber) }
                        CallHandler.present(ctx.applicationContext, testNumber, orders, afterCall = false)
                    }
                }) { Text("Pokaż test nakładki") }
            }
        }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            HorizontalDivider()
            content()
        }
    }
}

@Composable
private fun PermRow(label: String, ok: Boolean, onGrant: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text((if (ok) "✅ " else "❌ ") + label, Modifier.weight(1f), color = if (ok) Color.Unspecified else Color(0xFFB71C1C))
        if (!ok) OutlinedButton(onClick = onGrant) { Text("Nadaj") }
    }
}

@Composable
private fun SwitchRow(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(label, Modifier.weight(1f))
        Switch(value, onChange)
    }
}
