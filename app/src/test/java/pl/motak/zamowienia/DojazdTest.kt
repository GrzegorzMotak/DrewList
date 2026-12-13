package pl.motak.zamowienia

import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import pl.motak.zamowienia.data.*

class DojazdTest {
    private val tiers = Dojazd.DEFAULT_TIERS // 15 w cenie, 20 +50, 30 +100

    @Test fun tierBoundaries() {
        assertEquals(Fee.Included, Dojazd.feeFor(0.0, tiers))
        assertEquals(Fee.Included, Dojazd.feeFor(15.0, tiers))
        assertEquals(Fee.Surcharge(50.0), Dojazd.feeFor(15.01, tiers))
        assertEquals(Fee.Surcharge(50.0), Dojazd.feeFor(20.0, tiers))
        assertEquals(Fee.Surcharge(100.0), Dojazd.feeFor(30.0, tiers))
        assertEquals(Fee.Manual, Dojazd.feeFor(30.1, tiers))
        assertEquals(Fee.Manual, Dojazd.feeFor(5.0, emptyList()))
    }

    @Test fun tiersAreSortedAndEncodeRoundTrip() {
        val t = listOf(Tier(30.0, 100.0), Tier(15.0, 0.0), Tier(20.5, 50.0))
        val s = Dojazd.encodeTiers(t)
        assertEquals("15:0;20.5:50;30:100", s)
        assertEquals(t.sortedBy { it.maxKm }, Dojazd.parseTiers(s))
        assertEquals(Dojazd.DEFAULT_TIERS, Dojazd.parseTiers(null))
        assertEquals(listOf(Tier(10.0, 20.0)), Dojazd.parseTiers("10,0:20;x:5;-3:1;7:-1"))
    }

    @Test fun chipTexts() {
        assertEquals("ok. 18 km od bazy • dopłata 50 zł", Dojazd.chipText(18.2, false, Fee.Surcharge(50.0)))
        assertEquals("ok. 10 km od bazy • w cenie", Dojazd.chipText(10.0, false, Fee.Included))
        assertEquals("ok. 40 km od bazy (w linii prostej) • powyżej progów – ręcznie", Dojazd.chipText(40.4, true, Fee.Manual))
        assertEquals("30 km", Dojazd.tileText(30))
    }

    @Test fun haversineKrakowWarszawa() {
        val d = Dojazd.haversineKm(LatLon(50.0647, 19.9450), LatLon(52.2297, 21.0122))
        assertEquals(252.0, d, 5.0)
        assertEquals(0.0, Dojazd.haversineKm(LatLon(50.0, 20.0), LatLon(50.0, 20.0)), 1e-9)
    }

    @Test fun applySurcharge() {
        assertEquals("1250", Dojazd.applySurcharge("1200", 0.0, 50.0))
        assertEquals("850", Dojazd.applySurcharge("", 800.0, 50.0))
        assertNull(Dojazd.applySurcharge("", 0.0, 50.0))
        assertEquals("2450", Dojazd.applySurcharge("2400", 100.0, 50.0))
        assertEquals("Dopłata za dojazd: 50 zł", Dojazd.surchargeNote(50.0))
    }

    @Test fun kmLineHiddenAndRoundTrips() {
        val n = NotesFields.withExtra("Brama", true, "1200", false, 30)
        assertEquals(1200.0, NotesFields.price(n)!!, 1e-9)
        assertTrue(n.endsWith("Km: 30\nBrama"))
        assertEquals(30, NotesFields.km(n))
        assertTrue(NotesFields.isVip(n))
        assertEquals("Brama", NotesFields.withoutExtra(n))
        assertNull(NotesFields.km("Brama"))
        assertEquals("Brama", NotesFields.withExtra("Km: 12\nBrama", false, null, false, null))
    }

    private class FakeProvider(var geo: LatLon?, var road: Double?) : GeoProvider {
        override val id = "fake"; var geoCalls = 0; var roadCalls = 0
        override suspend fun geocode(query: String): LatLon? { geoCalls++; return geo }
        override suspend fun drivingKm(from: LatLon, to: LatLon): Double? { roadCalls++; return road }
    }

    @Test fun serviceUsesRoadThenCache() = runBlocking {
        val p = FakeProvider(LatLon(50.1, 20.0), 18.4)
        val s = DistanceService(p, MemoryDistCache(), LatLon(50.0, 20.0))
        val r = s.lookup("  Leśna 5,  Gorlice ")!!
        assertEquals(18.4, r.km, 1e-9); assertFalse(r.approx)
        s.lookup("leśna 5, gorlice")
        assertEquals(1, p.geoCalls); assertEquals(1, p.roadCalls)
        assertNotNull(s.cached("LEŚNA 5, gorlice"))
    }

