package pl.motak.zamowienia.call

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.motak.zamowienia.MainActivity
import pl.motak.zamowienia.data.AppDatabase
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.Reminders
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/**
 * Powiadomienia o terminach samochodów (kanał „Przypomnienia”): w dniach z ustawień (domyślnie 30, 14, 7, 1 i w dniu terminu) około 8:00.
 * Jeden alarm AlarmManager na najbliższą chwilę (setAndAllowWhileIdle – bez uprawnienia do dokładnych alarmów, może się spóźnić o kilka minut);
 * po odpaleniu, przy starcie aplikacji, po restarcie telefonu i po zmianie danych harmonogram jest przeliczany od nowa.
 */
object ReminderScheduler {
    const val CHANNEL = "reminders"
    private const val ACTION = "pl.motak.zamowienia.REMINDERS"
    private const val REQ = 7001

    fun createChannel(ctx: Context) {
        ctx.getSystemService(android.app.NotificationManager::class.java).createNotificationChannel(
            android.app.NotificationChannel(CHANNEL, "Przypomnienia", android.app.NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Terminy przeglądów, tachografu i OC samochodów"
            })
    }

    /** Wysyła dzisiejsze (jeszcze niewysłane) powiadomienia, jeśli jest po 8:00, i ustawia następny alarm. Bezpieczne do wielokrotnego wywołania. */
    fun run(ctx: Context) {
        val app = ctx.applicationContext
        if (Prefs(app).paused) return
        CoroutineScope(Dispatchers.IO).launch {
            runCatching {
                val prefs = Prefs(app)
                val items = Reminders.items(AppDatabase.get(app).vehicles().all())
                val leads = Reminders.parseLeads(prefs.reminderLeads)
                val now = LocalDateTime.now()
                if (!now.toLocalTime().isBefore(Reminders.NOTIFY_TIME)) {
                    val sent = prefs.sentReminders.toMutableSet()
                    Reminders.dueToday(items, leads, now.toLocalDate()).forEach { (i, d) ->
                        if (sent.add(Reminders.sentKey(i, d))) notify(app, i, d)
                    }
                    // sprzątanie: klucze starszych terminów
                    prefs.sentReminders = sent.filter { k -> Reminders.parseDate(k.split('|').getOrNull(2))?.isAfter(LocalDate.now().minusDays(2)) == true }.toSet()
                }
                schedule(app, Reminders.nextTrigger(items, leads, now))
            }
        }
    }

    /** v1.61: „Wyłącz aplikację” – bez alarmów. */
    fun cancelAll(ctx: Context) { runCatching { ctx.getSystemService(android.app.AlarmManager::class.java).cancel(pending(ctx)) } }

    private fun pending(ctx: Context): PendingIntent =
        PendingIntent.getBroadcast(ctx, REQ, Intent(ctx, ReminderReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(ctx: Context, at: LocalDateTime?) {
        val am = ctx.getSystemService(AlarmManager::class.java)
        val pi = pending(ctx)
        if (at == null) { am.cancel(pi); return }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), pi)
    }

    private fun notify(ctx: Context, i: Reminders.Item, days: Long) {
        val nmc = NotificationManagerCompat.from(ctx)
        if (!nmc.areNotificationsEnabled()) return
        createChannel(ctx)
        val open = PendingIntent.getActivity(ctx, i.key.hashCode(), MainActivity.vehiclesIntent(ctx), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(pl.motak.zamowienia.R.drawable.ic_notification)
            .setContentTitle("${i.kind.label}: ${Reminders.relative(days)}")
            .setContentText("${i.title} • termin ${i.date}")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${i.title}\n${i.kind.label}: ${i.date} (${Reminders.relative(days)})"))
            .setContentIntent(open).setAutoCancel(true).setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        runCatching { nmc.notify(i.key.hashCode(), n) }
    }
}

/** Alarm przypomnienia, start systemu i aktualizacja aplikacji → przelicz harmonogram. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { ReminderScheduler.run(context) }
}
