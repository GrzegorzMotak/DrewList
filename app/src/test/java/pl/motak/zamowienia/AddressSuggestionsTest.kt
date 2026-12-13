package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.motak.zamowienia.data.AddressSuggestions
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils

class AddressSuggestionsTest {
    private fun o(id: Long, phone: String, address: String, at: Long, extraPhone: String? = null, deleted: Boolean = false): Order {
        val nums = listOfNotNull(PhoneUtils.normalize(phone), extraPhone?.let { PhoneUtils.normalize(it) })
        return Order(
            localId = id,
            phones = PhoneUtils.encode(nums),
            notes = NotesFields.withAddress("", address),
            localUpdatedAt = at,
            deleted = deleted,
        )
    }

    @Test fun normalizePhoneStripsSpacesDashesAndPrefix() {
        val same = listOf(
            "600123456",
            "600 123 456",
            "600-123-456",
            "+48 600 123 456",
            "+48600123456",
            "0048 600 123 456",
            "0048600123456",
            "48 600 123 456",
        )
        same.forEach { raw -> assertEquals(raw, "600123456", AddressSuggestions.normalizePhone(raw)) }
        assertNull(AddressSuggestions.normalizePhone("12345"))
        assertNull(AddressSuggestions.normalizePhone("  "))
        assertNull(AddressSuggestions.normalizePhone(null))
    }

    @Test fun newestFirstAndDifferentAddresses() {
        val orders = listOf(
            o(1, "600123456", "Lipowa 5, Kraków", 100),
            o(2, "600123456", "Długa 1", 300),
            o(3, "700000000", "Obca 9", 400),
            o(4, "600123456", "Leśna 3", 200),
        )
        assertEquals(
            listOf("Długa 1", "Leśna 3", "Lipowa 5, Kraków"),
            AddressSuggestions.fromOrders(orders, "600 123 456"),
        )
    }

    @Test fun repeatedIdenticalAddressesBecomeOneEntryWithNewestSpelling() {
        val orders = listOf(
            o(1, "+48 600-123-456", "lipowa 5,  kraków", 100),
            o(2, "0048600123456", "Lipowa 5, Kraków.", 400),
            o(3, "600123456", "Lipowa 5, Kraków", 200),
            o(4, "600 123 456", "Lipowa 5, Kraków!", 300),
        )
        val s = AddressSuggestions.fromOrders(orders, "600123456")
        assertEquals(listOf("Lipowa 5, Kraków."), s)
    }

    @Test fun extraPhoneFieldAlsoMatchesAndCapIsFive() {
        val orders = (1..8).map { i -> o(i.toLong(), "50000000$i", "Adres $i", 1000L + i, extraPhone = if (i <= 6) "600123456" else null) }
        // dodatkowy numer w zamówieniach 1–6; najnowsze (6..1) – zostaje 5
        assertEquals(
            listOf("Adres 6", "Adres 5", "Adres 4", "Adres 3", "Adres 2"),
            AddressSuggestions.fromOrders(orders, "500000009, 600 123 456"),
        )
    }

    @Test fun hidesWhenTypedAddressEqualsASuggestionAndNeverAutoFills() {
        val sugg = listOf("Lipowa 5, Kraków", "Długa 1")
        assertEquals(sugg, AddressSuggestions.visible(sugg, ""))
        assertEquals(sugg, AddressSuggestions.visible(sugg, "   "))
        assertEquals(emptyList<String>(), AddressSuggestions.visible(sugg, "lipowa 5, kraków."))
        assertEquals(emptyList<String>(), AddressSuggestions.visible(sugg, "Lipowa 5, Kraków"))
        // wpisany inny adres – lista zostaje (wybór nie nadpisuje sam)
        assertEquals(sugg, AddressSuggestions.visible(sugg, "Inna 8"))
        assertEquals(emptyList<String>(), AddressSuggestions.visible(emptyList(), ""))
        // jedna podpowiedź i puste pole: nadal tylko lista, bez automatycznego wpisania
        assertEquals(listOf("Długa 1"), AddressSuggestions.visible(listOf("Długa 1"), ""))
    }

    @Test fun applyToMainKeepsExtraAddresses() {
        assertEquals("Długa 1", AddressSuggestions.applyToMain("", "Długa 1"))
        assertEquals("Długa 1 / Polna 2", AddressSuggestions.applyToMain("Lipowa 5 / Polna 2", "Długa 1"))
    }

    @Test fun skipsDeletedAndOwnOrder() {
        val orders = listOf(
            o(1, "600123456", "Lipowa 5", 300),
            o(2, "600123456", "Usunięta 1", 400, deleted = true),
            o(3, "600123456", "Bieżąca 2", 500),
        )
        assertEquals(listOf("Lipowa 5"), AddressSuggestions.fromOrders(orders, "600123456", excludeLocalId = 3))
    }
}
