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
}
