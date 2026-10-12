package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

class DocumentTest {
    @Test fun nipChecksum() {
        assertTrue(Nip.isValid("1234563218"))
        assertTrue(Nip.isValid("123-456-32-18"))
        assertTrue(Nip.isValid("123 456 32 18"))
        assertTrue(Nip.isValid("PL1234563218"))
        assertTrue(Nip.isValid("5260001246"))
        assertTrue(Nip.isValid("5252248481"))
        assertFalse(Nip.isValid("1234563219"))   // zła cyfra kontrolna
        assertFalse(Nip.isValid("123456321"))    // 9 cyfr
        assertFalse(Nip.isValid("12345632188"))  // 11 cyfr
        assertFalse(Nip.isValid(""))
        assertFalse(Nip.isValid("1234567890"))   // reszta 10 → niepoprawny
        assertFalse(Nip.isValid(null))
    }

    @Test fun nipFormat() {
        assertEquals("123-456-32-18", Nip.format("1234563218"))
        assertEquals("123-456-32-18", Nip.format(" 123 456-32 18 "))
        assertEquals("12345", Nip.format("12-345"))
    }

    @Test fun roundTripInvoice() {
        val d = DocInfo(DocKind.INVOICE, "1234563218", "Tartak Nowak\nSp. z o.o.")
        val n = NotesFields.withExtra("Brama od podwórka", true, "1200", false, 12, d)
        assertTrue(n.contains("Dokument: faktura"))
        assertTrue(n.contains("NIP: 1234563218"))
        assertTrue(n.contains("Firma: Tartak Nowak Sp. z o.o."))
        val back = NotesFields.doc(n)!!
        assertEquals(DocKind.INVOICE, back.kind)
        assertEquals("1234563218", back.nip)
        assertEquals("Tartak Nowak Sp. z o.o.", back.firma)
        assertEquals("FV: Tartak Nowak Sp. z o.o. • NIP 123-456-32-18", back.label)
        // pozostałe ukryte linie nietknięte, a notatki użytkownika bez linii dokumentu
        assertTrue(NotesFields.isVip(n)); assertEquals(1200.0, NotesFields.price(n)!!, 1e-9); assertEquals(12, NotesFields.km(n))
        assertEquals("Brama od podwórka", NotesFields.withoutExtra(n))
        val pv = NotesFields.preview(NotesFields.withAddress(n, "Gorlice 1")); assertEquals("Brama od podwórka", pv) // linie dokumentu ukryte w podglądzie
    }

    @Test fun receiptAndNone() {
        val r = NotesFields.withExtra("x", false, null, false, null, DocInfo(DocKind.RECEIPT, "1234563218", "ignorowane"))
        assertTrue(r.contains("Dokument: paragon")); assertFalse(r.contains("NIP:")); assertFalse(r.contains("Firma:"))
        assertEquals("PARAGON", NotesFields.doc(r)!!.label)
        assertNull(NotesFields.doc(NotesFields.withExtra("x", false, null, false)))
        assertNull(NotesFields.doc("Dokument: coś innego"))
        // zmiana na brak usuwa linie
        assertNull(NotesFields.doc(NotesFields.withExtra(r, false, null, false, null, null)))
    }

    @Test fun invoiceWithoutNip() {
        val n = NotesFields.withExtra("", false, null, false, null, DocInfo(DocKind.INVOICE))
        assertEquals("FAKTURA", NotesFields.doc(n)!!.label)
        assertNull(NotesFields.doc(n)!!.nip)
    }

    @Test fun doesNotAffectOrdering() {
        val a = Order(localId = 1, title = "5mp 25cm", notes = "Dokument: faktura\nNIP: 1234563218", due = "2026-10-12T00:00:00.000Z")
        val b = Order(localId = 2, title = "5mp 25cm", notes = "", due = "2026-10-12T00:00:00.000Z")
        val g = OrderGroups.group(listOf(a, b), java.time.LocalDate.of(2026, 10, 9))
        assertEquals(listOf(1L, 2L), g.single().orders.map { it.localId })
    }
}
