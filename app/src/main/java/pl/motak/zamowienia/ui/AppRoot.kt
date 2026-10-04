package pl.motak.zamowienia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
    ZamowieniaTheme(dark = dark, style = p.colorStyle) {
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
            }
        }
    }
}
