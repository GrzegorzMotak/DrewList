package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*
import java.time.Instant

class WarehouseLedgerTest {
    private val now = Instant.parse("2026-11-10T10:00:00Z").toEpochMilli()
    private val after = Instant.ofEpochMilli(now + 60_000).toString()
    private val before = Instant.ofEpochMilli(now - 86_400_000).toString()
    private val later = now + 120_000
    private val id = StockId.builtin(PalType.P25)
    private val id33 = StockId.builtin(PalType.P33)

    private fun o(local: Long, title: String, created: String, done: Boolean = false, remote: String? = "r$local", notes: String = "") = Order(
        localId = local,
        remoteId = remote,
        title = title,
        createdAt = created,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN,
        notes = notes,
    )

    private fun free(doc: StockDoc, sid: StockId = id): Double = doc.entries()[sid]?.base ?: error("brak wiersza $sid")

    private fun start(value: Double = 8.0, orders: List<Order> = emptyList()): WarehouseLedger.Result =
        WarehouseLedger.setFree(StockDoc(ledger = true), emptyList(), id, value, orders, now)

    @Test fun setThenNewOrderSubtracts() {
        var s = start(8.0)
        val order = o(1, "3pal 25cm", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, order, later)
        assertEquals(5.0, free(s.doc), 1e-9)
        assertEquals(1, s.deductions.size)
        assertFalse(s.deductions.single().baseline)
    }

