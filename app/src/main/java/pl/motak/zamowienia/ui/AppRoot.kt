package pl.motak.zamowienia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AppRoot(vm: MainViewModel) {
    val p by vm.prefsState.collectAsStateWithLifecycle()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val dark = when (p.theme) {
        pl.motak.zamowienia.data.Prefs.THEME_LIGHT -> false
        pl.motak.zamowienia.data.Prefs.THEME_DARK -> true
        else -> systemDark
    }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // przewodnik pierwszego uruchomienia (albo tylko brakujące zgody dla zalogowanych)
    var onboarding by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(Onboarding.startStep(ctx, vm.prefs) ?: -1) }
    ZamowieniaTheme(dark = dark, style = p.colorStyle) {
        if (onboarding >= 0) {
            OnboardingScreen(vm, onboarding) { vm.prefs.onboardingDone = true; onboarding = -1; vm.screen.value = Screen.List }
            return@ZamowieniaTheme
        }
        val screen by vm.screen.collectAsStateWithLifecycle()
        BackHandler(enabled = screen != Screen.List) {
            vm.screen.value = if (screen is Screen.Edit) vm.editReturn else Screen.List
        }
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen"
        ) { s ->
            when (s) {
                Screen.List -> OrderListScreen(vm)
                is Screen.Edit -> EditOrderScreen(vm, s.id, s.phone, s.listId)
                Screen.Settings -> SettingsScreen(vm)
                Screen.Stats -> StatsScreen(vm)
                is Screen.Done -> DoneScreen(vm, s.listId)
                Screen.Unpaid -> UnpaidScreen(vm)
                Screen.Settlement -> SettlementScreen(vm)
                Screen.Calls -> CallsScreen(vm)
                Screen.Vehicles -> VehiclesScreen(vm)
                Screen.Calendar -> CalendarScreen(vm)
                Screen.Blacklist -> BlacklistScreen(vm)
            }
        }
    }
}
