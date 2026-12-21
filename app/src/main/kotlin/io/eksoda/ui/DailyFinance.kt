package io.eksoda.ui

import io.eksoda.core.database.dao.MonthlyMovementRow
import io.eksoda.core.database.entity.MonthlyPlanRow
import io.eksoda.core.database.entity.PaydayPlanRow
import io.eksoda.engine.finance.MonthlyLedger
import io.eksoda.engine.finance.MonthlyPlanning
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth

internal data class DailyFinance(
    val spentMinor: Long,
    val refundsMinor: Long,
    val budgetLeftMinor: BigDecimal?,
    val confirmedBalanceMinor: Long?,
    val projectedSpendingMinor: BigDecimal?,
)

internal fun AppViewModel.dailyFinance(today: LocalDate): Flow<Result<DailyFinance>> = flow {
    val dao = database.get().cashDao()
    val month = YearMonth.from(today)
    emitAll(
        combine(
            dao.monthlyMovements(month.atDay(1).toString(), today.toString()),
            dao.monthlyPlan(month.toString()),
            dao.paydayPlan(),
        ) { rows, plan, balance ->
            Result.success(summarizeDay(today, rows, plan, balance))
        },
    )
}.catch { emit(Result.failure(it)) }.flowOn(ioDispatcher)

// Use the same ledger as the monthly plan. Receipts have their own analytics card.
internal fun summarizeDay(
    today: LocalDate,
    rows: List<MonthlyMovementRow>,
    plan: MonthlyPlanRow?,
    balance: PaydayPlanRow?,
): DailyFinance {
    val month = YearMonth.from(today)
    val entries = rows.toLedgerEntries().filter { it.movement.date <= today }
    val daily = MonthlyLedger.summarize(month, entries.filter { it.movement.date == today })
    val progress = plan?.takeIf { it.month == month.toString() }?.let {
        val actual = MonthlyLedger.summarize(month, entries)
        MonthlyPlanning.evaluate(month, today, it.toMonthlyPlan(), actual)
    }
    val confirmed = balance?.takeIf { !it.needsReview && it.balanceDay == today.toString() }
    return DailyFinance(
        daily.grossExpensesMinor,
        daily.refundsMinor,
        progress?.budgetRemainingMinor,
        confirmed?.balanceMinor,
        progress?.projectedExpensesMinor?.takeIf { today < month.atEndOfMonth() },
    )
}
