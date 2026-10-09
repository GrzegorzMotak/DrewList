package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.SimSection
import pl.motak.zamowienia.data.SimSection.State

class SimSectionTest {
    @Test fun states() {
        assertEquals(State.NO_PERMISSION, SimSection.state(false, 0))
        assertEquals(State.NO_PERMISSION, SimSection.state(false, 2)) // bez zgody nie ufamy liście
        assertEquals(State.NONE, SimSection.state(true, 0))
        assertEquals(State.ONE, SimSection.state(true, 1))
        assertEquals(State.MULTI, SimSection.state(true, 2))
    }

    @Test fun infoTexts() {
        assertTrue(SimSection.info(State.NONE, 0, 0).startsWith("Nie wykryto"))
        assertTrue(SimSection.info(State.ONE, 1, 1).startsWith("Wykryto 1 kartę SIM"))
        // dwa modemy, ale widoczna jedna karta (np. nieaktywny eSIM) – podpowiedź
        assertTrue(SimSection.info(State.ONE, 1, 2).contains("eSIM"))
        assertTrue(SimSection.info(State.MULTI, 2, 2).startsWith("Wykryto 2 karty SIM"))
        assertTrue(SimSection.info(State.NO_PERMISSION, 0, 0).contains("zgoda"))
    }
}
