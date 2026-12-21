package io.eksoda.ui

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** A hypothetical cash-flow forecast, never a ledger entry or an actual transfer. */
internal data class PaydayProjection(
    val nextPayday: LocalDate,
    val carryover: Long,
    val firstSavings: Long,
    val remainingGoal: Long,
    val nextObligations: Long,
    val nextDailyCosts: Long,
    val baseRemainder: Long,
    val expectedRemainder: Long,
    val optimisticRemainder: Long,
) {
    val afterGoal: Long get() = Math.subtractExact(expectedRemainder, remainingGoal)
}

internal fun AllocationState.paydayProjection(today: LocalDate): PaydayProjection? {
    val plan = payroll ?: return null
    val payday = LocalDate.parse(plan.payday)
    if (payday <= today) return null
    val next = payday.plusMonths(1)
    val goalGap = envelopes.fold(0L) { total, envelope ->
        Math.addExact(total, Math.subtractExact(envelope.targetMinor, envelope.reservedMinor))
    }
    val firstSavings = minOf(goalGap, plan.initialSavingsMinor ?: goalGap)
    val carryover = Math.subtractExact(
        available(today),
        Math.multiplyExact(plan.dailyLimitMinor, ChronoUnit.DAYS.between(today, payday)),
    )
    val nextObligations = obligations.fold(0L) { total, row ->
        Math.addExact(total, Math.subtractExact(dueThrough(row, next), dueThrough(row, payday)))
    }
    val dailyCosts = Math.multiplyExact(plan.dailyLimitMinor, ChronoUnit.DAYS.between(payday, next))
    val costs = Math.addExact(Math.addExact(firstSavings, nextObligations), dailyCosts)
    val base = Math.subtractExact(Math.addExact(carryover, plan.expectedMinor), costs)
    val expected = Math.addExact(base, plan.extraExpectedMinor)
    return PaydayProjection(
        next,
        carryover,
        firstSavings,
        Math.subtractExact(goalGap, firstSavings),
        nextObligations,
        dailyCosts,
        base,
        expected,
        Math.addExact(expected, plan.possibleIncreaseMinor),
    ).also { projection ->
        // Validate arithmetic before the UI reads the derived value.
        Math.subtractExact(projection.expectedRemainder, projection.remainingGoal)
    }
}
