package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.NameMatch
import pl.motak.zamowienia.data.NameMatch.Doc

class NameMatchTest {
    private fun d(id: Long, text: String, phone: String, addr: String, at: Long) = Doc(id, text, listOf(phone), listOf(addr), at, text)

    @Test fun foldAndTokens() {
        assertEquals("lukasz zolc", NameMatch.fold("Łukasz Żółć"))
        assertEquals(listOf("kowalski"), NameMatch.tokens("10mp drewno suche Kowalski"))
        assertTrue(NameMatch.tokens("ab Jo").isEmpty())
    }

    @Test fun matchInsensitiveNewestFirstDedup() {
        val docs = listOf(
            d(1, "Jan Kowalski", "600100200", "Lipowa 5", 100),
            d(2, "jan KOWALSKI dzwonić", "600100200", "Długa 1", 300),
            d(3, "Józef Wiśniewski", "700000000", "Polna 2", 400),
            d(4, "kowalska", "500000000", "Leśna 3", 500),
        )
        val r = NameMatch.match("kowalski", docs)
        assertEquals(listOf("600100200"), r.phones.map { it.phone })
        assertEquals(listOf("Długa 1", "Lipowa 5"), r.addresses)
        // bez polskich znaków, prefiks
        assertEquals(listOf("700000000"), NameMatch.match("wisniew", docs).phones.map { it.phone })
        // dwa słowa: wymagane oba
        assertEquals(listOf("600100200"), NameMatch.match("Jan Kowalski", docs).phones.map { it.phone })
        // własne zamówienie pominięte, za krótko → nic
        assertTrue(NameMatch.match("wis", docs, excludeLocalId = 3).isEmpty)
        assertTrue(NameMatch.match("ko", docs).isEmpty)
    }

    @Test fun addressesForPartialPhone() {
        val docs = listOf(
            Doc(1, "a", listOf("600100200"), listOf("Lipowa 5"), 100, "a"),
            Doc(2, "b", listOf("600999888"), listOf("Długa 1"), 200, "b"),
            Doc(3, "c", listOf("700111222"), listOf("Leśna 3"), 300, "c"),
        )
        assertEquals(listOf("Długa 1", "Lipowa 5"), NameMatch.addressesForPhone("600", docs))
        assertEquals(listOf("Lipowa 5"), NameMatch.addressesForPhone("600100", docs))
        assertEquals(emptyList<String>(), NameMatch.addressesForPhone("60", docs))
        assertEquals(listOf("Leśna 3"), NameMatch.addressesForPhone("+48 700", docs))
    }
}
