package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.ArrearsSettled
import pl.motak.zamowienia.data.Installments
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.isCancelled
import pl.motak.zamowienia.data.OrderGroups
import pl.motak.zamowienia.data.Prices
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class ArrearsSettledTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val today = LocalDate.of(2026, 11, 17)
    private val prices = Prices(300.0, null, null, pallet = 400.0)
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant()
    private fun done(id: Long, title: String, notes: String, completedAt: String? = "2026-11-12T10:00:00Z") =
        Order(localId = id, remoteId = "r$id", title = title, notes = notes, status = Order.STATUS_DONE, completedAt = completedAt)

    @Test fun installmentOnLaterDayProducesEntry() {
        var n = "Zrealizowano: 12.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 3000.0, Installments.Payment(at("2026-11-17T08:30"), 3000.0, true, ""), zone)
        val e = ArrearsSettled.list(listOf(done(1, "10mp 25cm", n)), prices, zone) { "Jan Kowalski" }
        assertEquals(1, e.size)
        assertEquals(today, e[0].paidOn)
        assertEquals(LocalDate.of(2026, 11, 12), e[0].realized)
        assertEquals(3000.0, e[0].amount, 1e-9)
        assertTrue(e[0].cash)
        assertEquals("gotówka", e[0].destLabel)
        assertEquals("Rozliczone zaległości: Jan Kowalski — 3 000 zł — gotówka", e[0].line())
        assertEquals("zam. z 12.11", e[0].orderDateLabel())
    }

    @Test fun sameDayPaymentIsNotArrears() {
        var n = "Zrealizowano: 17.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-17T15:00"), 900.0, true), zone)
        assertTrue(ArrearsSettled.list(listOf(done(1, "3mp 25cm", n, "2026-11-17T09:00:00Z")), prices, zone).isEmpty())
    }

    @Test fun officeInstallmentLabel() {
        var n = "Zrealizowano: 12.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 3000.0, Installments.Payment(at("2026-11-17T08:30"), 1500.0, false), zone)
        val e = ArrearsSettled.list(listOf(done(1, "10mp 25cm", n)), prices, zone) { "Ada" }
        assertEquals(1, e.size)
        assertFalse(e[0].cash)
        assertEquals("biuro", e[0].destLabel)
        assertTrue(e[0].line().endsWith("— biuro"))
    }

    @Test fun paidStampWithoutInstallmentUsesRemainingAndDestination() {
        val cashNotes = "Zrealizowano: 12.11.2026 10:00\nPłatność: później\nZapłacono: 17.11.2026 08:15"
        // applyPay would drop "Płatność: później"; simulate already-paid cash notes
        val paid = NotesFields.applyPay(cashNotes, "Zrealizowano: 12.11.2026 10:00\nCena: 3000", false, at("2026-11-17T08:15"))
        val cash = ArrearsSettled.list(listOf(done(1, "10mp 25cm", paid)), prices, zone) { "Jan" }
        assertEquals(1, cash.size)
        assertEquals(3000.0, cash[0].amount, 1e-9)
        assertTrue(cash[0].cash)

        val officeBase = "Zrealizowano: 12.11.2026 10:00\nPłatność: biuro\nCena: 3000\nZapłacono: 17.11.2026 08:15"
        val office = ArrearsSettled.list(listOf(done(2, "10mp 25cm", officeBase)), prices, zone) { "Jan" }
        assertEquals(1, office.size)
        assertFalse(office[0].cash)
        assertEquals("biuro", office[0].destLabel)
    }

    @Test fun residualExcludesEarlierInstallments() {
        var n = "Zrealizowano: 10.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 3000.0, Installments.Payment(at("2026-11-12T10:00"), 1000.0, true), zone)
        n = NotesFields.applyPay(n, n, false, at("2026-11-17T09:00"))
        val e = ArrearsSettled.list(listOf(done(1, "10mp 25cm", n, "2026-11-10T09:00:00Z")), prices, zone) { "Jan" }
        // rata 12.11 (po realizacji) + pozostałe 2000 z 17.11
        assertEquals(2, e.size)
        assertEquals(1000.0, e[0].amount, 1e-9)
        assertEquals(LocalDate.of(2026, 11, 12), e[0].paidOn)
        assertEquals(2000.0, e[1].amount, 1e-9)
        assertEquals(today, e[1].paidOn)
    }

    @Test fun groupsByPaymentDateAndCreatesDayWithoutOrders() {
        var n = "Zrealizowano: 01.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-05T10:00"), 300.0, true), zone)
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-17T10:00"), 600.0, false), zone)
        val entries = ArrearsSettled.list(listOf(done(1, "3mp 25cm", n, "2026-11-01T09:00:00Z")), prices, zone) { "Jan" }
        assertEquals(listOf(LocalDate.of(2026, 11, 5), today), entries.map { it.paidOn })
        val groups = OrderGroups.group(listOf(done(2, "5mp 25cm", "Zrealizowano: 16.11.2026 10:00", "2026-11-16T10:00:00Z")), today, zone)
        val days = ArrearsSettled.mergeDays(groups, entries, today)
        assertEquals(listOf(today, LocalDate.of(2026, 11, 16), LocalDate.of(2026, 11, 5)), days.map { it.date })
        val todayDay = days[0]
        assertTrue(todayDay.title.contains("dziś"))
        assertTrue(todayDay.orders.isEmpty())
        assertEquals(1, todayDay.arrears.size)
        assertEquals("biuro", todayDay.arrears[0].destLabel)
        assertEquals(1, days[1].orders.size)
        assertTrue(days[1].arrears.isEmpty())
    }

    @Test fun windowKeepsOnlyRecentPaymentDates() {
        var n = "Zrealizowano: 01.10.2026 10:00\nPłatność: później"
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-10-20T10:00"), 100.0, true), zone)
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-17T10:00"), 100.0, true), zone)
        val all = ArrearsSettled.list(listOf(done(1, "3mp 25cm", n, "2026-10-01T09:00:00Z")), prices, zone)
        assertEquals(2, all.size)
        val week = ArrearsSettled.inWindow(all, today, 7)
        assertEquals(1, week.size)
        assertEquals(today, week[0].paidOn)
        assertEquals(2, ArrearsSettled.inWindow(all, today, null).size)
    }

    @Test fun cancelledOrOpenOrMissingRealizationSkipped() {
        val n = "Zrealizowano: 12.11.2026 10:00\nWpłata: 17.11.2026 08:00 | 100 zł | saszetka"
        val cancelled = done(1, "3mp 25cm", "Status: Rezygnacja\n$n")
        assertTrue(cancelled.isCancelled)
        assertTrue(ArrearsSettled.list(listOf(cancelled), prices, zone).isEmpty())
        val open = Order(localId = 2, title = "3mp 25cm", notes = n, status = Order.STATUS_OPEN)
        assertTrue(ArrearsSettled.list(listOf(open), prices, zone).isEmpty())
        val noDate = Order(localId = 3, title = "3mp 25cm", notes = "Wpłata: 17.11.2026 08:00 | 100 zł | saszetka", status = Order.STATUS_DONE, completedAt = null)
        assertTrue(ArrearsSettled.list(listOf(noDate), prices, zone).isEmpty())
    }
}
