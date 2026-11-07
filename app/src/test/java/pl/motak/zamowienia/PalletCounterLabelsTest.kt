package pl.motak.zamowienia

import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

/** Nakładka korzysta z tego samego dostępne / tileLabel co formularz Compose. */
class PalletCounterLabelsTest {
    @Test fun unavailableZeroAndLowLabelsStayDistinct() {
        assertEquals("— szt.", Warehouse.tileLabel(null))
        assertEquals("0 szt.", Warehouse.tileLabel(0.0))
        assertEquals("3 szt.", Warehouse.tileLabel(3.0))
        assertEquals(2, Warehouse.level(0.0))
        assertEquals(1, Warehouse.level(3.0))
    }
    @Test fun lengthPoolsRespectDryWetAndUnknownLength() {
        assertEquals(PalType.P25, PalType.forLength("25cm"))
        assertEquals(PalType.P33, PalType.forLength("33cm"))
        assertEquals(PalType.MOKRE25, PalType.wetForLength("25cm"))
        assertEquals(PalType.MOKRE33, PalType.wetForLength("33cm"))
        assertNull(PalType.forLength("20cm"))
        assertNull(PalType.wetForLength("20cm"))
        assertNotEquals(StockId.builtin(PalType.SCINKI), StockId.builtin(PalType.MOKRE_SCINKI))
    }
}
