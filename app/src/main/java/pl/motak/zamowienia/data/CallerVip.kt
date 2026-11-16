package pl.motak.zamowienia.data

/**
 * VIP dzwoniącego klienta – to samo źródło co kafelki zamówień:
 * flaga „VIP: tak”, opcjonalny opis i kolor z notatek (Google Tasks / historia).
 * Brak VIP = null (połączenie bez zmian).
 */
data class CallerVip(val desc: String?, val color: VipColor) {
    /** Etykieta jak na kafelku. */
    val badge: String get() = "★ VIP"

    /** Jedna linia do powiadomienia: „★ VIP” albo „★ VIP • teść”. */
    fun noticeLine(): String = listOfNotNull(badge, desc).joinToString(" • ")

    companion object {
        /**
         * Najnowszy wpis VIP z historii (entries są od najnowszych), a gdy historii brak –
         * pierwsze zamówienie z flagą VIP w notatkach. Usunięte zamówienia pomijane.
         */
        fun of(orders: List<Order>?, history: ClientHistory?): CallerVip? {
            history?.entries?.firstOrNull { it.vip }?.let {
                return CallerVip(it.vipDesc?.trim()?.takeIf { d -> d.isNotEmpty() }, it.vipColor)
            }
            val o = orders.orEmpty().firstOrNull { !it.deleted && NotesFields.isVip(it.notes) } ?: return null
            return CallerVip(NotesFields.vipDesc(o.notes), NotesFields.vipColor(o.notes))
        }
    }
}
