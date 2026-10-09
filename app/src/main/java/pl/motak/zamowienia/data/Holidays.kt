package pl.motak.zamowienia.data

import java.time.DayOfWeek
import java.time.LocalDate

/** Polskie święta ustawowo wolne od pracy – liczone offline (stałe + ruchome wg daty Wielkanocy). */
object Holidays {
    /** Niedziela Wielkanocna (algorytm Gaussa / „anonymous Gregorian”). */
    fun easter(year: Int): LocalDate {
        val a = year % 19
        val b = year / 100
        val c = year % 100
        val d = b / 4
        val e = b % 4
        val f = (b + 8) / 25
        val g = (b - f + 1) / 3
        val h = (19 * a + b - d - g + 15) % 30
        val i = c / 4
        val k = c % 4
        val l = (32 + 2 * e + 2 * i - h - k) % 7
        val m = (a + 11 * h + 22 * l) / 451
        val month = (h + l - 7 * m + 114) / 31
        val day = (h + l - 7 * m + 114) % 31 + 1
        return LocalDate.of(year, month, day)
    }

    private val cache = java.util.concurrent.ConcurrentHashMap<Int, Map<LocalDate, String>>()

    /** Wszystkie święta danego roku z nazwami (Wigilia – wolna od 2025). */
    fun of(year: Int): Map<LocalDate, String> = cache.getOrPut(year) {
        val e = easter(year)
        val m = linkedMapOf(
            LocalDate.of(year, 1, 1) to "Nowy Rok",
            LocalDate.of(year, 1, 6) to "Trzech Króli",
            e to "Wielkanoc",
            e.plusDays(1) to "Poniedziałek Wielkanocny",
            LocalDate.of(year, 5, 1) to "Święto Pracy",
            LocalDate.of(year, 5, 3) to "Święto Konstytucji 3 Maja",
            e.plusDays(49) to "Zielone Świątki",
            e.plusDays(60) to "Boże Ciało",
            LocalDate.of(year, 8, 15) to "Wniebowzięcie NMP",
            LocalDate.of(year, 11, 1) to "Wszystkich Świętych",
            LocalDate.of(year, 11, 11) to "Święto Niepodległości",
            LocalDate.of(year, 12, 25) to "Boże Narodzenie",
            LocalDate.of(year, 12, 26) to "Drugi dzień Bożego Narodzenia",
        )
        if (year >= 2025) m[LocalDate.of(year, 12, 24)] = "Wigilia"
        m.toSortedMap()
    }

    fun name(d: LocalDate): String? = of(d.year)[d]

    /** Święta w miesiącu (posortowane). */
    fun inMonth(m: java.time.YearMonth): List<Pair<LocalDate, String>> = of(m.year).filterKeys { it.month == m.month }.toList()

    /** Treść ostrzeżenia przy zapisie na dzień wolny, albo null gdy dzień roboczy. */
    fun warning(d: LocalDate, working: Boolean, holidayName: String?): String? = when {
        working -> null
        holidayName != null -> "To dzień wolny (święto: $holidayName). Zapisać mimo to?"
        d.dayOfWeek == DayOfWeek.SUNDAY -> "To dzień wolny (niedziela). Zapisać mimo to?"
        else -> "To dzień wolny od pracy. Zapisać mimo to?"
    }
}
