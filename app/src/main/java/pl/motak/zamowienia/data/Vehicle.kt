package pl.motak.zamowienia.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Samochód z terminami: przegląd techniczny, tachograf (legalizacja), OC. Daty jako yyyy-MM-dd (lokalnie, bez synchronizacji z Google). */
@Entity(tableName = "vehicles")
data class Vehicle(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val plate: String = "",
    val inspection: String? = null,
    val tacho: String? = null,
    val oc: String? = null,
    val notes: String = "",
)

@Dao
interface VehicleDao {
    @Query("SELECT * FROM vehicles ORDER BY name COLLATE NOCASE")
    fun observeAll(): Flow<List<Vehicle>>
    @Query("SELECT * FROM vehicles ORDER BY name COLLATE NOCASE")
    suspend fun all(): List<Vehicle>
    @Insert suspend fun insert(v: Vehicle): Long
    @Update suspend fun update(v: Vehicle)
    @Delete suspend fun delete(v: Vehicle)
}

/** Logika przypomnień o terminach samochodów (czysta – testowana jednostkowo). */
object Reminders {
    enum class Kind(val label: String) { INSPECTION("Przegląd techniczny"), TACHO("Tachograf"), OC("OC") }

    val DEFAULT_LEADS = listOf(30, 14, 7, 1, 0)
    val ALL_LEADS = listOf(60, 30, 14, 7, 3, 1, 0)
    /** Banner na liście: termin w ciągu tylu dni (albo po terminie). */
    const val BANNER_DAYS = 30
    val NOTIFY_TIME: LocalTime = LocalTime.of(8, 0)

    data class Item(val vehicle: Vehicle, val kind: Kind, val date: LocalDate) {
        /** Klucz przypomnienia: odnowienie terminu (nowa data) tworzy nowe przypomnienie. */
        val key: String get() = "${vehicle.id}|${kind.name}|$date"
        val title: String get() = vehicle.name + (if (vehicle.plate.isNotBlank() && !vehicle.name.contains(vehicle.plate, ignoreCase = true)) " – ${vehicle.plate}" else "")
    }

    fun parseDate(s: String?): LocalDate? = s?.takeIf { it.length >= 10 }?.let { runCatching { LocalDate.parse(it.take(10)) }.getOrNull() }

    fun items(vehicles: List<Vehicle>): List<Item> = vehicles.flatMap { v ->
        listOfNotNull(
            parseDate(v.inspection)?.let { Item(v, Kind.INSPECTION, it) },
            parseDate(v.tacho)?.let { Item(v, Kind.TACHO, it) },
            parseDate(v.oc)?.let { Item(v, Kind.OC, it) },
        )
    }

    /** „Przegląd zrobiony”: następny przegląd dokładnie rok od [today] (nowy klucz = przypomnienia od nowa). */
    fun inspectionDone(v: Vehicle, today: LocalDate = LocalDate.now()): Vehicle = v.copy(inspection = today.plusYears(1).toString())

    /** „Tachograf zrobiony”: następna legalizacja dokładnie 2 lata od [today]. */
    fun tachoDone(v: Vehicle, today: LocalDate = LocalDate.now()): Vehicle = v.copy(tacho = today.plusYears(2).toString())

    fun daysLeft(date: LocalDate, today: LocalDate = LocalDate.now()): Long = ChronoUnit.DAYS.between(today, date)

    /** „za 5 dni” / „dziś” / „jutro” / „po terminie 3 dni”. */
    fun relative(days: Long): String = when {
        days == 0L -> "dziś"
        days == 1L -> "jutro"
        days > 1 -> "za $days dni"
        days == -1L -> "po terminie 1 dzień"
        else -> "po terminie ${-days} dni"
    }

    /** Terminy do banera: w ciągu [BANNER_DAYS] dni lub po terminie, bez odrzuconych; najpilniejsze pierwsze. */
    fun banner(items: List<Item>, dismissed: Set<String>, today: LocalDate = LocalDate.now()): List<Item> =
        items.filter { daysLeft(it.date, today) <= BANNER_DAYS && it.key !in dismissed }.sortedBy { it.date }

    fun parseLeads(s: String?): List<Int> =
        if (s == null) DEFAULT_LEADS else s.split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in ALL_LEADS }.distinct().sortedDescending()
    fun encodeLeads(l: Collection<Int>): String = l.distinct().sortedDescending().joinToString(",")

    /** Przypomnienia, które mają się pojawić dziś: dni do terminu ∈ [leads]. Zwraca (termin, dni do terminu). */
    fun dueToday(items: List<Item>, leads: Collection<Int>, today: LocalDate = LocalDate.now()): List<Pair<Item, Long>> =
        items.map { it to daysLeft(it.date, today) }.filter { (_, d) -> d >= 0 && d.toInt() in leads }.sortedBy { it.second }

    /** Klucz wysłanego powiadomienia (jedno na termin i próg). */
    fun sentKey(i: Item, lead: Long) = "${i.key}|$lead"

    /** Najbliższa chwila powiadomienia (około 8:00) po [now] – dla AlarmManager; null gdy brak. */
    fun nextTrigger(items: List<Item>, leads: Collection<Int>, now: LocalDateTime, zone: ZoneId = ZoneId.systemDefault()): LocalDateTime? =
        items.flatMap { i -> leads.map { l -> LocalDateTime.of(i.date.minusDays(l.toLong()), NOTIFY_TIME) } }
            .filter { it.isAfter(now) }.minOrNull()
}
