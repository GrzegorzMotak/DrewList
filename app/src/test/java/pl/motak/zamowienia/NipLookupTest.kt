package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.DocInfo
import pl.motak.zamowienia.data.DocKind
import pl.motak.zamowienia.data.Nip
import pl.motak.zamowienia.data.NipLookup
import java.time.LocalDate

class NipLookupTest {
    @Test fun checksum() {
        assertTrue(Nip.isValid("123-456-32-18"))
        assertFalse(Nip.isValid("1234563219"))
        assertFalse(Nip.isValid("12345"))
    }

    @Test fun url() {
        assertEquals("https://wl-api.mf.gov.pl/api/search/nip/1234563218?date=2026-10-12", NipLookup.url("123-456-32-18", LocalDate.of(2026, 10, 12)))
    }

    @Test fun parseFound() {
        val j = """{"result":{"subject":{"name":"TARTAK \"NOWAK\" SP\u00d3\u0141KA Z O.O.","nip":"1234563218","workingAddress":"LEŚNA 5, 38-300 GORLICE","residenceAddress":null},"requestId":"x"}}"""
        val r = NipLookup.parse(j) as NipLookup.Result.Found
        assertEquals("TARTAK \"NOWAK\" SPÓŁKA Z O.O.", r.company.name)
        assertEquals("LEŚNA 5, 38-300 GORLICE", r.company.address)
    }

    @Test fun parseResidenceFallbackAndNotFound() {
        val j = """{"result":{"subject":{"name":"Jan Kowalski","workingAddress":null,"residenceAddress":"ROPA 15, 38-312 ROPA"}}}"""
        assertEquals("ROPA 15, 38-312 ROPA", (NipLookup.parse(j) as NipLookup.Result.Found).company.address)
        assertTrue(NipLookup.parse("""{"result":{"subject":null,"requestId":"y"}}""") is NipLookup.Result.NotFound)
    }

    @Test fun invoiceLabelWithCompany() {
        assertEquals("FV: Tartak • NIP 123-456-32-18", DocInfo(DocKind.INVOICE, "1234563218", "Tartak").label)
        assertEquals("FAKTURA • NIP 123-456-32-18", DocInfo(DocKind.INVOICE, "1234563218").label)
    }
}
