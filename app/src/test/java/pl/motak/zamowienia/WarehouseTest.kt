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
import pl.motak.zamowienia.data.Warehouse
import java.time.Instant

class WarehouseTest {
    private val since = Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
    private val before = "2026-10-30T10:00:00Z"
    private val after = "2026-11-02T10:00:00Z"
    private fun o(id: Long, title: String, created: String?, done: Boolean = false, notes: String = "", deleted: Boolean = false, upd: Long = 1L) =
        Order(localId = id, remoteId = "r$id", title = title, notes = notes, createdAt = created,
            status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN, deleted = deleted, localUpdatedAt = upd)

    @Test fun typeFromTitle() {
        assertEquals(PalType.P25, Warehouse.type("6pal 25cm"))
        assertEquals(PalType.P33, Warehouse.type("4pal 33cm suche"))
        assertEquals(PalType.SCINKI, Warehouse.type("3pal ścinki"))
        assertEquals(PalType.SCINKI, Warehouse.type("3pal 25cm ścinki mokre"))
        assertNull(Warehouse.type("10mp 25cm"))
        assertNull(Warehouse.type("5mp ścinki"))
        assertNull(Warehouse.type("2pal 40cm"))
    }

    @Test fun palScinkiTitleRoundTrip() {
        val t = OrderTitle(Assortment.PALETY, length = "25cm", palQty = "3", dry = "suche", palScinki = true).title
        assertEquals("3pal 25cm ścinki suche", t)
        val p = OrderTitle.parse(t, Assortment.PALETY)
        assertTrue(p.palScinki); assertEquals("25cm", p.length); assertEquals("3", p.palQty); assertEquals("suche", p.dry)
        assertFalse(OrderTitle.parse("3pal 25cm suche", Assortment.PALETY).palScinki)
        assertEquals("3pal 25cm suche", OrderTitle(Assortment.PALETY, length = "25cm", palQty = "3", dry = "suche").title)
    }

    private val orders = listOf(
        o(1, "6pal 25cm", after, upd = 5),
        o(1, "10pal 25cm", after, upd = 1),                          // starsza wersja tego samego zadania – pomijana
        o(2, "4pal 25cm", after, done = true),                       // zrealizowane po wpisaniu stanu – odjęte
        o(3, "5pal 25cm", before),                                   // dodane przed wpisaniem stanu – nie odejmuje
        o(4, "7pal 25cm", after, done = true, notes = "Status: Rezygnacja"),
        o(5, "3pal 25cm", after, deleted = true),
        o(6, "2pal 33cm", before),                                   // reszta po dostawie częściowej
        o(7, "3pal 33cm", after, done = true, notes = "Częściowa: 3/5 z zamówienia r6"), // część dostarczona
        o(8, "3pal ścinki", after),
        o(9, "2pal 40cm", after),
    )
    private val stock = mapOf(
        PalType.P25 to StockEntry(20.0, since), PalType.P33 to StockEntry(2.0, since), PalType.SCINKI to StockEntry(1.0, since))

    @Test fun rowsNetCorrectly() {
        val r = Warehouse.rows(orders, stock).associateBy { it.type }
        assertEquals(10.0, r.getValue(PalType.P25).deducted, 0.001)
        assertEquals(10.0, r.getValue(PalType.P25).available, 0.001)
        assertEquals(11.0, r.getValue(PalType.P25).ordered, 0.001)
        assertEquals(2, r.getValue(PalType.P25).orderedN)
        // część z dostawy częściowej dziedziczy datę pierwotnego (sprzed stanu) – nic nie odjęte drugi raz
        assertEquals(0.0, r.getValue(PalType.P33).deducted, 0.001)
        assertEquals(2.0, r.getValue(PalType.P33).ordered, 0.001)
        assertEquals(-2.0, r.getValue(PalType.SCINKI).available, 0.001)
        assertTrue(r.getValue(PalType.SCINKI).negative)
        assertFalse(r.getValue(PalType.P25).negative)
        assertEquals(2.0, Warehouse.otherOpen(orders), 0.001)
    }

    @Test fun deleteOrEditRestores() {
        val withoutO1 = orders.filterNot { it.localId == 1L }
        assertEquals(16.0, Warehouse.rows(withoutO1, stock).first { it.type == PalType.P25 }.available, 0.001)
        val edited = orders.map { if (it.localId == 1L && it.localUpdatedAt == 5L) it.copy(title = "2pal 25cm", localUpdatedAt = 9) else it }
        assertEquals(14.0, Warehouse.rows(edited, stock).first { it.type == PalType.P25 }.available, 0.001)
    }

    @Test fun noStockEnteredMeansNoDeduction() {
        val r = Warehouse.rows(orders, emptyMap()).first { it.type == PalType.P25 }
        assertEquals(0.0, r.deducted, 0.001); assertFalse(r.negative)
        assertNull(Warehouse.preview(orders, emptyMap(), null, "5pal 25cm"))
    }

