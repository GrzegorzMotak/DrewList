package pl.motak.zamowienia.data

/**
 * Karta SIM telefonu (uproszczona, do logiki filtra).
 * [accountId] – identyfikator PhoneAccountHandle tej karty w Telecom (na Samsungu zwykle ICCID), ten sam co
 * PHONE_ACCOUNT_ID w dzienniku połączeń; pozwala dopasować kartę, gdy samo iccId jest niedostępne (Android 10+).
 */
data class SimLite(val subId: Int, val slot: Int, val iccId: String? = null, val label: String = "", val accountId: String? = null)

/** Co udało się ustalić o karcie połączenia (null / −1 = nieznane) i skąd. */
data class SimHit(val subId: Int? = null, val slot: Int? = null, val accountId: String? = null, val source: String = "") {
    val sub: Int? get() = subId?.takeIf { it >= 0 }
    val sl: Int? get() = slot?.takeIf { it >= 0 }
    val acc: String? get() = accountId?.takeIf { it.isNotBlank() }
    val isEmpty: Boolean get() = sub == null && sl == null && acc == null
}

/**
 * Filtr kart SIM dla funkcji połączeń przychodzących. Zaznaczenie puste = „Wszystkie” (domyślnie).
 * Zaznaczona karta zapisywana jako „subId:slot[:iccId/accountId]” – dopasowanie po dowolnym z tych pól,
 * bo subscriptionId zmienia się po wyjęciu/przełożeniu karty, a slot bywa podawany zamiast subId.
 */
object SimFilter {
    data class Key(val subId: Int, val slot: Int, val id: String? = null)
    enum class Decision { ALLOW, BLOCK, UNKNOWN }

    private fun idOf(s: SimLite) = s.iccId?.takeIf { it.isNotBlank() } ?: s.accountId?.takeIf { it.isNotBlank() }

    fun encode(sims: Collection<SimLite>): Set<String> = sims.map { s -> "${s.subId}:${s.slot}" + (idOf(s)?.let { ":$it" } ?: "") }.toSet()
    fun parse(set: Set<String>): List<Key> = set.mapNotNull { s ->
        val p = s.split(':', limit = 3); val a = p.getOrNull(0)?.toIntOrNull(); val b = p.getOrNull(1)?.toIntOrNull()
        if (a != null && b != null) Key(a, b, p.getOrNull(2)?.takeIf { it.isNotBlank() }) else null
    }

    private fun norm(x: String?) = x?.uppercase()?.filter { it.isLetterOrDigit() }?.trimEnd('F')?.takeIf { it.isNotEmpty() }

    /** Porównanie ICCID / identyfikatorów kont (Samsung bywa skraca ICCID albo dopisuje „F” na końcu). */
    fun idsMatch(a: String?, b: String?): Boolean {
        val x = norm(a) ?: return false; val y = norm(b) ?: return false
        if (x == y) return true
        return minOf(x.length, y.length) >= 10 && (x.startsWith(y) || y.startsWith(x))
    }

    /** Ustala kartę połączenia spośród kart telefonu: subId → identyfikator konta/ICCID → slot → jedyna aktywna karta. */
    fun resolve(all: List<SimLite>, hit: SimHit): SimLite? {
        hit.sub?.let { id -> all.firstOrNull { it.subId == id }?.let { return it } }
        hit.acc?.let { acc ->
            all.firstOrNull { idsMatch(it.accountId, acc) || idsMatch(it.iccId, acc) || it.subId.toString() == acc }?.let { return it }
        }
        hit.sl?.let { sl -> all.filter { it.slot == sl }.singleOrNull()?.let { return it } }
        val real = all.filter { it.slot >= 0 }
        return if (real.size == 1) real[0] else null
    }

