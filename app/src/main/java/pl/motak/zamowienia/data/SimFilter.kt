package pl.motak.zamowienia.data

/** Karta SIM telefonu (uproszczona, do logiki filtra). */
data class SimLite(val subId: Int, val slot: Int, val iccId: String? = null, val label: String = "")

/**
 * Filtr kart SIM dla funkcji połączeń przychodzących. Zaznaczenie puste = „Wszystkie” (domyślnie).
 * Gdy karty nie da się ustalić – zachowanie jak dotąd (pokazuj).
 */
object SimFilter {
    /** Zaznaczona karta zapisana jako „subId:slot”. */
    data class Key(val subId: Int, val slot: Int)

    fun encode(sims: Collection<SimLite>): Set<String> = sims.map { "${it.subId}:${it.slot}" }.toSet()
    fun parse(set: Set<String>): List<Key> = set.mapNotNull { s ->
        val p = s.split(':'); val a = p.getOrNull(0)?.toIntOrNull(); val b = p.getOrNull(1)?.toIntOrNull()
        if (a != null && b != null) Key(a, b) else null
    }

    /**
     * Czy połączenie na karcie ([subId], [slot]; null/−1 = nieznane) ma być obsłużone.
     * Dopasowanie: najpierw po subscriptionId, jeśli go brak – po numerze gniazda.
     */
    fun allows(selected: Set<String>, subId: Int?, slot: Int?): Boolean {
        val keys = parse(selected)
        if (keys.isEmpty()) return true
        val sid = subId?.takeIf { it >= 0 }
        val sl = slot?.takeIf { it >= 0 }
        if (sid == null && sl == null) return true
        return keys.any { k -> if (sid != null) k.subId == sid else k.slot == sl }
    }

    /** Zmiana zaznaczenia jednej karty; zaznaczenie wszystkich albo żadnej = „Wszystkie” (pusty zbiór). */
    fun toggle(selected: Set<String>, sim: SimLite, all: List<SimLite>): Set<String> {
        val cur = if (selected.isEmpty()) encode(all).toMutableSet() else selected.toMutableSet()
        val key = encode(listOf(sim)).first()
        if (!cur.remove(key)) cur.add(key)
        return if (cur.isEmpty() || cur.size >= all.size) emptySet() else cur
    }

    fun isChecked(selected: Set<String>, sim: SimLite) = selected.isEmpty() || encode(listOf(sim)).first() in selected

    /**
     * Wpis dziennika połączeń: [accountId] (PHONE_ACCOUNT_ID) porównywany z iccId albo subId kart; nieznany identyfikator → pokazuj.
     */
    fun allowsAccount(selected: Set<String>, all: List<SimLite>, accountId: String?): Boolean {
        val keys = parse(selected)
        if (keys.isEmpty() || accountId.isNullOrBlank()) return true
        val sim = all.firstOrNull { (it.iccId?.isNotBlank() == true && it.iccId == accountId) || it.subId.toString() == accountId } ?: return true
        return keys.any { it.subId == sim.subId }
    }
}

/** Stan sekcji „Karta SIM dla aplikacji” w Ustawieniach – sekcja jest zawsze widoczna, zmienia się tylko treść. */
object SimSection {
    enum class State { NO_PERMISSION, NONE, ONE, MULTI }

    fun state(permissionGranted: Boolean, simCount: Int): State = when {
        !permissionGranted -> State.NO_PERMISSION
        simCount <= 0 -> State.NONE
        simCount == 1 -> State.ONE
        else -> State.MULTI
    }

    /** Linia objaśniająca pod nagłówkiem; [modems] = liczba modemów (gniazd) telefonu, 0 = nieznana. */
    fun info(state: State, simCount: Int, modems: Int): String = when (state) {
        State.NO_PERMISSION -> "Aby wybrać kartę SIM, aplikacja musi móc odczytać listę kart (zgoda „Telefon”)."
        State.NONE -> "Nie wykryto kart SIM." + if (modems > 1) " Telefon ma $modems gniazda – karta może być nieaktywna lub niewidoczna dla aplikacji." else ""
        State.ONE -> "Wykryto 1 kartę SIM." + if (modems > 1) " Telefon ma $modems gniazda – druga karta lub eSIM jest nieaktywna albo niewidoczna dla aplikacji (włącz ją w Ustawieniach telefonu i dotknij „Odśwież”)." else " Wybór karty ma sens przy dwóch kartach."
        State.MULTI -> "Wykryto $simCount karty SIM. Wybierz, na których aplikacja ma reagować na połączenia."
    }
}
