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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.gms.common.api.ApiException
import kotlinx.coroutines.launch
import pl.motak.zamowienia.auth.GoogleAuth
import pl.motak.zamowienia.data.Prefs

/** Kroki przewodnika pierwszego uruchomienia. */
object Onboarding {
    const val WELCOME = 0
    const val SIGN_IN = 1
    const val LISTS = 2
    const val PERMISSIONS = 3

    /**
     * Od którego kroku zacząć (null = nie pokazywać):
     * - niezalogowany: od powitania (pierwsze uruchomienie) albo od logowania,
     * - zalogowany (dotychczasowy użytkownik): tylko brakujące zgody, raz.
     */
    fun startStep(ctx: Context, prefs: Prefs): Int? = when {
        !prefs.signedIn -> if (!prefs.onboardingDone) WELCOME else SIGN_IN
        prefs.onboardingDone -> null
        permissions(ctx).any { it.required && !it.ok } -> PERMISSIONS
        else -> { prefs.onboardingDone = true; null }
    }

    /** Stan jednej zgody w przewodniku. */
    data class Perm(val id: String, val title: String, val desc: String, val ok: Boolean, val required: Boolean)

    private fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun permissions(ctx: Context): List<Perm> {
        val rm = ctx.getSystemService(RoleManager::class.java)
        val pm = ctx.getSystemService(PowerManager::class.java)
        return buildList {
            add(Perm("phone", "Telefon i rejestr połączeń", "Rozpoznaje dzwoniący numer i pokazuje informację po rozmowie.",
                granted(ctx, Manifest.permission.READ_PHONE_STATE) && granted(ctx, Manifest.permission.READ_CALL_LOG), true))
            add(Perm("sim", "Karty SIM", "Lista kart i numerów – pozwala wybrać, na której karcie aplikacja reaguje na połączenia (Ustawienia › Połączenia).",
                granted(ctx, Manifest.permission.READ_PHONE_STATE) && (Build.VERSION.SDK_INT < 26 || granted(ctx, Manifest.permission.READ_PHONE_NUMBERS)), false))
            add(Perm("screening", "Identyfikacja połączeń", "Numer klienta jeszcze przed odebraniem. Nie blokuje żadnych połączeń.",
                rm?.isRoleHeld(RoleManager.ROLE_CALL_SCREENING) == true, true))
            add(Perm("overlay", "Wyświetlanie nad aplikacjami", "Panel z zamówieniami klienta nad ekranem połączenia.",
                Settings.canDrawOverlays(ctx), true))
            if (Build.VERSION.SDK_INT >= 33) add(Perm("notif", "Powiadomienia", "Informacja o kliencie, gdy panel nie może się pokazać, i tryb trasy.",
                granted(ctx, Manifest.permission.POST_NOTIFICATIONS), true))
            add(Perm("battery", "Bateria bez ograniczeń", "Synchronizacja i rozpoznawanie połączeń działają także w tle (ważne na Samsungu).",
                pm?.isIgnoringBatteryOptimizations(ctx.packageName) == true, true))
            if (Build.VERSION.SDK_INT >= 34) {
                val full = Prefs(ctx).lockDisplay == "fullscreen"
                add(Perm("fsi", "Pełny ekran przy blokadzie" + if (full) "" else " (opcjonalnie)",
                    "Karta klienta nad ekranem blokady podczas połączenia. Bez tej zgody – powiadomienie.",
                    pl.motak.zamowienia.call.LockCall.canFullScreen(ctx), full))
            }
            val lockProblem = pl.motak.zamowienia.call.Notifications.blockReason(ctx)
            add(Perm("lockch", "Powiadomienia na ekranie blokady" + if (lockProblem == null) "" else " – problem",
                lockProblem?.let { "Problem: $it. Dotknij, aby otworzyć ustawienia powiadomień." } ?: "Kanał powiadomień o dzwoniących jest włączony i widoczny na ekranie blokady.",
                lockProblem == null, false))
            add(Perm("contacts", "Kontakty (opcjonalnie)", "Nazwa klienta z kontaktów zamiast samego numeru.",
                granted(ctx, Manifest.permission.READ_CONTACTS), false))
        }
    }
}

