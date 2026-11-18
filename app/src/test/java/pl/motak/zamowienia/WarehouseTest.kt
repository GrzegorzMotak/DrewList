package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Assortment
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.OrderTitle
import pl.motak.zamowienia.data.PalType
import pl.motak.zamowienia.data.StockDoc
import pl.motak.zamowienia.data.StockEntry
import pl.motak.zamowienia.data.StockId
import pl.motak.zamowienia.data.Warehouse
import java.time.Instant

class WarehouseTest {
    private val since = Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
    private val before = "2026-10-30T10:00:00Z"
    private val after = "2026-11-02T10:00:00Z"
    private fun o(id: Long, title: String, created: String?, done: Boolean = false, notes: String = "", deleted: Boolean = false, upd: Long = 1L, due: String? = null) =
        Order(localId = id, remoteId = "r$id", title = title, notes = notes, due = due, createdAt = created,
            status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN, deleted = deleted, localUpdatedAt = upd)
    private fun b(t: PalType) = StockId.builtin(t)
    private fun w(name: String, wet: Boolean = false) = StockId.wood(name, wet)

    @Test fun typeFromTitle() {
        assertEquals(PalType.P25, Warehouse.type("6pal 25cm"))
        assertEquals(PalType.P33, Warehouse.type("4pal 33cm suche"))
        assertEquals(PalType.SCINKI, Warehouse.type("3pal ścinki"))
        assertEquals(PalType.MOKRE_SCINKI, Warehouse.type("3pal 25cm ścinki mokre"))
        assertEquals(PalType.MOKRE25, Warehouse.type("6pal 25cm mokre"))
        assertEquals(PalType.MOKRE33, Warehouse.type("4pal 33cm mokre"))
        assertEquals(PalType.MOKRE25, Warehouse.type("4pal mokre")) // legacy bez długości
        assertNull(Warehouse.type("10mp 25cm"))
        assertNull(Warehouse.type("5mp ścinki"))
        assertNull(Warehouse.type("2pal 40cm"))
        assertNull(Warehouse.type("5pal olcha")) // drewno = StockId.Wood
        assertNull(Warehouse.type("5pal olcha mokre"))
    }

    @Test fun stockIdWoodWetDryAndMokreLengths() {
        assertEquals(b(PalType.MOKRE25), Warehouse.stockId("6pal 25cm mokre"))
        assertEquals(b(PalType.MOKRE33), Warehouse.stockId("3pal 33cm mokre"))
        assertEquals(b(PalType.MOKRE25), Warehouse.stockId("4pal mokre"))
        assertEquals(w("olcha", wet = false), Warehouse.stockId("5pal olcha"))
        assertEquals(w("olcha", wet = true), Warehouse.stockId("5pal olcha mokre"))
        assertEquals(w("czereśnia", wet = false), Warehouse.stockId("3pal czereśnia"))
        assertEquals(w("olcha", wet = true), Warehouse.stockId("5pal olcha mokre", setOf("olcha", "czereśnia")))
        assertEquals(b(PalType.SCINKI), Warehouse.stockId("2pal olcha ścinki"))
        assertEquals(b(PalType.MOKRE_SCINKI), Warehouse.stockId("2pal ścinki mokre"))
        assertEquals(b(PalType.SCINKI), Warehouse.stockId("2pal ścinki"))
        assertEquals(b(PalType.P25), Warehouse.stockId("6pal 25cm suche"))
    }

    @Test fun palScinkiTitleRoundTrip() {
        val t = OrderTitle(Assortment.PALETY, length = "25cm", palQty = "3", dry = "suche", palScinki = true).title
        assertEquals("3pal 25cm ścinki suche", t)
        val p = OrderTitle.parse(t, Assortment.PALETY)
        assertTrue(p.palScinki); assertEquals("25cm", p.length); assertEquals("3", p.palQty); assertEquals("suche", p.dry)
        assertFalse(OrderTitle.parse("3pal 25cm suche", Assortment.PALETY).palScinki)
        assertEquals("3pal 25cm suche", OrderTitle(Assortment.PALETY, length = "25cm", palQty = "3", dry = "suche").title)
    }

    @Test fun woodTitleRoundTripWetAndDry() {
        val dry = OrderTitle(Assortment.PALETY, palQty = "5", woodKind = "olcha").title
        assertEquals("5pal olcha", dry)
        val p = OrderTitle.parse(dry, Assortment.PALETY)
        assertEquals("olcha", p.woodKind); assertEquals("5", p.palQty); assertEquals("", p.length)
        assertTrue(p.dry.isBlank() || p.dry == "suche")

        val wet = OrderTitle(Assortment.PALETY, palQty = "5", woodKind = "olcha", dry = "mokre").title
        assertEquals("5pal olcha mokre", wet)
        val pw = OrderTitle.parse(wet, Assortment.PALETY)
        assertEquals("olcha", pw.woodKind); assertEquals("mokre", pw.dry)

        val withSc = OrderTitle(Assortment.PALETY, palQty = "2", woodKind = "czereśnia", palScinki = true).title
        assertEquals("2pal ścinki czereśnia", withSc)
    }

