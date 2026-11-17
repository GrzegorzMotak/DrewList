package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

/** Nakładka korzysta z tego samego dostępne / tileLabel co formularz Compose. */
class PalletCounterLabelsTest {
    @Test fun unavailableZeroAndLowLabelsStayDistinct() {
        assertEquals("— szt.", Warehouse.tileLabel(null))
        assertEquals("0 szt.", Warehouse.tileLabel(0.0))
        assertEquals("3 szt.", Warehouse.tileLabel(3.0))
        assertEquals(2, Warehouse.level(0.0))
        assertEquals(1, Warehouse.level(3.0))
    }
    @Test fun lengthPoolsRespectDryWetAndUnknownLength() {
        assertEquals(PalType.P25, PalType.forLength("25cm"))
        assertEquals(PalType.P33, PalType.forLength("33cm"))
        assertEquals(PalType.MOKRE25, PalType.wetForLength("25cm"))
        assertEquals(PalType.MOKRE33, PalType.wetForLength("33cm"))
        assertNull(PalType.forLength("20cm"))
        assertNull(PalType.wetForLength("20cm"))
        assertNotEquals(StockId.builtin(PalType.SCINKI), StockId.builtin(PalType.MOKRE_SCINKI))
    }

    private fun o(id: Long, title: String, created: String, done: Boolean = false) = Order(
        localId = id, remoteId = "r$id", title = title, createdAt = created,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN,
    )
    private fun b(t: PalType) = StockId.builtin(t)
    private val since = java.time.Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
    private val before = "2026-10-20T10:00:00Z"
    private val after = "2026-11-02T10:00:00Z"

    @Test fun formShowsStockMinusOpenOrdersEvenIfOrderedBeforeStock() {
        // jak w Magazynie: stan 33, zamówione 10 (sprzed wpisania stanu) → na przycisku 23 szt.
        val stock = mapOf(b(PalType.P33) to StockEntry(33.0, since))
        val orders = listOf(o(1, "10pal 33cm", before))
        val avail = Warehouse.availableForForm(orders, stock, null)
        assertEquals(23.0, avail[b(PalType.P33)]!!, 1e-9)
        assertEquals("23 szt.", Warehouse.tileLabel(avail[b(PalType.P33)]))
        val row = Warehouse.rows(orders, stock).first { it.id == b(PalType.P33) }
        assertEquals(33.0, row.available, 1e-9)
        assertEquals(10.0, row.ordered, 1e-9)
        assertEquals(23.0, row.free!!, 1e-9)
    }

    @Test fun formAlsoSubtractsOpenOrdersAfterStockAndCompletedAfterStock() {
        val stock = mapOf(b(PalType.P25) to StockEntry(33.0, since))
        val orders = listOf(
            o(1, "5pal 25cm", after, done = true),
            o(2, "10pal 25cm", after),
        )
        assertEquals(18.0, Warehouse.availableForForm(orders, stock, null)[b(PalType.P25)]!!, 1e-9)
        // 5 zrealizowanych po stanie + 10 otwartych sprzed stanu
        val mixed = listOf(
            o(1, "5pal 25cm", after, done = true),
            o(2, "10pal 25cm", before),
        )
        assertEquals(18.0, Warehouse.availableForForm(mixed, stock, null)[b(PalType.P25)]!!, 1e-9)
    }

    @Test fun editingOrderAddsItsOwnQtyBack() {
        val stock = mapOf(b(PalType.P33) to StockEntry(33.0, since))
        val mine = o(1, "10pal 33cm", before)
        val other = o(2, "5pal 33cm", before)
        val all = listOf(mine, other)
        assertEquals(18.0, Warehouse.availableForForm(all, stock, null)[b(PalType.P33)]!!, 1e-9)
        assertEquals(28.0, Warehouse.availableForForm(all, stock, mine)[b(PalType.P33)]!!, 1e-9)
        // ta sama pozycja rozpoznawana też po remoteId
        val copy = mine.copy(localId = 99)
        assertEquals(28.0, Warehouse.availableForForm(all, stock, copy)[b(PalType.P33)]!!, 1e-9)
    }

    @Test fun formAvailabilityNeverNegativeAndNullWithoutStock() {
        val stock = mapOf(b(PalType.SCINKI) to StockEntry(5.0, since))
        val orders = listOf(o(1, "10pal ścinki", before), o(2, "3pal ścinki", after))
        assertEquals(0.0, Warehouse.availableForForm(orders, stock, null)[b(PalType.SCINKI)]!!, 1e-9)
        assertEquals("0 szt.", Warehouse.tileLabel(0.0))
        assertNull(Warehouse.availableForForm(orders, emptyMap(), null)[b(PalType.SCINKI)])
        assertEquals("— szt.", Warehouse.tileLabel(null))
    }

    @Test fun dryWetScinkiAndWoodUseTheSameFreeCount() {
        val stock = mapOf(
            b(PalType.MOKRE25) to StockEntry(12.0, since),
            b(PalType.MOKRE_SCINKI) to StockEntry(8.0, since),
            StockId.wood("olcha", wet = true) to StockEntry(6.0, since),
        )
        val orders = listOf(
            o(1, "4pal 25cm mokre", before),
            o(2, "3pal ścinki mokre", after),
            o(3, "2pal olcha mokre", before),
        )
        val avail = Warehouse.availableForForm(orders, stock, null)
        assertEquals(8.0, avail[b(PalType.MOKRE25)]!!, 1e-9)
        assertEquals(5.0, avail[b(PalType.MOKRE_SCINKI)]!!, 1e-9)
        assertEquals(4.0, avail[StockId.wood("olcha", wet = true)]!!, 1e-9)
    }
}
