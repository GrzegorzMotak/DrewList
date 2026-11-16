package pl.motak.zamowienia.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

/** Próg dopłaty: do [maxKm] km dopłata [surcharge] zł (0 = w cenie). Powyżej ostatniego progu – ręcznie. */
data class Tier(val maxKm: Double, val surcharge: Double)

sealed interface Fee {
    data object Included : Fee
    data class Surcharge(val amount: Double) : Fee
    data object Manual : Fee
}

/** Auto do dostawy: małe (do 5 mp) albo duże (do 10 mp). */
enum class DeliveryCar(val key: String, val label: String, val maxMp: Double) {
    SMALL("male", "Małe auto (do 5 mp)", 5.0), LARGE("duze", "Duże auto (do 10 mp)", 10.0);
    val short get() = if (this == SMALL) "małe" else "duże"
    companion object {
        fun of(s: String?): DeliveryCar? = when (s?.trim()?.lowercase()) { "male", "małe", "mały", "small" -> SMALL; "duze", "duże", "duży", "large" -> LARGE; else -> null }
        /** Ostrzeżenie, gdy zamówienie ([mp]) nie mieści się w aucie; null = OK. */
        fun warning(mp: Double, v: DeliveryCar): String? =
            if (mp > v.maxMp + 1e-9) "Zamówienie ${Stats.fmtNum(mp)} mp przekracza ${v.short} auto (max ${Stats.fmtNum(v.maxMp)} mp)" else null
    }
}

/** Logika dojazdu: progi dopłat, odległość w linii prostej, etykiety. Czysta – testowana jednostkowo. */
object Dojazd {
    val DEFAULT_TIERS = listOf(Tier(15.0, 0.0), Tier(20.0, 50.0), Tier(30.0, 100.0))

    /** Zapis w ustawieniach: „15:0;20:50;30:100”. */
    fun encodeTiers(t: List<Tier>): String = t.sortedBy { it.maxKm }.joinToString(";") { "${fmt(it.maxKm)}:${fmt(it.surcharge)}" }
    fun parseTiers(s: String?): List<Tier> =
        if (s == null) DEFAULT_TIERS else s.split(';').mapNotNull { p ->
            val a = p.split(':'); val km = a.getOrNull(0)?.replace(',', '.')?.toDoubleOrNull(); val z = a.getOrNull(1)?.replace(',', '.')?.toDoubleOrNull()
            if (km != null && z != null && km > 0 && z >= 0) Tier(km, z) else null
        }.sortedBy { it.maxKm }

    private fun fmt(d: Double) = if (d == d.toLong().toDouble()) d.toLong().toString() else d.toString()

    /** Pierwszy próg, w którym mieści się [km]; dalej – ręcznie. */
    fun feeFor(km: Double, tiers: List<Tier>): Fee {
        val t = tiers.sortedBy { it.maxKm }.firstOrNull { km <= it.maxKm + 1e-9 } ?: return Fee.Manual
        return if (t.surcharge <= 0) Fee.Included else Fee.Surcharge(t.surcharge)
    }

    fun haversineKm(a: LatLon, b: LatLon): Double {
        val r = 6371.0
        val dLat = Math.toRadians(b.lat - a.lat); val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2).pow(2) + cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLon / 2).pow(2)
        return 2 * r * asin(sqrt(h))
    }

    /** Odległość do zapisu w notatkach i na kafelku: pełne km (zaokrąglone). */
    fun kmInt(km: Double) = km.roundToInt()
    fun tileText(km: Int) = "$km km"

    /** „ok. 18 km od bazy • dopłata 50 zł” / „… • w cenie” / „… • powyżej progów – ręcznie”; przybliżenie: „(w linii prostej)”. */
    fun chipText(km: Double, approx: Boolean, fee: Fee): String =
        "ok. ${kmInt(km)} km od bazy" + (if (approx) " (w linii prostej)" else "") + " • " + when (fee) {
            Fee.Included -> "w cenie"
            is Fee.Surcharge -> "dopłata ${Settlement.fmtZl(fee.amount)}"
            Fee.Manual -> "powyżej progów – ręcznie"
        }

    /**
     * Dopisuje dopłatę do ceny zamówienia: z pola „Cena” albo z ceny domyślnej ([defaultTotal] > 0).
     * Zwraca nowy tekst ceny albo null, gdy nie znamy kwoty bazowej (wtedy dopłata trafia do uwag).
     */
    fun applySurcharge(priceText: String?, defaultTotal: Double, surcharge: Double): String? {
        val base = priceText?.takeIf { it.isNotBlank() }?.let { Prices.parse(it) } ?: defaultTotal.takeIf { it > 0 } ?: return null
        return Stats.fmtNum(base + surcharge).replace(Regex("[\\s\\u00a0\\u202f]"), "")
    }

    /** Cena domyślna zamówienia (ilość × cena z Ustawień); 0 gdy nieznana. */
    fun defaultTotal(title: String, prices: Prices): Double =
        if (Assortment.ofTitle(title) == Assortment.INNE) 0.0 else Stats.units(title) * (prices.forTitle(title) ?: 0.0)

    /** Kwota dostawy do pola formularza z progu dopłaty (puste, gdy w cenie / ręcznie). */
    fun deliveryText(fee: Fee?): String = (fee as? Fee.Surcharge)?.let { fmt(it.amount) } ?: ""

    /**
     * Progi zapisane dla auta: własny zapis, inaczej dawne wspólne [legacyEncoded], inaczej DEFAULT_TIERS.
     * Nie wymyśla nowych stawek – obie tabele startują z tego, co użytkownik już miał.
     */
    fun resolveTiers(carEncoded: String?, legacyEncoded: String?): List<Tier> =
        parseTiers(carEncoded ?: legacyEncoded)

    /** Powyżej 10 mp propozycja według dużego auta; w pozostałych przypadkach według wybranego. */
    fun feeCar(mp: Double, selected: DeliveryCar): DeliveryCar =
        if (mp > DeliveryCar.LARGE.maxMp + 1e-9) DeliveryCar.LARGE else selected

    /** Tekst propozycji dopłaty albo null (w cenie / powyżej progów / brak kwoty). */
    fun proposalLabel(fee: Fee?, car: DeliveryCar, km: Double): String? {
        val s = fee as? Fee.Surcharge ?: return null
        return "Proponowana dopłata: ${Settlement.fmtZl(s.amount)} (${car.short} auto, ok. ${kmInt(km)} km)"
    }

    fun surchargeNote(surcharge: Double) = "Dopłata za dojazd: " + Settlement.fmtZl(surcharge)

    fun normalizeAddress(a: String): String = a.trim().lowercase().replace(Regex("\\s+"), " ")
}

