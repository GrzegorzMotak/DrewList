package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Test
import pl.motak.zamowienia.data.SmsUri

class SmsUriTest {
    @Test fun recipientFallsBackToSettingsAndCleans() {
        assertEquals("600100200", SmsUri.recipient("  ", "600 100 200"))
        assertEquals("+48600100200", SmsUri.recipient("+48 600-100-200", "500"))
        assertEquals("", SmsUri.recipient("", null))
        assertEquals("smsto:", SmsUri.smstoPlain(""))
        assertEquals("smsto:600100200", SmsUri.smstoPlain("600100200"))
    }
}
