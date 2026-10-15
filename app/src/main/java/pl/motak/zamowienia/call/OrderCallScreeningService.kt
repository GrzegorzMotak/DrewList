package pl.motak.zamowienia.call

import android.telecom.Call
import android.telecom.CallScreeningService

/**
 * Otrzymuje numer PRZED dzwonieniem telefonu (rola ROLE_CALL_SCREENING).
 * Nigdy nie blokuje połączeń – zawsze odpowiada "zezwól".
 * Uwaga: numery z kontaktów są przekazywane tylko gdy aplikacja ma READ_CONTACTS.
 */
class OrderCallScreeningService : CallScreeningService() {
    override fun onScreenCall(callDetails: Call.Details) {
        // natychmiast zezwól na połączenie (domyślny CallResponse = nie blokuj, nie wyciszaj)
        respondToCall(callDetails, CallResponse.Builder().build())
        if (callDetails.callDirection != Call.Details.DIRECTION_INCOMING) return
        if (pl.motak.zamowienia.data.Prefs(this).paused) return
        val number = callDetails.handle?.schemeSpecificPart
        CallHandler.onIncoming(applicationContext, number, "screening", SimSupport.fromScreening(applicationContext, callDetails))
    }
}