    private val orders = listOf(
        o(1, "6pal 25cm", after, upd = 5),
        o(1, "10pal 25cm", after, upd = 1),
        o(2, "4pal 25cm", after, done = true),
        o(3, "5pal 25cm", before),
        o(4, "7pal 25cm", after, done = true, notes = "Status: Rezygnacja"),
        o(5, "3pal 25cm", after, deleted = true),
        o(6, "2pal 33cm", before),
        o(7, "3pal 33cm", after, done = true, notes = "Częściowa: 3/5 z zamówienia r6"),
        o(8, "3pal ścinki", after),
        o(9, "2pal 40cm", after),
        o(10, "4pal 25cm mokre", after),
        o(11, "5pal olcha", after),
        o(12, "2pal olcha mokre", after),
        o(13, "3pal 33cm mokre", after),
    )
    private val stock = mapOf(
        b(PalType.P25) to StockEntry(20.0, since),
        b(PalType.P33) to StockEntry(2.0, since),
        b(PalType.SCINKI) to StockEntry(1.0, since),
        b(PalType.MOKRE25) to StockEntry(10.0, since),
        b(PalType.MOKRE33) to StockEntry(6.0, since),
        w("olcha", wet = false) to StockEntry(8.0, since),
        w("olcha", wet = true) to StockEntry(4.0, since),
    )

    @Test fun rowsNetCorrectly() {
        val r = Warehouse.rows(orders, stock).associateBy { it.id }
        assertEquals(10.0, r.getValue(b(PalType.P25)).deducted, 0.001)
        assertEquals(10.0, r.getValue(b(PalType.P25)).available, 0.001)
        assertEquals(11.0, r.getValue(b(PalType.P25)).ordered, 0.001)
        assertEquals(2, r.getValue(b(PalType.P25)).orderedN)
        assertEquals(0.0, r.getValue(b(PalType.P25)).free!!, 0.001) // „Po zamówieniach” 10 − 11 zamówionych (otwartych)
        assertEquals(0.0, r.getValue(b(PalType.P33)).free!!, 0.001) // 2 w stanie, 2 otwarte sprzed stanu
        assertEquals(0.0, r.getValue(b(PalType.SCINKI)).free!!, 0.001) // ujemne dostępne → 0 na formularzu
        assertEquals(0.0, r.getValue(b(PalType.P33)).deducted, 0.001)
        assertEquals(2.0, r.getValue(b(PalType.P33)).ordered, 0.001)
        assertEquals(-2.0, r.getValue(b(PalType.SCINKI)).available, 0.001)
        assertTrue(r.getValue(b(PalType.SCINKI)).negative)
        assertFalse(r.getValue(b(PalType.P25)).negative)
        assertEquals(4.0, r.getValue(b(PalType.MOKRE25)).deducted, 0.001)
        assertEquals(6.0, r.getValue(b(PalType.MOKRE25)).available, 0.001)
        assertEquals(3.0, r.getValue(b(PalType.MOKRE33)).deducted, 0.001)
        assertEquals(3.0, r.getValue(b(PalType.MOKRE33)).available, 0.001)
        assertEquals(5.0, r.getValue(w("olcha")).deducted, 0.001)
        assertEquals(3.0, r.getValue(w("olcha")).available, 0.001)
        assertEquals(2.0, r.getValue(w("olcha", wet = true)).deducted, 0.001)
        assertEquals(2.0, r.getValue(w("olcha", wet = true)).available, 0.001)
        assertEquals(2.0, Warehouse.otherOpen(orders, stock), 0.001)
    }

    @Test fun deleteOrEditRestores() {
        val withoutO1 = orders.filterNot { it.localId == 1L }
        assertEquals(16.0, Warehouse.rows(withoutO1, stock).first { it.id == b(PalType.P25) }.available, 0.001)
        val edited = orders.map { if (it.localId == 1L && it.localUpdatedAt == 5L) it.copy(title = "2pal 25cm", localUpdatedAt = 9) else it }
        assertEquals(14.0, Warehouse.rows(edited, stock).first { it.id == b(PalType.P25) }.available, 0.001)
    }