    @Test fun serviceFallsBackToStraightLine() = runBlocking {
        val p = FakeProvider(LatLon(50.1, 20.0), null)
        val r = DistanceService(p, MemoryDistCache(), LatLon(50.0, 20.0)).lookup("Gorlice")!!
        assertTrue(r.approx); assertEquals(11.1, r.km, 0.3)
    }

    @Test fun serviceFailuresAreQuiet() = runBlocking {
        val none = DistanceService(FakeProvider(null, null), MemoryDistCache(), LatLon(50.0, 20.0))
        assertNull(none.lookup("Nigdzie"))
        assertNull(DistanceService(FakeProvider(LatLon(1.0, 1.0), 1.0), MemoryDistCache(), null).lookup("Gorlice"))
        val boom = object : GeoProvider { override val id = "x"
            override suspend fun geocode(query: String): LatLon? = throw java.io.IOException("offline")
            override suspend fun drivingKm(from: LatLon, to: LatLon): Double? = null }
        assertNull(DistanceService(boom, MemoryDistCache(), LatLon(50.0, 20.0)).lookup("Gorlice"))
        assertNull(DistanceService(FakeProvider(LatLon(1.0, 1.0), 1.0), MemoryDistCache(), LatLon(0.0, 0.0)).lookup("  "))
    }

    @Test fun resolveTiersMigratesLegacyWithoutInventingRates() {
        assertEquals(Dojazd.DEFAULT_TIERS, Dojazd.resolveTiers(null, null))
        val legacy = listOf(Tier(15.0, 0.0), Tier(20.0, 50.0), Tier(30.0, 100.0))
        val encoded = Dojazd.encodeTiers(legacy)
        assertEquals(legacy, Dojazd.resolveTiers(null, encoded))
        val small = listOf(Tier(10.0, 0.0), Tier(25.0, 40.0))
        assertEquals(small, Dojazd.resolveTiers(Dojazd.encodeTiers(small), encoded))
        // osobna tabela dużego nie nadpisuje małego
        assertEquals(legacy, Dojazd.resolveTiers(null, encoded))
    }

    @Test fun feeCarUsesLargeAboveTenMp() {
        assertEquals(DeliveryCar.SMALL, Dojazd.feeCar(5.0, DeliveryCar.SMALL))
        assertEquals(DeliveryCar.SMALL, Dojazd.feeCar(10.0, DeliveryCar.SMALL))
        assertEquals(DeliveryCar.LARGE, Dojazd.feeCar(10.01, DeliveryCar.SMALL))
        assertEquals(DeliveryCar.LARGE, Dojazd.feeCar(12.0, DeliveryCar.LARGE))
        assertEquals(DeliveryCar.LARGE, Dojazd.feeCar(7.0, DeliveryCar.LARGE))
    }

    @Test fun proposalUsesSelectedCarTiersAndSkipsManualOrIncluded() {
        val small = listOf(Tier(15.0, 0.0), Tier(20.0, 50.0), Tier(30.0, 100.0))
        val large = listOf(Tier(15.0, 0.0), Tier(20.0, 80.0), Tier(30.0, 150.0))
        val smallFee = Dojazd.feeFor(18.0, small)
        val largeFee = Dojazd.feeFor(18.0, large)
        assertEquals(Fee.Surcharge(50.0), smallFee)
        assertEquals(Fee.Surcharge(80.0), largeFee)
        assertEquals("Proponowana dopłata: 50 zł (małe auto, ok. 18 km)", Dojazd.proposalLabel(smallFee, DeliveryCar.SMALL, 18.2))
        assertEquals("Proponowana dopłata: 80 zł (duże auto, ok. 18 km)", Dojazd.proposalLabel(largeFee, DeliveryCar.LARGE, 18.2))
        assertNull(Dojazd.proposalLabel(Fee.Included, DeliveryCar.SMALL, 10.0))
        assertNull(Dojazd.proposalLabel(Fee.Manual, DeliveryCar.LARGE, 40.0))
        assertNull(Dojazd.proposalLabel(null, DeliveryCar.SMALL, 18.0))
        assertEquals("50", Dojazd.deliveryText(smallFee))
        // powyżej ostatniego progu – bez propozycji
        assertEquals(Fee.Manual, Dojazd.feeFor(30.1, small))
        assertNull(Dojazd.proposalLabel(Dojazd.feeFor(30.1, small), DeliveryCar.SMALL, 30.1))
    }
}
