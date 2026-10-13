package pl.motak.zamowienia.data

/** Wybór karty z nasłuchu stanów kart (czysta – testowana). 1 = TelephonyManager.CALL_STATE_RINGING. */
object SimRing {
    const val RINGING = 1
    /** Karta, która dzwoni – tylko gdy dokładnie jedna (dwie naraz = niejednoznaczne → null). */
    fun pick(states: Map<Int, Int>, @Suppress("UNUSED_PARAMETER") total: Int = states.size): Int? =
        states.filterValues { it == RINGING }.keys.singleOrNull()

    /** Co zrobić po próbie ustalenia karty: pokaż / pomiń. [showUnknown] – ustawienie „Karta nieustalona”. */
    fun show(decision: SimFilter.Decision, showUnknown: Boolean): Boolean = when (decision) {
        SimFilter.Decision.ALLOW -> true
        SimFilter.Decision.BLOCK -> false
        SimFilter.Decision.UNKNOWN -> showUnknown
    }
}