    /** v1.77: nierozpoznane palety – lista zamówień (tytuł/termin/qty) do rozwinięcia w Magazynie. */
    @Test fun otherOpenOrdersListsUnrecognized() {
        val list = Warehouse.otherOpenOrders(orders, stock)
        assertEquals(1, list.size)
        assertEquals(9L, list[0].localId)
        assertEquals("2pal 40cm", list[0].title)
        assertEquals(2.0, Warehouse.otherOpen(orders, stock), 0.001)

        val multi = listOf(
            o(20, "1pal 40cm", after, due = "2026-11-10T00:00:00.000Z"),
            o(21, "3pal 50cm", after, due = "2026-11-05T00:00:00.000Z"),
            o(22, "2pal 40cm", after, due = null),
            o(23, "6pal 25cm", after, due = "2026-11-01T00:00:00.000Z"), // rozpoznane – poza listą
            o(24, "4pal 40cm", after, done = true, due = "2026-11-02T00:00:00.000Z"), // zrealizowane
            o(25, "1pal 40cm", after, done = true, notes = "Status: Rezygnacja", due = "2026-11-03T00:00:00.000Z"),
        )
        val got = Warehouse.otherOpenOrders(multi, stock)
        assertEquals(listOf(21L, 20L, 22L), got.map { it.localId })
        assertEquals(1 + 3 + 2, Warehouse.otherOpen(multi, stock).toInt())
        assertEquals("3pal 50cm", got[0].title)
        assertEquals("1pal 40cm", got[1].title)
        assertNull(got[2].due)
    }

    @Test fun noStockEnteredMeansNoDeduction() {
        val r = Warehouse.rows(orders, emptyMap()).first { it.id == b(PalType.P25) }
        assertEquals(0.0, r.deducted, 0.001); assertFalse(r.negative)
        assertNull(Warehouse.preview(orders, emptyMap(), null, "5pal 25cm"))
    }

    @Test fun previewForForm() {
        val o1 = orders.first { it.localId == 1L && it.localUpdatedAt == 5L }
        // karta: wolne 0 (10 − 11); edycja o1 dodaje 6, po 8 zostaje -2
        assertEquals(b(PalType.P25) to -2.0, Warehouse.preview(orders, stock, o1, "8pal 25cm"))
        val now = Instant.parse("2026-11-04T10:00:00Z").toEpochMilli()
        // wolne 0 − 15 = -15
        assertEquals(b(PalType.P25) to -15.0, Warehouse.preview(orders, stock, null, "15pal 25cm", now))
        val o3 = orders.first { it.localId == 3L }
        // edycja o3 dodaje 5, po 9 zostaje -4
        assertEquals(b(PalType.P25) to -4.0, Warehouse.preview(orders, stock, o3, "9pal 25cm"))
        assertNull(Warehouse.preview(orders, stock, null, "10mp 25cm"))
        // olcha: Po zam. 3 − otwarte 5 = 0; po 2 zostaje -2
        assertEquals(w("olcha") to -2.0, Warehouse.preview(orders, stock, null, "2pal olcha", now))
        // mokre 25: Po zam. 6 − otwarte 4 = 2; po 3 zostaje -1
        assertEquals(b(PalType.MOKRE25) to -1.0, Warehouse.preview(orders, stock, null, "3pal 25cm mokre", now))
        // olcha mokre: Po zam. 2 − otwarte 2 = 0; po 2 zostaje -2
        assertEquals(w("olcha", wet = true) to -2.0, Warehouse.preview(orders, stock, null, "2pal olcha mokre", now))
    }

    private fun ms(s: String) = java.time.Instant.parse(s).toEpochMilli()

    @Test fun stockDocRoundTrip() {
        val d = StockDoc().withSet(PalType.P25, 20.0, ms("2026-11-01T10:00:00Z"))
            .withDelivery(PalType.P25, 5.0, ms("2026-11-02T08:00:00Z"))
            .withSet(PalType.SCINKI, 3.5, ms("2026-11-01T11:00:00Z"))
            .withSet(PalType.MOKRE25, 8.0, ms("2026-11-01T12:00:00Z"))
            .withSet(PalType.MOKRE33, 4.0, ms("2026-11-01T12:30:00Z"))
            .withSet(w("olcha", wet = true), 5.0, ms("2026-11-01T13:00:00Z"))
            .withDelivery(w("olcha", wet = true), 2.0, ms("2026-11-02T09:00:00Z"))
            .withSet(w("olcha"), 1.0, ms("2026-11-01T14:00:00Z"))
        val txt = d.serialize()
        assertTrue(txt.contains("Stan 25 cm: 20 | 2026-11-01T10:00:00Z"))
        assertTrue(txt.contains("Dostawa 25 cm: +5 | 2026-11-02T08:00:00Z"))
        assertTrue(txt.contains("Stan mokre 25 cm: 8 |"))
        assertTrue(txt.contains("Stan mokre 33 cm: 4 |"))
        assertTrue(txt.contains("Stan mokre olcha: 5 |"))
        assertTrue(txt.contains("Dostawa mokre olcha: +2 |"))
        assertTrue(txt.contains("Stan olcha: 1 |"))
        assertEquals(d, StockDoc.parse(txt))
        val e = d.entries()
        assertEquals(25.0, e[b(PalType.P25)]!!.base, 0.0)
        assertEquals(ms("2026-11-01T10:00:00Z"), e[b(PalType.P25)]!!.since)
        assertNull(e[b(PalType.P33)])
        assertEquals(8.0, e[b(PalType.MOKRE25)]!!.base, 0.0)
        assertEquals(7.0, e[w("olcha", wet = true)]!!.base, 0.0)
        assertEquals(1.0, e[w("olcha")]!!.base, 0.0)
        assertTrue(StockDoc.parse("zwykła notatka\nStan 33cm: abc | x").isEmpty)
    }