    @Test fun editQtyAdjustsByDifference() {
        var s = start(8.0)
        val a = o(1, "3pal 25cm", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        assertEquals(5.0, free(s.doc), 1e-9)
        val b = a.copy(title = "2pal 25cm")
        s = WarehouseLedger.apply(s.doc, s.deductions, a, b, later + 1)
        assertEquals(6.0, free(s.doc), 1e-9)
    }

    @Test fun cancelReturnsQty() {
        var s = start(8.0)
        val a = o(1, "3pal 25cm", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        val cancelled = a.copy(status = Order.STATUS_DONE, notes = "Status: Rezygnacja")
        s = WarehouseLedger.apply(s.doc, s.deductions, a, cancelled, later + 1)
        assertEquals(8.0, free(s.doc), 1e-9)
        assertTrue(s.deductions.isEmpty())
    }

    @Test fun completeLeavesQtyUnchanged() {
        var s = start(8.0)
        val a = o(1, "3pal 25cm", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        val done = a.copy(status = Order.STATUS_DONE)
        s = WarehouseLedger.apply(s.doc, s.deductions, a, done, later + 1)
        assertEquals(5.0, free(s.doc), 1e-9)
        assertEquals(1, s.deductions.size)
        assertFalse(s.docChanged)
    }

    @Test fun resyncDoesNotSubtractAgain() {
        var s = start(8.0)
        val a = o(1, "3pal 25cm", after, remote = null)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        assertEquals(5.0, free(s.doc), 1e-9)
        // synchronizacja nadaje remoteId – ten sam zapis, bez drugiego odjęcia
        val synced = a.copy(remoteId = "google-1")
        s = WarehouseLedger.apply(s.doc, s.deductions, a, synced, later + 1)
        assertEquals(5.0, free(s.doc), 1e-9)
        assertFalse(s.docChanged)
        assertEquals("google-1", s.deductions.single().remoteId)
        // ponowne pobranie z Google
        s = WarehouseLedger.apply(s.doc, s.deductions, synced, synced, later + 2)
        assertEquals(5.0, free(s.doc), 1e-9)
        assertFalse(s.docChanged)
    }

    @Test fun orderFromBeforeSetFreeIsNotSubtracted() {
        val old = o(1, "3pal 25cm", before)
        var s = start(8.0, orders = listOf(old))
        assertEquals(8.0, free(s.doc), 1e-9)
        assertTrue(s.deductions.single().baseline)
        s = WarehouseLedger.apply(s.doc, s.deductions, old, old, later)
        assertEquals(8.0, free(s.doc), 1e-9)
        // gdyby nie było wpisu bazowego, apply też nie odejmie zamówienia sprzed „Ustaw stan”
        val bare = WarehouseLedger.setFree(StockDoc(ledger = true).withSet(id, 8.0, now), emptyList(), id, 8.0, emptyList(), now)
        val r = WarehouseLedger.apply(bare.doc, emptyList(), null, old, later)
        assertEquals(8.0, free(r.doc), 1e-9)
        assertTrue(r.deductions.single().baseline)
    }

    @Test fun migrateUsesOldFreeAndBaselinesOpenOrders() {
        val since = now
        val stock: Map<StockId, StockEntry> = mapOf(id to StockEntry(41.0, since))
        val orders = listOf(
            o(1, "4pal 25cm", after, done = true),
            o(2, "5pal 25cm", after, done = true),
            o(3, "6pal 25cm", after, done = true),
            o(4, "3pal 25cm", before),
            o(5, "3pal 25cm", before),
            o(6, "2pal 25cm", before),
            o(7, "2pal 25cm", before),
        )
        val old = Warehouse.rows(orders, stock).first { it.id == id }
        assertEquals(16.0, old.free!!, 1e-9)
        val doc = StockDoc(sets = mapOf(id to StockSet(41.0, since)))
        val r = WarehouseLedger.migrate(doc, orders, later)
        assertTrue(r.doc.ledger)
        assertEquals(16.0, free(r.doc), 1e-9)
        assertEquals(7, r.deductions.size)
        // ponowny zapis zrealizowanego i otwartego nic nie odejmuje
        var s = r
        s = WarehouseLedger.apply(s.doc, s.deductions, orders[0], orders[0], later + 1)
        s = WarehouseLedger.apply(s.doc, s.deductions, orders[3], orders[3], later + 2)
        assertEquals(16.0, free(s.doc), 1e-9)
    }

    @Test fun editMovesQtyBetweenRows() {
        var s = WarehouseLedger.setFree(start(8.0).doc, emptyList(), id33, 10.0, emptyList(), now)
        val a = o(1, "3pal 25cm", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        val b = a.copy(title = "3pal 33cm")
        s = WarehouseLedger.apply(s.doc, s.deductions, a, b, later + 1)
        assertEquals(8.0, free(s.doc, id), 1e-9)
        assertEquals(7.0, free(s.doc, id33), 1e-9)
    }

    @Test fun serializeRoundTripKeepsLedgerFlag() {
        val raw = start(8.0).doc.serialize()
        assertTrue(raw.contains("Tryb: wolne palety"))
        val parsed = StockDoc.parse(raw)
        assertTrue(parsed.ledger)
        assertEquals(8.0, free(parsed), 1e-9)
    }

    @Test fun rowNameMatchesMockup() {
        assertEquals("Buk 25 cm", StockId.builtin(PalType.P25).rowName())
        assertEquals("Buk 33 cm", StockId.builtin(PalType.P33).rowName())
        assertEquals("Ścinki", StockId.builtin(PalType.SCINKI).rowName())
        assertEquals("Buk 25 cm", StockId.builtin(PalType.MOKRE25).rowName())
        assertEquals("Olcha", StockId.wood("olcha", wet = true).rowName())
    }

    @Test fun woodKindAlsoSubtracts() {
        val w = StockId.wood("olcha")
        var s = WarehouseLedger.setFree(StockDoc(ledger = true), emptyList(), w, 8.0, emptyList(), now)
        val a = o(1, "3pal olcha", after)
        s = WarehouseLedger.apply(s.doc, s.deductions, null, a, later)
        assertEquals(5.0, free(s.doc, w), 1e-9)
    }

    @Test fun formInLedgerModeUsesRowNumberPlusEditingQty() {
        val stock: Map<StockId, StockEntry> = mapOf(id to StockEntry(5.0, now))
        val cur = o(1, "3pal 25cm", after)
        val avail = Warehouse.availableForForm(listOf(cur), stock, cur, ledger = true)
        assertEquals(8.0, avail[id]!!, 1e-9)
        val fresh = Warehouse.availableForForm(emptyList(), stock, null, ledger = true)
        assertEquals(5.0, fresh[id]!!, 1e-9)
    }
}
