package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.*
import java.time.LocalDate

class AssortmentTest {
    private fun o(title: String, notes: String = "", id: Long = 1, done: Boolean = false, completed: String = "09.10.2026 10:00") = Order(
        localId = id, remoteId = "r$id", title = title,
        notes = if (done) "$notes\nZrealizowano: $completed".trim() else notes,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN, phones = PhoneUtils.phonesColumn(title, notes))

    @Test fun detectAssortment() {
        assertEquals(Assortment.DREWNO, Assortment.ofTitle("10mp 25cm"))
        assertEquals(Assortment.DREWNO, Assortment.ofTitle("7,5mp buk 33cm"))
        assertEquals(Assortment.DREWNO, Assortment.ofTitle("coś bez ilości"))
        assertEquals(Assortment.PALETY, Assortment.ofTitle("6pal 25cm"))
        assertEquals(Assortment.SCINKI, Assortment.ofTitle("5mp ścinki"))
        assertEquals(Assortment.INNE, Assortment.of("Pellet 3 worki", "Asortyment: Inne"))
    }

    @Test fun palletQtyFromRealTitleFormats() {
        val cases = listOf(
            "10pal 25cm" to 10.0,
            "10 pal 25cm suche" to 10.0,
            "10 pal. 33cm" to 10.0,
            "10 palet 25cm" to 10.0,
            "10 palety 25cm mokre" to 10.0,
            "10 paleta 25cm" to 10.0,
            "Palety 10" to 10.0,
            "Palety 10 25cm" to 10.0,
            "Palety: 10 25cm" to 10.0,
            "6pal 25cm" to 6.0,
            "2,5pal 33cm" to 2.5,
        )
        for ((t, n) in cases) {
            assertEquals(t, Assortment.PALETY, Assortment.ofTitle(t))
            assertEquals(t, n, Assortment.pallets(t), 1e-9)
            assertEquals(t, n, OrderTitle.parse(t, Assortment.PALETY).palQty.replace(',', '.').toDouble(), 1e-9)
        }
        assertEquals(0.0, Assortment.pallets("10mp 25cm"), 1e-9)
        assertEquals(Assortment.DREWNO, Assortment.ofTitle("10mp 25cm"))
    }

    @Test fun titleRoundTrip() {
        for ((a, t) in listOf(Assortment.DREWNO to "10mp 25cm", Assortment.PALETY to "6pal 25cm",
            Assortment.SCINKI to "5mp ścinki", Assortment.INNE to "Pellet • 3 worki")) {
            assertEquals(t, OrderTitle.parse(t, a).title)
        }
        val p = OrderTitle.parse("6pal 33cm", Assortment.PALETY)
        assertEquals("6", p.palQty); assertEquals("33cm", p.length)
        assertEquals("5mp", OrderTitle.parse("5mp ścinki", Assortment.SCINKI).amount)
        val i = OrderTitle.parse("Pellet • 3 worki 15kg", Assortment.INNE)
        assertEquals("Pellet", i.desc); assertEquals("3", i.qty); assertEquals("worki 15kg", i.unit)
        assertEquals("", OrderTitle(Assortment.PALETY).title)
    }

    @Test fun quantitiesAreSeparate() {
        val list = listOf(o("10mp 25cm"), o("6pal 25cm", id = 2), o("5mp ścinki", id = 3), o("Pellet • 2 szt.", "Asortyment: Inne", id = 4))
        val q = Stats.qtySum(list)
        assertEquals(10.0, q.mp, 0.0); assertEquals(6.0, q.pal, 0.0); assertEquals(5.0, q.scinki, 0.0); assertEquals(1, q.inne)
        assertEquals(" • 10 mp • 6 pal • 5 mp ścinek • 1 inne", Stats.mpSuffix(list))
        assertEquals(0.0, Stats.mp("6pal 25cm"), 0.0)
        assertEquals(0.0, Stats.mp("5mp ścinki"), 0.0)
    }

    @Test fun hiddenLines() {
        val n = "VIP: tak\nCena: 450\nAsortyment: Inne\nAdres: Gorlice\nDzwonić wcześniej"
        assertTrue(NotesFields.isVip(n)); assertTrue(NotesFields.isInne(n))
        assertEquals(450.0, NotesFields.price(n)!!, 0.0)
        assertEquals("Dzwonić wcześniej", NotesFields.preview(n))
        assertEquals("Gorlice", NotesFields.address(n))
        val w = NotesFields.withExtra("Uwaga", true, "1 250,50", false)
        assertEquals("VIP: tak\nCena: 1 250,5\nUwaga".replace("1 250,5", Stats.fmtNum(1250.5)), w)
        assertEquals("Uwaga", NotesFields.withoutExtra(w))
        assertNull(NotesFields.price("brak"))
    }

