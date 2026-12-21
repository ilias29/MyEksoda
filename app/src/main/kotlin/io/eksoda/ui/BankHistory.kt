package io.eksoda.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import io.eksoda.core.database.entity.BankRow
import io.eksoda.engine.finance.MovementKind
import io.eksoda.engine.finance.SpendingCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal

private data class Classification(
    val label: String,
    val kind: MovementKind,
    val category: SpendingCategory = SpendingCategory.UNCLASSIFIED,
)

private val transfer =
    Classification("Μεταφορά μεταξύ δικών μου λογαριασμών", MovementKind.TRANSFER)
private val credits = listOf(
    Classification("Έσοδο", MovementKind.INCOME),
    Classification("Επιστροφή χρημάτων", MovementKind.REFUND),
    transfer,
)
private val debits = listOf(
    Classification("Έξοδο", MovementKind.EXPENSE),
    Classification("Ενοίκιο", MovementKind.EXPENSE, SpendingCategory.RENT),
    Classification("Δόση δανείου", MovementKind.EXPENSE, SpendingCategory.LOAN_PAYMENT),
    Classification("Τρόφιμα", MovementKind.EXPENSE, SpendingCategory.GROCERIES),
    Classification("Λογαριασμοί κοινής ωφέλειας", MovementKind.EXPENSE, SpendingCategory.UTILITIES),
    transfer,
)

@Composable
internal fun BankHistory(rows: List<BankRow>, model: AppViewModel) {
    val scope = rememberCoroutineScope()
    var page by remember(rows.first().account) { mutableIntStateOf(0) }
    val start = page.coerceAtMost(rows.lastIndex / 10) * 10
    val spending = remember(rows) {
        rows.filter {
            it.kind == "EXPENSE" || it.kind == "REFUND"
        }.fold(BigDecimal.ZERO) { sum, row ->
            sum.subtract(BigDecimal.valueOf(row.amount, 2))
        }
    }
    var deletion by remember { mutableStateOf<List<BankRow>?>(null) }
    TextButton(onClick = { deletion = rows.toList() }) {
        Text("Διαγραφή κινήσεων λογαριασμού")
    }
    deletion?.let { selected ->
        DeleteBankDialog(selected, model, onClose = { deletion = null })
    }
    Text("Καθαρά έξοδα λογαριασμού   " + spending.toPlainString() + " €")
    for (row in rows.drop(start).take(10)) {
        key(row.account, row.reference) {
            val options = if (row.amount > 0) credits else debits
            val current = options.find {
                it.kind.name == row.kind &&
                    it.category.name == row.category
            }
            var expanded by remember { mutableStateOf(false) }
            var saving by remember { mutableStateOf(false) }
            var failed by remember { mutableStateOf(false) }
            Text(
                row.day + "   " + row.description + "   " + BigDecimal.valueOf(
                    row.amount,
                    2,
                ) + " €",
            )
            Box {
                TextButton(
                    enabled = !saving && !row.reference.startsWith(
                        "allocation-transfer:",
                    ),
                    onClick = {
                        expanded =
                            true
                    },
                ) {
                    Text((current?.label ?: "Κατηγορία") + " · Αλλαγή")
                }
                DropdownMenu(expanded, { expanded = false }) {
                    options.forEach { option ->
                        DropdownMenuItem(text = { Text(option.label) }, onClick = {
                            expanded = false
                            saving = true
                            scope.launch {
                                try {
                                    model.classify(row, option.kind, option.category)
                                    failed = false
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: IllegalArgumentException) {
                                    failed = uiFailed(e)
                                } finally {
                                    saving = false
                                }
                            }
                        })
                    }
                }
            }
            TextButton(onClick = { deletion = listOf(row) }) {
                Text("Διαγραφή κίνησης")
            }
            if (failed) Text("Η αλλαγή δεν αποθηκεύτηκε. Δοκίμασε ξανά.")
        }
    }
    if (start > 0) TextButton(onClick = { page-- }) { Text("Προηγούμενες κινήσεις") }
    if (start + 10 < rows.size) TextButton(onClick = { page++ }) { Text("Επόμενες κινήσεις") }
}

@Composable
private fun DeleteBankDialog(rows: List<BankRow>, model: AppViewModel, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var deleting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = { if (!deleting) onClose() },
        title = { Text("Διαγραφή τραπεζικών κινήσεων;") },
        text = {
            Text(
                "Θα διαγραφούν ${rows.size} κινήσεις του ${rows.first().account}. " +
                    "Οι εσωτερικές μεταφορές θα διαγραφούν και από τον άλλο λογαριασμό. " +
                    "Οι αντιστοιχίσεις και οι φορολογικοί έλεγχοι αυτών θα αφαιρεθούν. " +
                    "Οι αποδείξεις παραμένουν. Μπορείς να εισαγάγεις ξανά το αρχείο.",
            )
            if (failed) Text("Η διαγραφή απέτυχε. Έλεγξε τις κινήσεις και δοκίμασε ξανά.")
        },
        confirmButton = {
            Button(enabled = !deleting, onClick = {
                deleting = true
                scope.launch {
                    try {
                        model.deleteBank(rows)
                        onClose()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        failed = true
                    } finally {
                        deleting = false
                    }
                }
            }) { Text("Διαγραφή") }
        },
        dismissButton = {
            TextButton(enabled = !deleting, onClick = onClose) { Text("Ακύρωση") }
        },
    )
}
