package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

class V127Test {
    @Test fun lengthAndAmountOptions() {
        assertEquals(listOf("20cm", "25cm", "33cm"), TitleParts.LENGTHS)
        assertEquals(listOf("3mp", "5mp", "10mp"), TitleParts.AMOUNTS)
        assertEquals(TitleParts("3mp", "20cm"), TitleParts.parse("3mp 20cm"))
        assertEquals(TitleParts("3mp", "20cm"), TitleParts.parse("3mp20cm"))
        assertEquals(3.0, Stats.mp("3mp 20cm"), 1e-9)
    }

    @Test fun priceForTwentyCm() {
        val p = Prices(300.0, 310.0, 330.0, p20 = 280.0)
        assertEquals(280.0, p.forTitle("3mp 20cm")!!, 1e-9)
        assertEquals(310.0, p.forTitle("3mp 25cm")!!, 1e-9)
        assertEquals(300.0, Prices(300.0, null, null).forTitle("3mp 20cm")!!, 1e-9)
    }

    @Test fun estimate() {
        val p = Prices(300.0, null, null, pallet = 400.0, scinki = 100.0, p20 = 280.0)
        val e = Stats.estimate("3mp 20cm", p)!!
        assertEquals(840.0, e.second, 1e-9)
        assertTrue(e.first.startsWith("3 × 280 = 840"))
        assertEquals(2400.0, Stats.estimate("6pal 25cm", p)!!.second, 1e-9)
        assertEquals(500.0, Stats.estimate("5mp ścinki", p)!!.second, 1e-9)
        assertNull(Stats.estimate("Pellet • 3 worki", p))
        assertNull(Stats.estimate("3mp 20cm", Prices(null, null, null)))
        assertNull(Stats.estimate("", p))
    }

    @Test fun statsUseTwentyCmPrice() {
        val prices = Prices(300.0, null, null, p20 = 250.0)
        assertEquals(250.0 * 4, Dojazd.defaultTotal("4mp 20cm", prices), 1e-9)
    }
}
