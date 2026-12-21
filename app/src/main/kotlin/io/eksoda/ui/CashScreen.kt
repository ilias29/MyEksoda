package io.eksoda.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.eksoda.core.database.entity.CashRow
import io.eksoda.engine.finance.BankLedger
import io.eksoda.engine.finance.ManualCashEntry
import io.eksoda.engine.finance.MovementKind
import io.eksoda.engine.finance.SpendingCategory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.LocalDate

@Composable
internal fun CashScreen(model: AppViewModel, back: () -> Unit) {
    val rows by model.cashRows.collectAsStateWithLifecycle(initialValue = emptyList())
    var amount by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var day by remember { mutableStateOf(LocalDate.now().toString()) }
    var choice by remember { mutableIntStateOf(1) }
    var expanded by remember { mutableStateOf(false) }
    var editingDate by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val labels = listOf("Έσοδο", "Έξοδο", "Ενοίκιο", "Δόση δανείου")
    val categories = listOf(
        SpendingCategory.UNCLASSIFIED,
        SpendingCategory.UNCLASSIFIED,
        SpendingCategory.RENT,
        SpendingCategory.LOAN_PAYMENT,
    )
    var deleting by remember { mutableStateOf<CashRow?>(null) }
    deleting?.let { row ->
        AlertDialog(
            onDismissRequest = { if (!busy) deleting = null },
            title = { Text("Διαγραφή λανθασμένης κίνησης;") },
            text = {
                Text(row.description + " · " + BigDecimal.valueOf(row.amountMinor, 2) + " €")
            },
            confirmButton = {
                Button(enabled = !busy, onClick = {
                    busy = true
                    scope.launch {
                        try {
                            withContext(model.ioDispatcher) {
                                model.database.get().cashDao().deleteCash(row)
                            }
                            deleting = null
                            message = "Η κίνηση διαγράφηκε."
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            message = "Η διαγραφή απέτυχε."
                            deleting = null
                        } finally {
                            busy = false
                        }
                    }
                }) { Text("Διαγραφή") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { deleting = null }) { Text("Ακύρωση") }
            },
        )
    }
    val listState = rememberLazyListState()
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row {
            TextButton(onClick = back) { Text("Πίσω") }
            Text("Οικονομικά", style = MaterialTheme.typography.headlineMedium)
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val sections = listOf(
                "Μετρητά",
                "Κατανομή χρημάτων",
                "Μέχρι τον μισθό",
                "Μήνας",
                "Τράπεζες",
                "Αποδείξεις",
                "Συνδρομές",
                "Επενδύσεις",
                "Συμβουλές",
                "Ιστορικό μετρητών",
            )
            sections.forEachIndexed { index, label ->
                OutlinedButton(onClick = {
                    scope.launch { listState.scrollToItem(index) }
                }) { Text(label) }
            }
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            state = listState,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                Text("Νέα κίνηση μετρητών", style = MaterialTheme.typography.headlineSmall)
                OutlinedTextField(
                    amount,
                    { amount = it },
                    label = { Text("Ποσό σε ευρώ") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                )
                OutlinedTextField(description, { description = it }, label = { Text("Περιγραφή") })
                Box {
                    TextButton(onClick = { expanded = true }) { Text(labels[choice]) }
                    DropdownMenu(expanded, { expanded = false }) {
                        labels.forEachIndexed { index, label ->
                            DropdownMenuItem(text = { Text(label) }, onClick = {
                                choice = index
                                expanded =
                                    false
                            })
                        }
                    }
                }
                TextButton(onClick = { editingDate = !editingDate }) { Text("Ημερομηνία: $day") }
                if (editingDate) {
                    OutlinedTextField(day, { day = it }, label = { Text("ΕΕΕΕ-ΜΜ-ΗΗ") })
                }
                Button(enabled = !busy, onClick = {
                    val entry = runCatching {
                        val minor = BankLedger.amountMinor(amount, if (',' in amount) ',' else '.')
                        require(minor > 0)
                        ManualCashEntry(
                            LocalDate.parse(day),
                            description.trim(),
                            if (choice ==
                                0
                            ) {
                                minor
                            } else {
                                -minor
                            },
                            if (choice ==
                                0
                            ) {
                                MovementKind.INCOME
                            } else {
                                MovementKind.EXPENSE
                            },
                            categories[choice],
                        )
                    }.getOrNull()
                    if (entry == null) {
                        message = "Έλεγξε την ημερομηνία, το θετικό ποσό " +
                            "και την περιγραφή."
                    } else {
                        busy = true
                        scope.launch {
                            try {
                                model.saveCash(entry)
                                amount = ""
                                description = ""
                                day = LocalDate.now().toString()
                                editingDate = false
                                message = "Αποθηκεύτηκε."
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                throw e
                            } catch (e: IllegalArgumentException) {
                                message = uiFailure("Η αποθήκευση απέτυχε.", e)
                            } finally {
                                busy = false
                            }
                        }
                    }
                }) { Text("Αποθήκευση") }
                Text(message)
                Text(
                    "Καταχώρισε μόνο πραγματικά έσοδα και έξοδα, όχι αναλήψεις " +
                        "ή καταθέσεις μεταξύ δικών σου λογαριασμών.",
                )
            }
            item { AllocationPanel(model) }
            item { PaydayPanel(model) }
            item { MonthlyOverviewPanel(model) }
            item { BankImportForm(model) }
            item { ReceiptMatchPanel(model) }
            item { SubscriptionPanel(model) }
            item { LightyearPanel(model) }
            item { FinanceAdvisorPanel(model) }
            item {
                Text("Ιστορικό μετρητών", style = MaterialTheme.typography.titleLarge)
                if (rows.isEmpty()) Text("Δεν υπάρχουν κινήσεις.")
                Text(message)
            }
            items(rows, key = { it.id }) { row ->
                Text(
                    row.day + "   " + row.description + "   €" +
                        BigDecimal.valueOf(row.amountMinor, 2).toPlainString(),
                )
                TextButton(onClick = { deleting = row }) { Text("Διαγραφή λανθασμένης κίνησης") }
            }
        }
    }
}
