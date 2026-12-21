package io.eksoda.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.eksoda.core.database.entity.BankRow
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.CashRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AllocationDaoTest {
    private lateinit var database: EksodaDatabase
    private val day = "2026-03-10"

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            EksodaDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun actualTransferAndDeletionConserveMoney() = runTest {
        val dao = database.allocationDao()
        val cash = database.cashDao()
        dao.saveAccount(BudgetAccountRow("cash", day, 1000))
        dao.saveAccount(BudgetAccountRow("B", day, 500))
        cash.insert(CashRow("c", day, "test", -200, "UNCLASSIFIED"))
        dao.recordTransfer("cash", "B", 300, day, "allocation-transfer:one")
        assertThat(
            runCatching {
                dao.recordTransfer("cash", "B", 300, day, "allocation-transfer:duplicate")
            }.isFailure,
        ).isEqualTo(true)
        val debit = cash.bankHistory("cash").first().single()
        val credit = cash.bankHistory("B").first().single()
        assertThat(debit.amount).isEqualTo(-300L)
        assertThat(credit.amount).isEqualTo(300L)
        assertThat(debit.kind).isEqualTo("TRANSFER")
        assertThat(credit.kind).isEqualTo("TRANSFER")
        assertThat(dao.accountAmounts("cash", day, day).sum()).isEqualTo(-500L)
        assertThat(dao.accountAmounts("B", day, day).sum()).isEqualTo(300L)
        assertThat(cash.deleteBankRows(listOf(credit))).isEqualTo(2)
        assertThat(dao.accountAmounts("cash", day, day).sum()).isEqualTo(-200L)
        assertThat(dao.accountAmounts("B", day, day).sum()).isEqualTo(0L)
    }

    @Test
    fun invalidTransfersAndSecondLegConflictLeaveLedgerUnchanged() = runTest {
        val dao = database.allocationDao()
        val cash = database.cashDao()
        dao.saveAccount(BudgetAccountRow("A", day, 1000))
        dao.saveAccount(BudgetAccountRow("B", day, 0))
        val ref = "allocation-transfer:conflict"
        val existing = BankRow("B", ref, day, "existing", 7, "TRANSFER", "UNCLASSIFIED")
        cash.insertBank(existing)
        val invalid = listOf(
            Triple("A", "A", 10L),
            Triple("A", "B", 0L),
            Triple("A", "B", 1001L),
            Triple("A", "missing", 10L),
        )
        invalid.forEach { (from, to, amount) ->
            assertThat(
                runCatching { dao.recordTransfer(from, to, amount, day, ref) }.isFailure,
            ).isEqualTo(true)
        }
        assertThat(
            runCatching { dao.recordTransfer("A", "B", 100, "2026-03-09", ref) }.isFailure,
        ).isEqualTo(true)
        assertThat(
            runCatching { dao.recordTransfer("A", "B", 100, day, ref) }.isFailure,
        ).isEqualTo(true)
        assertThat(cash.bankHistory("A").first()).isEqualTo(emptyList())
        assertThat(cash.bankHistory("B").first()).isEqualTo(listOf(existing))
    }

    @Test
    fun planningDeletionNeverDeletesLedgerAndBlocksOrphanedPlans() = runTest {
        val dao = database.allocationDao()
        val cash = database.cashDao()
        dao.saveAccount(BudgetAccountRow("A", day, 1000))
        dao.saveEnvelope(EnvelopeRow("e", "goal", "A", 100, 200))
        dao.saveObligation(ObligationRow("o", "fee", "A", 100, day, false, false, 10))
        val transaction = BankRow("A", "r", day, "test", -100, "EXPENSE", "UNCLASSIFIED")
        cash.insertBank(transaction)
        assertThat(dao.removeAccount("A")).isEqualTo(0)
        dao.removeEnvelope("e")
        assertThat(dao.removeAccount("A")).isEqualTo(0)
        dao.removeObligation("o")
        assertThat(dao.removeAccount("A")).isEqualTo(1)
        assertThat(cash.bankHistory("A").first()).isEqualTo(listOf(transaction))
    }
}
