package pl.motak.zamowienia.call

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.telephony.TelephonyManager

/**
 * Fallback + wykrywanie końca rozmowy. Wymaga READ_PHONE_STATE;
 * numer (EXTRA_INCOMING_NUMBER) jest dostępny tylko z READ_CALL_LOG.
 */
class PhoneStateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
        if (pl.motak.zamowienia.data.Prefs(context).paused) return // v1.61: aplikacja wyłączona
        when (intent.getStringExtra(TelephonyManager.EXTRA_STATE)) {
            TelephonyManager.EXTRA_STATE_RINGING -> {
                @Suppress("DEPRECATION")
                val number = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
                if (!number.isNullOrBlank()) CallHandler.onIncoming(context, number, "phone_state", SimSupport.fromPhoneState(intent))
            }
            TelephonyManager.EXTRA_STATE_OFFHOOK -> CallHandler.onAnswered(context)
            TelephonyManager.EXTRA_STATE_IDLE -> CallHandler.onCallEnded(context)
        }
    }
}
