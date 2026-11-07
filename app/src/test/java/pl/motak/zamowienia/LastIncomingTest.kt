package pl.motak.zamowienia
import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.PhoneUtils
class LastIncomingTest {
    @Test fun replacesPrimaryOnlyOnExplicitRequest() {
        assertEquals("+48 500 000 001, 500 000 003", PhoneUtils.withLastIncoming("500000002, 500 000 003", "500000001"))
    }
    @Test fun invalidNeverOverwrites() {
        for (bad in listOf(null, "", "private", "unknown", "123"))
            assertEquals("500000002", PhoneUtils.withLastIncoming("500000002", bad))
    }
    @Test fun emptyFieldAcceptsLastIncoming() {
        assertEquals("+48 500 000 001", PhoneUtils.withLastIncoming("", "500000001"))
    }
}
