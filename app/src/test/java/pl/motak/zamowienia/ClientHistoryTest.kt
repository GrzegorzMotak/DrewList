package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.backup.BackupFormat
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.Delivery
import pl.motak.zamowienia.data.HistoryEntry
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.PhoneUtils

class ClientHistoryTest {
    private fun o(id: Long, title: String, notes: String, done: Boolean, remote: String? = "r$id") = Order(
        localId = id, remoteId = remote, title = title, notes = notes,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN, phones = PhoneUtils.phonesColumn(title, notes))
    private fun d(localId: Long, remote: String?, title: String, mp: Double, date: String, addr: String? = null) =
        Delivery(orderLocalId = localId, remoteId = remote, title = title, mp = mp, length = "", pricePerMp = null, amount = 0.0,
            completedDate = date, phones = ",600123456,", address = addr)

    @Test fun mergesOrdersAndOrphanStats() {
        val orders = listOf(
            o(1, "10mp 25cm", "Tel: 600123456\nAdres: Gorlice 1\nZrealizowano: 12.05.2026 10:00", true),
            o(2, "5mp", "Status: Rezygnacja\nTel: 600123456\nZrealizowano: 01.03.2026 10:00", true),
            o(3, "7mp", "Tel: 600123456", false),
        )
        val deliveries = listOf(
            d(1, "r1", "10mp 25cm", 10.0, "2026-05-12"),        // ma zamówienie – bez duplikatu
            d(99, "gone", "7,5mp 33cm", 7.5, "2025-04-11", "Biecz"), // usunięte w Google
        )
        val h = ClientHistory.build("600123456", orders, deliveries)
        assertEquals(4, h.entries.size)
        assertEquals(2, h.doneCount)
        assertEquals(1, h.cancelledCount)
        assertEquals(1, h.openCount)
        assertEquals(17.5, h.totalMp, 0.001)
        assertEquals("7mp", h.last?.title) // otwarte (bez daty) na górze
        assertEquals("Gorlice 1", h.lastAddress)
        assertTrue(h.summary().contains("2 zrealizowane zamówienia"))
        assertTrue(h.summary().contains("17,5 mp"))
        assertTrue(h.summary().contains("1 rezygnacja"))
    }

    @Test fun plural() {
        assertEquals("5 rezygnacji", ClientHistory.plural(5, "rezygnacja", "rezygnacje", "rezygnacji"))
        assertEquals("22 rezygnacje", ClientHistory.plural(22, "rezygnacja", "rezygnacje", "rezygnacji"))
        assertEquals("12 rezygnacji", ClientHistory.plural(12, "rezygnacja", "rezygnacje", "rezygnacji"))
    }

    @Test fun csvPolish() {
        val csv = BackupFormat.deliveriesCsv(listOf(d(1, "r1", "7,5mp 33cm; buk", 7.5, "2026-05-12", "Gorlice")))
        assertTrue(csv.startsWith("\uFEFFData realizacji;"))
        assertTrue(csv.contains("2026-05-12;\"7,5mp 33cm; buk\";7,5;"))
    }

    @Test fun importDedupe() {
        val existing = listOf(d(1, "r1", "10mp", 10.0, "2026-05-12"))
        val imported = listOf(d(5, "r1", "10mp", 10.0, "2026-05-12"), d(6, "r2", "5mp", 5.0, "2026-05-13"), d(6, "r2", "5mp", 5.0, "2026-05-13"))
        val add = BackupFormat.missing(existing, imported)
        assertEquals(1, add.size)
        assertEquals("r2", add[0].remoteId)
    }
}
