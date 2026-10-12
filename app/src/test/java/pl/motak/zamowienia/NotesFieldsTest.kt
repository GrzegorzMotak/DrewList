package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.NotesFields

class NotesFieldsTest {
    @Test fun parse() {
        assertEquals("Gorlice, ul. Leśna 5", NotesFields.address("Tel: 600 123 456\nAdres: Gorlice, ul. Leśna 5\nbrama"))
        assertEquals("Kwiatonowice 112, płatność gotówką", NotesFields.address("Tel: 512 987 654\nKwiatonowice 112, płatność gotówką"))
        assertEquals("Ropa 15", NotesFields.address("600123456 Ropa 15"))
        assertEquals("Ropa 15", NotesFields.address("tel. 600-123-456, Ropa 15"))
        assertEquals(null, NotesFields.address("Tel: 600 123 456"))
        assertEquals("brama", NotesFields.preview("Tel: 600 123 456\nAdres: X 1\nbrama"))
        assertEquals("pies", NotesFields.preview("Tel: 600 123 456\nRopa 15\npies"))
        assertEquals("Adres: Nowa 1\nTel: 1\nx", NotesFields.withAddress("Adres: Stara 2\nTel: 1\nx", "Nowa 1"))
        assertEquals("Tel: 1", NotesFields.withAddress("Adres: Stara 2\nTel: 1", ""))
    }

    @Test fun cancelled() {
        val n = NotesFields.withCancelled("Tel: 600 123 456\nbrama", true)
        assertEquals("Status: Rezygnacja\nTel: 600 123 456\nbrama", n)
        assertEquals(true, NotesFields.isCancelled(n))
        assertEquals("pies", NotesFields.preview(NotesFields.withCancelled("Tel: 600 123 456\nAdres: Ropa 1\npies", true)))
        assertEquals(null, NotesFields.address("Status: Rezygnacja\nTel: 600 123 456"))
        assertEquals("Tel: 600 123 456\nbrama", NotesFields.withCancelled(n, false))
        assertEquals(false, NotesFields.isCancelled("Tel: 600 123 456"))
    }

    @Test fun dates() {
        val z = java.time.ZoneId.of("Europe/Warsaw")
        val t = java.time.ZonedDateTime.of(2026, 10, 4, 13, 50, 0, 0, z).toInstant()
        val n = NotesFields.withDates("Tel: 600 123 456\nAdres: Ropa 1\npies", t, null)
        assertEquals("Tel: 600 123 456\nAdres: Ropa 1\npies\nDodano: " + NotesFields.formatStamp(t), n)
        assertEquals(t, NotesFields.created(n))
        assertEquals("pies", NotesFields.preview(n + "\nZrealizowano: 05.10.2026 08:00"))
        val done = NotesFields.withDates(n, NotesFields.created(n), t)
        assertEquals(t, NotesFields.completed(done))
        assertEquals(null, NotesFields.completed(NotesFields.withDates(done, NotesFields.created(done), null)))
        assertEquals("nowe\nDodano: 01.10.2026 10:00", NotesFields.copyMeta("stare\nDodano: 01.10.2026 10:00", "nowe"))
        assertEquals("Ropa 1", NotesFields.address("Dodano: 01.10.2026 10:00\nRopa 1"))
    }

    @Test fun star() {
        val n = NotesFields.withStar("Tel: 600 123 456\nAdres: Ropa 1\npies", true)
        assertEquals("Gwiazdka: tak\nTel: 600 123 456\nAdres: Ropa 1\npies", n)
        assertEquals(true, NotesFields.isStarred(n))
        assertEquals("pies", NotesFields.preview(n))
        assertEquals("Tel: 600 123 456\nAdres: Ropa 1\npies", NotesFields.withStar(n, false))
        assertEquals("Ropa 2", NotesFields.address("Gwiazdka: tak\nRopa 2"))
    }

    @Test fun withNoteSetsAndRemoves() {
        val n = NotesFields.withNote("VIP: tak\nBrama", "dzwonić\nprzed")
        assertEquals("Notatka: dzwonić / przed\nVIP: tak\nBrama", n)
        assertEquals("dzwonić / przed", NotesFields.note(n))
        assertEquals("VIP: tak\nBrama", NotesFields.withNote(n, null))
        assertEquals("VIP: tak\nBrama", NotesFields.withNote(n, "  "))
    }
}
