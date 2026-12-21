package io.eksoda.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import io.eksoda.core.database.entity.BankRow
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

@Dao
interface AllocationDao {
    @Query("SELECT * FROM finance_budget_account ORDER BY name")
    fun accounts(): Flow<List<BudgetAccountRow>>

    @Query("SELECT * FROM finance_budget_account WHERE name = :name")
    suspend fun account(name: String): BudgetAccountRow?

    @Upsert
    suspend fun saveAccount(row: BudgetAccountRow)

    @Query(
        """DELETE FROM finance_budget_account WHERE name = :name
           AND NOT EXISTS (SELECT 1 FROM finance_envelope WHERE account = :name)
           AND NOT EXISTS (SELECT 1 FROM finance_obligation WHERE account = :name)""",
    )
    suspend fun removeAccount(name: String): Int

    @Query("SELECT * FROM finance_envelope ORDER BY name, id")
    fun envelopes(): Flow<List<EnvelopeRow>>

    @Upsert
    suspend fun saveEnvelope(row: EnvelopeRow)

    @Query("DELETE FROM finance_envelope WHERE id = :id")
    suspend fun removeEnvelope(id: String)

    @Query("SELECT * FROM finance_obligation ORDER BY due, name, id")
    fun obligations(): Flow<List<ObligationRow>>

    @Query("SELECT * FROM finance_obligation WHERE id = :id")
    suspend fun obligation(id: String): ObligationRow?

    @Query("DELETE FROM finance_obligation WHERE id = :id")
    suspend fun removeObligation(id: String)

    @Upsert
    suspend fun saveObligation(row: ObligationRow)

    @Query("SELECT * FROM finance_payroll_budget WHERE id = 'current'")
    fun payroll(): Flow<PayrollBudgetRow?>

    @Upsert
    suspend fun savePayroll(row: PayrollBudgetRow)

    @Query("DELETE FROM finance_payroll_budget WHERE id = 'current'")
    suspend fun removePayroll()

    @Query(
        """SELECT 'BANK' AS source, account, day, description, amount AS amountMinor, kind, category
           FROM finance_bank WHERE day <= :end
           UNION ALL
           SELECT 'CASH' AS source, 'cash' AS account, day, description, amountMinor,
                  CASE WHEN amountMinor > 0 THEN 'INCOME' ELSE 'EXPENSE' END AS kind, category
           FROM finance_cash WHERE day <= :end""",
    )
    fun movements(end: String): Flow<List<MonthlyMovementRow>>

    @Query(
        """SELECT COUNT(*) FROM finance_bank WHERE day = :day
           AND ((account = :fromAccount AND amount = -:amount)
             OR (account = :toAccount AND amount = :amount))""",
    )
    suspend fun matchingTransfers(
        fromAccount: String,
        toAccount: String,
        day: String,
        amount: Long,
    ): Int

    @Query(
        """SELECT amount FROM finance_bank WHERE account = :account AND day BETWEEN :start AND :end
           UNION ALL
           SELECT amountMinor FROM finance_cash
           WHERE :account = 'cash' AND day BETWEEN :start AND :end""",
    )
    suspend fun accountAmounts(account: String, start: String, end: String): List<Long>

    @Insert
    suspend fun insertTransferLegs(rows: List<BankRow>)

    @Query("UPDATE finance_payday_plan SET needsReview = 1 WHERE id = 'current'")
    suspend fun invalidatePaydayBalance()

    /** All validation and both legs are in the same transaction. */
    @Transaction
    suspend fun recordTransfer(
        from: String,
        to: String,
        amount: Long,
        day: String,
        reference: String,
    ) {
        require(from != to && amount > 0 && reference.startsWith("allocation-transfer:"))
        val source = checkNotNull(account(from))
        val destination = checkNotNull(account(to))
        val date = LocalDate.parse(day)
        require(date >= LocalDate.parse(source.openingDay))
        require(date >= LocalDate.parse(destination.openingDay))
        val balance = accountAmounts(from, source.openingDay, day)
            .fold(source.openingMinor) { sum, value -> Math.addExact(sum, value) }
        require(balance >= amount)
        check(matchingTransfers(from, to, day, amount) == 0)
        insertTransferLegs(
            listOf(
                BankRow(
                    from,
                    reference,
                    day,
                    "Transfer to $to",
                    -amount,
                    "TRANSFER",
                    "UNCLASSIFIED",
                ),
                BankRow(
                    to,
                    reference,
                    day,
                    "Transfer from $from",
                    amount,
                    "TRANSFER",
                    "UNCLASSIFIED",
                ),
            ),
        )
        invalidatePaydayBalance()
    }
}
