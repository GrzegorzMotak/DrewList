package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

class WarningNotesTest {
    @Test fun vipColour() {
        val n = NotesFields.withExtra("uwaga", true, null, false, vipDesc = "teść", vipColor = VipColor.BLUE)
        assertEquals(VipColor.BLUE, NotesFields.vipColor(n)); assertEquals("teść", NotesFields.vipDesc(n)); assertEquals("uwaga", NotesFields.withoutExtra(n))
        assertEquals(VipColor.ORANGE, NotesFields.vipColor("VIP: tak"))
        assertEquals(VipColor.ORANGE, NotesFields.vipColor(NotesFields.withExtra("x", true, null, false)))
        assertEquals(VipColor.ORANGE, NotesFields.vipColor(NotesFields.withExtra("x", false, null, false, vipColor = VipColor.RED)))
        assertEquals(VipColor.PURPLE, NotesFields.vipColor("VIP kolor: Fioletowy"))
        assertEquals(VipColor.ORANGE, NotesFields.vipColor("VIP kolor: różowy"))
    }
    @Test fun vipDescription() {
        val n = NotesFields.withExtra("uwaga", true, null, false, vipDesc = "teść")
        assertEquals("teść", NotesFields.vipDesc(n)); assertTrue(NotesFields.isVip(n))
        assertEquals("VIP teść", NotesFields.vipLabel(NotesFields.vipDesc(n)))
        assertEquals("uwaga", NotesFields.withoutExtra(n))
        assertNull(NotesFields.vipDesc(NotesFields.withExtra("x", true, null, false)))
        assertEquals("VIP", NotesFields.vipLabel(null))
        assertNull(NotesFields.vipDesc(NotesFields.withExtra("x", false, null, false, vipDesc = "teść")))
        assertNull(NotesFields.vipDesc("VIP: tak"))
    }
    @Test fun roundTrip() {
        val n = "Tel: 600 123 456\nAdres: Gorlice"
        val w = NotesFields.withWarning(n, "nie płaci\nnie odbiera")
        assertEquals("nie płaci / nie odbiera", NotesFields.warning(w))
        assertTrue(w.contains("Tel: 600 123 456"))
        assertEquals(n, NotesFields.withWarning(w, null))
        assertNull(NotesFields.warning(n))
        assertEquals("", NotesFields.warning("Ostrzeżenie:"))
    }
    @Test fun replacesExistingAndHiddenFromPreview() {
        val w = NotesFields.withWarning(NotesFields.withWarning("x", "a"), "b")
        assertEquals(1, w.lines().count { it.startsWith("Ostrzeżenie") })
        assertEquals("b", NotesFields.warning(w))
        assertEquals("x", NotesFields.withoutExtra(w))
    }
    @Test fun targets() {
        val open = Order(localId = 1, notes = "", status = Order.STATUS_OPEN)
        val done = Order(localId = 2, notes = "Ostrzeżenie: a", status = Order.STATUS_DONE)
        assertEquals(listOf(1L), WarningNotes.targets(listOf(open, done), "x").map { it.localId })
        assertEquals(listOf(2L), WarningNotes.targets(listOf(done), "x").map { it.localId })
        assertEquals(listOf(2L), WarningNotes.targets(listOf(open, done), null).map { it.localId })
    }
}