    @Test fun legacyMokreMigratesToMokre25WithNote() {
        val legacy = """
            DrewList – stan magazynu palet. Linie zapisuje aplikacja (nie zmieniaj ręcznie).
            Stan mokre: 12 | 2026-11-01T10:00:00Z
            Dostawa mokre: +3 | 2026-11-02T08:00:00Z
        """.trimIndent()
        val d = StockDoc.parse(legacy)
        assertEquals(Warehouse.LEGACY_MOKRE_NOTE, d.migrationNote)
        val e = d.entries()
        assertEquals(15.0, e[b(PalType.MOKRE25)]!!.base, 0.0)
        assertNull(e[b(PalType.MOKRE33)])
        val again = StockDoc.parse(d.serialize())
        assertEquals(Warehouse.LEGACY_MOKRE_NOTE, again.migrationNote)
        assertEquals(15.0, again.entries()[b(PalType.MOKRE25)]!!.base, 0.0)
    }

    @Test fun stockDocMergeNewestSetWinsDeliveriesSummed() {
        val base = StockDoc().withSet(PalType.P33, 10.0, ms("2026-11-01T10:00:00Z"))
        val phone = base.withDelivery(PalType.P33, 4.0, ms("2026-11-02T10:00:00Z"))
        val tablet = base.withDelivery(PalType.P33, 6.0, ms("2026-11-02T11:00:00Z"))
        val m = StockDoc.merge(phone, tablet)
        assertEquals(20.0, m.entries()[b(PalType.P33)]!!.base, 0.0)
        assertEquals(m, StockDoc.merge(m, phone))
        val counted = tablet.withSet(PalType.P33, 7.0, ms("2026-11-03T09:00:00Z"))
        val m2 = StockDoc.merge(phone, counted)
        assertEquals(7.0, m2.entries()[b(PalType.P33)]!!.base, 0.0)
        assertTrue(m2.deliveries.isEmpty())
    }

    @Test fun stockTaskIsNeverAnOrder() {
        assertTrue(Warehouse.isStockTask(Warehouse.TASK_TITLE))
        assertTrue(Warehouse.isStockList(Warehouse.LIST_TITLE))
        assertFalse(Warehouse.isStockTask("3pal 25cm Kowalski"))
    }

    @Test fun formTilesAvailabilityExcludesEditedOrder() {
        val since = Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
        val stock = mapOf(
            b(PalType.P25) to StockEntry(20.0, since),
            b(PalType.SCINKI) to StockEntry(2.0, since),
            b(PalType.MOKRE25) to StockEntry(5.0, since),
            w("olcha", wet = true) to StockEntry(4.0, since),
            w("olcha") to StockEntry(3.0, since),
        )
        val o1 = Order(localId = 1, remoteId = "a", title = "6pal 25cm suche", createdAt = "2026-11-02T10:00:00Z")
        val o2 = Order(localId = 2, remoteId = "b", title = "3pal 25cm ścinki", createdAt = "2026-11-02T11:00:00Z")
        val o3 = Order(localId = 3, remoteId = "c", title = "2pal olcha", createdAt = "2026-11-02T12:00:00Z")
        val all = listOf(o1, o2, o3)
        val fresh = Warehouse.availableForForm(all, stock, null)
        // P25: Po zam. 14 − otwarte 6 = 8; ścinki: −1 − 3 → 0; olcha: 1 − 2 → 0
        assertEquals(8.0, fresh[b(PalType.P25)]!!, 1e-9)
        assertEquals(0.0, fresh[b(PalType.SCINKI)]!!, 1e-9)
        assertNull(fresh[b(PalType.P33)])
        assertEquals(5.0, fresh[b(PalType.MOKRE25)]!!, 1e-9)
        assertEquals(0.0, fresh[w("olcha")]!!, 1e-9)
        assertEquals(4.0, fresh[w("olcha", wet = true)]!!, 1e-9)
        val editing = Warehouse.availableForForm(all, stock, o1)
        assertEquals(14.0, editing[b(PalType.P25)]!!, 1e-9) // 8 + 6 z edytowanego
        val woods = Warehouse.availableWoods(all, stock, null)
        assertEquals(2, woods.size)
        assertTrue(woods.any { it.first.wet && it.first.norm == "olcha" && it.second == 4.0 })
        assertTrue(woods.any { !it.first.wet && it.first.norm == "olcha" && it.second == 0.0 })
        assertEquals("— szt.", Warehouse.tileLabel(null))
        assertEquals(PalType.P33, PalType.forLength("33cm"))
        assertEquals(PalType.MOKRE25, PalType.wetForLength("25cm"))
        assertEquals(PalType.MOKRE33, PalType.wetForLength("33cm"))
        assertNull(PalType.forLength("20cm"))
        assertEquals(2, Warehouse.level(0.0)); assertEquals(2, Warehouse.level(-1.0))
        assertEquals(1, Warehouse.level(5.0)); assertEquals(0, Warehouse.level(6.0))
    }