/** Przewodnik pierwszego uruchomienia (stanowy: logowanie, listy, zgody). */
@Composable
fun OnboardingScreen(vm: MainViewModel, startStep: Int, onFinish: () -> Unit) {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val scope = rememberCoroutineScope()
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val lists by vm.lists.collectAsStateWithLifecycle()
    val msg by vm.message.collectAsStateWithLifecycle()
    var step by rememberSaveable { androidx.compose.runtime.mutableIntStateOf(startStep) }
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
            } catch (e: ApiException) { vm.message("Błąd autoryzacji (${e.statusCode})") }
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
                vm.message(if (e.statusCode == 10) "Błąd konfiguracji (DEVELOPER_ERROR 10): pakiet i SHA-1 klienta OAuth." else "Błąd logowania (${e.statusCode})")
            } catch (e: Exception) { vm.message("Błąd logowania: ${e.message}") }
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { tick++ }
    val roleLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { tick++ }
    val perms = remember(tick, step) { Onboarding.permissions(ctx) }
    val request: (String) -> Unit = { id ->
        when (id) {
            "phone" -> permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_CALL_LOG, Manifest.permission.READ_PHONE_NUMBERS))
            "sim" -> permLauncher.launch(arrayOf(Manifest.permission.READ_PHONE_STATE, Manifest.permission.READ_PHONE_NUMBERS))
            "contacts" -> permLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
            "notif" -> if (Build.VERSION.SDK_INT >= 33) permLauncher.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS))
            "lockch" -> runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.lockNotificationSettingsIntent(ctx)) }
            "fsi" -> runCatching { ctx.startActivity(pl.motak.zamowienia.call.LockCall.fullScreenSettingsIntent(ctx)) }
            "overlay" -> runCatching { ctx.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))) }
            "battery" -> try {
                @Suppress("BatteryLife")
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
            } catch (e: Exception) { runCatching { ctx.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) } }
            "screening" -> ctx.getSystemService(RoleManager::class.java)?.let { roleLauncher.launch(it.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)) }
        }
    }
    val permsOnly = startStep == Onboarding.PERMISSIONS
    OnboardingContent(
        step = step, permsOnly = permsOnly, signedIn = p.signedIn, email = p.email,
        lists = lists.map { it.id to (it.title ?: it.id) }, selected = p.selectedLists, defaultList = p.defaultList,
        perms = perms, message = msg,
        onSignIn = signIn, onToggleList = { id, on -> vm.toggleList(id, on) }, onDefault = { vm.setDefaultList(it) },
        onRequest = request,
        onNext = { if (step >= Onboarding.PERMISSIONS) onFinish() else step++ },
        onBack = { if (step > startStep) step-- },
        onSkip = { if (step >= Onboarding.PERMISSIONS) onFinish() else step++ },
    )
}

