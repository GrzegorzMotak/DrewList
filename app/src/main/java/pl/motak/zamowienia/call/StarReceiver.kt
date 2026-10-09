package pl.motak.zamowienia.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.motak.zamowienia.data.ClientHistoryRepo
import pl.motak.zamowienia.data.OrderRepository

/** Akcja „Gwiazdka” z powiadomienia na ekranie blokady: przełącza gwiazdkę zamówienia bez odblokowywania (zapis + synchronizacja). */
class StarReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(EXTRA_ID, 0L)
        val number = intent.getStringExtra(EXTRA_NUMBER) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val app = context.applicationContext
                val repo = OrderRepository(app)
                repo.get(id)?.let { repo.setStarred(it, !it.starred) }
                val orders = repo.findByPhone(number)
                val history = ClientHistoryRepo(app).forPhone(number)
                Notifications.showLockCall(app, number, orders, history, CallOverlay.contactNameCached(number),
                    afterCall = !CallHandler.isSessionActive(number), fullScreen = false)
            } finally { pending.finish() }
        }
    }

    companion object {
        const val EXTRA_ID = "order_id"
        const val EXTRA_NUMBER = "number"
    }
}
