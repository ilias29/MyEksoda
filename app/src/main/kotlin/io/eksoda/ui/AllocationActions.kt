package io.eksoda.ui

import androidx.room.withTransaction
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.UUID

internal fun AppViewModel.allocationData(today: LocalDate) = flow {
    val dao = database.get().allocationDao()
    emitAll(
        combine(
            dao.accounts(),
            dao.envelopes(),
            dao.obligations(),
            dao.payroll(),
            dao.movements(today.toString()),
        ) { accounts, envelopes, obligations, payroll, movements ->
            val state = AllocationState(accounts, envelopes, obligations, payroll, movements)
            state.balances(today)
            state.available(today)
            state.daily(today)
            state.salaryAfterTargets(today)
            state.paydayProjection(today)
            Result.success(state)
        },
    )
}.catch { emit(Result.failure(it)) }.flowOn(ioDispatcher)

internal suspend fun AppViewModel.saveBudgetAccount(row: BudgetAccountRow, existing: Boolean) =
    withContext(ioDispatcher) {
        require(row.name.isNotBlank() && LocalDate.parse(row.openingDay) <= LocalDate.now())
        val db = database.get()
        db.withTransaction {
            val dao = db.allocationDao()
            check((dao.account(row.name) != null) == existing)
            dao.saveAccount(row)
        }
    }

internal suspend fun AppViewModel.saveEnvelope(row: EnvelopeRow) = withContext(ioDispatcher) {
    val dao = database.get().allocationDao()
    require(row.name.isNotBlank() && row.reservedMinor in 0..row.targetMinor)
    database.get().withTransaction {
        require(dao.account(row.account) != null)
        dao.saveEnvelope(row)
    }
}

internal suspend fun AppViewModel.removeEnvelope(id: String) = withContext(ioDispatcher) {
    database.get().allocationDao().removeEnvelope(id)
}

internal suspend fun AppViewModel.saveBudgetObligation(row: ObligationRow) =
    withContext(ioDispatcher) {
        val dao = database.get().allocationDao()
        require(row.name.isNotBlank() && row.amountMinor > 0 && !row.paid)
        val due = LocalDate.parse(row.due)
        require(row.billingDay in 1..MAX_BILLING_DAY)
        require(due.dayOfMonth == minOf(row.billingDay, due.lengthOfMonth()))
        database.get().withTransaction {
            require(dao.account(row.account) != null)
            dao.saveObligation(row)
        }
    }

/** Confirm an already recorded real payment, never create another expense. */
internal suspend fun AppViewModel.finishObligation(row: ObligationRow) = withContext(ioDispatcher) {
    val db = database.get()
    db.withTransaction {
        val dao = db.allocationDao()
        check(dao.obligation(row.id) == row && !row.paid)
        dao.saveObligation(
            if (row.monthly) {
                row.copy(due = nextBillingDate(row).toString())
            } else {
                row.copy(paid = true)
            },
        )
    }
}

internal suspend fun AppViewModel.savePayrollBudget(row: PayrollBudgetRow) =
    withContext(ioDispatcher) {
        require(row.expectedMinor >= 0 && LocalDate.parse(row.payday) > LocalDate.now())
        require(row.extraExpectedMinor >= 0 && row.possibleIncreaseMinor >= 0)
        require((row.initialSavingsMinor ?: 0L) >= 0)
        require(row.dailyLimitMinor >= 0)
        Math.addExact(
            Math.addExact(row.expectedMinor, row.extraExpectedMinor),
            row.possibleIncreaseMinor,
        )
        database.get().allocationDao().savePayroll(row)
    }

/** Both movements use the existing ledger and commit or roll back together. */
internal suspend fun AppViewModel.recordAllocationTransfer(
    from: String,
    to: String,
    amount: Long,
    today: LocalDate,
) = withContext(ioDispatcher) {
    require(from != to && amount > 0 && today <= LocalDate.now())
    database.get().allocationDao().recordTransfer(
        from,
        to,
        amount,
        today.toString(),
        "allocation-transfer:" + UUID.randomUUID(),
    )
}

internal suspend fun AppViewModel.removeBudgetAccount(name: String) = withContext(ioDispatcher) {
    check(database.get().allocationDao().removeAccount(name) == 1)
}

internal suspend fun AppViewModel.removeBudgetObligation(id: String) = withContext(ioDispatcher) {
    database.get().allocationDao().removeObligation(id)
}

internal suspend fun AppViewModel.removePayrollBudget() = withContext(ioDispatcher) {
    database.get().allocationDao().removePayroll()
}

private const val MAX_BILLING_DAY = 31