/** Bezstanowa treść przewodnika (także do zrzutów ekranu). */
@Composable
fun OnboardingContent(
    step: Int, permsOnly: Boolean, signedIn: Boolean, email: String?,
    lists: List<Pair<String, String>>, selected: Set<String>, defaultList: String?,
    perms: List<Onboarding.Perm>, message: String? = null,
    onSignIn: () -> Unit, onToggleList: (String, Boolean) -> Unit, onDefault: (String) -> Unit,
    onRequest: (String) -> Unit, onNext: () -> Unit, onBack: () -> Unit, onSkip: () -> Unit,
) {
    val pal = LocalAppPalette.current
    androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().navigationBarsPadding()) {
        // postęp: 4 kreski (albo sam tytuł w trybie "tylko zgody")
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!permsOnly) {
                (0..3).forEach { i ->
                    Box(Modifier.weight(1f).height(5.dp).clip(RoundedCornerShape(3.dp))
                        .background(if (i <= step) pc(pal.accent) else pc(pal.glass)))
                    if (i < 3) Spacer(Modifier.width(6.dp))
                }
                Spacer(Modifier.width(12.dp))
                Text("${step + 1}/4", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text("Brakujące zgody", style = MaterialTheme.typography.labelLarge, color = pc(pal.accentText))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            when (step) {
                Onboarding.WELCOME -> WelcomeStep()
                Onboarding.SIGN_IN -> SignInStep(signedIn, email, onSignIn)
                Onboarding.LISTS -> ListsStep(signedIn, lists, selected, defaultList, onToggleList, onDefault)
                else -> PermsStep(perms, onRequest)
            }
            if (!message.isNullOrBlank()) Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 6.dp))
        }
        // przyciski
        val last = step >= Onboarding.PERMISSIONS
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val canSkip = step != Onboarding.WELCOME
            if (canSkip) BottomButton("Pomiń", false, Modifier.weight(1f), onSkip)
            val nextLabel = when {
                step == Onboarding.WELCOME -> "Zaczynamy"
                last -> "Gotowe"
                step == Onboarding.SIGN_IN && !signedIn -> "Dalej bez logowania"
                else -> "Dalej"
            }
            BottomButton(nextLabel, true, Modifier.weight(if (canSkip) 1.6f else 1f), onNext)
        }
    }
    }
}

@Composable
private fun BottomButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val pal = LocalAppPalette.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.height(54.dp).clip(shape).background(pc(if (primary) pal.accent else pal.glass))
            .border(1.dp, pc(if (primary) pal.accent else pal.glassBorder), shape).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (primary) pc(pal.onAccent) else MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun Hero(icon: ImageVector, iconColor: Color, title: String, text: String) {
    val pal = LocalAppPalette.current
    GlassPanel(Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(20.dp)) {
            Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(iconColor), contentAlignment = Alignment.Center) {
                Icon(icon, null, Modifier.size(30.dp), tint = if (iconColor == pc(pal.accent)) pc(pal.onAccent) else Color.White)
            }
            Spacer(Modifier.height(16.dp))
            Text(title, style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(6.dp))
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, color: Color, title: String, text: String) {
    GlassPanel(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            IconBubble(icon, color = color)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    val pal = LocalAppPalette.current
    Hero(ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_notification), pc(pal.accent), "Witaj w DrewList",
        "Zamówienia drewna zawsze pod ręką – także wtedy, gdy klient dzwoni. Kilka kroków i gotowe.")
    FeatureRow(Icons.AutoMirrored.Filled.List, SectionColors.Green, "Zamówienia z Google Tasks", "Listy zadań jako zakładki, synchronizacja w obie strony.")
    FeatureRow(Icons.Default.Phone, pc(pal.accent), "Kto dzwoni?", "Przy połączeniu panel z zamówieniami i historią klienta.")
    FeatureRow(ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_stats), SectionColors.Blue, "Statystyki i zarobek", "Metry przestrzenne i kwoty: dziś, tydzień, miesiąc, rok.")
}