/** Wynik wyszukiwania odległości. [approx] = linia prosta (brak trasy). */
data class DistResult(val km: Double, val approx: Boolean)

/** Dostawca geokodowania i odległości drogowej (do podmiany: OpenStreetMap / Google). */
interface GeoProvider {
    val id: String
    suspend fun geocode(query: String): LatLon?
    /** Odległość drogowa w km albo null, gdy nie da się ustalić. */
    suspend fun drivingKm(from: LatLon, to: LatLon): Double?
}

/** Pamięć podręczna wyników (adres → współrzędne / odległość). */
interface DistCache {
    fun getGeo(key: String): LatLon?
    fun putGeo(key: String, v: LatLon)
    fun getDist(key: String): DistResult?
    fun putDist(key: String, v: DistResult)
}

class MemoryDistCache : DistCache {
    private val g = HashMap<String, LatLon>(); private val d = HashMap<String, DistResult>()
    override fun getGeo(key: String) = g[key]
    override fun putGeo(key: String, v: LatLon) { g[key] = v }
    override fun getDist(key: String) = d[key]
    override fun putDist(key: String, v: DistResult) { d[key] = v }
}

/**
 * Odległość od bazy do adresu: geokodowanie → droga (OSRM / Google) → w razie braku trasy linia prosta.
 * Wyniki w cache (osobno wg dostawcy i bazy); błędy sieci po cichu = null.
 */
class DistanceService(private val provider: GeoProvider, private val cache: DistCache, private val base: LatLon?) {
    fun key(address: String) = "${provider.id}|${base?.lat?.let { "%.4f".format(java.util.Locale.US, it) }},${base?.lon?.let { "%.4f".format(java.util.Locale.US, it) }}|${Dojazd.normalizeAddress(address)}"

    /** Tylko z pamięci podręcznej (bez sieci). */
    fun cached(address: String): DistResult? = cache.getDist(key(address))

    suspend fun lookup(address: String): DistResult? {
        val b = base ?: return null
        if (address.isBlank()) return null
        val k = key(address)
        cache.getDist(k)?.let { return it }
        return runCatching {
            val gk = "${provider.id}|g|${Dojazd.normalizeAddress(address)}"
            val to = cache.getGeo(gk) ?: provider.geocode(address.trim())?.also { cache.putGeo(gk, it) } ?: return null
            val road = provider.drivingKm(b, to)
            val r = if (road != null) DistResult(road, false) else DistResult(Dojazd.haversineKm(b, to), true)
            cache.putDist(k, r)
            r
        }.getOrNull()
    }
}

/** Ogranicznik zapytań (polityka Nominatim: max 1 zapytanie / s) – wspólny dla całej aplikacji. */
object RateLimiter {
    private val mutex = Mutex()
    @Volatile private var last = 0L
    suspend fun <T> run(minGapMs: Long, block: suspend () -> T): T = mutex.withLock {
        val wait = last + minGapMs - System.currentTimeMillis()
        if (wait > 0) kotlinx.coroutines.delay(wait)
        try { block() } finally { last = System.currentTimeMillis() }
    }
}