    fun keyMatches(k: Key, sim: SimLite, all: List<SimLite>): Boolean {
        if (k.id != null && (idsMatch(k.id, sim.iccId) || idsMatch(k.id, sim.accountId))) return true
        if (k.subId == sim.subId) return true
        // zapisany subId już nie istnieje (karta przełożona/ponownie włączona) → dopasuj po gnieździe
        // (nie, gdy zapis ma identyfikator karty, a karta też go ma – wtedy przełożona karta w tym gnieździe to inna karta)
        val idKnown = k.id != null && (idOf(sim) != null)
        return !idKnown && all.none { it.subId == k.subId } && k.slot >= 0 && k.slot == sim.slot
    }

    fun decide(selected: Set<String>, all: List<SimLite>, hit: SimHit): Decision {
        val keys = parse(selected)
        if (keys.isEmpty()) return Decision.ALLOW
        val sim = resolve(all, hit)
        if (sim != null) return if (keys.any { keyMatches(it, sim, all) }) Decision.ALLOW else Decision.BLOCK
        // karta spoza listy (brak zgody na listę kart itp.) – porównanie surowych wartości
        hit.acc?.let { acc -> if (keys.any { idsMatch(it.id, acc) }) return Decision.ALLOW }
        hit.sub?.let { id -> if (keys.any { it.subId == id }) return Decision.ALLOW }
        hit.sl?.let { sl -> return if (keys.any { it.slot == sl }) Decision.ALLOW else Decision.BLOCK }
        return Decision.UNKNOWN
    }

    /** Czy połączenie ma być obsłużone; [showUnknown] – ustawienie „Gdy nie da się ustalić karty”. */
    fun allows(selected: Set<String>, all: List<SimLite>, hit: SimHit, showUnknown: Boolean = true): Boolean =
        when (decide(selected, all, hit)) { Decision.ALLOW -> true; Decision.BLOCK -> false; Decision.UNKNOWN -> showUnknown }

    fun isChecked(selected: Set<String>, sim: SimLite, all: List<SimLite> = listOf(sim)) =
        selected.isEmpty() || parse(selected).any { keyMatches(it, sim, all) }

    /** Zmiana zaznaczenia jednej karty; zaznaczenie wszystkich albo żadnej = „Wszystkie” (pusty zbiór). */
    fun toggle(selected: Set<String>, sim: SimLite, all: List<SimLite>): Set<String> {
        val cur = all.filter { isChecked(selected, it, all) }.toMutableList()
        if (cur.any { it.subId == sim.subId }) cur.removeAll { it.subId == sim.subId } else cur.add(sim)
        return if (cur.isEmpty() || all.all { a -> cur.any { it.subId == a.subId } }) emptySet() else encode(cur)
    }

    /** Wpis dziennika połączeń: [accountId] = PHONE_ACCOUNT_ID; nieznana karta → [showUnknown]. */
    fun allowsAccount(selected: Set<String>, all: List<SimLite>, accountId: String?, showUnknown: Boolean = true): Boolean =
        allows(selected, all, SimHit(accountId = accountId, source = "calllog"), showUnknown)

    /** Krótka nazwa karty do listy połączeń, np. „SIM 2”; null gdy nieznana. */
    fun shortLabel(all: List<SimLite>, accountId: String?): String? =
        if (accountId.isNullOrBlank()) null
        else all.firstOrNull { s -> idsMatch(s.accountId, accountId) || idsMatch(s.iccId, accountId) || s.subId.toString() == accountId }
            ?.let { "SIM ${it.slot + 1}" }

    /** Opis do diagnostyki „Ostatnie połączenie”. */
    fun describe(all: List<SimLite>, hit: SimHit, decision: Decision): String {
        val sim = resolve(all, hit)
        val name = sim?.let { it.label.ifBlank { "SIM ${it.slot + 1}" } } ?: "nieustalona"
        val d = when (decision) { Decision.ALLOW -> "pokazano"; Decision.BLOCK -> "pominięto (inna karta)"; Decision.UNKNOWN -> "karta nieznana" }
        return "karta $name (subId ${hit.sub ?: sim?.subId ?: "?"}, slot ${hit.sl?.let { it + 1 } ?: sim?.let { it.slot + 1 } ?: "?"}, źródło: ${hit.source.ifBlank { "?" }}) – $d"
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
