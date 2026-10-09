package pl.motak.zamowienia.call

import android.content.Context
import android.content.Intent
import android.telecom.Call
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimLite

/** Ustalanie karty SIM połączenia przychodzącego i lista kart telefonu. */
object SimSupport {
    fun active(ctx: Context): List<SubscriptionInfo> = SmsSender.sims(ctx)

    fun hasPermission(ctx: Context) = androidx.core.content.ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.READ_PHONE_STATE) == android.content.pm.PackageManager.PERMISSION_GRANTED

    /** Liczba modemów (gniazd) telefonu – awaryjna informacja, gdy lista kart jest krótsza (np. nieaktywny eSIM). 0 = nieznana. */
    fun modemCount(ctx: Context): Int = runCatching {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return 0
        if (android.os.Build.VERSION.SDK_INT >= 30) tm.activeModemCount else @Suppress("DEPRECATION") tm.phoneCount
    }.getOrDefault(0)

    fun lite(ctx: Context): List<SimLite> = active(ctx).map { SimLite(it.subscriptionId, it.simSlotIndex, runCatching { it.iccId }.getOrNull(), label(it)) }

    @Suppress("DEPRECATION")
    fun label(i: SubscriptionInfo): String =
        "SIM ${i.simSlotIndex + 1}: ${i.displayName}" + (i.number?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: "")

    /** Karta z rozgłoszenia PHONE_STATE (różne ROM-y używają różnych nazw dodatków). */
    fun fromPhoneState(intent: Intent): Pair<Int?, Int?> {
        fun first(vararg k: String): Int? = k.firstNotNullOfOrNull { n -> intent.getIntExtra(n, -1).takeIf { it >= 0 } }
        val sub = first("android.telephony.extra.SUBSCRIPTION_INDEX", "subscription", "android.telephony.extra.SUBSCRIPTION_ID")
        val slot = first("android.telephony.extra.SLOT_INDEX", "slot", "phone")
        return sub to slot
    }

    /** Karta z CallScreeningService: phoneAccountHandle → subscriptionId (Android 10+). null gdy nieustalone. */
    fun fromScreening(ctx: Context, d: Call.Details): Pair<Int?, Int?> = runCatching {
        val h = d.accountHandle ?: return@runCatching null to null
        val tm = ctx.getSystemService(TelephonyManager::class.java).createForPhoneAccountHandle(h)
        val sub = tm?.subscriptionId?.takeIf { it >= 0 }
        sub to null
    }.getOrDefault(null to null)

    /** Czy połączenie na danej karcie ma być obsłużone wg ustawienia „Karta SIM dla aplikacji”. */
    fun allowed(ctx: Context, subId: Int?, slot: Int?): Boolean {
        val sel = Prefs(ctx).simFilter
        if (sel.isEmpty()) return true
        // brak slotu, ale jest subId → uzupełnij slot z listy kart (dla dopasowania awaryjnego)
        val s = slot ?: subId?.let { id -> lite(ctx).firstOrNull { it.subId == id }?.slot }
        return SimFilter.allows(sel, subId, s)
    }
}
