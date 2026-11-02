package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.call.Format
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.PhoneUtils

class MultiPhoneTest {
    @Test fun splitNumbers() {
        assertEquals(listOf("600123456", "500111222"), PhoneUtils.splitNumbers("600 123 456, +48 500-111-222"))
        assertEquals(listOf("600123456"), PhoneUtils.splitNumbers("600123456; 600 123 456"))
        assertEquals(listOf("600123456", "500111222"), PhoneUtils.fromColumn(",600123456,500111222,"))
    }

    @Test fun twoNumbersLineIsHiddenFromNotes() {
        assertTrue(NotesFields.isPhoneLine("Tel: 600 123 456, 500 111 222"))
        assertFalse(NotesFields.isPhoneLine("2 kursy, 3 kursy"))
        val n = "Tel: 600 123 456, 500 111 222\nAdres: Gorlice\nDzwonić po 16"
        assertEquals("Dzwonić po 16", NotesFields.preview(n))
        assertEquals(listOf("600123456", "500111222"), PhoneUtils.extractAll(n))
    }

    @Test fun notesWithTwoPhonesReplacesOldLine() {
        val out = NotesFields.withPhones("Tel: 600 123 456\nUwaga", listOf("600123456", "500111222"))
        assertEquals("Tel: 600 123 456, 500 111 222\nUwaga", out)
    }

    @Test fun savedText() {
        assertEquals("Zapisano: 5mp 25cm, Leśna 5, na 10.10", Format.savedText("5mp 25cm", "Leśna 5", "2026-10-10T00:00:00.000Z"))
        assertEquals("Zapisano: 10mp", Format.savedText("10mp", null, null))
    }

    @Test fun queryDigitsStripsCountryAndPartial() {
        assertEquals("600100200", PhoneUtils.queryDigits("+48 600 100 200"))
        assertEquals("600", PhoneUtils.queryDigits("600"))
        assertEquals(listOf("600", "700111"), PhoneUtils.queryDigitParts("600, 700111"))
        assertTrue(PhoneUtils.digitsMatch("600100200", "600"))
        assertFalse(PhoneUtils.digitsMatch("600100200", "60"))
    }
}
