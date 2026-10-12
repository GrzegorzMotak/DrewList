package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertFalse
import org.junit.Test
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.PartialDelivery
import pl.motak.zamowienia.data.Stats
import java.time.LocalDate

class PartialDeliveryTest {
    @Test fun rewriteTitle() {
        assertEquals("5mp 25cm drobno rąbane", PartialDelivery.rewriteTitle("15mp 25cm drobno rąbane", 5.0))
        assertEquals("2pal 25cm suche", PartialDelivery.rewriteTitle("6pal 25cm suche", 2.0))
        assertEquals("2,5mp ścinki", PartialDelivery.rewriteTitle("5mp ścinki", 2.5))
    }

    @Test fun checkAndChips() {
        assertEquals(PartialDelivery.Check.OK, PartialDelivery.check(15.0, 5.0))
        assertEquals(PartialDelivery.Check.FULL, PartialDelivery.check(15.0, 15.0))
        assertEquals(PartialDelivery.Check.INVALID, PartialDelivery.check(15.0, 0.0))
        assertEquals(PartialDelivery.Check.INVALID, PartialDelivery.check(15.0, 16.0))
        assertEquals(listOf(3.0, 5.0), PartialDelivery.chips("10mp 25cm", 10.0))
        assertEquals(listOf(1.0, 2.0), PartialDelivery.chips("3pal 25cm", 3.0))
    }

    @Test fun split() {
        val notes = "VIP: tak\nCena: 3000\nDostawa: 50\nTel: 600 123 456\nAdres: Gorlice\nDodano: 01.10.2026 10:00"
        val s = PartialDelivery.split("15mp 25cm", notes, 15.0, 5.0, "abc", LocalDate.of(2026, 10, 12))
        assertEquals("5mp 25cm", s.partTitle)
        assertEquals("10mp 25cm", s.restTitle)
        assertEquals(1000.0, NotesFields.price(s.partNotes)!!, 0.01)
        assertEquals(2000.0, NotesFields.price(s.restNotes)!!, 0.01)
        assertEquals(50.0, NotesFields.delivery(s.partNotes)!!, 0.01)
        assertEquals(null, NotesFields.delivery(s.restNotes))
        assertTrue(NotesFields.isVip(s.partNotes))
        assertTrue(s.partNotes.contains("Częściowa: 5/15 z zamówienia abc"))
        assertTrue(s.restNotes.contains("Dostarczono częściowo 5mp 12.10"))
        assertTrue(PartialDelivery.isPart(s.partNotes)); assertTrue(PartialDelivery.isMarked(s.restNotes))
        assertFalse(NotesFields.preview(s.partNotes).contains("Częściowa"))
        assertEquals(5.0, Stats.units(s.partTitle), 0.0)
    }
}