    @Test fun wetToDryTransferByLengthAndWood() {
        val t0 = ms("2026-11-01T10:00:00Z")
        val t1 = ms("2026-11-05T12:00:00Z")
        val base = StockDoc()
            .withSet(PalType.MOKRE25, 10.0, t0)
            .withSet(PalType.MOKRE33, 8.0, t0)
            .withSet(PalType.P25, 5.0, t0)
            .withSet(PalType.P33, 1.0, t0)
            .withSet(w("olcha", wet = true), 6.0, t0)

        // mokre 25 → 25 cm
        val d25 = base.withWetToDry(b(PalType.MOKRE25), 3.0, b(PalType.P25), t1)
        val e25 = d25.entries()
        assertEquals(7.0, e25[b(PalType.MOKRE25)]!!.base, 1e-9)
        assertEquals(8.0, e25[b(PalType.P25)]!!.base, 1e-9)
        assertEquals(t0, e25[b(PalType.MOKRE25)]!!.since)
        val txt = d25.serialize()
        assertTrue(txt.contains("Dostawa mokre 25 cm: -3 |"))
        assertTrue(txt.contains("Dostawa 25 cm: +3 |"))
        assertEquals(d25, StockDoc.parse(txt))

        // mokre 33 → 33 cm
        val d33 = base.withWetToDry(b(PalType.MOKRE33), 2.0, b(PalType.P33), t1)
        assertEquals(6.0, d33.entries()[b(PalType.MOKRE33)]!!.base, 1e-9)
        assertEquals(3.0, d33.entries()[b(PalType.P33)]!!.base, 1e-9)

        // gatunek mokry → suchy tego samego (pierwsza sucha pula = Stan, nie Dostawa)
        val dw = base.withWetToDry(w("olcha", wet = true), 2.0, w("olcha"), t1)
        assertEquals(4.0, dw.entries()[w("olcha", wet = true)]!!.base, 1e-9)
        assertEquals(2.0, dw.entries()[w("olcha")]!!.base, 1e-9)
        assertTrue(dw.serialize().contains("Stan olcha: 2 |"))
        assertTrue(dw.serialize().contains("Dostawa mokre olcha: -2 |"))
        // gdy sucha pula już istnieje – kolejne przeniesienie = Dostawa
        val base2 = base.withSet(w("olcha"), 1.0, t0)
        val dw2 = base2.withWetToDry(w("olcha", wet = true), 1.0, w("olcha"), t1)
        assertEquals(2.0, dw2.entries()[w("olcha")]!!.base, 1e-9) // 1 + 1
        assertTrue(dw2.serialize().contains("Dostawa olcha: +1 |"))

        assertTrue(Warehouse.isDryTransferTarget(b(PalType.MOKRE25), b(PalType.P25)))
        assertTrue(Warehouse.isDryTransferTarget(b(PalType.MOKRE33), b(PalType.P33)))
        assertFalse(Warehouse.isDryTransferTarget(b(PalType.MOKRE25), b(PalType.P33)))
        assertFalse(Warehouse.isDryTransferTarget(b(PalType.MOKRE25), b(PalType.SCINKI)))
        assertTrue(Warehouse.isDryTransferTarget(w("olcha", wet = true), w("olcha")))
        assertFalse(Warehouse.isDryTransferTarget(w("olcha", wet = true), w("czereśnia")))
        assertEquals(listOf(b(PalType.P25)), Warehouse.dryTransferTargets(b(PalType.MOKRE25)))
        assertEquals(listOf(w("olcha")), Warehouse.dryTransferTargets(w("olcha", wet = true)))
        assertTrue(Warehouse.dryTransferTargets(b(PalType.P25)).isEmpty())
        assertEquals(b(PalType.P25), Warehouse.dryTargetFor(b(PalType.MOKRE25)))
        assertEquals(w("olcha"), Warehouse.dryTargetFor(w("olcha", wet = true)))
        assertNull(Warehouse.dryTargetFor(w("olcha")))
    }

