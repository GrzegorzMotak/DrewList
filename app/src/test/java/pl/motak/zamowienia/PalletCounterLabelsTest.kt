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
    private fun stock(vararg p: Pair<StockId, StockEntry>): Map<StockId, StockEntry> = mapOf(*p)
    private fun availMap(vararg p: Pair<StockId, Double>): Map<StockId, Double?> = mapOf(*p)
    private val since = java.time.Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
    private val before = "2026-10-20T10:00:00Z"
    private val after = "2026-11-02T10:00:00Z"

    @Test fun formShowsStockMinusOpenOrdersEvenIfOrderedBeforeStock() {
        // jak w Magazynie: stan 33, zamówione 10 (sprzed wpisania stanu) → na przycisku 23 szt.
        val stock = stock(b(PalType.P33) to StockEntry(33.0, since))
        val orders = listOf(o(1, "10pal 33cm", before))
        val avail = Warehouse.availableForForm(orders, stock, null)
        assertEquals(23.0, avail[b(PalType.P33)]!!, 1e-9)
        assertEquals("23 szt.", Warehouse.tileLabel(avail[b(PalType.P33)]))
        val row = Warehouse.rows(orders, stock).first { it.id == b(PalType.P33) }
        assertEquals(33.0, row.available, 1e-9)
        assertEquals(10.0, row.ordered, 1e-9)
        assertEquals(23.0, row.free!!, 1e-9)
    }

    @Test fun formEqualsWarehouseCardPoZamowieniachMinusOrdered() {
        // jak na karcie „Palety Buk 25 cm”: Wpisany 41, Odjęte −15, Po zamówieniach 26, Zamówione (otwarte) 10 pal (4) → formularz 16, nie 31
        val row25 = StockRow(b(PalType.P25), entered = 41.0, since = since, deducted = 15.0, ordered = 10.0, orderedN = 4)
        assertEquals(26.0, row25.available, 1e-9)
        assertEquals(16.0, row25.free!!, 1e-9)
        assertEquals("16 szt.", Warehouse.tileLabel(row25.free))

        // te same liczby z zamówień: 15 zrealizowanych po wpisie + 10 otwartych sprzed wpisu
        val stock25 = stock(b(PalType.P25) to StockEntry(41.0, since))
        val orders25 = listOf(
            o(1, "4pal 25cm", after, done = true),
            o(2, "5pal 25cm", after, done = true),
            o(3, "6pal 25cm", after, done = true),
            o(4, "3pal 25cm", before),
            o(5, "3pal 25cm", before),
            o(6, "2pal 25cm", before),
            o(7, "2pal 25cm", before),
        )
        val fromOrders = Warehouse.rows(orders25, stock25).first { it.id == b(PalType.P25) }
        assertEquals(15.0, fromOrders.deducted, 1e-9)
        assertEquals(26.0, fromOrders.available, 1e-9)
        assertEquals(10.0, fromOrders.ordered, 1e-9)
        assertEquals(4, fromOrders.orderedN)
        assertEquals(16.0, fromOrders.free!!, 1e-9)
        assertEquals(16.0, Warehouse.availableForForm(orders25, stock25, null)[b(PalType.P25)]!!, 1e-9)
        assertEquals(19.0, Warehouse.availableForForm(orders25, stock25, orders25[3])[b(PalType.P25)]!!, 1e-9) // +3 z edytowanego

        // Buk 33 cm: Wpisany 2, Odjęte 2, Po zamówieniach 0, otwarte 0 → formularz 0 (nie 2)
        val row33 = StockRow(b(PalType.P33), entered = 2.0, since = since, deducted = 2.0, ordered = 0.0, orderedN = 0)
        assertEquals(0.0, row33.available, 1e-9)
        assertEquals(0.0, row33.free!!, 1e-9)
        val stock33 = stock(b(PalType.P33) to StockEntry(2.0, since))
        val orders33 = listOf(o(8, "2pal 33cm", after, done = true))
        val r33 = Warehouse.rows(orders33, stock33).first { it.id == b(PalType.P33) }
        assertEquals(0.0, r33.available, 1e-9)
        assertEquals(0.0, r33.ordered, 1e-9)
        assertEquals(0.0, r33.free!!, 1e-9)
        assertEquals(0.0, Warehouse.availableForForm(orders33, stock33, null)[b(PalType.P33)]!!, 1e-9)
        assertEquals("0 szt.", Warehouse.tileLabel(0.0))
    }

    @Test fun formShows26Minus10OpenCreatedBeforeStockAs16() {
        val stock = stock(b(PalType.P25) to StockEntry(26.0, since))
        val orders = listOf(o(1, "10pal 25cm", before))
        val row = Warehouse.rows(orders, stock).first { it.id == b(PalType.P25) }
        assertEquals(26.0, row.available, 1e-9) // „Po zamówieniach”
        assertEquals(10.0, row.ordered, 1e-9)
        assertEquals(16.0, Warehouse.availableForForm(orders, stock, null)[b(PalType.P25)]!!, 1e-9)
        assertEquals("16 szt.", Warehouse.tileLabel(16.0))
        for (title in listOf("10 pal 25cm", "10 palet 25cm", "10 palety 25cm", "Palety 10 25cm", "Palety: 10 25cm")) {
            assertEquals(title, 10.0, Assortment.pallets(title), 1e-9)
            assertEquals(title, 16.0, Warehouse.availableForForm(listOf(o(1, title, before)), stock, null)[b(PalType.P25)]!!, 1e-9)
        }
        // anulowane nie zmniejszają puli; zrealizowane po wpisie zmniejszają „Po zamówieniach”
        val extras = listOf(
            o(1, "10pal 25cm", before),
            o(2, "4pal 25cm", after, done = true),
            o(3, "3pal 25cm", before, done = true).copy(notes = "Status: Rezygnacja"),
        )
        val ex = Warehouse.rows(extras, stock).first { it.id == b(PalType.P25) }
        assertEquals(22.0, ex.available, 1e-9)
        assertEquals(12.0, Warehouse.availableForForm(extras, stock, null)[b(PalType.P25)]!!, 1e-9)
    }

    @Test fun editingOrderAddsItsOwnQtyBack() {
        val stock = stock(b(PalType.P33) to StockEntry(33.0, since))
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
        val stock = stock(b(PalType.SCINKI) to StockEntry(5.0, since))
        val orders = listOf(o(1, "10pal ścinki", before), o(2, "3pal ścinki", after))
        assertEquals(0.0, Warehouse.availableForForm(orders, stock, null)[b(PalType.SCINKI)]!!, 1e-9)
        assertEquals("0 szt.", Warehouse.tileLabel(0.0))
        assertNull(Warehouse.availableForForm(orders, emptyMap<StockId, StockEntry>(), null)[b(PalType.SCINKI)])
        assertEquals("— szt.", Warehouse.tileLabel(null))
    }

    @Test fun dryWetScinkiAndWoodUseTheSameFreeCount() {
        val stock = stock(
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
        assertEquals(2.0, avail[b(PalType.MOKRE_SCINKI)]!!, 1e-9) // Po zam. 5 − otwarte 3
        assertEquals(4.0, avail[StockId.wood("olcha", wet = true)]!!, 1e-9)
    }

    @Test fun palletChoicesOnlyStockForSelectedDryness() {
        val olcha = StockId.wood("olcha", wet = false)
        val olchaWet = StockId.wood("olcha", wet = true)
        val avail = availMap(
            b(PalType.P25) to 23.0,
            b(PalType.P33) to 0.0,
            b(PalType.SCINKI) to 5.0,
            b(PalType.MOKRE25) to 8.0,
            olcha to 4.0,
            olchaWet to 2.0,
        )
        val dry = Warehouse.palletChoices(avail, wet = false)
        assertEquals(listOf("25 cm", "33 cm", "Ścinki", "Olcha"), dry.map { it.label })
        assertEquals(23.0, dry[0].free, 1e-9)
        assertTrue(dry[1].exhausted)
        assertFalse(dry[0].exhausted)
        assertEquals("25cm", dry[0].length)
        assertEquals("", dry[3].length)
        assertEquals("olcha", dry[3].woodKind)
        assertTrue(dry[2].scinki)
        assertTrue(dry.none { it.wet })
        val wet = Warehouse.palletChoices(avail, wet = true)
        assertEquals(listOf("25 cm", "Olcha"), wet.map { it.label })
        assertTrue(wet.all { it.wet })
        assertEquals(8.0, wet[0].free, 1e-9)
        // brak wpisanego stanu (null) nie wchodzi na listę
        assertTrue(wet.none { it.label == "33 cm" || it.label == "Ścinki" })
    }

    @Test fun palletChoicesKeepsCurrentEvenWithoutStock() {
        val avail = availMap(b(PalType.P25) to 10.0)
        val cur = b(PalType.P33)
        val list = Warehouse.palletChoices(avail, wet = false, current = cur)
        assertEquals(listOf("25 cm", "33 cm"), list.map { it.label })
        assertEquals(0.0, list[1].free, 1e-9)
        assertTrue(list[1].exhausted)
    }

    @Test fun palletChoiceTitleStaysCompatible() {
        fun title(ch: PalletChoice, qty: String = "3") = OrderTitle(
            Assortment.PALETY, length = ch.length, palQty = qty,
            dry = if (ch.wet) "mokre" else "suche", woodKind = ch.woodKind, palScinki = ch.scinki,
        ).title
        val p25 = PalletChoice.of(b(PalType.P25), 23.0)
        assertEquals("3pal 25cm suche", title(p25))
        assertEquals(b(PalType.P25), Warehouse.stockId(title(p25)))
        val mokre = PalletChoice.of(b(PalType.MOKRE33), 2.0)
        assertEquals("3pal 33cm mokre", title(mokre))
        assertEquals(b(PalType.MOKRE33), Warehouse.stockId(title(mokre)))
        val sc = PalletChoice.of(b(PalType.SCINKI), 1.0)
        assertTrue(title(sc).contains("ścinki") || title(sc).contains("scinki"))
        assertEquals(b(PalType.SCINKI), Warehouse.stockId(title(sc)))
        val wood = PalletChoice.of(StockId.wood("olcha"), 4.0)
        assertEquals("3pal olcha", title(wood))
        assertEquals(StockId.wood("olcha"), Warehouse.stockId(title(wood)))
        val woodWet = PalletChoice.of(StockId.wood("olcha", wet = true), 2.0)
        assertEquals("3pal olcha mokre", title(woodWet))
        assertEquals(StockId.wood("olcha", wet = true), Warehouse.stockId(title(woodWet)))
        assertEquals(listOf("1", "2", "3", "4"), TitleParts.PAL_QTY)
        assertFalse("5" in TitleParts.PAL_QTY)
    }
}
