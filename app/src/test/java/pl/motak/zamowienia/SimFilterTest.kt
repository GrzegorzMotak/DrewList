package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.SimFilter
import pl.motak.zamowienia.data.SimFilter.Decision
import pl.motak.zamowienia.data.SimHit
import pl.motak.zamowienia.data.SimLite

class SimFilterTest {
    // Galaxy S21: SIM 1 = firmowa, SIM 2 = prywatna; iccId zwykle niedostępne (Android 10+), accountId = ICCID z Telecom
    private val sim1 = SimLite(subId = 3, slot = 0, iccId = null, label = "SIM 1", accountId = "89480012345678901234")
    private val sim2 = SimLite(subId = 7, slot = 1, iccId = null, label = "SIM 2", accountId = "89480098765432109876")
    private val all = listOf(sim1, sim2)
    private val sel1 = SimFilter.encode(listOf(sim1))

    @Test fun emptySelectionMeansAll() {
        assertEquals(Decision.ALLOW, SimFilter.decide(emptySet(), all, SimHit(7, 1)))
        assertEquals(Decision.ALLOW, SimFilter.decide(emptySet(), all, SimHit()))
    }

    @Test fun matchBySubId() {
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, all, SimHit(subId = 3)))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, all, SimHit(subId = 7)))
    }

    @Test fun matchBySlotOnly() {
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, all, SimHit(slot = 0)))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, all, SimHit(slot = 1)))
    }

    @Test fun matchByAccountIdFromScreeningOrCallLog() {
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, all, SimHit(accountId = "89480012345678901234")))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, all, SimHit(accountId = "89480098765432109876")))
        // Samsung: ICCID z „F” na końcu / skrócony
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, all, SimHit(accountId = "89480012345678901234F")))
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, all, SimHit(accountId = "8948001234567890123")))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, all, SimHit(accountId = "7"))) // id konta = subId
    }

    @Test fun staleSavedSubIdFallsBackToSlotAndIccid() {
        // zapisane przed zmianą subId (karta wyjęta/wyłączona): 1:0, teraz SIM 1 ma subId 3
        val old = setOf("1:0")
        assertEquals(Decision.ALLOW, SimFilter.decide(old, all, SimHit(subId = 3)))
        assertEquals(Decision.BLOCK, SimFilter.decide(old, all, SimHit(subId = 7)))
        // zapis z identyfikatorem konta: karta przełożona do slotu 2 i nowy subId – nadal ta sama karta
        val moved = listOf(sim1.copy(subId = 9, slot = 1), sim2.copy(subId = 10, slot = 0))
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, moved, SimHit(subId = 9)))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, moved, SimHit(subId = 10)))
    }

    @Test fun legacyTwoPartKeyStillParsed() {
        assertEquals(Decision.ALLOW, SimFilter.decide(setOf("3:0"), all, SimHit(subId = 3)))
        assertEquals(Decision.BLOCK, SimFilter.decide(setOf("3:0"), all, SimHit(slot = 1)))
    }

    @Test fun unknownSimFollowsSetting() {
        assertEquals(Decision.UNKNOWN, SimFilter.decide(sel1, all, SimHit()))
        assertEquals(Decision.UNKNOWN, SimFilter.decide(sel1, all, SimHit(-1, -1, "")))
        assertTrue(SimFilter.allows(sel1, all, SimHit(), showUnknown = true))
        assertFalse(SimFilter.allows(sel1, all, SimHit(), showUnknown = false))
        assertTrue(SimFilter.allows(sel1, all, SimHit(subId = 3), showUnknown = false))
    }

    @Test fun noSimListUsesRawValues() {
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, emptyList(), SimHit(subId = 3)))
        assertEquals(Decision.UNKNOWN, SimFilter.decide(sel1, emptyList(), SimHit(subId = 7)))
        assertEquals(Decision.BLOCK, SimFilter.decide(sel1, emptyList(), SimHit(slot = 1)))
    }

    @Test fun singleActiveSimIsTheCallSim() {
        assertEquals(Decision.ALLOW, SimFilter.decide(sel1, listOf(sim1), SimHit()))
    }

    @Test fun toggleBehaviour() {
        var sel = emptySet<String>()
        assertTrue(SimFilter.isChecked(sel, sim1, all) && SimFilter.isChecked(sel, sim2, all))
        sel = SimFilter.toggle(sel, sim2, all)
        assertEquals(sel1, sel)
        assertFalse(SimFilter.isChecked(sel, sim2, all))
        assertEquals(emptySet<String>(), SimFilter.toggle(sel, sim1, all))           // żadna → wszystkie
        assertEquals(emptySet<String>(), SimFilter.toggle(sel1, sim2, all))          // obie → wszystkie
        assertTrue(SimFilter.isChecked(setOf("1:0"), sim1, all))                      // stary zapis nadal zaznaczony
    }

    @Test fun callLogAccountMatchingAndLabel() {
        assertTrue(SimFilter.allowsAccount(sel1, all, "89480012345678901234"))
        assertFalse(SimFilter.allowsAccount(sel1, all, "89480098765432109876"))
        assertTrue(SimFilter.allowsAccount(sel1, all, null))
        assertFalse(SimFilter.allowsAccount(sel1, all, null, showUnknown = false))
        assertEquals("SIM 2", SimFilter.shortLabel(all, "89480098765432109876"))
        assertNull(SimFilter.shortLabel(all, "nieznane"))
    }

    @Test fun describeForDiagnostics() {
        val d = SimFilter.describe(all, SimHit(subId = 7, source = "phone_state"), Decision.BLOCK)
        assertTrue(d.contains("SIM 2") && d.contains("subId 7") && d.contains("slot 2") && d.contains("phone_state"))
    }
}
