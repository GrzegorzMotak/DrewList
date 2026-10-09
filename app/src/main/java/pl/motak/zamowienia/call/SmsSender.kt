package pl.motak.zamowienia.call

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.telephony.SmsManager
import android.telephony.SubscriptionInfo
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat

/** Wysyłka SMS z wyborem karty SIM (przy 2 SIM). */
object SmsSender {
    fun canSend(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    fun sims(ctx: Context): List<SubscriptionInfo> {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) != PackageManager.PERMISSION_GRANTED) return emptyList()
        val sm = ctx.getSystemService(SubscriptionManager::class.java) ?: return emptyList()
        val active = runCatching { sm.activeSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        // lista „dostępnych” (m.in. eSIM, gdy aplikacja ma uprawnienia operatora) – dołączana bez duplikatów
        val accessible = runCatching { sm.accessibleSubscriptionInfoList.orEmpty() }.getOrDefault(emptyList())
        return (active + accessible.filter { a -> active.none { it.subscriptionId == a.subscriptionId } }).sortedBy { it.simSlotIndex }
    }

    fun simLabel(i: SubscriptionInfo) = "SIM ${i.simSlotIndex + 1}: ${i.displayName}"

    /** @return null gdy wysłano do systemu, albo komunikat błędu. */
    @Suppress("DEPRECATION")
    fun send(ctx: Context, number: String, text: String, subId: Int = -1): String? = runCatching {
        val sm: SmsManager = when {
            subId >= 0 && Build.VERSION.SDK_INT >= 31 -> ctx.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
            subId >= 0 -> SmsManager.getSmsManagerForSubscriptionId(subId)
            else -> if (Build.VERSION.SDK_INT >= 31) ctx.getSystemService(SmsManager::class.java) else SmsManager.getDefault()
        }
        val parts = sm.divideMessage(text)
        if (parts.size > 1) sm.sendMultipartTextMessage(number, null, parts, null, null) else sm.sendTextMessage(number, null, text, null, null)
        null
    }.getOrElse { it.message ?: "Nie udało się wysłać SMS" }
}