@Composable
private fun SignInStep(signedIn: Boolean, email: String?, onSignIn: () -> Unit) {
    val pal = LocalAppPalette.current
    Hero(Icons.Default.AccountCircle, SectionColors.Blue, "Konto Google",
        "DrewList zapisuje zamówienia w Twoich listach Google Tasks. Potrzebny jest dostęp do zadań (Tasks) – nic więcej.")
    GlassPanel(Modifier.fillMaxWidth(), border = if (signedIn) pc(pal.okFg).copy(alpha = 0.5f) else null) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (signedIn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.CheckCircle, null, tint = pc(pal.okFg))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Połączono z Google Tasks", style = MaterialTheme.typography.titleSmall)
                        email?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            } else {
                BottomButton("Zaloguj przez Google", true, Modifier.fillMaxWidth(), onSignIn)
                Text("Możesz to zrobić później w Ustawieniach – bez logowania zamówienia zapisują się tylko w telefonie.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ListsStep(signedIn: Boolean, lists: List<Pair<String, String>>, selected: Set<String>, defaultList: String?,
                      onToggle: (String, Boolean) -> Unit, onDefault: (String) -> Unit) {
    val pal = LocalAppPalette.current
    Hero(Icons.AutoMirrored.Filled.List, SectionColors.Green, "Listy zadań",
        "Zaznacz listy z zamówieniami – każda będzie zakładką. ◉ = lista dla nowych zamówień.")
    when {
        !signedIn -> GlassPanel(Modifier.fillMaxWidth()) {
            Text("Zaloguj się w poprzednim kroku, aby wybrać listy.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        lists.isEmpty() -> GlassPanel(Modifier.fillMaxWidth()) {
            Text("Ładowanie list…", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> lists.forEach { (id, name) ->
            val on = id in selected
            GlassPanel(Modifier.fillMaxWidth(), border = if (on) pc(pal.accentBorder) else null, fill = if (on) pc(pal.accentSoft) else null,
                onClick = { onToggle(id, !on) }) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(on, { onToggle(id, it) }, colors = CheckboxDefaults.colors(checkedColor = pc(pal.accent), checkmarkColor = pc(pal.onAccent)))
                    Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
                    if (defaultList == id) Text("domyślna", style = MaterialTheme.typography.labelSmall, color = pc(pal.accentText))
                    RadioButton(defaultList == id, { onDefault(id) }, colors = RadioButtonDefaults.colors(selectedColor = pc(pal.accent)))
                }
            }
        }
    }
}

@Composable
private fun PermsStep(perms: List<Onboarding.Perm>, onRequest: (String) -> Unit) {
    val pal = LocalAppPalette.current
    val done = perms.count { it.ok }
    Hero(ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_shield), SectionColors.Green, "Zgody",
        "Dzięki nim DrewList rozpozna dzwoniącego klienta i pokaże jego zamówienia. Nadane: $done z ${perms.size}.")
    perms.forEach { pm ->
        val icon = when (pm.id) {
            "phone" -> Icons.Default.Phone
            "screening" -> ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_shield)
            "overlay" -> ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_palette)
            "notif" -> Icons.Default.Notifications
            "battery" -> ImageVector.vectorResource(pl.motak.zamowienia.R.drawable.ic_backup)
            else -> Icons.Default.Person
        }
        val color = when (pm.id) {
            "phone" -> pc(pal.accent); "screening" -> SectionColors.Green; "overlay" -> SectionColors.Purple
            "notif" -> SectionColors.Blue; "battery" -> SectionColors.Yellow; else -> SectionColors.Cyan
        }
        GlassPanel(Modifier.fillMaxWidth(), border = if (pm.ok) pc(pal.okFg).copy(alpha = 0.45f) else null) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                IconBubble(icon, color = color)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(pm.title, style = MaterialTheme.typography.titleSmall)
                    Text(pm.desc, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.width(8.dp))
                if (pm.ok) Box(Modifier.size(34.dp).clip(CircleShape).background(pc(pal.okBg)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Check, "Nadano", Modifier.size(20.dp), tint = pc(pal.okFg))
                } else {
                    val shape = RoundedCornerShape(12.dp)
                    Box(Modifier.height(38.dp).clip(shape).background(pc(pal.accent)).clickable { onRequest(pm.id) }.padding(horizontal = 14.dp),
                        contentAlignment = Alignment.Center) {
                        Text("Zezwól", style = MaterialTheme.typography.labelLarge, color = pc(pal.onAccent))
                    }
                }
            }
        }
    }
    if (perms.any { it.required && !it.ok }) Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Default.Warning, null, Modifier.size(16.dp), tint = pc(pal.payFg))
        Spacer(Modifier.width(6.dp))
        Text("Bez zgód panel przy połączeniu może się nie pokazać. Możesz je nadać później w Ustawieniach → Zgody.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