    @Test fun previewForForm() {
        val o1 = orders.first { it.localId == 1L && it.localUpdatedAt == 5L }
        assertEquals(PalType.P25 to 8.0, Warehouse.preview(orders, stock, o1, "8pal 25cm"))
        val now = Instant.parse("2026-11-04T10:00:00Z").toEpochMilli()
        assertEquals(PalType.P25 to -5.0, Warehouse.preview(orders, stock, null, "15pal 25cm", now))
        // zamówienie sprzed wpisania stanu – edycja nie zmienia stanu
        val o3 = orders.first { it.localId == 3L }
        assertEquals(PalType.P25 to 10.0, Warehouse.preview(orders, stock, o3, "9pal 25cm"))
        assertNull(Warehouse.preview(orders, stock, null, "10mp 25cm"))
    }

    private fun ms(s: String) = java.time.Instant.parse(s).toEpochMilli()

    @Test fun stockDocRoundTrip() {
        val d = StockDoc().withSet(PalType.P25, 20.0, ms("2026-11-01T10:00:00Z"))
            .withDelivery(PalType.P25, 5.0, ms("2026-11-02T08:00:00Z"))
            .withSet(PalType.SCINKI, 3.5, ms("2026-11-01T11:00:00Z"))
        val txt = d.serialize()
        assertTrue(txt.contains("Stan 25 cm: 20 | 2026-11-01T10:00:00Z"))
        assertTrue(txt.contains("Dostawa 25 cm: +5 | 2026-11-02T08:00:00Z"))
        assertEquals(d, StockDoc.parse(txt))
        val e = d.entries()
        assertEquals(25.0, e[PalType.P25]!!.base, 0.0)
        assertEquals(ms("2026-11-01T10:00:00Z"), e[PalType.P25]!!.since)
        assertEquals(0L, e[PalType.P33]!!.since)
        assertTrue(StockDoc.parse("zwykła notatka\nStan 33cm: abc | x").isEmpty)
    }

    @Test fun stockDocMergeNewestSetWinsDeliveriesSummed() {
        val base = StockDoc().withSet(PalType.P33, 10.0, ms("2026-11-01T10:00:00Z"))
        val phone = base.withDelivery(PalType.P33, 4.0, ms("2026-11-02T10:00:00Z"))
        val tablet = base.withDelivery(PalType.P33, 6.0, ms("2026-11-02T11:00:00Z"))
        val m = StockDoc.merge(phone, tablet)
        assertEquals(20.0, m.entries()[PalType.P33]!!.base, 0.0)
        assertEquals(m, StockDoc.merge(m, phone)) // bez duplikatów
        // nowszy stan (inwentaryzacja) zeruje starsze dostawy
        val counted = tablet.withSet(PalType.P33, 7.0, ms("2026-11-03T09:00:00Z"))
        val m2 = StockDoc.merge(phone, counted)
        assertEquals(7.0, m2.entries()[PalType.P33]!!.base, 0.0)
        assertTrue(m2.deliveries.isEmpty())
    }

    @Test fun stockTaskIsNeverAnOrder() {
        assertTrue(Warehouse.isStockTask(Warehouse.TASK_TITLE))
        assertTrue(Warehouse.isStockList(Warehouse.LIST_TITLE))
        assertFalse(Warehouse.isStockTask("3pal 25cm Kowalski"))
    }

    @Test fun formTilesAvailabilityExcludesEditedOrder() {
        val since = Instant.parse("2026-11-01T10:00:00Z").toEpochMilli()
        val stock = mapOf(PalType.P25 to StockEntry(20.0, since), PalType.SCINKI to StockEntry(2.0, since))
        val o1 = Order(localId = 1, remoteId = "a", title = "6pal 25cm suche", createdAt = "2026-11-02T10:00:00Z")
        val o2 = Order(localId = 2, remoteId = "b", title = "3pal 25cm ścinki", createdAt = "2026-11-02T11:00:00Z")
        val all = listOf(o1, o2)
        val fresh = Warehouse.availableForForm(all, stock, null)
        assertEquals(14.0, fresh[PalType.P25]!!, 1e-9)
        assertEquals(-1.0, fresh[PalType.SCINKI]!!, 1e-9)
        assertNull(fresh[PalType.P33])
        val editing = Warehouse.availableForForm(all, stock, o1)
        assertEquals(20.0, editing[PalType.P25]!!, 1e-9)
        assertEquals("— szt.", Warehouse.tileLabel(null))
        assertEquals(PalType.P33, PalType.forLength("33cm"))
        assertNull(PalType.forLength("20cm"))
        assertEquals(2, Warehouse.level(0.0)); assertEquals(2, Warehouse.level(-1.0))
        assertEquals(1, Warehouse.level(5.0)); assertEquals(0, Warehouse.level(6.0))
    }
}
