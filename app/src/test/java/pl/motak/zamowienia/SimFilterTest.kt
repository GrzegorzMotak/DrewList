package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimLite

class SimFilterTest {
    private val sim1 = SimLite(subId = 3, slot = 0, iccId = "8948001")
    private val sim2 = SimLite(subId = 7, slot = 1, iccId = "8948002") // np. eSIM
    private val all = listOf(sim1, sim2)

    @Test fun emptySelectionMeansAll() {
        assertTrue(SimFilter.allows(emptySet(), 3, 0)); assertTrue(SimFilter.allows(emptySet(), 7, 1)); assertTrue(SimFilter.allows(emptySet(), null, null))
    }

    @Test fun onlySelectedSimAllowed_bySubIdThenSlot() {
        val sel = SimFilter.encode(listOf(sim1))
        assertTrue(SimFilter.allows(sel, 3, null)); assertFalse(SimFilter.allows(sel, 7, null))
        assertTrue(SimFilter.allows(sel, null, 0)); assertFalse(SimFilter.allows(sel, null, 1))
        assertFalse(SimFilter.allows(sel, 7, 0)) // subId ma pierwszeństwo przed slotem
        assertTrue(SimFilter.allows(sel, -1, 0)) // −1 = nieznane subId → slot
    }

    @Test fun unknownSimFallsBackToShow() {
        val sel = SimFilter.encode(listOf(sim2))
        assertTrue(SimFilter.allows(sel, null, null)); assertTrue(SimFilter.allows(sel, -1, -1))
    }

    @Test fun toggleBehaviour() {
        var sel = emptySet<String>()
        assertTrue(SimFilter.isChecked(sel, sim1) && SimFilter.isChecked(sel, sim2))
        sel = SimFilter.toggle(sel, sim2, all)               // odznacz SIM 2 → tylko SIM 1
        assertEquals(SimFilter.encode(listOf(sim1)), sel)
        assertFalse(SimFilter.isChecked(sel, sim2))
        sel = SimFilter.toggle(sel, sim1, all)               // odznaczenie ostatniej → wszystkie (nigdy „żadna”)
        assertEquals(emptySet<String>(), sel)
        sel = SimFilter.toggle(SimFilter.encode(listOf(sim1)), sim2, all) // zaznaczenie obu → Wszystkie
        assertEquals(emptySet<String>(), sel)
    }

    @Test fun callLogAccountMatching() {
        val sel = SimFilter.encode(listOf(sim1))
        assertTrue(SimFilter.allowsAccount(sel, all, "8948001"))
        assertFalse(SimFilter.allowsAccount(sel, all, "8948002"))
        assertFalse(SimFilter.allowsAccount(sel, all, "7"))          // identyfikator = subId
        assertTrue(SimFilter.allowsAccount(sel, all, "nieznane"))     // nieznana karta → pokazuj
        assertTrue(SimFilter.allowsAccount(sel, all, null))
        assertTrue(SimFilter.allowsAccount(emptySet(), all, "8948002"))
    }
}
