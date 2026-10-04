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
    ZamowieniaTheme {
        val screen by vm.screen.collectAsStateWithLifecycle()
        BackHandler(enabled = screen != Screen.List) { vm.screen.value = Screen.List }
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "screen"
        ) { s ->
            when (s) {
                Screen.List -> OrderListScreen(vm)
                is Screen.Edit -> EditOrderScreen(vm, s.id, s.phone)
                Screen.Settings -> SettingsScreen(vm)
                Screen.Stats -> StatsScreen(vm)
            }
        }
    }
}
