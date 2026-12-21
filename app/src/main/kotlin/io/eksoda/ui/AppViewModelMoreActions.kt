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

suspend fun AppViewModel.savePaydayPlan(plan: PaydayPlan) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        require(plan.balanceDay == LocalDate.now())
        database.get().cashDao().savePaydayPlan(
            PaydayPlanRow(
                balanceDay = plan.balanceDay.toString(),
                balanceMinor = plan.balanceMinor,
                payday = plan.payday.toString(),
            ),
        )
    }

suspend fun AppViewModel.addPlannedPayment(payment: PlannedPayment) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        require(payment.state == PaymentState.PENDING)
        database.get().cashDao().insertPlannedPayment(
            PlannedPaymentRow(
                payment.id,
                payment.name,
                payment.due.toString(),
                payment.amountMinor,
                payment.type.name,
                payment.state.name,
            ),
        )
    }

suspend fun AppViewModel.resolvePlannedPayment(row: PlannedPaymentRow, paid: Boolean) =
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().changePaymentState(
            row.id,
            row.state,
            if (paid) "PAID" else "CANCELLED",
        )
    }

suspend fun AppViewModel.classify(row: BankRow, kind: MovementKind, category: SpendingCategory) {
    val movement = BankMovement(
        row.account,
        LocalDate.parse(row.day),
        row.description,
        row.amount,
        kind,
        row.reference,
        category,
    )
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().classifyAndResetTax(
            row.account,
            row.reference,
            "${row.kind}:${row.category}",
            movement.kind.name,
            movement.category.name,
        )
    }
}

suspend fun AppViewModel.deleteBank(rows: List<BankRow>): Int =
    kotlinx.coroutines.withContext(ioDispatcher) { database.get().cashDao().deleteBankRows(rows) }

suspend fun AppViewModel.saveBank(rows: List<BankRow>): Int =
    kotlinx.coroutines.withContext(ioDispatcher) { database.get().cashDao().importBank(rows) }

suspend fun AppViewModel.saveSubscription(name: String, monthlyMinor: Long) {
    val record = SubscriptionRecord(name.trim(), monthlyMinor, true)
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().saveSubscription(
            SubscriptionRow(
                Subscriptions.key(record.name),
                record.name,
                record.expectedMonthlyMinor,
            ),
        )
    }
}

suspend fun AppViewModel.removeSubscription(key: String) {
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().removeSubscription(key)
    }
}

suspend fun AppViewModel.saveCash(entry: ManualCashEntry) {
    val movement = entry.toMovement("cash")
    kotlinx.coroutines.withContext(ioDispatcher) {
        database.get().cashDao().insert(
            CashRow(
                java.util.UUID.randomUUID().toString(),
                movement.date.toString(),
                movement.description,
                movement.amountMinor,
                movement.category.name,
            ),
        )
    }
}
