package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.motak.zamowienia.data.DocInfo
import pl.motak.zamowienia.data.DocKind
import pl.motak.zamowienia.data.InvoiceMessage
import java.time.LocalDate

class InvoiceMessageTest {
    @Test fun number() {
        assertEquals("48600123456", InvoiceMessage.waNumber("600 123 456"))
        assertEquals("48600123456", InvoiceMessage.waNumber("+48 600-123-456"))
        assertEquals("48600123456", InvoiceMessage.waNumber("0048600123456"))
        assertNull(InvoiceMessage.waNumber(""))
        assertNull(InvoiceMessage.waNumber("12345"))
    }

    @Test fun text() {
        val t = InvoiceMessage.text("5mp 25cm drobno rąbane", 1200.0, 50.0, DocInfo(DocKind.INVOICE, "1234563218", "Tartak Nowak"), "Gorlice, Leśna 5", LocalDate.of(2026, 10, 12))
        assertEquals("Faktura:\n5mp 25cm drobno rąbane\nKwota: 1 200 zł (+dostawa 50 zł)\nFirma: Tartak Nowak\nNIP: 123-456-32-18\nAdres: Gorlice, Leśna 5\nData: 12.10.2026", t)
        assertEquals("Faktura:\n3pal\nData: 01.11.2026", InvoiceMessage.text("3pal", null, null, null, null, LocalDate.of(2026, 11, 1)))
    }
}
