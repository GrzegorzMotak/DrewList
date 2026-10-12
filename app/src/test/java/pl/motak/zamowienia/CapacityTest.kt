package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Capacity
import pl.motak.zamowienia.data.Order
import java.time.LocalDate

class CapacityTest {
    private val mon = LocalDate.of(2026, 10, 12) // poniedziałek
    private fun o(id: Long, title: String, due: LocalDate, status: String = Order.STATUS_OPEN) =
        Order(localId = id, title = title, due = "${due}T00:00:00.000Z", status = status)
    private val wd = Capacity.DEFAULT_WORK_DAYS
    private fun working(ov: Map<LocalDate, Boolean> = emptyMap()): (LocalDate) -> Boolean = { Capacity.isWorking(it, wd, ov) }

    @Test fun loadSumsOpenOnly() {
        val l = listOf(o(1, "10mp 25cm", mon), o(2, "7,5mp 33cm", mon), o(3, "5mp 25cm", mon, Order.STATUS_DONE))
        assertEquals(17.5, Capacity.load(l, mon), 1e-9)
        assertEquals(10.0, Capacity.load(l, mon, excludeId = 2), 1e-9)
    }

    @Test fun firstFreeSkipsFullDay() {
        val l = listOf(o(1, "20mp 25cm", mon))
        assertEquals(mon, Capacity.firstFree(l, 5.0, 25.0, mon, working = working())!!.date)
        assertEquals(mon.plusDays(1), Capacity.firstFree(l, 6.0, 25.0, mon, working = working())!!.date)
    }

    @Test fun skipsWeekendsAndSunday() {
        val fri = LocalDate.of(2026, 10, 16)
        val l = listOf(o(1, "25mp 25cm", fri))
        assertEquals(mon.plusDays(7), Capacity.firstFree(l, 5.0, 25.0, fri, working = working())!!.date) // sob/nd pominięte
    }

    @Test fun saturdayOverrideWorks() {
        val fri = LocalDate.of(2026, 10, 16); val sat = fri.plusDays(1)
        val l = listOf(o(1, "25mp 25cm", fri))
        assertEquals(sat, Capacity.firstFree(l, 5.0, 25.0, fri, working = working(mapOf(sat to true)))!!.date)
        // niedzielę nie da się włączyć
        assertFalse(Capacity.isWorking(sat.plusDays(1), wd, mapOf(sat.plusDays(1) to true)))
        // wolny poniedziałek (święto)
        assertFalse(Capacity.isWorking(mon, wd, mapOf(mon to false)))
    }

    @Test fun oversizeOrderGetsEmptyDay() {
        val l = listOf(o(1, "1mp 25cm", mon))
        assertEquals(mon.plusDays(1), Capacity.firstFree(l, 30.0, 25.0, mon, working = working())!!.date)
    }

    @Test fun editedOrderNotCountedTwice() {
        val l = listOf(o(1, "20mp 25cm", mon))
        assertEquals(mon, Capacity.firstFree(l, 20.0, 25.0, mon, excludeId = 1, working = working())!!.date)
        assertEquals(mon.plusDays(1), Capacity.firstFree(l, 20.0, 25.0, mon, working = working())!!.date)
    }

    @Test fun prefsRoundTrip() {
        assertEquals(25.0, Capacity.parseLimit(""), 1e-9)
        assertEquals(30.0, Capacity.parseLimit("30"), 1e-9)
        assertEquals(setOf(1, 2, 6), Capacity.parseWorkDays(Capacity.encodeWorkDays(setOf(6, 2, 1, 7))))
        val m = mapOf(mon to true, mon.plusDays(1) to false)
        assertEquals(m, Capacity.parseOverrides(Capacity.encodeOverrides(m)))
        assertNull(Capacity.firstFree(emptyList(), 1.0, 25.0, mon, working = { false }, horizonDays = 10))
        assertTrue(Capacity.mpOf("5mp ścinki") > 0)
    }

    @Test fun dominantLengthWeightedByMp() {
        val d = LocalDate.of(2026, 10, 14)
        val m = Capacity.lengthsByDay(listOf(o(101, "10mp 25cm", d), o(102, "5mp 33cm", d), o(103, "3pal 25cm", d)))
        assertEquals("25cm", Capacity.dominantLength(m[d]))
        assertEquals("25cm: 10 mp, 33cm: 5 mp", Capacity.lengthBreakdown(m[d]))
        val t = Capacity.lengthsByDay(listOf(o(104, "5mp 33cm", d), o(105, "5mp 25cm", d)))
        assertEquals("25/33", Capacity.dominantLength(t[d]))
        assertNull(Capacity.dominantLength(null))
    }
}
