package io.eksoda.core.database.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Opening balance immediately before the first day's recorded movements. */
@Entity(tableName = "finance_budget_account")
data class BudgetAccountRow(
    @PrimaryKey val name: String,
    val openingDay: String,
    val openingMinor: Long,
)

@Entity(tableName = "finance_envelope")
data class EnvelopeRow(
    @PrimaryKey val id: String,
    val name: String,
    val account: String,
    val reservedMinor: Long,
    val targetMinor: Long,
)

@Entity(tableName = "finance_obligation")
data class ObligationRow(
    @PrimaryKey val id: String,
    val name: String,
    val account: String,
    val amountMinor: Long,
    val due: String,
    val monthly: Boolean,
    val paid: Boolean,
    val billingDay: Int,
)

@Entity(tableName = "finance_payroll_budget")
data class PayrollBudgetRow(
    @PrimaryKey val id: String = "current",
    val payday: String,
    val expectedMinor: Long,
    @ColumnInfo(defaultValue = "0") val extraExpectedMinor: Long = 0,
    @ColumnInfo(defaultValue = "0") val possibleIncreaseMinor: Long = 0,
    val initialSavingsMinor: Long? = null,
    @ColumnInfo(defaultValue = "0") val dailyLimitMinor: Long = 0,
)
