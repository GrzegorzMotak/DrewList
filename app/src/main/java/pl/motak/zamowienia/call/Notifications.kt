package pl.motak.zamowienia.call

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.R
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils

object Notifications {
    const val CHANNEL_CALLS = "calls"
    private const val ID_CALL = 1001

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS, context.getString(pl.motak.zamowienia.R.string.app_name) + ": informacje o dzwoniących", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Zamówienia klienta przy połączeniu przychodzącym"
            }
        )
    }

    /** Fallback, gdy brak zgody na wyświetlanie nad innymi aplikacjami. */
    fun showCallInfo(context: Context, number: String, orders: List<Order>, afterCall: Boolean, name: String? = null) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        val pretty = name ?: PhoneUtils.pretty(number)
        val title = (if (afterCall) "Po rozmowie: " else "Dzwoni: ") + pretty +
            if (orders.isNotEmpty()) " • " + pl.motak.zamowienia.data.ClientHistory.plural(orders.size, "zamówienie", "zamówienia", "zamówień") else ""
        val text = if (orders.isEmpty()) "Brak zamówień – dotknij, aby dodać nowe"
        else orders.joinToString("\n") { Format.summary(it) + if (it.notes.isNotBlank()) "\n   " + it.notes.replace("\n", " ").take(80) else "" }

        val open = PendingIntent.getActivity(
            context, 1,
            MainActivity.intent(context, number, newOrder = orders.isEmpty()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val add = PendingIntent.getActivity(
            context, 2,
            MainActivity.intent(context, number, newOrder = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(context, CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setColor(pl.motak.zamowienia.ui.AppPalettes.get(pl.motak.zamowienia.data.Prefs(context).colorStyle, true).accent.toInt())
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .setContentIntent(open)
            .addAction(0, "Dodaj zamówienie", add)
            .build()
        try { nmc.notify(ID_CALL, n) } catch (_: SecurityException) { }
    }

    fun cancelCallInfo(context: Context) = NotificationManagerCompat.from(context).cancel(ID_CALL)
}
