package io.eksoda.ui

import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class PaydayProjectionTest {
    private val today = LocalDate.parse("2028-01-21")
    private val plan = PayrollBudgetRow(
        payday = "2028-01-31",
        expectedMinor = 70_000,
        extraExpectedMinor = 20_000,
        possibleIncreaseMinor = 5_000,
        initialSavingsMinor = 15_000,
        dailyLimitMinor = 400,
    )
    private val state = AllocationState(
        accounts = listOf(
            BudgetAccountRow("A", "2028-01-21", 20_000),
            BudgetAccountRow("B", "2028-01-21", 30_000),
        ),
        envelopes = listOf(EnvelopeRow("e", "Goal", "B", 30_000, 50_000)),
        obligations = listOf(
            ObligationRow("s", "Subscription", "A", 2_000, "2028-02-05", true, false, 5),
            ObligationRow("i", "Installment", "A", 10_000, "2028-03-01", false, false, 1),
        ),
        payroll = plan,
        movements = emptyList(),
    )

    @Test
    fun scenariosSeparateActualCashAndStageGoalAcrossLeapMonth() {
        val forecast = requireNotNull(state.paydayProjection(today))
        assertEquals(20_000L, state.available(today))
        assertEquals(LocalDate.parse("2028-02-29"), forecast.nextPayday)
        assertEquals(16_000L, forecast.carryover)
        assertEquals(15_000L, forecast.firstSavings)
        assertEquals(5_000L, forecast.remainingGoal)
        assertEquals(2_000L, forecast.nextObligations)
        assertEquals(11_600L, forecast.nextDailyCosts)
        assertEquals(57_400L, forecast.baseRemainder)
        assertEquals(77_400L, forecast.expectedRemainder)
        assertEquals(82_400L, forecast.optimisticRemainder)
        assertEquals(72_400L, forecast.afterGoal)
    }

    @Test
    fun legacyPlanUsesWholeGoalAndExplicitZeroDefersTheGoal() {
        val legacy = state.copy(payroll = plan.copy(initialSavingsMinor = null))
        assertEquals(20_000L, legacy.paydayProjection(today)?.firstSavings)
        val deferred = state.copy(payroll = plan.copy(initialSavingsMinor = 0))
        assertEquals(0L, deferred.paydayProjection(today)?.firstSavings)
        assertEquals(20_000L, deferred.paydayProjection(today)?.remainingGoal)
        val capped = state.copy(payroll = plan.copy(initialSavingsMinor = 30_000))
        assertEquals(20_000L, capped.paydayProjection(today)?.firstSavings)
    }

    @Test
    fun currentDueIsReservedOnlyOnceAndNegativeCarryoverIsNotHidden() {
        val current = state.copy(
            obligations = listOf(
                ObligationRow("t", "Due", "A", 18_000, "2028-01-30", false, false, 30),
            ),
        )
        val forecast = requireNotNull(current.paydayProjection(today))
        assertEquals(2_000L, current.available(today))
        assertEquals(-2_000L, forecast.carryover)
        assertEquals(0L, forecast.nextObligations)
        assertNull(current.paydayProjection(LocalDate.parse(plan.payday)))
    }
}
