package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.call.Format
import java.time.LocalDate

class DueStatusTest {
    private val t = LocalDate.of(2026, 10, 14)
    @Test fun texts() {
        assertEquals("📅 na 16.10 (za 2 dni)" to false, Format.dueStatus(Format.dueToRfc(LocalDate.of(2026, 10, 16)), t))
        assertEquals("📅 na dziś (14.10)" to false, Format.dueStatus(Format.dueToRfc(t), t))
        assertEquals("📅 na jutro (15.10)" to false, Format.dueStatus(Format.dueToRfc(t.plusDays(1)), t))
        assertEquals("⚠️ zaległe 3 dni (termin 11.10)" to true, Format.dueStatus(Format.dueToRfc(LocalDate.of(2026, 10, 11)), t))
        assertEquals("⚠️ zaległe 1 dzień (termin 13.10)" to true, Format.dueStatus(Format.dueToRfc(t.minusDays(1)), t))
        assertEquals("bez terminu" to false, Format.dueStatus(null, t))
    }
}
