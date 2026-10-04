package pl.motak.zamowienia.ui

import androidx.activity.compose.BackHandler
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle

private val colors = lightColorScheme(
    primary = Color(0xFF5D4037),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD7CCC8),
    secondary = Color(0xFF8D6E63),
    tertiary = Color(0xFF2E7D32),
)

@Composable
fun AppRoot(vm: MainViewModel) {
    MaterialTheme(colorScheme = colors) {
        val screen by vm.screen.collectAsStateWithLifecycle()
        BackHandler(enabled = screen != Screen.List) { vm.screen.value = Screen.List }
        when (val s = screen) {
            Screen.List -> OrderListScreen(vm)
            is Screen.Edit -> EditOrderScreen(vm, s.id, s.phone)
            Screen.Settings -> SettingsScreen(vm)
        }
    }
}
