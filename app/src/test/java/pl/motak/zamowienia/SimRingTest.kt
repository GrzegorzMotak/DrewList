package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimHit
import pl.motak.zamowienia.data.SimLite
import pl.motak.zamowienia.data.SimRing

class SimRingTest {
    private val sims = listOf(SimLite(1, 0, "8948000000000000011", "SIM 1"), SimLite(2, 1, "8948000000000000022", "SIM 2"))
    private val onlySim2 = SimFilter.encode(listOf(sims[1]))

    @Test fun pickRingingSub() {
        assertEquals(2, SimRing.pick(mapOf(1 to 0, 2 to 1)))
        assertEquals(1, SimRing.pick(mapOf(1 to 1, 2 to 2))) // druga karta w rozmowie (OFFHOOK)
        assertNull(SimRing.pick(mapOf(1 to 0, 2 to 0)))
        assertNull(SimRing.pick(mapOf(1 to 1, 2 to 1))) // niejednoznaczne
    }

    @Test fun filterWithProbeResult() {
        val noExtras = SimHit(source = "phone_state")
        assertEquals(SimFilter.Decision.UNKNOWN, SimFilter.decide(onlySim2, sims, noExtras))
        assertEquals(SimFilter.Decision.BLOCK, SimFilter.decide(onlySim2, sims, noExtras.copy(subId = SimRing.pick(mapOf(1 to 1, 2 to 0)))))
        assertEquals(SimFilter.Decision.ALLOW, SimFilter.decide(onlySim2, sims, noExtras.copy(subId = SimRing.pick(mapOf(1 to 0, 2 to 1)))))
    }

    @Test fun unknownFollowsSetting() {
        assertFalse(SimRing.show(SimFilter.Decision.UNKNOWN, showUnknown = false))
        assertTrue(SimRing.show(SimFilter.Decision.UNKNOWN, showUnknown = true))
        assertFalse(SimRing.show(SimFilter.Decision.BLOCK, showUnknown = true))
        assertTrue(SimRing.show(SimFilter.Decision.ALLOW, showUnknown = false))
    }
}
