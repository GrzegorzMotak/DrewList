package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.call.Notifications
import pl.motak.zamowienia.data.BlacklistEntry
import pl.motak.zamowienia.data.CallerVip
import pl.motak.zamowienia.data.ClientHistory
import pl.motak.zamowienia.data.NotesFields
import pl.motak.zamowienia.data.Order
import pl.motak.zamowienia.data.VipColor

class CallerVipTest {
    private fun vipNotes(desc: String? = "teść", color: VipColor = VipColor.ORANGE) =
        NotesFields.withExtra("", true, null, false, vipDesc = desc, vipColor = color)

    private fun order(id: Long, notes: String, done: Boolean = false, deleted: Boolean = false, at: String? = null) = Order(
        localId = id, title = "5mp 25cm", notes = notes,
        status = if (done) Order.STATUS_DONE else Order.STATUS_OPEN,
        completedAt = at, deleted = deleted,
    )

    @Test fun fromOrderNotesLikeTiles() {
        val o = order(1, vipNotes("teść", VipColor.BLUE))
        val v = CallerVip.of(listOf(o), null)!!
        assertEquals("★ VIP", v.badge)
        assertEquals("teść", v.desc)
        assertEquals(VipColor.BLUE, v.color)
        assertEquals("★ VIP • teść", v.noticeLine())
    }

    @Test fun noDescIsJustBadge() {
        val v = CallerVip.of(listOf(order(1, vipNotes(null))), null)!!
        assertNull(v.desc)
        assertEquals("★ VIP", v.noticeLine())
        assertEquals(VipColor.ORANGE, v.color)
    }

    @Test fun missingWhenNotVip() {
        assertNull(CallerVip.of(listOf(order(1, "uwaga")), null))
        assertNull(CallerVip.of(emptyList(), null))
        assertNull(CallerVip.of(null, null))
    }

    @Test fun skipsDeletedOrderWithoutHistory() {
        assertNull(CallerVip.of(listOf(order(1, vipNotes(), deleted = true)), null))
    }

    @Test fun fromHistoryWhenOrdersListHasNoVip() {
        val vipOrder = order(1, vipNotes("teść", VipColor.GREEN), done = true, at = "2026-03-01T10:00:00Z")
        val h = ClientHistory.build("500000001", listOf(vipOrder), emptyList())
        val open = order(2, "zwykłe")
        val v = CallerVip.of(listOf(open), h)!!
        assertEquals("teść", v.desc)
        assertEquals(VipColor.GREEN, v.color)
    }

    @Test fun newestVipWinsForColorAndDesc() {
        val older = order(1, vipNotes("stary", VipColor.BLUE), done = true, at = "2026-01-01T10:00:00Z")
        val newer = order(2, vipNotes("nowy", VipColor.PURPLE), done = true, at = "2026-06-01T10:00:00Z")
        val h = ClientHistory.build("500000001", listOf(older, newer), emptyList())
        val v = CallerVip.of(listOf(older, newer), h)!!
        assertEquals("nowy", v.desc)
        assertEquals(VipColor.PURPLE, v.color)
    }

    @Test fun laterNonVipDoesNotHideEarlierVip() {
        val vip = order(1, vipNotes("teść", VipColor.RED), done = true, at = "2026-01-01T10:00:00Z")
        val plain = order(2, "bez vip", done = true, at = "2026-06-01T10:00:00Z")
        val h = ClientHistory.build("500000001", listOf(vip, plain), emptyList())
        val v = CallerVip.of(listOf(plain, vip), h)
        assertNotNull(v)
        assertEquals("teść", v!!.desc)
        assertEquals(VipColor.RED, v.color)
    }

    @Test fun lockContentUnchangedWithoutVip() {
        val o = order(1, "uwaga")
        val c = Notifications.lockContent("500000001", listOf(o), null, "Anna", false)
        assertEquals("Dzwoni: Anna", c.title)
        assertFalse(c.title.contains("★ VIP"))
        assertFalse(c.line1.contains("★ VIP"))
        assertTrue(c.line1.startsWith("5mp 25cm"))
    }

    @Test fun lockContentShowsVipAndWarningFirst() {
        val o = order(1, vipNotes("teść", VipColor.BLUE))
        val h = ClientHistory.build("500000001", listOf(o), emptyList())
        val bl = BlacklistEntry("500000001", "nie płaci", 0)
        val c = Notifications.lockContent("500000001", listOf(o), h, "Jan", false, bl)
        assertTrue(c.title.startsWith("⚠"))
        assertTrue(c.title.contains("★ VIP • teść"))
        assertTrue(c.title.contains("Dzwoni: Jan"))
        assertTrue(c.line1.startsWith("⚠ nie płaci"))
        assertTrue(c.line1.contains("★ VIP • teść"))
        assertTrue(c.line1.indexOf("⚠") < c.line1.indexOf("★ VIP"))
    }

    @Test fun tintOverStaysOpaqueAndDiffersFromBase() {
        val light = 0xFFF5F0E8.toInt()
        val dark = 0xFF1A1612.toInt()
        val tLight = VipColor.ORANGE.tintOver(light, 0.22f)
        val tDark = VipColor.ORANGE.tintOver(dark, 0.22f)
        val tBlue = VipColor.BLUE.tintOver(light, 0.22f)
        assertEquals(0xFF, tLight ushr 24)
        assertEquals(0xFF, tDark ushr 24)
        assertNotEquals(light, tLight)
        assertNotEquals(dark, tDark)
        assertNotEquals(tLight, tBlue)
    }
}
