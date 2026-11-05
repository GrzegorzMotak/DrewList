package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Installments
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Settlement
import pl.motak.zamowienia.data.StatsBreakdown
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

class InstallmentsTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private fun at(s: String) = LocalDateTime.parse(s).atZone(zone).toInstant()
    private val prices = Prices(300.0, null, null, pallet = 50.0, scinki = 100.0)
    private fun done(id: Long, title: String, notes: String) =
        Order(localId = id, remoteId = "r$id", title = title, notes = notes, status = Order.STATUS_DONE)

    @Test fun parseRobust() {
        val n = """Adres: Gorlice
            |Wpłata: 04.11.2026 15:30 | 200 zł | gotówka | pierwsza rata
            |wpłata:05.11.2026;1 250,50;przelew
            |Wpłata: 06.11.2026 | 100
            |Wpłata: zepsuta linia
            |Wpłata: 07.11.2026 | -5 zł""".trimMargin()
        val l = Installments.list(n, zone)
        assertEquals(3, l.size)
        assertEquals(200.0, l[0].amount, 0.001); assertTrue(l[0].cash); assertEquals("pierwsza rata", l[0].note)
        assertEquals(1250.5, l[1].amount, 0.001); assertFalse(l[1].cash)
        assertTrue(l[2].cash)
        assertEquals(1550.5, Installments.paid(n), 0.001)
        assertEquals(0.0, Installments.paid("bez wpłat"), 0.0)
    }

    @Test fun roundTripAndHidden() {
        val p = Installments.Payment(at("2026-11-04T15:30"), 150.5, false, "BLIK | konto\nx")
        val line = Installments.format(p, zone)
        val back = Installments.parseLine(line, zone)!!
        assertEquals(150.5, back.amount, 0.001); assertFalse(back.cash); assertEquals(p.at, back.at)
        assertTrue(NotesFields.preview("Opis\n$line").indexOf("Wpłata") < 0)
        // edycja formularza zachowuje raty
        assertTrue(NotesFields.copyMeta("x\n$line", "nowe uwagi").contains(line))
        assertEquals(1, NotesFields.copyMeta("x\n$line", "nowe\n$line").lines().count { it == line })
    }

    @Test fun sumRemainingAndAutoPaid() {
        var n = "Zrealizowano: 01.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-02T10:00"), 300.0, true), zone)
        assertTrue(NotesFields.isPayLater(n))
        assertEquals(600.0, Installments.remaining(900.0, n), 0.001)
        assertEquals("Zapłacono 300 zł z 900 zł, zostało 600 zł", Installments.summary(900.0, n))
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-03T10:00"), 600.0, false), zone)
        assertFalse(NotesFields.isPayLater(n))
        assertTrue(NotesFields.paidAt(n) != null)
        assertEquals(0.0, Installments.remaining(900.0, n), 0.001)
        assertNull(Installments.summary(900.0, "x"))
    }

    @Test fun cashLinesCountCashInstallmentsOnce() {
        // 3 mp × 300 = 900 zł; rata 300 gotówką, potem 600 przelewem → zapłacone; w saszetce tylko 300
        var n = "Zrealizowano: 01.11.2026 10:00\nPłatność: później"
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-02T10:00"), 300.0, true), zone)
        val partial = Settlement.cashLines(listOf(done(1, "3mp 25cm", n)), 0L, prices, zone)
        assertEquals(300.0, partial.sumOf { it.amount }, 0.001)
        n = Installments.add(n, 900.0, Installments.Payment(at("2026-11-03T10:00"), 600.0, false), zone)
        val full = Settlement.cashLines(listOf(done(1, "3mp 25cm", n)), 0L, prices, zone)
        assertEquals(300.0, full.sumOf { it.amount }, 0.001)
        // zaległości po racie
        val n2 = Installments.add("Zrealizowano: 01.11.2026 10:00\nPłatność: później", 900.0, Installments.Payment(at("2026-11-02T10:00"), 100.0, true), zone)
        assertEquals(800.0, Settlement.arrears(listOf(done(2, "3mp 25cm", n2)), prices) { "X" }.sumOf { it.amount }, 0.001)
    }

    @Test fun breakdown() {
        val orders = listOf(
            done(1, "3mp 25cm", "Zrealizowano: 02.11.2026 10:00\nDostawa: 50"),
            done(2, "4pal 25cm", "Zrealizowano: 03.11.2026 10:00\nPłatność: biuro"),
            done(3, "2mp ścinki", "Zrealizowano: 03.11.2026 11:00\nPłatność: później\nWpłata: 04.11.2026 10:00 | 50 zł | gotówka"),
            done(4, "1mp 25cm", "Zrealizowano: 20.10.2026 11:00\nPłatność: później"),
        )
        val b = StatsBreakdown.compute(orders, prices, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 11, 30), zone)
        assertEquals(3, b.count)
        assertEquals(3.0, b.drewnoMp, 0.001); assertEquals(900.0, b.drewnoZl, 0.001)
        assertEquals(4.0, b.pal, 0.001); assertEquals(200.0, b.palZl, 0.001)
        assertEquals(2.0, b.scinkiMp, 0.001); assertEquals(200.0, b.scinkiZl, 0.001)
        assertEquals(1, b.cashN); assertEquals(950.0, b.cashZl, 0.001)
        assertEquals(1, b.officeN); assertEquals(1, b.laterN)
        assertEquals(150.0, b.stillUnpaidZl, 0.001)
        assertEquals(1, b.instN); assertEquals(50.0, b.instCashZl, 0.001)
        assertEquals(1, b.deliveryN); assertEquals(50.0, b.deliveryZl, 0.001)
        assertEquals(2, b.debtN); assertEquals(450.0, b.debtZl, 0.001)
    }

    @Test fun saszetkaVsBiuroLabels() {
        val cash = Installments.Payment(at("2026-11-04T15:30"), 100.0, true, "x")
        val office = Installments.Payment(at("2026-11-04T16:00"), 50.0, false)
        val cLine = Installments.format(cash, zone)
        val oLine = Installments.format(office, zone)
        assertTrue(cLine.contains("| saszetka"))
        assertTrue(oLine.contains("| biuro"))
        assertTrue(Installments.parseLine(cLine, zone)!!.cash)
        assertFalse(Installments.parseLine(oLine, zone)!!.cash)
        assertTrue(Installments.parseLine("Wpłata: 04.11.2026 15:30 | 10 zł | gotówka", zone)!!.cash)
        assertFalse(Installments.parseLine("Wpłata: 04.11.2026 15:30 | 10 zł | przelew", zone)!!.cash)
        assertTrue(Installments.historyLine(cash, zone).contains("saszetka"))
        assertTrue(Installments.historyLine(office, zone).contains("biuro"))
    }
}
