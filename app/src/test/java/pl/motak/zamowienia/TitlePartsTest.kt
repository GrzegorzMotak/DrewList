package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.TitleParts
import pl.motak.zamowienia.ui.EditFormState

class TitlePartsTest {
    @Test fun parse() {
        assertEquals(TitleParts("10mp", "25cm"), TitleParts.parse("10mp 25cm"))
        assertEquals(TitleParts("5mp", "33cm"), TitleParts.parse("5 mp 33 cm"))
        assertEquals(TitleParts("6mp buk", "33cm"), TitleParts.parse("6mp buk 33cm"))
        assertEquals(TitleParts("7mp", ""), TitleParts.parse("7mp"))
        assertEquals(TitleParts("", "40cm"), TitleParts.parse("40cm"))
        assertEquals("6mp buk 33cm", TitleParts.parse("6mp buk 33cm").title)
    }
    @Test fun form() {
        val f = EditFormState(title = "10mp 25cm")
        assertEquals("10mp", f.amountChoice); assertEquals("25cm", f.lengthChoice); assertEquals("10mp 25cm", f.title)
        val g = EditFormState(title = "7mp 40cm")
        assertEquals("Inne", g.amountChoice); assertEquals("7mp", g.amountCustom); assertEquals("Inne", g.lengthChoice)
        g.amountCustom = "8"; g.lengthChoice = "33cm"
        assertEquals("8mp 33cm", g.title)
    }
}
