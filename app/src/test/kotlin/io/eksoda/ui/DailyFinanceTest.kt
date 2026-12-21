package io.eksoda.ui

import io.eksoda.core.database.dao.MonthlyMovementRow
import io.eksoda.core.database.entity.MonthlyPlanRow
import io.eksoda.core.database.entity.PaydayPlanRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

class DailyFinanceTest {
    private val today = LocalDate.parse("2026-11-15")
    private val plan = MonthlyPlanRow("2026-11", 10000, 0, 0)
    private val confirmed = PaydayPlanRow(
        balanceDay = today.toString(),
        balanceMinor = 20500,
        payday = "2026-11-30",
    )

    private fun row(
        amount: Long,
        day: LocalDate = today,
        kind: String = "EXPENSE",
        source: String = "BANK",
    ) = MonthlyMovementRow(source, "test", day.toString(), "test", amount, kind, "UNCLASSIFIED")

    @Test
    fun separatesSpendingRefundsBudgetBalanceAndProjection() {
        val rows = listOf(
            row(-1000),
            row(-250, source = "CASH"),
            row(200, kind = "REFUND"),
            row(-5000, kind = "TRANSFER"),
            row(6000, kind = "INCOME"),
            row(-1000, today.minusDays(1)),
            row(-400, today.plusDays(1)),
            row(-300, today.minusMonths(1)),
        )
        val summary = summarizeDay(today, rows, plan, confirmed)
        assertEquals(1250L, summary.spentMinor)
        assertEquals(200L, summary.refundsMinor)
        assertEquals(BigDecimal("7950"), summary.budgetLeftMinor)
        assertEquals(20500L, summary.confirmedBalanceMinor)
        assertEquals(BigDecimal("4100"), summary.projectedSpendingMinor)
    }

    @Test
    fun neverInventsABalanceOrPlan() {
        val old = confirmed.copy(balanceDay = today.minusDays(1).toString())
        val summary = summarizeDay(today, emptyList(), null, old)
        assertEquals(0L, summary.spentMinor)
        assertNull(summary.confirmedBalanceMinor)
        assertNull(summary.budgetLeftMinor)
        assertNull(summary.projectedSpendingMinor)
        val invalid = confirmed.copy(needsReview = true)
        val stale = summarizeDay(today, emptyList(), plan.copy(month = "2026-10"), invalid)
        assertNull(stale.confirmedBalanceMinor)
        assertNull(stale.budgetLeftMinor)
    }

    @Test
    fun showsOverrunAndHonorsProjectionWindow() {
        val start = today.withDayOfMonth(1)
        val rows = listOf(row(-11000, start))
        val early = summarizeDay(start, rows, plan, null)
        assertEquals(BigDecimal("-1000"), early.budgetLeftMinor)
        assertNull(early.projectedSpendingMinor)
        assertNull(summarizeDay(today.withDayOfMonth(30), rows, plan, null).projectedSpendingMinor)
        assertNull(summarizeDay(today, emptyList(), plan, null).projectedSpendingMinor)
    }
}
