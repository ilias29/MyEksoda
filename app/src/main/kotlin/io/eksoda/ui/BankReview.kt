package io.eksoda.ui

import io.eksoda.core.database.entity.BankRow
import io.eksoda.engine.finance.BankImportPreview
import io.eksoda.engine.finance.BankImportReconciliation
import io.eksoda.engine.finance.BankMovement
import io.eksoda.engine.finance.MovementKind
import java.time.LocalDate

internal data class BankReview(val message: String = "", val rows: List<BankRow> = emptyList())

internal fun bankReview(result: BankImportPreview, history: List<BankRow>): BankReview {
    val problem = result.problems.firstOrNull()
    if (problem != null) return BankReview("Έλεγξε την εγγραφή " + problem.line)
    if (result.movements.isEmpty()) return BankReview("Δεν βρέθηκαν κινήσεις.")
    if (result.movements.any { it.sourceId == null }) {
        return BankReview("Απαιτείται αναγνωριστικό τράπεζας σε κάθε εγγραφή.")
    }
    val existing = history.map {
        BankMovement(
            it.account,
            LocalDate.parse(it.day),
            it.description,
            it.amount,
            MovementKind.valueOf(it.kind),
            it.reference,
        )
    }
    val checked = BankImportReconciliation.reconcile(existing, result.movements)
    if (!checked.canCommit) {
        return BankReview("Ίδιος κωδικός με διαφορετικά στοιχεία. Έλεγξε το αρχείο.")
    }
    val rows = checked.newMovements.map {
        BankRow(
            it.accountId,
            requireNotNull(it.sourceId),
            it.date.toString(),
            it.description,
            it.amountMinor,
            it.kind.name,
            it.category.name,
        )
    }
    val duplicates = checked.alreadyImported.size
    return BankReview("Νέες κινήσεις · ${rows.size}   Διπλότυπα · $duplicates", rows)
}