    @Test fun wetToDryRespectsOrderDeductionsInRows() {
        val t0 = ms("2026-11-01T10:00:00Z")
        val t1 = ms("2026-11-05T12:00:00Z")
        // 10 mokrych 25, zamówienie 4 mokre 25 po stanie → available 6; przeniesienie 3 → mokre 3, 25cm +3
        val stockDoc = StockDoc().withSet(PalType.MOKRE25, 10.0, t0).withSet(PalType.P25, 1.0, t0)
            .withWetToDry(b(PalType.MOKRE25), 3.0, b(PalType.P25), t1)
        val stock = stockDoc.entries()
        val orders = listOf(o(1, "4pal 25cm mokre", "2026-11-02T10:00:00Z"))
        val r = Warehouse.rows(orders, stock).associateBy { it.id }
        assertEquals(3.0, r.getValue(b(PalType.MOKRE25)).available, 1e-9) // 10 - 3(transfer) - 4(zam) = 3
        assertEquals(4.0, r.getValue(b(PalType.P25)).available, 1e-9) // 1 + 3
    }

    @Test fun woodWetKeysDistinctFromDry() {
        assertEquals("ww:olcha", w("olcha", wet = true).key)
        assertEquals("w:olcha", w("olcha").key)
        assertTrue(w("olcha", wet = true).isWet)
        assertFalse(w("olcha").isWet)
        assertEquals(w("olcha"), w("olcha", wet = true).asDry())
        assertEquals(w("olcha", wet = true), w("olcha").asWet())
    }

    /** v1.75: suchy bez mokrego → tylko suchy wiersz (mokre = osobny asortyment, „＋ Dodaj”). */
    @Test fun rowsShowsOnlyExistingWoodAssortments() {
        val since = ms("2026-11-01T10:00:00Z")
        val stock = mapOf<StockId, StockEntry>(w("olcha") to StockEntry(5.0, since))
        val r = Warehouse.rows(emptyList(), stock).associateBy { it.id }
        assertFalse(r.containsKey(w("olcha", wet = true)))
        assertTrue(r.containsKey(w("olcha")))
        assertEquals(5.0, r.getValue(w("olcha")).entered, 1e-9)
        assertTrue(r.containsKey(b(PalType.MOKRE25)))
        assertTrue(r.containsKey(b(PalType.MOKRE33)))
        assertEquals(0L, r.getValue(b(PalType.MOKRE25)).since)
    }

    @Test fun summaryAvailableOnlyPositiveWithOrdered() {
        val since = ms("2026-11-01T10:00:00Z")
        val stock = mapOf<StockId, StockEntry>(
            b(PalType.P25) to StockEntry(20.0, since),
            b(PalType.P33) to StockEntry(0.0, since), // wpisane, dostępne 0 → ukryte
            b(PalType.SCINKI) to StockEntry(1.0, since),
            b(PalType.MOKRE25) to StockEntry(10.0, since),
            // P33 mokre nie wpisane – nie w summary
        )
        val orders = listOf(
            o(1, "6pal 25cm", "2026-11-02T10:00:00Z"),
            o(2, "5pal 25cm", "2026-11-03T10:00:00Z"),
            o(3, "3pal ścinki", "2026-11-02T10:00:00Z"), // available -2 → ukryte (nie „dostępne”)
            o(4, "4pal 25cm mokre", "2026-11-02T10:00:00Z"),
            o(5, "2pal 40cm", "2026-11-02T10:00:00Z"),
        )
        val rows = Warehouse.rows(orders, stock)
        val sum = Warehouse.summaryAvailable(rows)
        val by = sum.associateBy { it.id }
        assertTrue(by.containsKey(b(PalType.P25)))
        assertEquals(9.0, by.getValue(b(PalType.P25)).available, 1e-9) // 20-6-5
        assertEquals(11.0, by.getValue(b(PalType.P25)).ordered, 1e-9)
        assertEquals(2, by.getValue(b(PalType.P25)).orderedN)
        assertFalse(by.containsKey(b(PalType.P33))) // 0 dostępnych
        assertFalse(by.containsKey(b(PalType.SCINKI))) // ujemne / 0 nie „dostępne”
        assertTrue(by.containsKey(b(PalType.MOKRE25)))
        assertEquals(6.0, by.getValue(b(PalType.MOKRE25)).available, 1e-9)
        assertEquals(4.0, by.getValue(b(PalType.MOKRE25)).ordered, 1e-9)
        assertFalse(by.containsKey(b(PalType.MOKRE33))) // nie wpisane
        val line = Warehouse.summaryLine(by.getValue(b(PalType.P25)))
        assertTrue(line.contains("9") && line.contains("zamówione") && line.contains("11"))
        val dry = rows.filter { !it.id.isWet }
        assertEquals(20.0 - 11.0 + 0.0 + (1.0 - 3.0), Warehouse.cardTotal(dry)!!, 1e-9) // 9+0-2
        assertNull(Warehouse.cardTotal(rows.filter { it.id == b(PalType.MOKRE33) }))
    }