private fun httpGet(url: String, ua: String, timeoutMs: Int = 8000): String? {
    val c = (URL(url).openConnection() as HttpURLConnection)
    return try {
        c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
        c.setRequestProperty("User-Agent", ua); c.setRequestProperty("Accept", "application/json")
        if (c.responseCode != 200) null else c.inputStream.bufferedReader().use { it.readText() }
    } finally { c.disconnect() }
}

private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/** OpenStreetMap: Nominatim (geokodowanie, limit 1 zapytanie/s, własny User-Agent) + publiczny OSRM (trasa samochodem). */
class OsmProvider(private val userAgent: String) : GeoProvider {
    override val id = "osm"
    override suspend fun geocode(query: String): LatLon? = RateLimiter.run(1100) {
        val body = httpGet("https://nominatim.openstreetmap.org/search?format=jsonv2&limit=1&countrycodes=pl&q=${enc(query)}", userAgent) ?: return@run null
        val arr = org.json.JSONArray(body)
        if (arr.length() == 0) null else arr.getJSONObject(0).let { LatLon(it.getString("lat").toDouble(), it.getString("lon").toDouble()) }
    }

    override suspend fun drivingKm(from: LatLon, to: LatLon): Double? = RateLimiter.run(1100) {
        val body = httpGet("https://router.project-osrm.org/route/v1/driving/${from.lon},${from.lat};${to.lon},${to.lat}?overview=false", userAgent) ?: return@run null
        val routes = org.json.JSONObject(body).optJSONArray("routes") ?: return@run null
        if (routes.length() == 0) null else routes.getJSONObject(0).getDouble("distance") / 1000.0
    }
}

/** Google: Geocoding API + Distance Matrix API (klucz API w Ustawieniach). */
class GoogleProvider(private val apiKey: String, private val userAgent: String) : GeoProvider {
    override val id = "google"
    override suspend fun geocode(query: String): LatLon? {
        val body = httpGet("https://maps.googleapis.com/maps/api/geocode/json?region=pl&address=${enc(query)}&key=${enc(apiKey)}", userAgent) ?: return null
        val res = org.json.JSONObject(body).optJSONArray("results") ?: return null
        if (res.length() == 0) return null
        val loc = res.getJSONObject(0).getJSONObject("geometry").getJSONObject("location")
        return LatLon(loc.getDouble("lat"), loc.getDouble("lng"))
    }

    override suspend fun drivingKm(from: LatLon, to: LatLon): Double? {
        val body = httpGet("https://maps.googleapis.com/maps/api/distancematrix/json?origins=${from.lat},${from.lon}&destinations=${to.lat},${to.lon}&mode=driving&key=${enc(apiKey)}", userAgent) ?: return null
        val el = org.json.JSONObject(body).optJSONArray("rows")?.optJSONObject(0)?.optJSONArray("elements")?.optJSONObject(0) ?: return null
        if (el.optString("status") != "OK") return null
        return el.getJSONObject("distance").getDouble("value") / 1000.0
    }
}

/** Cache w SharedPreferences (adres → wynik); przy przepełnieniu czyszczony w całości. */
class PrefsDistCache(context: android.content.Context) : DistCache {
    private val sp = context.applicationContext.getSharedPreferences("dist_cache", android.content.Context.MODE_PRIVATE)
    private fun trim() { if (sp.all.size > 4000) sp.edit().clear().apply() }
    override fun getGeo(key: String) = sp.getString("g:$key", null)?.split(',')?.let { if (it.size == 2) LatLon(it[0].toDouble(), it[1].toDouble()) else null }
    override fun putGeo(key: String, v: LatLon) { trim(); sp.edit().putString("g:$key", "${v.lat},${v.lon}").apply() }
    override fun getDist(key: String) = sp.getString("d:$key", null)?.split('|')?.let { if (it.size == 2) DistResult(it[0].toDouble(), it[1] == "1") else null }
    override fun putDist(key: String, v: DistResult) { trim(); sp.edit().putString("d:$key", "${v.km}|${if (v.approx) 1 else 0}").apply() }
}

/** Fabryka usługi wg ustawień (dostawca, klucz, baza). */
object DistanceFactory {
    private const val UA = "DrewList/1.23 (Android; aplikacja do zamowien na drewno)"
    fun base(prefs: Prefs): LatLon? {
        val la = prefs.baseLat.replace(',', '.').toDoubleOrNull(); val lo = prefs.baseLon.replace(',', '.').toDoubleOrNull()
        return if (la != null && lo != null) LatLon(la, lo) else null
    }
    fun provider(prefs: Prefs): GeoProvider =
        if (prefs.distProvider == "google" && prefs.googleKey.isNotBlank()) GoogleProvider(prefs.googleKey.trim(), UA) else OsmProvider(UA)
    fun create(ctx: android.content.Context, prefs: Prefs = Prefs(ctx)) = DistanceService(provider(prefs), PrefsDistCache(ctx), base(prefs))
}
