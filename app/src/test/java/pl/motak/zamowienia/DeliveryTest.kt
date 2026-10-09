package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.*
import java.time.ZoneId

class DeliveryTest {
    private val zone = ZoneId.of("Europe/Warsaw")
    private val prices = Prices(300.0, null, null)

    @Test fun roundTripInNotes() {
        val n = NotesFields.withExtra("uwaga", false, null, false, 18, null, "50", DeliveryCar.LARGE)
        assertEquals(50.0, NotesFields.delivery(n)!!, 0.001)
        assertEquals(DeliveryCar.LARGE, NotesFields.vehicle(n))
        assertEquals("uwaga", NotesFields.withoutExtra(n))
        assertEquals("uwaga", NotesFields.fullText(n))
    }

    @Test fun blankDeliveryNotStored() {
        val n = NotesFields.withExtra("x", false, null, false, null, null, "", null)
        assertNull(NotesFields.delivery(n)); assertNull(NotesFields.vehicle(n))
    }

    @Test fun userTextDostawaNotEaten() {
        assertEquals("Dostawa: rano", NotesFields.withoutExtra("Dostawa: rano"))
        assertNull(NotesFields.delivery("Dostawa: rano"))
    }

    @Test fun amountIncludesDelivery() {
        val o = Order(localId = 1, title = "5mp 25cm", notes = NotesFields.withExtra("", false, null, false, null, null, "50", DeliveryCar.SMALL))
        assertEquals(1550.0, Stats.amount(o, prices), 0.01)
        assertEquals(1500.0, Stats.goodsAmount(o, prices), 0.01)
        val own = o.copy(notes = NotesFields.withExtra("", false, "1000", false, null, null, "80", DeliveryCar.SMALL))
        assertEquals(1080.0, Stats.amount(own, prices), 0.01)
    }

    @Test fun settlementCashAndArrearsIncludeDelivery() {
        val o = Order(localId = 1, remoteId = "r1", title = "5mp 25cm", status = Order.STATUS_DONE,
            notes = "Zrealizowano: 12.10.2026 10:00\nDostawa: 50")
        val l = Settlement.cashLines(listOf(o), 0, prices, zone)
        assertEquals(1550.0, l[0].amount, 0.01)
        val late = o.copy(localId = 2, remoteId = "r2", notes = o.notes + "\nPłatność: później")
        assertEquals(1550.0, Settlement.arrears(listOf(late), prices) { "X" }[0].amount, 0.01)
    }

    @Test fun labelAndVehicleWarning() {
        assertEquals("+dostawa 50 zł", NotesFields.deliveryLabel(50.0))
        assertNotNull(DeliveryCar.warning(6.0, DeliveryCar.SMALL)); assertNull(DeliveryCar.warning(5.0, DeliveryCar.SMALL))
        assertNull(DeliveryCar.warning(10.0, DeliveryCar.LARGE)); assertTrue(DeliveryCar.warning(11.0, DeliveryCar.LARGE)!!.contains("duże"))
    }

    @Test fun deliveryTextFromFee() {
        assertEquals("50", Dojazd.deliveryText(Fee.Surcharge(50.0)))
        assertEquals("", Dojazd.deliveryText(Fee.Included)); assertEquals("", Dojazd.deliveryText(Fee.Manual))
    }
}
