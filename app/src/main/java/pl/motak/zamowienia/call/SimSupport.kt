package pl.motak.zamowienia.call

import android.content.Context
import android.content.Intent
import android.annotation.SuppressLint
import android.os.Build
import android.telecom.Call
import android.telecom.PhoneAccountHandle
import android.telecom.TelecomManager
import android.telephony.SubscriptionInfo
import android.telephony.TelephonyManager
import pl.motak.zamowienia.data.Prefs
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimHit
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

    /** Karty z przypisanym identyfikatorem konta Telecom (do dopasowania PHONE_ACCOUNT_ID i połączeń z CallScreening). */
    fun lite(ctx: Context): List<SimLite> {
        val acc = accountIds(ctx)
        return active(ctx).map { SimLite(it.subscriptionId, it.simSlotIndex, runCatching { it.iccId }.getOrNull()?.takeIf { x -> x.isNotBlank() }, label(it), acc[it.subscriptionId]) }
    }

    /** subId → PhoneAccountHandle.id (Samsung: ICCID; ten sam identyfikator co PHONE_ACCOUNT_ID w dzienniku połączeń). */
    @SuppressLint("MissingPermission")
    fun accountIds(ctx: Context): Map<Int, String> {
        if (!hasPermission(ctx)) return emptyMap()
        val tc = ctx.getSystemService(TelecomManager::class.java) ?: return emptyMap()
        val handles = runCatching { tc.callCapablePhoneAccounts.orEmpty() }.getOrDefault(emptyList())
        val out = HashMap<Int, String>()
        handles.forEach { h -> subIdOf(ctx, h)?.let { out[it] = h.id } }
        return out
    }

    @SuppressLint("MissingPermission")
    fun subIdOf(ctx: Context, h: PhoneAccountHandle): Int? = runCatching {
        val tm = ctx.getSystemService(TelephonyManager::class.java) ?: return@runCatching null
        val id = if (Build.VERSION.SDK_INT >= 30) tm.getSubscriptionId(h) else tm.createForPhoneAccountHandle(h)?.subscriptionId
        id?.takeIf { it >= 0 && it != Int.MAX_VALUE }
    }.getOrNull()

    @Suppress("DEPRECATION")
    fun label(i: SubscriptionInfo): String =
        "SIM ${i.simSlotIndex + 1}: ${i.displayName}" + (i.number?.takeIf { it.isNotBlank() }?.let { " • $it" } ?: "")

    private fun intOf(v: Any?): Int? = when (v) {
        is Int -> v; is Long -> v.toInt(); is Short -> v.toInt(); is Byte -> v.toInt()
        is String -> v.trim().toIntOrNull()
        else -> null
    }?.takeIf { it >= 0 && it != Int.MAX_VALUE }

    /**
     * Karta z rozgłoszenia PHONE_STATE. Różne ROM-y (Samsung One UI) używają różnych nazw dodatków i typów
     * (Int/Long/String) – czytamy wszystkie znane. Wcześniej czytano tylko Int, więc Long/String dawały „nieznane”.
     */
    @Suppress("DEPRECATION")
    fun fromPhoneState(intent: Intent): SimHit {
        val ex = intent.extras ?: return SimHit(source = "phone_state")
        fun first(vararg k: String): Int? = k.firstNotNullOfOrNull { n -> if (ex.containsKey(n)) intOf(ex.get(n)) else null }
        val sub = first("android.telephony.extra.SUBSCRIPTION_INDEX", "android.telephony.extra.SUBSCRIPTION_ID", "subscription",
            "subscription_id", "sub_id", "subId", "subscriptionId")
        val slot = first("android.telephony.extra.SLOT_INDEX", "slot", "simSlot", "sim_slot", "slot_id", "slotId", "simId", "phone", "phoneId")
        val acc = (ex.get("android.telecom.extra.PHONE_ACCOUNT_HANDLE") as? PhoneAccountHandle)?.id
        return SimHit(sub, slot, acc, "phone_state")
    }

    /** Karta z CallScreeningService: PhoneAccountHandle → subId (API 30+: getSubscriptionId) + id konta jako zapas. */
    fun fromScreening(ctx: Context, d: Call.Details): SimHit {
        val h = d.accountHandle ?: return SimHit(source = "screening")
        return SimHit(subIdOf(ctx, h), null, h.id, "screening")
    }

    /** Decyzja filtra dla połączenia (lista kart pobierana na bieżąco). */
    fun decide(ctx: Context, hit: SimHit): SimFilter.Decision {
        val sel = Prefs(ctx).simFilter
        if (sel.isEmpty()) return SimFilter.Decision.ALLOW
        return SimFilter.decide(sel, lite(ctx), hit)
    }

    /** Zapis diagnostyki „Ostatnie połączenie” (Ustawienia > Połączenia). */
    fun recordLast(ctx: Context, hit: SimHit, decision: SimFilter.Decision) {
        val t = java.time.LocalTime.now().withNano(0)
        val raw = "surowe: sub=${hit.subId ?: "-"} slot=${hit.slot ?: "-"} konto=${hit.accountId?.takeLast(6) ?: "-"}"
        Prefs(ctx).lastSimDiag = "$t – " + SimFilter.describe(lite(ctx), hit, decision) + " [$raw]"
    }
}
