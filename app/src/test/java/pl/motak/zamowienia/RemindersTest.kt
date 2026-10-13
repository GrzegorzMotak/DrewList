package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import pl.motak.zamowienia.backup.BackupFormat
import pl.motak.zamowienia.data.Reminders
import pl.motak.zamowienia.data.Vehicle
import java.time.LocalDate
import java.time.LocalDateTime

class RemindersTest {
    private val today = LocalDate.of(2026, 10, 9)
    private val v = Vehicle(id = 1, name = "MAN 12.250", plate = "KR 12345", inspection = "2026-10-23", tacho = "2026-10-08", oc = null)
    private val items = Reminders.items(listOf(v))

    @Test fun itemsSkipEmptyDates_andDaysLeft() {
        assertEquals(listOf(Reminders.Kind.INSPECTION, Reminders.Kind.TACHO), items.map { it.kind })
        assertEquals(14, Reminders.daysLeft(LocalDate.of(2026, 10, 23), today))
        assertEquals(-1, Reminders.daysLeft(LocalDate.of(2026, 10, 8), today))
        assertEquals("po terminie 1 dzień", Reminders.relative(-1)); assertEquals("po terminie 5 dni", Reminders.relative(-5))
        assertEquals("dziś", Reminders.relative(0)); assertEquals("jutro", Reminders.relative(1)); assertEquals("za 14 dni", Reminders.relative(14))
    }

    @Test fun bannerWithin30DaysOrOverdue_dismissPerReminder() {
        val far = Vehicle(id = 2, name = "Iveco", inspection = "2027-03-01", oc = "2026-11-08") // oc za 30 dni, przegląd daleko
        val all = Reminders.items(listOf(v, far))
        assertEquals(listOf(Reminders.Kind.TACHO, Reminders.Kind.INSPECTION, Reminders.Kind.OC), Reminders.banner(all, emptySet(), today).map { it.kind })
        val dismissed = setOf(items.first { it.kind == Reminders.Kind.TACHO }.key)
        assertEquals(2, Reminders.banner(all, dismissed, today).size)
        // odnowiony termin = nowy klucz, przypomnienie wraca
        val renewed = Reminders.items(listOf(v.copy(tacho = "2026-10-20"))).first { it.kind == Reminders.Kind.TACHO }
        assertEquals(false, renewed.key in dismissed)
    }

    @Test fun leadsParseAndDueToday() {
        assertEquals(listOf(30, 14, 7, 1, 0), Reminders.parseLeads(null))
        assertEquals(listOf(14, 1), Reminders.parseLeads("1, 14, 99, x"))
        assertEquals(setOf(14), Reminders.dueToday(items, listOf(30, 14, 7, 1, 0), today).map { it.second.toInt() }.toSet()) // przeterminowany tachograf pominięty
        assertEquals(emptyList<Any>(), Reminders.dueToday(items, listOf(7, 1), today))
        assertEquals(1, Reminders.dueToday(items, listOf(0), LocalDate.of(2026, 10, 23)).size)
    }

    @Test fun nextTriggerAround8() {
        val now = LocalDateTime.of(2026, 10, 9, 9, 0)
        // przegląd 23.10: progi 30→23.09, 14→09.10 (8:00 już minęło), 7→16.10, 1→22.10, 0→23.10
        assertEquals(LocalDateTime.of(2026, 10, 16, 8, 0), Reminders.nextTrigger(items, listOf(30, 14, 7, 1, 0), now))
        assertEquals(LocalDateTime.of(2026, 10, 9, 8, 0), Reminders.nextTrigger(items, listOf(14), now.minusHours(2)))
        assertNull(Reminders.nextTrigger(emptyList(), listOf(7), now))
    }

    @Test fun backupMergeSkipsExisting() {
        val imported = listOf(v, Vehicle(name = "Iveco", notes = "uwagi"), v.copy(name = " man 12.250 ", plate = "kr 12345"))
        assertEquals(listOf("Iveco"), BackupFormat.missingVehicles(listOf(v), imported).map { it.name })
    }

    @Test fun inspectionDoneMovesOneYear() {
        val r = Reminders.inspectionDone(v.copy(inspection = "2026-10-20"), java.time.LocalDate.of(2026, 10, 13))
        assertEquals("2027-10-13", r.inspection)
        assertEquals(v.tacho, r.tacho)
    }

    @Test fun tachoDoneMovesTwoYears() {
        val r = Reminders.tachoDone(v.copy(tacho = "2026-11-01", inspection = "2027-01-05"), java.time.LocalDate.of(2026, 10, 13))
        assertEquals("2028-10-13", r.tacho)
        assertEquals("2027-01-05", r.inspection)
    }
}
