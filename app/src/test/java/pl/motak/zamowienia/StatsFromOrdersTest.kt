package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Delivery
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Stats
import java.time.LocalDate
import java.time.ZoneId

/** Błąd zgłoszony 04.10: dziś 3 zamówienia / 15 mp, a statystyki pokazywały 50 mp i 15 000 zł. */
class StatsFromOrdersTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val today = LocalDate.of(2026, 10, 4)
    private val prices = Prices(300.0, null, null)

    private fun done(id: Long, remote: String?, title: String, notes: String, completedAt: String? = null, due: String? = null) = Order(
        localId = id, remoteId = remote, title = title, notes = notes, status = Order.STATUS_DONE,
        completedAt = completedAt, due = due)
    private fun d(localId: Long, remote: String?, title: String, mp: Double, date: String, price: Double? = 300.0) =
        Delivery(orderLocalId = localId, remoteId = remote, title = title, mp = mp, length = "", pricePerMp = price,
            amount = mp * (price ?: 0.0), completedDate = date)

    // dziś naprawdę: 5 + 5 + 5 = 15 mp
    private val todayOrders = listOf(
        done(101, "t1", "5mp 25cm", "Zrealizowano: 04.10.2026 09:10"),
        done(102, "t2", "5mp 33cm", "Zrealizowano: 04.10.2026 11:30"),
        done(103, "t3", "5mp 25cm", "Zrealizowano: 04.10.2026 15:05"),
    )

    @Test fun reproducesOldBug_duplicatesAndTodayFallback() {
        // stary rejestr: każde z dzisiejszych zamówień zapisane dwa razy (raz bez id zadania – po ponownym imporcie)
        // + stare zamówienie bez daty realizacji ostemplowane "dziś" (fallback LocalDate.now())
        val oldRegistry = listOf(
            d(101, "t1", "5mp 25cm", 5.0, "2026-10-04"), d(11, null, "5mp 25cm", 5.0, "2026-10-04"),
            d(102, "t2", "5mp 33cm", 5.0, "2026-10-04"), d(12, null, "5mp 33cm", 5.0, "2026-10-04"),
            d(103, "t3", "5mp 25cm", 5.0, "2026-10-04"), d(13, null, "5mp 25cm", 5.0, "2026-10-04"),
            d(90, "old", "20mp 25cm", 20.0, "2026-10-04"),
        )
        val old = Stats.compute(oldRegistry, todayOrders, prices, today)
        assertEquals(50.0, old.today.mp, 0.001)          // to widział użytkownik
        assertEquals(15000.0, old.today.money, 0.001)
    }

    @Test fun newCalculation_fromOrders_isCorrect() {
        val oldWithoutDate = done(90, "old", "20mp 25cm", "Tel: 600 000 000") // brak daty → nie liczy się jako dziś
        val duplicateRow = todayOrders[0].copy(localId = 201)                  // to samo zadanie Google drugi raz w bazie
        val cancelled = done(104, "t4", "10mp 25cm", "Status: Rezygnacja\nZrealizowano: 04.10.2026 12:00")
        val yesterday = done(105, "t5", "7,5mp 33cm", "", completedAt = "2026-10-03T21:30:00.000Z") // 23:30 PL = wczoraj
        val orders = todayOrders + listOf(oldWithoutDate, duplicateRow, cancelled, yesterday)
        val registry = listOf(d(101, "t1", "5mp 25cm", 5.0, "2026-10-04", price = 280.0), d(11, null, "5mp 25cm", 5.0, "2026-10-04"))
        val s = Stats.fromOrders(orders, registry, prices, today, zone)
        assertEquals(15.0, s.today.mp, 0.001)
        assertEquals(3, s.today.count)
        // zarobek = mp × bieżąca cena z Ustawień (zapisana cena 280 jest ignorowana)
        assertEquals(15 * 300.0, s.today.money, 0.001)
        assertEquals(22.5, s.week.mp, 0.001) // + wczorajsze 7,5 (strefa czasowa: 21:30 UTC = 23:30 w Polsce, sobota)
        assertEquals(1, s.cancelledMonth)
        // cena wg długości, gdy ustawiona
        val byLen = Stats.fromOrders(orders, emptyList(), Prices(300.0, 280.0, 320.0), today, zone)
        assertEquals(10 * 280.0 + 5 * 320.0, byLen.today.money, 0.001)
    }

    @Test fun mpParsing() {
        assertEquals(10.0, Stats.mp("10mp25cm"), 0.001)   // bez spacji – dawniej 0
        assertEquals(7.5, Stats.mp("7,5mp 33cm"), 0.001)
        assertEquals(7.5, Stats.mp("7.5 MP"), 0.001)
        assertEquals(0.0, Stats.mp("worek zrębek"), 0.001)
        assertTrue(Stats.mp("10 mp.") == 10.0)
    }

    @Test fun payLaterNotInEarnings() {
        val unpaid = done(110, "t10", "10mp 25cm", "Płatność: później\nZrealizowano: 04.10.2026 16:00")
        val s = Stats.fromOrders(todayOrders + unpaid, emptyList(), prices, today, zone)
        assertEquals(25.0, s.today.mp, 0.001)            // mp liczone
        assertEquals(10.0, s.today.unpaidMp, 0.001)      // oznaczone
        assertEquals(15 * 300.0, s.today.money, 0.001)   // zarobek bez nieopłaconych
        assertEquals(1, s.unpaid.count)
        assertEquals(3000.0, s.unpaid.money, 0.001)
        // po "Zapłacono" (06.10) zarobek liczy się w dniu zapłaty, mp nadal w dniu realizacji
        val paidAt = java.time.LocalDateTime.of(2026, 10, 6, 18, 0).atZone(zone).toInstant()
        val paid = unpaid.copy(notes = pl.motak.zamowienia.data.NotesFields.applyPay(unpaid.notes, unpaid.notes, false, paidAt))
        assertTrue(paid.notes.contains("Zapłacono: 06.10.2026 18:00"))
        val s2 = Stats.fromOrders(todayOrders + paid, emptyList(), prices, today, zone)
        assertEquals(15 * 300.0, s2.today.money, 0.001)   // 04.10: jeszcze nie zapłacone
        assertEquals(25.0, s2.today.mp, 0.001)
        assertEquals(25 * 300.0, s2.month.money, 0.001)   // październik: z zapłatą 06.10
        assertEquals(0, s2.unpaid.count)
    }

    @Test fun payLinesHiddenFromPreview() {
        val n = "Płatność: później\nBrama od podwórka\nZapłacono: 01.10.2026 10:00"
        assertEquals("Brama od podwórka", pl.motak.zamowienia.data.NotesFields.fullText(n))
        assertEquals(n.lines().first(), pl.motak.zamowienia.data.NotesFields.applyPay("", "Brama od podwórka", true).lines().first())
    }
}
