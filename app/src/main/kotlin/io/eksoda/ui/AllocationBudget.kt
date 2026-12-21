package io.eksoda.ui

import io.eksoda.core.database.dao.MonthlyMovementRow
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal data class AccountAllocation(
    val name: String,
    val balance: Long,
    val reserved: Long,
    val due: Long,
) {
    val available: Long get() = Math.subtractExact(Math.subtractExact(balance, reserved), due)
    val topUp: Long get() = Math.negateExact(minOf(available, 0L))

    init {
        require(available != Long.MIN_VALUE)
    }
}

internal data class AllocationState(
    val accounts: List<BudgetAccountRow>,
    val envelopes: List<EnvelopeRow>,
    val obligations: List<ObligationRow>,
    val payroll: PayrollBudgetRow?,
    val movements: List<MonthlyMovementRow>,
) {
    fun balances(today: LocalDate): List<AccountAllocation> {
        val payday = payroll?.let { LocalDate.parse(it.payday) }?.coerceAtLeast(today) ?: today
        return accounts.map { account ->
            val total = movements.filter {
                it.account == account.name && it.day >= account.openingDay &&
                    it.day <= today.toString()
            }.fold(account.openingMinor) { sum, row -> Math.addExact(sum, row.amountMinor) }
            val reserved = envelopes.filter { it.account == account.name }
                .fold(0L) { sum, row -> Math.addExact(sum, row.reservedMinor) }
            val due = obligations.filter { it.account == account.name }
                .fold(0L) { sum, row -> Math.addExact(sum, dueThrough(row, payday)) }
            AccountAllocation(account.name, total, reserved, due)
        }
    }

    fun available(today: LocalDate): Long =
        balances(today).fold(0L) { sum, row -> Math.addExact(sum, row.available) }

    fun daily(today: LocalDate): Long? {
        val day = payroll?.let { LocalDate.parse(it.payday) } ?: return null
        val days = ChronoUnit.DAYS.between(today, day)
        return if (days > 0) maxOf(0L, available(today)) / days else null
    }

    /** Planned salary is never added to the actual account balances. */
    fun salaryAfterTargets(today: LocalDate): Long? {
        val plan = payroll ?: return null
        val payday = LocalDate.parse(plan.payday)
        if (payday < today) return null
        val gaps = envelopes.fold(0L) { sum, row ->
            Math.addExact(sum, Math.subtractExact(row.targetMinor, row.reservedMinor))
        }
        val nextCycle = obligations.fold(0L) { sum, row ->
            Math.addExact(sum, dueThrough(row, payday.plusMonths(1)) - dueThrough(row, payday))
        }
        return Math.subtractExact(Math.subtractExact(plan.expectedMinor, gaps), nextCycle)
    }
}

internal fun nextBillingDate(row: ObligationRow): LocalDate {
    val next = YearMonth.from(LocalDate.parse(row.due)).plusMonths(1)
    return next.atDay(minOf(row.billingDay, next.lengthOfMonth()))
}

internal fun dueThrough(row: ObligationRow, through: LocalDate): Long {
    val due = LocalDate.parse(row.due)
    if (row.paid || due > through) return 0L
    if (!row.monthly) return row.amountMinor
    val months = ChronoUnit.MONTHS.between(YearMonth.from(due), YearMonth.from(through))
    val last = YearMonth.from(through)
    val includesLast = !through.isBefore(last.atDay(minOf(row.billingDay, last.lengthOfMonth())))
    val count = if (months == 0L) 1L else months + if (includesLast) 1L else 0L
    return Math.multiplyExact(row.amountMinor, count)
}
