package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.HistoryEntry
import pl.motak.zamowienia.data.suggestAddresses
import java.time.LocalDate

class AddressSuggestTest {
    private fun e(addr: String?, vararg all: String) = HistoryEntry("10mp", LocalDate.now(), HistoryEntry.Kind.DONE, 10.0, addr, null, addresses = all.toList())
    @Test fun newestFirstDedup() {
        val l = suggestAddresses(listOf(e("Lipowa 5, Kraków"), e("lipowa 5,  kraków"), e("Długa 1 / Polna 2"), e(null, "Leśna 3", "Lipowa 5, Kraków")))
        assertEquals(listOf("Lipowa 5, Kraków", "Długa 1", "Polna 2", "Leśna 3"), l)
    }
    @Test fun empty() { assertEquals(emptyList<String>(), suggestAddresses(listOf(e(null), e("  ")))) }
}
