package pl.motak.zamowienia

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import pl.motak.zamowienia.ui.AppRoot
import pl.motak.zamowienia.ui.MainViewModel

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIntent(intent)
        setContent { AppRoot(vm) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val editId = intent?.getLongExtra(EXTRA_EDIT_ID, 0L) ?: 0L
        if (editId != 0L) {
            vm.screen.value = pl.motak.zamowienia.ui.Screen.Edit(editId)
            intent?.removeExtra(EXTRA_EDIT_ID)
            return
        }
        val phone = intent?.getStringExtra(EXTRA_PHONE) ?: return
        vm.openFromCall(phone, intent.getBooleanExtra(EXTRA_NEW, false))
        intent.removeExtra(EXTRA_PHONE)
    }

    companion object {
        const val EXTRA_PHONE = "phone"
        const val EXTRA_NEW = "new_order"
        const val EXTRA_EDIT_ID = "edit_id"

        /** Otwiera edycję konkretnego zamówienia (z nakładki połączenia). */
        fun editIntent(context: Context, localId: Long) =
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_EDIT_ID, localId)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }

        fun intent(context: Context, phone: String, newOrder: Boolean) =
            Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_PHONE, phone)
                putExtra(EXTRA_NEW, newOrder)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
    }
}
