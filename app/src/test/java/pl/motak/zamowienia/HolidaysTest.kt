package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.Holidays
import java.time.LocalDate

class HolidaysTest {
    private fun d(s: String) = LocalDate.parse(s)

    @Test fun easterDates() {
        mapOf(2024 to "2024-03-31", 2026 to "2026-04-05", 2027 to "2027-03-28", 2028 to "2028-04-16", 2029 to "2029-04-01", 2030 to "2030-04-21")
            .forEach { (y, e) -> assertEquals(d(e), Holidays.easter(y)) }
    }

    @Test fun movableHolidays() {
        val pentecost = mapOf(2026 to "2026-05-24", 2027 to "2027-05-16", 2028 to "2028-06-04", 2029 to "2029-05-20", 2030 to "2030-06-09")
        val corpus = mapOf(2026 to "2026-06-04", 2027 to "2027-05-27", 2028 to "2028-06-15", 2029 to "2029-05-31", 2030 to "2030-06-20")
        for (y in 2026..2030) {
            assertEquals("Zielone Świątki", Holidays.name(d(pentecost[y]!!)))
            assertEquals("Boże Ciało", Holidays.name(d(corpus[y]!!)))
            assertEquals("Wielkanoc", Holidays.name(Holidays.easter(y)))
            assertEquals("Poniedziałek Wielkanocny", Holidays.name(Holidays.easter(y).plusDays(1)))
        }
    }

    @Test fun listsFor2026To2030() {
        for (y in 2026..2030) {
            val h = Holidays.of(y)
            assertEquals("rok $y", 14, h.size) // 13 + Wigilia
            listOf("01-01", "01-06", "05-01", "05-03", "08-15", "11-01", "11-11", "12-24", "12-25", "12-26").forEach { assertNotNull("$y-$it", h[d("$y-$it")]) }
            assertEquals(h.keys.sorted(), h.keys.toList()) // posortowane
        }
        assertEquals("Wigilia", Holidays.name(d("2026-12-24")))
        assertNull(Holidays.name(d("2024-12-24"))) // Wigilia wolna dopiero od 2025
        assertNull(Holidays.name(d("2026-03-04")))
        assertEquals(1, Holidays.inMonth(java.time.YearMonth.of(2026, 11)).count { it.second == "Wszystkich Świętych" })
    }

    @Test fun workingDayRules() {
        val wd = Capacity.parseWorkDays("12345")
        val nov2 = d("2026-11-02") // poniedziałek
        val nov1 = d("2026-11-01") // niedziela + święto
        val may1 = d("2026-05-01") // piątek, święto
        assertTrue(Capacity.isWorking(may1, wd, emptyMap()))                       // bez opcji świąt – jak dawniej
        assertFalse(Capacity.isWorking(may1, wd, emptyMap(), holidays = true))
        assertTrue(Capacity.isWorking(may1, wd, mapOf(may1 to true), holidays = true)) // nadpisanie przytrzymaniem
        assertFalse(Capacity.isWorking(nov1, wd, mapOf(nov1 to true), holidays = true)) // niedziela zawsze wolna
        assertTrue(Capacity.isWorking(nov2, wd, emptyMap(), holidays = true))
    }

    @Test fun freeDateSkipsHoliday() {
        val wd = Capacity.parseWorkDays("12345")
        val f = Capacity.firstFree(emptyList(), 5.0, 25.0, today = d("2026-05-01"), working = { Capacity.isWorking(it, wd, emptyMap(), true) })
        assertEquals(d("2026-05-04"), f!!.date) // 1 maja (pt) święto, 2 sob, 3 nd (święto)
    }

    @Test fun warningText() {
        assertNull(Holidays.warning(d("2026-05-04"), true, null))
        assertEquals("To dzień wolny (święto: Święto Pracy). Zapisać mimo to?", Holidays.warning(d("2026-05-01"), false, "Święto Pracy"))
        assertTrue(Holidays.warning(d("2026-05-03"), false, null)!!.contains("niedziela"))
    }
}
