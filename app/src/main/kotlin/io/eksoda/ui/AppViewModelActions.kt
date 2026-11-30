package io.eksoda.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.Lazy
import dagger.hilt.android.lifecycle.HiltViewModel
import io.eksoda.core.data.di.IoDispatcher
import io.eksoda.core.data.repository.HouseholdRepository
import io.eksoda.core.database.dao.ReceiptBankMatch
import io.eksoda.core.database.dao.TaxBankMovement
import io.eksoda.core.database.entity.AnnualTaxPlanRow
import io.eksoda.core.database.entity.BankRow
import io.eksoda.core.database.entity.CashRow
import io.eksoda.core.database.entity.DividendRow
import io.eksoda.core.database.entity.HoldingSnapshotRow
import io.eksoda.core.database.entity.MonthlyPlanRow
import io.eksoda.core.database.entity.NetWorthRow
import io.eksoda.core.database.entity.PaydayPlanRow
import io.eksoda.core.database.entity.PlannedPaymentRow
import io.eksoda.core.database.entity.PortfolioSnapshotRow
import io.eksoda.core.database.entity.SubscriptionRow
import io.eksoda.engine.finance.AnnualTaxPlan
import io.eksoda.engine.finance.BankMovement
import io.eksoda.engine.finance.FinanceAdviceInput
import io.eksoda.engine.finance.FinanceAdvisor
import io.eksoda.engine.finance.FinanceSource
import io.eksoda.engine.finance.LedgerEntry
import io.eksoda.engine.finance.LightyearSnapshotImport
import io.eksoda.engine.finance.ManualCashEntry
import io.eksoda.engine.finance.MonthlyLedger
import io.eksoda.engine.finance.MonthlyPlan
import io.eksoda.engine.finance.MovementKind
import io.eksoda.engine.finance.NetWorthSnapshot
import io.eksoda.engine.finance.PaydayCalendar
import io.eksoda.engine.finance.PaydayPlan
import io.eksoda.engine.finance.PaymentState
import io.eksoda.engine.finance.PaymentType
import io.eksoda.engine.finance.PlannedPayment
import io.eksoda.engine.finance.PortfolioSnapshot
import io.eksoda.engine.finance.SpendingCategory
import io.eksoda.engine.finance.SubscriptionRecord
import io.eksoda.engine.finance.Subscriptions
import io.eksoda.engine.finance.TaxReview
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import java.math.BigDecimal
import java.time.LocalDate
import java.time.YearMonth
import javax.inject.Inject

suspend fun AppViewModel.saveMonthlyPlan(month: YearMonth, plan: MonthlyPlan) {
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().saveMonthlyPlan(
            MonthlyPlanRow(
                month.toString(),
                plan.spendingLimitMinor,
                plan.expectedIncomeMinor,
                plan.savingsGoalMinor,
            ),
        )
    }
}

suspend fun AppViewModel.linkReceipt(match: ReceiptBankMatch) =
    kotlinx.coroutines.withContext(ioDispatcher) { database.get().cashDao().linkReceipt(match) }

suspend fun AppViewModel.unlinkReceipt(match: ReceiptBankMatch) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        check(
            database.get().cashDao().unlinkReceipt(
                match.receiptId,
                match.account,
                match.reference,
            ) ==
                1,
        )
    }

suspend fun AppViewModel.saveTaxPlan(plan: AnnualTaxPlan) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().saveTaxPlan(
            AnnualTaxPlanRow(
                plan.year,
                plan.incomeMinor,
                plan.mode.name,
                plan.specialCap,
            ),
        )
    }

suspend fun AppViewModel.reviewTax(row: TaxBankMovement, review: TaxReview) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().reviewTaxMovement(row, review.name)
    }

suspend fun AppViewModel.importLightyearSnapshots(data: LightyearSnapshotImport): Int =
    kotlinx.coroutines.withContext(ioDispatcher) {
        val dao = database.get().cashDao()
        when (data) {
            is LightyearSnapshotImport.Valuations ->
                dao.importValuations(
                    data.rows.map {
                        PortfolioSnapshotRow(
                            "Lightyear",
                            it.date.toString(),
                            it.valueMinor,
                            it.depositedMinor,
                            it.withdrawnMinor,
                        )
                    },
                    data.holdings.map {
                        HoldingSnapshotRow(
                            "Lightyear",
                            it.instrument,
                            it.day.toString(),
                            it.quantity.stripTrailingZeros().toPlainString(),
                            it.valueMinor,
                            it.costMinor,
                        )
                    },
                )

            is LightyearSnapshotImport.Dividends ->
                dao.importDividends(
                    data.rows.map {
                        DividendRow(
                            "Lightyear",
                            it.reference,
                            it.day.toString(),
                            it.instrument,
                            it.currency,
                            it.gross.stripTrailingZeros().toPlainString(),
                            it.withheld.stripTrailingZeros().toPlainString(),
                            it.fee.stripTrailingZeros().toPlainString(),
                            it.eurRate.stripTrailingZeros().toPlainString(),
                            it.netMinor,
                        )
                    },
                )

            is LightyearSnapshotImport.Portfolio ->
                dao.importPortfolioSnapshots(
                    data.rows.map {
                        PortfolioSnapshotRow(
                            "Lightyear",
                            it.date.toString(),
                            it.valueMinor,
                            it.depositedMinor,
                            it.withdrawnMinor,
                        )
                    },
                )

            is LightyearSnapshotImport.Holdings ->
                dao.importHoldingSnapshots(
                    data.rows.map {
                        HoldingSnapshotRow(
                            "Lightyear",
                            it.instrument,
                            it.day.toString(),
                            it.quantity.stripTrailingZeros().toPlainString(),
                            it.valueMinor,
                            it.costMinor,
                        )
                    },
                )
        }
    }

suspend fun AppViewModel.saveLightyearHolding(
    instrument: String,
    day: LocalDate,
    quantity: BigDecimal,
    valueMinor: Long,
    costMinor: Long?,
) = kotlinx.coroutines.withContext(ioDispatcher) {
    val id = instrument.trim().uppercase(java.util.Locale.ROOT)
    require(id.isNotBlank() && id.length <= 100 && !day.isAfter(LocalDate.now()))
    require(quantity.signum() >= 0 && quantity.scale() in 0..12 && quantity.precision() <= 30)
    require(valueMinor >= 0 && (costMinor == null || costMinor >= 0))
    require(
        quantity.signum() != 0 || (valueMinor == 0L && (costMinor == null || costMinor == 0L)),
    )
    database.get().cashDao().saveHoldingSnapshot(
        HoldingSnapshotRow(
            "Lightyear",
            id,
            day.toString(),
            quantity.stripTrailingZeros().toPlainString(),
            valueMinor,
            costMinor,
        ),
    )
}

suspend fun AppViewModel.saveNetWorth(snapshot: NetWorthSnapshot, expected: NetWorthRow?) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        require(!snapshot.day.isAfter(LocalDate.now()))
        database.get().cashDao().saveNetWorth(
            NetWorthRow(
                snapshot.day.toString(),
                snapshot.bankMinor,
                snapshot.cashMinor,
                snapshot.lightyearMinor,
                snapshot.otherAssetsMinor,
                snapshot.loanMinor,
                snapshot.otherDebtsMinor,
                snapshot.fromLightyear,
            ),
            expected,
        )
    }
