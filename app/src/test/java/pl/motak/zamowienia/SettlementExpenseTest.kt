package pl.motak.zamowienia

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.motak.zamowienia.data.Settlement
import java.time.LocalDate

class SettlementExpenseTest {
    private val lines = listOf(Settlement.Line(LocalDate.of(2026, 10, 14), 1000.0, 2))
    private val fuel = Settlement.Expense(1, 1000, 150.0, "przegląd")

    @Test fun balanceAndSms() {
        val fix = Settlement.correctionTo(900.0, Settlement.balance(lines, listOf(fuel)), "pomyłka", 2000)
        assertEquals(50.0, fix.amount, 0.001)
        val ex = listOf(fuel, fix)
        assertEquals(900.0, Settlement.balance(lines, ex), 0.001)
        assertEquals("Wydatki: -150 zł (przegląd)", Settlement.expenseLine(fuel))
        assertEquals("Korekta: +50 zł (pomyłka)", Settlement.expenseLine(fix))
        val t = Settlement.smsText(lines, null, emptyList(), expenses = ex)
        assertEquals("Środa 14.10.26: 1 000 zł\nWydatki: -150 zł (przegląd)\nKorekta: +50 zł (pomyłka)\nSuma: 900 zł", t)
        assertTrue(Settlement.settledText(lines, 900.0, null, ex).contains("Wydatki: -150 zł (przegląd)"))
    }

    @Test fun encodeAndSince() {
        val l = listOf(fuel, Settlement.Expense(2, 5000, -20.0, "a\u001fb", correction = true))
        val d = Settlement.decodeExpenses(Settlement.encodeExpenses(l))
        assertEquals(2, d.size); assertEquals(fuel, d[0]); assertEquals(true, d[1].correction); assertEquals(-20.0, d[1].amount, 0.0)
        assertEquals(listOf(2L), Settlement.since(d, 1000).map { it.id })
    }
}