    @Test fun amountsUseOwnPriceElseDefaults() {
        val prices = Prices(250.0, null, null, pallet = 400.0, scinki = 100.0)
        assertEquals(2500.0, Stats.amount(o("10mp 25cm"), prices), 0.0)
        assertEquals(2400.0, Stats.amount(o("6pal 25cm"), prices), 0.0)
        assertEquals(500.0, Stats.amount(o("5mp ścinki"), prices), 0.0)
        assertEquals(0.0, Stats.amount(o("Pellet", "Asortyment: Inne"), prices), 0.0)
        assertEquals(300.0, Stats.amount(o("Pellet", "Asortyment: Inne\nCena: 300"), prices), 0.0)
        assertEquals(2000.0, Stats.amount(o("10mp 25cm", "Cena: 2000"), prices), 0.0)
    }

    @Test fun officeIsSeparateFromCash() {
        val today = LocalDate.of(2026, 10, 9)
        val prices = Prices(100.0, null, null)
        val orders = listOf(
            o("10mp 25cm", "Tel: 600 100 100", 1, done = true),
            o("5mp 25cm", "Płatność: biuro", 2, done = true),
            o("3mp 25cm", "Płatność: później", 3, done = true),
        )
        val s = Stats.fromOrders(orders, emptyList(), prices, today)
        assertEquals(1000.0, s.today.money, 0.0)       // gotówka
        assertEquals(500.0, s.today.office, 0.0)       // biuro osobno
        assertEquals(18.0, s.today.mp, 0.0)            // mp liczą się wszystkie
        assertEquals(1, s.unpaid.count)                // biuro nie jest „niezapłacone”
        assertEquals(300.0, s.unpaid.money, 0.0)
    }

    @Test fun payModes() {
        assertEquals(PayMode.OFFICE, NotesFields.payMode("Płatność: biuro"))
        assertEquals(PayMode.LATER, NotesFields.payMode("Płatność: później"))
        assertEquals(PayMode.CASH, NotesFields.payMode("Adres: x"))
        assertFalse(NotesFields.isPayLater("Płatność: biuro"))
        val n = NotesFields.applyPayMode("Płatność: później", "Płatność: później\nAdres: x", PayMode.OFFICE)
        assertEquals("Płatność: biuro\nAdres: x", n)
        assertEquals("Adres: x", NotesFields.preview(n).ifBlank { "Adres: x" })
        assertEquals("", NotesFields.preview("Płatność: biuro"))
    }
}

class FineDryTest {
    @Test fun fineRoundTrip() {
        val t = "5mp 25cm drobno rąbane"
        val p = OrderTitle.parse(t, Assortment.DREWNO)
        assertTrue(p.fine); assertEquals("5mp", p.amount); assertEquals("25cm", p.length)
        assertEquals(t, p.title)
        assertEquals("5mp 25cm", OrderTitle(Assortment.DREWNO, "5mp", "25cm").title)
        assertEquals("25cm", TitleParts.parse("5MP 25cm Drobno Rabane").length)
        assertEquals("5mp", TitleParts.parse(t).amount)
        assertEquals(5.0, Stats.mp(t), 0.0)
        assertEquals(Assortment.DREWNO, Assortment.ofTitle(t))
    }
    @Test fun dryWetRoundTrip() {
        for (d in listOf("suche", "mokre")) {
            val t = "3pal 25cm $d"
            val p = OrderTitle.parse(t, Assortment.PALETY)
            assertEquals(d, p.dry); assertEquals("3", p.palQty); assertEquals("25cm", p.length); assertEquals(t, p.title)
            assertEquals(3.0, Assortment.pallets(t), 0.0)
        }
        assertEquals("", OrderTitle.parse("3pal 25cm", Assortment.PALETY).dry)
    }

    @Test fun coarseSplit() {
        val p = pl.motak.zamowienia.data.OrderTitle.parse("5mp 33cm grubo rąbane", pl.motak.zamowienia.data.Assortment.DREWNO)
        assertTrue(p.coarse); assertFalse(p.fine); assertEquals("5mp", p.amount); assertEquals("33cm", p.length)
        assertEquals("5mp 33cm grubo rąbane", p.title)
        assertEquals("5mp 33cm grubo rąbane", pl.motak.zamowienia.data.OrderTitle(pl.motak.zamowienia.data.Assortment.DREWNO, "5mp", "33cm", coarse = true).title)
        assertEquals("33cm", TitleParts.parse("5mp 33cm Grubo Rabane").length)
    }
}
