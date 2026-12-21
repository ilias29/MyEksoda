package io.eksoda.core.database

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import assertk.assertThat
import assertk.assertions.isEqualTo
import io.eksoda.core.database.entity.BankRow
import io.eksoda.core.database.entity.CashRow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Plain in-memory Room on Robolectric, without SQLCipher. */
@RunWith(AndroidJUnit4::class)
class BankCorrectionTest {
    private lateinit var database: EksodaDatabase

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
    fun correctionsSurviveReimportAndAreScopedToOneAccount() = runTest {
        val dao = database.cashDao()
        val debit = BankRow("A", "1", "2026-03-01", "payment", -1234, "EXPENSE", "UNCLASSIFIED")
        val other = debit.copy(account = "B")
        dao.importBank(listOf(debit, other))
        assertThat(
            dao.classify("A", "1", "EXPENSE:UNCLASSIFIED", "TRANSFER", "UNCLASSIFIED"),
        ).isEqualTo(1)
        assertThat(
            dao.classify("A", "1", "EXPENSE:UNCLASSIFIED", "EXPENSE", "RENT"),
        ).isEqualTo(0)
        assertThat(dao.importBank(listOf(debit, other))).isEqualTo(0)
        assertThat(dao.bankHistory("A").first().single()).isEqualTo(debit.copy(kind = "TRANSFER"))
        assertThat(dao.bankHistory("B").first().single()).isEqualTo(other)
    }

    @Test
    fun deletesOnlySelectedRowsAndRejectsStaleSnapshots() = runTest {
        val dao = database.cashDao()
        val first = BankRow("A", "1", "2026-03-01", "payment", -1234, "EXPENSE", "UNCLASSIFIED")
        val second = first.copy(reference = "2")
        val other = first.copy(account = "B")
        dao.importBank(listOf(first, second, other))
        val stale = second.copy(description = "changed")
        val rejected = runCatching { dao.deleteBankRows(listOf(first, stale)) }
        assertThat(rejected.isFailure).isEqualTo(true)
        assertThat(dao.bankHistory("A").first().size).isEqualTo(2)
        assertThat(dao.deleteBankRows(listOf(first))).isEqualTo(1)
        assertThat(dao.bankHistory("A").first().single()).isEqualTo(second)
        assertThat(dao.bankHistory("B").first().single()).isEqualTo(other)
        assertThat(dao.importBank(listOf(first))).isEqualTo(1)
    }

    @Test
    fun deletingTransferRemovesBothLegsAndCannotReclassifyOneLeg() = runTest {
        val dao = database.cashDao()
        val debit =
            BankRow(
                "A",
                "allocation-transfer:test",
                "2026-03-01",
                "transfer",
                -100,
                "TRANSFER",
                "UNCLASSIFIED",
            )
        val credit = debit.copy(account = "B", amount = 100)
        val unrelated = debit.copy(reference = "other", kind = "EXPENSE")
        dao.insertBank(debit)
        dao.insertBank(credit)
        dao.insertBank(unrelated)
        assertThat(
            runCatching { dao.importBank(listOf(debit.copy(reference = "imported"))) }.isFailure,
        ).isEqualTo(true)
        assertThat(
            dao.classify("A", debit.reference, "TRANSFER:UNCLASSIFIED", "EXPENSE", "RENT"),
        ).isEqualTo(0)
        assertThat(dao.deleteBankRows(listOf(debit))).isEqualTo(2)
        assertThat(dao.bankHistory("A").first()).isEqualTo(listOf(unrelated))
        assertThat(dao.bankHistory("B").first()).isEqualTo(emptyList())
    }

    @Test
    fun deletingWrongCashEntryKeepsOtherEntries() = runTest {
        val dao = database.cashDao()
        val wrong = CashRow("wrong", "2026-03-01", "test", -100, "UNCLASSIFIED")
        val right = wrong.copy(id = "right")
        dao.insert(wrong)
        dao.insert(right)
        assertThat(
            runCatching {
                dao.deleteCash(wrong.copy(amountMinor = -200))
            }.isFailure,
        ).isEqualTo(true)
        dao.deleteCash(wrong)
        assertThat(dao.observe().first()).isEqualTo(listOf(right))
    }
}