    @Test fun stockLabelsFullPolish() {
        assertEquals("Palety Buk 25 cm", b(PalType.P25).label)
        assertEquals("Palety Buk 33 cm", b(PalType.P33).label)
        assertEquals("Palety Ścinki", b(PalType.SCINKI).label)
        assertEquals("Palety mokre 25 cm", b(PalType.MOKRE25).label)
        assertEquals("Palety mokre 33 cm", b(PalType.MOKRE33).label)
        assertEquals("Palety mokre Ścinki", b(PalType.MOKRE_SCINKI).label)
        assertEquals("Palety Olcha (suche)", w("olcha").label)
        assertEquals("Palety Olcha (mokre)", w("olcha", wet = true).label)
        assertEquals("Palety Czereśnia (mokre)", w("czereśnia", wet = true).label)
        // short sync keys bez zmian
        assertEquals("25 cm", b(PalType.P25).short)
        assertEquals("mokre olcha", w("olcha", wet = true).short)
        assertEquals("olcha", w("olcha").short)
    }

    @Test fun existingWetWoodNormsIgnoresDryOnly() {
        val since = ms("2026-11-01T10:00:00Z")
        val dryOnly = mapOf<StockId, StockEntry>(w("olcha") to StockEntry(5.0, since))
        assertTrue(Warehouse.existingWetWoodNorms(dryOnly).isEmpty())
        val withWet = dryOnly + (w("olcha", wet = true) to StockEntry(3.0, since))
        assertEquals(setOf("olcha"), Warehouse.existingWetWoodNorms(withWet))
        // since=0 nie liczy się jako „już jest”
        val unset = mapOf<StockId, StockEntry>(w("olcha", wet = true) to StockEntry(0.0, 0L))
        assertTrue(Warehouse.existingWetWoodNorms(unset).isEmpty())
    }

    @Test fun setAndDeliverWetWoodAndMokre25() {
        val t0 = ms("2026-11-01T10:00:00Z")
        val t1 = ms("2026-11-02T10:00:00Z")
        // suchy olcha już jest – da się ustawić mokre i mokre 25
        var d = StockDoc().withSet(w("olcha"), 2.0, t0)
            .withSet(w("olcha", wet = true), 7.0, t0)
            .withSet(PalType.MOKRE25, 12.0, t0)
            .withDelivery(w("olcha", wet = true), 3.0, t1)
            .withDelivery(b(PalType.MOKRE25), 2.0, t1)
        val e = d.entries()
        assertEquals(10.0, e[w("olcha", wet = true)]!!.base, 1e-9)
        assertEquals(14.0, e[b(PalType.MOKRE25)]!!.base, 1e-9)
        assertTrue(d.serialize().contains("Stan mokre olcha: 7 |"))
        assertTrue(d.serialize().contains("Dostawa mokre olcha: +3 |"))
        assertTrue(d.serialize().contains("Stan mokre 25 cm: 12 |"))
        assertTrue(d.serialize().contains("Dostawa mokre 25 cm: +2 |"))
        val again = StockDoc.parse(d.serialize())
        assertEquals(10.0, again.entries()[w("olcha", wet = true)]!!.base, 1e-9)
        assertEquals(14.0, again.entries()[b(PalType.MOKRE25)]!!.base, 1e-9)
    }

    @Test fun wetScinkiTransferAndRows() {
        val t0 = ms("2026-11-01T10:00:00Z")
        val t1 = ms("2026-11-05T12:00:00Z")
        val d = StockDoc().withSet(PalType.MOKRE_SCINKI, 10.0, t0).withSet(PalType.SCINKI, 1.0, t0)
            .withWetToDry(b(PalType.MOKRE_SCINKI), 4.0, b(PalType.SCINKI), t1)
        assertEquals(6.0, d.entries()[b(PalType.MOKRE_SCINKI)]!!.base, 1e-9)
        assertEquals(5.0, d.entries()[b(PalType.SCINKI)]!!.base, 1e-9)
        assertTrue(Warehouse.isDryTransferTarget(b(PalType.MOKRE_SCINKI), b(PalType.SCINKI)))
        assertEquals(listOf(b(PalType.SCINKI)), Warehouse.dryTransferTargets(b(PalType.MOKRE_SCINKI)))
        val r = Warehouse.rows(emptyList(), d.entries()).associateBy { it.id }
        assertTrue(r.containsKey(b(PalType.MOKRE_SCINKI)))
        assertTrue(r.containsKey(b(PalType.SCINKI)))
    }

