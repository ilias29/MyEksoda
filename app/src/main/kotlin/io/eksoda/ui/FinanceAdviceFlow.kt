package io.eksoda.ui

import io.eksoda.core.database.entity.MonthlyMovementRow
import io.eksoda.core.database.entity.NetWorthRow
import io.eksoda.core.database.entity.PaydayPlanRow
import io.eksoda.core.database.entity.PlannedPaymentRow
import io.eksoda.engine.finance.BankMovement
import io.eksoda.engine.finance.FinanceAdvice
import io.eksoda.engine.finance.FinanceAdviceInput
import io.eksoda.engine.finance.FinanceAdvisor
import io.eksoda.engine.finance.FinanceSource
import io.eksoda.engine.finance.LedgerEntry
import io.eksoda.engine.finance.MonthlyPlan
import io.eksoda.engine.finance.MovementKind
import io.eksoda.engine.finance.NetWorthSnapshot
import io.eksoda.engine.finance.PaydayCalendar
import io.eksoda.engine.finance.PaydayPlan
import io.eksoda.engine.finance.PaymentState
import io.eksoda.engine.finance.PaymentType
import io.eksoda.engine.finance.PlannedPayment
import io.eksoda.engine.finance.SpendingCategory
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import java.time.LocalDate
import java.time.YearMonth

internal fun financeAdviceFlow(
    model: AppViewModel,
    today: LocalDate,
    coverageConfirmed: Boolean,
    dispatcher: CoroutineDispatcher,
): Flow<Result<FinanceAdvice>> = flow {
    val dao = model.database.get().cashDao()
    val month = YearMonth.from(today)
    val basics = combine(
        dao.monthlyMovements(month.minusMonths(1).atDay(1).toString(), today.toString()),
        dao.monthlyPlan(month.toString()),
        dao.subscriptions(),
        dao.netWorthHistory(),
    ) { rows, plan, subscriptions, worth ->
        AdvisorInputs(rows, plan, subscriptions, worth)
    }
    val payday = combine(dao.paydayPlan(), dao.plannedPayments()) { plan, rows -> plan to rows }
    emitAll(
        combine(basics, payday) { input, (payPlan, payments) ->
            buildFinanceAdvice(input, payPlan, payments, today, coverageConfirmed)
        },
    )
}.catch { emit(Result.failure(it)) }.flowOn(dispatcher)

private fun buildFinanceAdvice(
    input: AdvisorInputs,
    payPlan: PaydayPlanRow?,
    payments: List<PlannedPaymentRow>,
    today: LocalDate,
    coverageConfirmed: Boolean,
): Result<FinanceAdvice> {
    val forecast = toForecast(payPlan, payments, today)
    return Result.success(
        FinanceAdvisor.evaluate(
            FinanceAdviceInput(
                today,
                input.rows.toLedgerEntries(),
                input.plan?.toMonthlyPlan(),
                input.subscriptions.map { it.expectedMonthlyMinor },
                input.worth.toNetWorthSnapshots(),
                forecast,
                payPlan != null && forecast == null,
                coverageConfirmed,
            ),
        ),
    )
}

private fun List<MonthlyMovementRow>.toLedgerEntries() = map { row ->
    LedgerEntry(
        FinanceSource.valueOf(row.source),
        BankMovement(
            row.account,
            LocalDate.parse(row.day),
            row.description,
            row.amountMinor,
            MovementKind.valueOf(row.kind),
            category = SpendingCategory.valueOf(row.category),
        ),
    )
}

private fun io.eksoda.core.database.entity.MonthlyPlanRow.toMonthlyPlan() =
    MonthlyPlan(spendingLimitMinor, expectedIncomeMinor, savingsGoalMinor)

private fun List<NetWorthRow>.toNetWorthSnapshots() = map {
    NetWorthSnapshot(
        LocalDate.parse(it.day),
        it.bankMinor,
        it.cashMinor,
        it.lightyearMinor,
        it.otherAssetsMinor,
        it.loanMinor,
        it.otherDebtsMinor,
        it.fromLightyear,
    )
}

private fun toForecast(
    payPlan: PaydayPlanRow?,
    payments: List<PlannedPaymentRow>,
    today: LocalDate,
) = if (payPlan == null || payPlan.needsReview || payPlan.balanceDay != today.toString()) {
    null
} else {
    PaydayCalendar.forecast(
        PaydayPlan(
            LocalDate.parse(payPlan.balanceDay),
            payPlan.balanceMinor,
            LocalDate.parse(payPlan.payday),
        ),
        today,
        payments.map {
            PlannedPayment(
                it.id,
                it.name,
                LocalDate.parse(it.due),
                it.amountMinor,
                PaymentType.valueOf(it.type),
                PaymentState.valueOf(it.state),
            )
        },
    )
}
