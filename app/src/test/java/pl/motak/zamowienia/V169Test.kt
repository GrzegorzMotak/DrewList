package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.Prices
import pl.motak.zamowienia.data.Stats

class V169Test {
    private val prices = Prices(300.0, null, null, pallet = 50.0, scinki = 100.0, palletScinki = 70.0)

    @Test fun palletScinkiHasOwnPrice() {
        assertEquals(70.0, prices.forTitle("3pal 25cm ścinki suche")!!, 1e-9)
        assertEquals(50.0, prices.forTitle("3pal 25cm suche")!!, 1e-9)
        assertEquals(210.0, Stats.goodsAmount(Order(title = "3pal 25cm ścinki"), prices), 1e-9)
    }

    @Test fun palletScinkiWithoutPriceHasNoAutomaticAmount() {
        val p = Prices(300.0, null, null, pallet = 50.0, scinki = 100.0)
        assertNull(p.forTitle("3pal 25cm ścinki"))
        assertEquals(0.0, Stats.goodsAmount(Order(title = "3pal 25cm ścinki"), p), 1e-9)
        assertEquals(50.0, p.forTitle("3pal 25cm")!!, 1e-9)
    }
}