    @Test fun clearRemoveRenameAndTombstoneMerge() {
        assertTrue(Warehouse.canDeleteStock(w("olcha")))
        assertTrue(Warehouse.canDeleteStock(w("olcha", wet = true)))
        assertTrue(Warehouse.canRenameStock(w("olcha")))
        assertFalse(Warehouse.canDeleteStock(b(PalType.P25)))
        assertFalse(Warehouse.canRenameStock(b(PalType.SCINKI)))
        assertTrue(Warehouse.isCoreStock(b(PalType.P25)))
        assertFalse(Warehouse.isCoreStock(w("olcha")))
        val t0 = ms("2026-11-01T10:00:00Z")
        val t1 = ms("2026-11-05T12:00:00Z")
        val t2 = ms("2026-11-06T12:00:00Z")
        var d = StockDoc()
            .withSet(PalType.SCINKI, 5.0, t0)
            .withSet(w("olcha", wet = true), 8.0, t0)
            .withSet(w("olcha"), 2.0, t0)
        d = d.withClear(b(PalType.SCINKI), t1)
        assertNull(d.entries()[b(PalType.SCINKI)])
        assertTrue(d.serialize().contains("Usunięto ścinki:"))
        val remoteStillHas = StockDoc().withSet(PalType.SCINKI, 5.0, t0)
        val merged = StockDoc.merge(d, remoteStillHas)
        assertNull(merged.entries()[b(PalType.SCINKI)])

        // v1.75: Usuń mokre olcha – sucha zostaje
        d = StockDoc().withSet(w("olcha", wet = true), 8.0, t0).withSet(w("olcha"), 2.0, t0)
            .withRemoveWood(w("olcha", wet = true), t1)
        assertNull(d.entries()[w("olcha", wet = true)])
        assertEquals(2.0, d.entries()[w("olcha")]!!.base, 1e-9)
        assertTrue(d.serialize().contains("Usunięto mokre olcha:"))
        assertFalse(d.serialize().contains("Usunięto olcha:"))
        val resurrectWet = StockDoc().withSet(w("olcha", wet = true), 9.0, t0)
        assertNull(StockDoc.merge(d, resurrectWet).entries()[w("olcha", wet = true)])
        assertEquals(2.0, StockDoc.merge(d, resurrectWet).entries()[w("olcha")]!!.base, 1e-9)

        // Usuń tylko suchą – mokra zostaje; Przenieś nadal możliwe na suchą (nowy wpis)
        var wetOnly = StockDoc().withSet(w("olcha", wet = true), 8.0, t0).withSet(w("olcha"), 2.0, t0)
            .withRemoveWood(w("olcha"), t1)
        assertEquals(8.0, wetOnly.entries()[w("olcha", wet = true)]!!.base, 1e-9)
        assertNull(wetOnly.entries()[w("olcha")])
        assertTrue(wetOnly.serialize().contains("Usunięto olcha:"))
        assertFalse(wetOnly.serialize().contains("Usunięto mokre olcha:"))
        wetOnly = wetOnly.withWetToDry(w("olcha", wet = true), 3.0, w("olcha"), t2)
        assertEquals(5.0, wetOnly.entries()[w("olcha", wet = true)]!!.base, 1e-9)
        assertEquals(3.0, wetOnly.entries()[w("olcha")]!!.base, 1e-9)

        var r = StockDoc().withSet(w("olcha", wet = true), 4.0, t0).withSet(w("olcha"), 1.0, t0)
            .withRenameWood("olcha", "czereśnia", t1)
        assertNull(r.entries()[w("olcha", wet = true)])
        assertEquals(4.0, r.entries()[w("czereśnia", wet = true)]!!.base, 1e-9)
        assertEquals(1.0, r.entries()[w("czereśnia")]!!.base, 1e-9)
        val oldSide = StockDoc().withSet(w("olcha", wet = true), 99.0, t0)
        assertNull(StockDoc.merge(r, oldSide).entries()[w("olcha", wet = true)])
        val c = StockDoc().withSet(PalType.SCINKI, 1.0, t0).withClear(b(PalType.SCINKI), t1).withSet(PalType.SCINKI, 7.0, t2)
        assertEquals(7.0, c.entries()[b(PalType.SCINKI)]!!.base, 1e-9)
        assertFalse(c.serialize().contains("Usunięto ścinki:"))
    }
}
