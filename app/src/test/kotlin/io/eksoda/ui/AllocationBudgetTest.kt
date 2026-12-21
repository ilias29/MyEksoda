package io.eksoda.ui

import io.eksoda.core.database.dao.MonthlyMovementRow
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AllocationBudgetTest {
    private val today = LocalDate.parse("2026-03-10")
    private val account = BudgetAccountRow("A", "2026-03-01", 100_000)
    private val subscription = ObligationRow("s", "Plan", "B", 2_000, "2026-03-15", true, false, 15)
    private val plan = PayrollBudgetRow(payday = "2026-03-20", expectedMinor = 80_000)

    @Test
    fun transfersDoNotChangeCombinedBalanceAndOnlyActualMovementsCount() {
        val state = AllocationState(
            listOf(account, account.copy(name = "B", openingMinor = 0)),
            listOf(EnvelopeRow("e", "Goal", "A", 10_000, 20_000)),
            listOf(subscription),
            plan,
            listOf(
                movement("A", -5_000, "EXPENSE"),
                movement("A", -2_000, "TRANSFER"),
                movement("B", 2_000, "TRANSFER"),
                movement("A", 100_000, "INCOME", "2026-02-28"),
                movement("A", 100_000, "INCOME", "2026-03-21"),
            ),
        )
        assertEquals(83_000L, state.balances(today).first().available)
        assertEquals(0L, state.balances(today).last().available)
        assertEquals(0L, state.balances(today).last().topUp)
        assertEquals(83_000L, state.available(today))
        assertEquals(8_300L, state.daily(today))
        assertEquals(68_000L, state.salaryAfterTargets(today))
        val reversed = state.copy(movements = state.movements.filter { it.kind != "TRANSFER" })
        assertEquals(state.available(today), reversed.available(today))
        assertEquals(2_000L, reversed.balances(today).last().topUp)
    }

    @Test
    fun recurrenceAndPaidInstallments() {
        val endOfMonth = subscription.copy(due = "2026-01-31", billingDay = 31)
        assertEquals(LocalDate.parse("2026-02-28"), nextBillingDate(endOfMonth))
        assertEquals(
            LocalDate.parse("2026-03-31"),
            nextBillingDate(endOfMonth.copy(due = "2026-02-28")),
        )
        assertEquals(4_000L, dueThrough(endOfMonth, LocalDate.parse("2026-03-30")))
        assertEquals(6_000L, dueThrough(endOfMonth, LocalDate.parse("2026-03-31")))
        assertEquals(0L, dueThrough(subscription, today))
        assertEquals(0L, dueThrough(subscription.copy(paid = true), today.plusYears(1)))
        assertEquals(2_000L, dueThrough(subscription.copy(monthly = false), today.plusYears(1)))
    }

    @Test
    fun noDailyForecastWithoutFuturePaydayAndDeficitIsVisible() {
        val state = AllocationState(
            listOf(account.copy(openingMinor = 500)),
            emptyList(),
            listOf(subscription.copy(account = "A", due = today.toString(), billingDay = 10)),
            null,
            emptyList(),
        )
        assertEquals(-1_500L, state.available(today))
        assertEquals(1_500L, state.balances(today).single().topUp)
        assertNull(state.daily(today))
        assertNull(state.salaryAfterTargets(today))
        assertNull(state.copy(payroll = plan.copy(payday = today.toString())).daily(today))
    }

    @Test
    fun allBillingDaysMatchCalendarAcrossLeapYear() {
        for (billingDay in 1..31) {
            val first = LocalDate.of(2028, 1, billingDay)
            var row = subscription.copy(due = first.toString(), billingDay = billingDay)
            for (offset in 0L..23L) {
                val month = YearMonth.from(first).plusMonths(offset)
                val due = month.atDay(minOf(billingDay, month.lengthOfMonth()))
                assertEquals(due, LocalDate.parse(row.due))
                val original = subscription.copy(due = first.toString(), billingDay = billingDay)
                assertEquals((offset + 1) * original.amountMinor, dueThrough(original, due))
                assertEquals(offset * original.amountMinor, dueThrough(original, due.minusDays(1)))
                row = row.copy(due = nextBillingDate(row).toString())
            }
        }
    }

    @Test
    fun removingMistakenExpenseOrReservationReleasesOnlyItsAmount() {
        val expense = movement("A", -1_000, "EXPENSE")
        val unrelated = movement("A", -2_000, "EXPENSE")
        val envelope = EnvelopeRow("e", "Goal", "A", 3_000, 4_000)
        val state = AllocationState(
            listOf(account),
            listOf(envelope),
            emptyList(),
            plan,
            listOf(expense, unrelated),
        )
        assertEquals(94_000L, state.available(today))
        assertEquals(95_000L, state.copy(movements = listOf(unrelated)).available(today))
        assertEquals(97_000L, state.copy(envelopes = emptyList()).available(today))
    }

    private fun movement(
        account: String,
        amount: Long,
        kind: String,
        date: String = today.toString(),
    ) = MonthlyMovementRow("BANK", account, date, "test", amount, kind, "UNCLASSIFIED")
}
