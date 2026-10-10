package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.Blacklist
import pl.motak.zamowienia.data.BlacklistEntry

class BlacklistTest {
    private val list = listOf(BlacklistEntry("600123456", "nie płaci", 1L), BlacklistEntry("501222333", "", 2L))

    @Test fun matchesAnyFormat() {
        assertEquals("nie płaci", Blacklist.match(list, listOf("+48 600-123-456"))?.reason)
        assertNotNull(Blacklist.match(list, listOf("0048501222333")))
    }

    @Test fun matchesSecondPhoneOfOrder() {
        assertNotNull(Blacklist.match(list, listOf("700111222", "600123456")))
    }

    @Test fun noMatchForOthersOrJunk() {
        assertNull(Blacklist.match(list, listOf("700111222", "12", "")))
        assertNull(Blacklist.match(emptyList(), listOf("600123456")))
    }

    @Test fun labelContainsReason() {
        assertEquals("CZARNA LISTA: nie płaci", Blacklist.label(list[0]))
        assertEquals("CZARNA LISTA (bez opisu)", Blacklist.label(list[1]))
        assertEquals("CZARNA LISTA: a b", Blacklist.label(BlacklistEntry("600123456", "a\nb ", 0)))
    }
}
