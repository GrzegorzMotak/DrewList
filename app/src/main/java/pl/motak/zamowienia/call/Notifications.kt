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
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.PhoneUtils

object Notifications {
    const val CHANNEL_CALLS = "calls_v2"
    /** v1.59: ciche powiadomienie (bez wyskakiwania) – gdy pokazany jest pasek przy pływającej ikonce. */
    const val CHANNEL_CALLS_QUIET = "calls_quiet"
    private const val OLD_CHANNELS = "calls,calls_lock"
    private const val ID_CALL = 1001
    private const val ID_LOCK = 1002
    /** Kanał dla ekranu blokady: wysoka ważność, treść publiczna, bez dźwięku (dzwoni telefon). */
    const val CHANNEL_LOCK = "calls_lock_v2"

    /**
     * Kanały powiadomień są niezmienne po utworzeniu (ustawienia z pierwszej instalacji / zmiany użytkownika zostają),
     * dlatego v1.40 tworzy NOWE kanały (_v2) i usuwa stare – stary „calls_lock” mógł być wyciszony lub ukryty na ekranie blokady.
     */
    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        OLD_CHANNELS.split(',').forEach { runCatching { nm.deleteNotificationChannel(it) } }
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS, context.getString(pl.motak.zamowienia.R.string.app_name) + ": informacje o dzwoniących", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Zamówienia klienta przy połączeniu przychodzącym"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_CALLS_QUIET, "Dzwoniący klient (cicho, przy pływającej ikonce)", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Informacja o dzwoniącym bez wyskakującego paska – gdy widoczny jest pasek przy pływającej ikonce"
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_LOCK, "Dzwoniący klient (ekran blokady)", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Klient, zamówienie i adres na ekranie blokady podczas połączenia"
                lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
                // bez dźwięku (dzwoni telefon), ale z krótką wibracją: kanał „cichy” bywa ukrywany na ekranie blokady (One UI: „ukryj ciche powiadomienia”)
                setSound(null, null)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 60)
                setShowBadge(false)
                setBypassDnd(false)
            }
        )
    }

    /** Stan kanału ekranu blokady (null = brak kanału). */
    fun lockChannel(context: Context): NotificationChannel? =
        context.getSystemService(NotificationManager::class.java).getNotificationChannel(CHANNEL_LOCK)

    /** Dlaczego powiadomienie na ekranie blokady się nie pokaże (null = nic nie stoi na przeszkodzie). */
    fun blockReason(context: Context): String? {
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled()) return "powiadomienia aplikacji są wyłączone"
        val ch = lockChannel(context) ?: return "brak kanału powiadomień"
        return LockDiag.channelProblem(ch.importance, ch.lockscreenVisibility)
    }

    /** Fallback, gdy brak zgody na wyświetlanie nad innymi aplikacjami. */
    fun showCallInfo(context: Context, number: String, orders: List<Order>, afterCall: Boolean, name: String? = null, quiet: Boolean = false) {
        val nmc = NotificationManagerCompat.from(context)
        if (!nmc.areNotificationsEnabled()) return
        val pretty = name ?: PhoneUtils.pretty(number)
        val bl = pl.motak.zamowienia.data.Blacklist.get(context, number)
        val title = (if (bl != null) "⚠ " else "") + (if (afterCall) "Po rozmowie: " else "Dzwoni: ") + pretty +
            if (orders.isNotEmpty()) " • " + pl.motak.zamowienia.data.ClientHistory.plural(orders.size, "zamówienie", "zamówienia", "zamówień") else ""
        val text = (if (bl != null) pl.motak.zamowienia.data.Blacklist.label(bl) + "\n" else "") + (if (orders.isEmpty()) "Brak zamówień – dotknij, aby dodać nowe"
        else orders.joinToString("\n") { Format.summary(it) + (if (!it.isCompleted && !it.isCancelled) "\n   " + Format.dueStatus(it.due).first else "") + if (it.notes.isNotBlank()) "\n   " + it.notes.replace("\n", " ").take(80) else "" })

        val open = PendingIntent.getActivity(
            context, 1,
            MainActivity.intent(context, number, newOrder = orders.none { !it.isCompleted && !it.isCancelled }),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val add = PendingIntent.getActivity(
            context, 2,
            MainActivity.intent(context, number, newOrder = true),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        if (quiet) createChannels(context)
        val n = NotificationCompat.Builder(context, if (quiet) CHANNEL_CALLS_QUIET else CHANNEL_CALLS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text.lineSequence().first())
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setPriority(if (quiet) NotificationCompat.PRIORITY_LOW else NotificationCompat.PRIORITY_HIGH)
            .setSilent(quiet)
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

    /** Treść powiadomienia na ekran blokady (także do testów/zrzutów). */
    data class LockContent(val title: String, val line1: String, val line2: String?, val phone: String?, val address: String?)

    fun lockContent(number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?, name: String?, afterCall: Boolean,
                    blacklist: pl.motak.zamowienia.data.BlacklistEntry? = null): LockContent {
        val who = name ?: PhoneUtils.pretty(number)
        val o = LockCall.mainOrder(orders)
        val title = (if (blacklist != null) "⚠ " else "") + (if (afterCall) "Po rozmowie: " else "Dzwoni: ") + who
        val address = o?.let { pl.motak.zamowienia.data.NotesFields.address(it.notes) }
        val line1 = (if (blacklist != null) pl.motak.zamowienia.data.Blacklist.label(blacklist) + " • " else "") + when {
            o != null -> {
                val mp = pl.motak.zamowienia.data.Stats.mp(o.title)
                o.title.ifBlank { "(bez tytułu)" } +
                    Format.notesPreview(o.notes).replace('\n', ' ').take(90).let { if (it.isNotBlank()) "  $it" else "" } +
                    (if (mp > 0 && !o.title.contains("mp")) " • " + pl.motak.zamowienia.data.Stats.fmtMp(mp) else "") +
                    (if (o.isCompleted) " • zrealizowane" else "") +
                    (if (orders.size > 1) "  (+${orders.size - 1})" else "")
            }
            history != null && !history.isEmpty -> history.summary()
            else -> "Brak zamówień"
        }
        return LockContent(title, line1, address, o?.phones?.trim(',')?.split(',')?.firstOrNull { it.isNotBlank() } ?: number, address)
    }

    /** Ekran blokady: kategoria „połączenie”, widoczność publiczna, akcje Zadzwoń / Nawiguj / Otwórz. */
    fun showLockCall(context: Context, number: String, orders: List<Order>, history: pl.motak.zamowienia.data.ClientHistory?,
                     name: String?, afterCall: Boolean, fullScreen: Boolean, test: Boolean = false) {
        val nmc = NotificationManagerCompat.from(context)
        blockReason(context)?.let { r ->
            pl.motak.zamowienia.diag.DiagLog.warn("lockscreen", "Powiadomienie na ekranie blokady zablokowane: $r")
            // kanał wyciszony przez użytkownika – nadal próbujemy (system zdecyduje), ale gdy wyłączone całkiem, nie ma po co
            if (!nmc.areNotificationsEnabled()) return
        }
        var c = lockContent(number, orders, history, name, afterCall, pl.motak.zamowienia.data.Blacklist.get(context, number))
        if (test) c = c.copy(line1 = "TEST: 5mp 25cm drobno rąbane • 2 dni temu", line2 = "ul. Testowa 1, Bielsko-Biała")
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val open = PendingIntent.getActivity(context, 11, MainActivity.intent(context, number, newOrder = orders.none { !it.isCompleted && !it.isCancelled }), flags)
        val card = PendingIntent.getActivity(context, 14, LockCallActivity.intent(context, number), flags)
        val dial = PendingIntent.getActivity(context, 12,
            Intent(Intent.ACTION_DIAL, android.net.Uri.parse("tel:" + android.net.Uri.encode(PhoneUtils.toE164(c.phone) ?: c.phone))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        val nav = c.address?.let {
            PendingIntent.getActivity(context, 13,
                Intent(Intent.ACTION_VIEW, android.net.Uri.parse("google.navigation:q=" + android.net.Uri.encode(it))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags)
        }
        val big = listOfNotNull(c.line1, c.line2?.let { "📍 $it" }).joinToString("\n")
        val b = NotificationCompat.Builder(context, CHANNEL_LOCK)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(c.title)
            .setContentText(c.line1 + (c.line2?.let { " • $it" } ?: ""))
            .setStyle(NotificationCompat.BigTextStyle().bigText(big))
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setColor(pl.motak.zamowienia.ui.AppPalettes.get(pl.motak.zamowienia.data.Prefs(context).colorStyle, true).accent.toInt())
            .setOnlyAlertOnce(true)
            .setShowWhen(true).setWhen(System.currentTimeMillis())
            .setAutoCancel(true)
            .setOngoing(!afterCall)
            .setTimeoutAfter(if (afterCall) 10 * 60 * 1000L else 5 * 60 * 1000L)
            .setContentIntent(if (afterCall) open else card)
            .addAction(0, "Zadzwoń", dial)
        if (nav != null) b.addAction(0, "Nawiguj", nav) else b.addAction(0, "Otwórz", open)
        // gwiazdka głównego zamówienia – bez odblokowywania (maks. 3 przyciski w powiadomieniu)
        LockCall.mainOrder(orders)?.let { mo ->
            val star = PendingIntent.getBroadcast(context, 15,
                Intent(context, StarReceiver::class.java).putExtra(StarReceiver.EXTRA_ID, mo.localId).putExtra(StarReceiver.EXTRA_NUMBER, number), flags)
            b.addAction(0, if (mo.starred) "★ Gwiazdka" else "☆ Gwiazdka", star)
        }
        if (fullScreen) b.setFullScreenIntent(card, true)
        try {
            nmc.notify(ID_LOCK, b.build())
            pl.motak.zamowienia.diag.DiagLog.info("lockscreen", "Wysłano powiadomienie na ekran blokady (pełny ekran: $fullScreen)")
        } catch (e: SecurityException) {
            pl.motak.zamowienia.diag.DiagLog.warn("lockscreen", "Brak zgody na powiadomienia", e)
        }
    }

    fun cancelLockCall(context: Context) = NotificationManagerCompat.from(context).cancel(ID_LOCK)

    fun cancelCallInfo(context: Context) = NotificationManagerCompat.from(context).cancel(ID_CALL)
}
