package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

class PayModeTest {
    @Test fun labelsAndDefault() {
        assertEquals(listOf("Gotówka przy odbiorze", "Zapłaci później", "Zapłacone w biurze"), PayMode.values().map { it.label })
        assertEquals(PayMode.CASH, NotesFields.payMode("Adres: X"))
    }

    @Test fun storageRoundTrip() {
        for (m in PayMode.values()) {
            val n = NotesFields.applyPayMode("", "Brama", m)
            assertEquals(m, NotesFields.payMode(n))
        }
        assertEquals("Brama", NotesFields.applyPayMode("Płatność: biuro", "Płatność: biuro\nBrama", PayMode.CASH))
        assertTrue(NotesFields.isOffice(NotesFields.applyPayMode("", "Brama", PayMode.OFFICE)))
        assertTrue(NotesFields.isPayLater(NotesFields.applyPayMode("", "Brama", PayMode.LATER)))
    }

    @Test fun priceLabelAndStorage() {
        assertTrue(NotesFields.priceLabel(1200.0).startsWith("Cena: 1"))
        assertTrue(NotesFields.priceLabel(1200.0).endsWith("200 zł"))
        assertEquals(1200.0, NotesFields.price(NotesFields.withExtra("x", false, "1200", false))!!, 1e-9)
        assertNull(NotesFields.price("x"))
    }
}
