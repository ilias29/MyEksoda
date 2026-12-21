package io.eksoda.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.eksoda.core.database.entity.BudgetAccountRow
import io.eksoda.core.database.entity.EnvelopeRow
import io.eksoda.core.database.entity.ObligationRow
import io.eksoda.core.database.entity.PayrollBudgetRow
import io.eksoda.engine.finance.BankLedger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.util.UUID

private enum class AllocationKind(val label: String) {
    ACCOUNT("Λογαριασμός"),
    ENVELOPE("Κουμπαράς"),
    INSTALLMENT("Δόση"),
    SUBSCRIPTION("Συνδρομή"),
    TRANSFER("Μεταφορά"),
    PAYROLL("Μισθοδοσία"),
}

private data class AllocationForm(
    val kind: AllocationKind,
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val account: String = "",
    val destination: String = "",
    val amount: String = "",
    val goal: String = "",
    val date: String = LocalDate.now().toString(),
    val existing: Boolean = false,
    val billingDay: Int? = null,
    val extraIncome: String = "",
    val possibleIncrease: String = "",
    val firstSavings: String = "",
    val dailyLimit: String = "",
)

private fun euros(minor: Long): String = BigDecimal.valueOf(minor, 2).toPlainString()

private fun minor(value: String): Long = BankLedger.amountMinor(
    value,
    if (',' in
        value
    ) {
        ','
    } else {
        '.'
    },
)

@Composable
internal fun AllocationPanel(model: AppViewModel) {
    val today = LocalDate.now()
    val stream = remember(model, today) { model.allocationData(today) }
    val result by stream.collectAsStateWithLifecycle(initialValue = null)
    val state = result?.getOrNull()
    val bankAccounts by model.bankAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf<AllocationForm?>(null) }
    var confirmation by remember { mutableStateOf<Pair<String, suspend () -> Unit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }

    fun perform(action: suspend () -> Unit) {
        busy = true
        scope.launch {
            try {
                action()
                form = null
                confirmation = null
                message = "Αποθηκεύτηκε."
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                message = "Η αλλαγή απέτυχε. Έλεγξε τα στοιχεία ή τις συνδεδεμένες εγγραφές."
            } finally {
                busy = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Κατανομή χρημάτων", style = MaterialTheme.typography.headlineSmall)
        if (state == null) {
            Text(if (result == null) "Φόρτωση…" else "Αδυναμία υπολογισμού.")
        } else {
            AllocationSummary(state, today)
            AllocationKind.entries.forEach { kind ->
                TextButton(
                    enabled = !busy && (
                        kind == AllocationKind.ACCOUNT ||
                            kind == AllocationKind.PAYROLL || state.accounts.isNotEmpty()
                        ),
                    onClick = {
                        form = if (kind == AllocationKind.PAYROLL) {
                            AllocationForm(
                                kind,
                                amount = state.payroll?.let { euros(it.expectedMinor) }.orEmpty(),
                                date = state.payroll?.payday ?: today.plusMonths(1).toString(),
                                extraIncome = state.payroll?.let {
                                    euros(it.extraExpectedMinor)
                                }.orEmpty(),
                                possibleIncrease = state.payroll?.let {
                                    euros(it.possibleIncreaseMinor)
                                }.orEmpty(),
                                firstSavings = state.payroll?.initialSavingsMinor?.let(
                                    ::euros,
                                ).orEmpty(),
                                dailyLimit = state.payroll?.let {
                                    euros(it.dailyLimitMinor)
                                }.orEmpty(),
                            )
                        } else {
                            AllocationForm(
                                kind,
                                account = state.accounts.firstOrNull()?.name.orEmpty(),
                            )
                        }
                    },
                ) {
                    Text(
                        if (kind ==
                            AllocationKind.PAYROLL
                        ) {
                            "Ορισμός μισθοδοσίας"
                        } else {
                            "+ " + kind.label
                        },
                    )
                }
            }
            if (state.payroll != null) {
                TextButton(enabled = !busy, onClick = {
                    confirmation = "Διαγραφή πλάνου μισθοδοσίας; Δεν διαγράφονται έσοδα." to
                        { model.removePayrollBudget() }
                }) { Text("Διαγραφή πλάνου μισθοδοσίας") }
            }
            AccountAllocationRows(state, !busy, { form = it }) { name ->
                confirmation = "Αφαίρεση λογαριασμού από το πλάνο; Οι κινήσεις του διατηρούνται." to
                    { model.removeBudgetAccount(name) }
            }
            EnvelopeAllocationRows(state, !busy, { form = it }) { row ->
                confirmation = "Διαγραφή κουμπαρά; Η δέσμευση του ποσού θα αφαιρεθεί." to
                    { model.removeEnvelope(row.id) }
            }
            ObligationAllocationRows(state, !busy, { form = it }, { row ->
                confirmation = "Διαγραφή υποχρέωσης; Οι πραγματικές κινήσεις διατηρούνται." to
                    { model.removeBudgetObligation(row.id) }
            }, { row ->
                confirmation = "Έχει καταχωριστεί η πληρωμή; Δεν θα δημιουργηθεί νέο έξοδο." to
                    { model.finishObligation(row) }
            })
            form?.let { current ->
                AllocationEditor(
                    current,
                    state.accounts.map { it.name },
                    (bankAccounts + "cash").distinct().filter { candidate ->
                        state.accounts.none { it.name == candidate }
                    },
                    busy,
                    message,
                    { form = it },
                    { form = null },
                    { perform { model.applyAllocation(current) } },
                )
            }
        }
        confirmation?.let { (prompt, action) ->
            AlertDialog(
                onDismissRequest = { if (!busy) confirmation = null },
                title = { Text("Επιβεβαίωση") },
                text = { Text(prompt + if (message.isBlank()) "" else "\n$message") },
                confirmButton = {
                    Button(enabled = !busy, onClick = { perform(action) }) { Text("Επιβεβαίωση") }
                },
                dismissButton = {
                    TextButton(enabled = !busy, onClick = {
                        confirmation = null
                    }) { Text("Ακύρωση") }
                },
            )
        }
        Text(message)
    }
}

@Composable
private fun AllocationSummary(state: AllocationState, today: LocalDate) {
    if (state.accounts.isEmpty()) {
        Text("Πρόσθεσε πρώτα λογαριασμούς με αρχικό υπόλοιπο.")
        return
    }
    Text("Διαθέσιμο μετά τις δεσμεύσεις: " + euros(state.available(today)) + " €")
    state.daily(today)?.let { Text("Ανά ημέρα μέχρι τον μισθό: " + euros(it) + " €") }
    state.payroll?.let {
        Text("Προβλεπόμενος μισθός: " + euros(it.expectedMinor) + " € · " + it.payday)
    }
    state.paydayProjection(today)?.let { PaydayProjectionSummary(it) }
    Text("Μόνο λογαριασμοί με αρχικό υπόλοιπο. Οι παλιές λίστες πλάνων δεν προσμετρώνται εδώ.")
    state.balances(today).forEach { row ->
        Text(
            row.name + ": υπόλοιπο " + euros(
                row.balance,
            ) + " €, διαθέσιμο " + euros(row.available) +
                " €",
        )
        if (row.topUp > 0) Text("Χρειάζεται συμπλήρωση: " + euros(row.topUp) + " €")
    }
}

@Composable
private fun AccountAllocationRows(
    state: AllocationState,
    enabled: Boolean,
    edit: (AllocationForm) -> Unit,
    remove: (String) -> Unit,
) {
    state.accounts.forEach { row ->
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = enabled, onClick = {
                edit(
                    AllocationForm(
                        AllocationKind.ACCOUNT,
                        name = row.name,
                        amount = euros(row.openingMinor),
                        date = row.openingDay,
                        existing = true,
                    ),
                )
            }) { Text("Διόρθωση " + row.name) }
            TextButton(enabled = enabled, onClick = { remove(row.name) }) { Text("Αφαίρεση") }
        }
    }
}

@Composable
private fun EnvelopeAllocationRows(
    state: AllocationState,
    enabled: Boolean,
    edit: (AllocationForm) -> Unit,
    remove: (EnvelopeRow) -> Unit,
) {
    state.envelopes.forEach { row ->
        Text(
            row.name + " · " + row.account + " · " + euros(row.reservedMinor) + " / " +
                euros(row.targetMinor) +
                " €",
        )
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = enabled, onClick = {
                edit(
                    AllocationForm(
                        AllocationKind.ENVELOPE,
                        row.id,
                        row.name,
                        row.account,
                        amount = euros(row.reservedMinor),
                        goal = euros(row.targetMinor),
                    ),
                )
            }) { Text("Διόρθωση") }
            TextButton(enabled = enabled, onClick = { remove(row) }) { Text("Διαγραφή") }
        }
    }
}

@Composable
private fun ObligationAllocationRows(
    state: AllocationState,
    enabled: Boolean,
    edit: (AllocationForm) -> Unit,
    remove: (ObligationRow) -> Unit,
    paid: (ObligationRow) -> Unit,
) {
    state.obligations.forEach { row ->
        Text(
            row.name + " · " + row.account + " · " + euros(row.amountMinor) + " € · " + row.due +
                if (row.paid) {
                    " · Πληρώθηκε"
                } else if (row.monthly) {
                    " · Μηνιαία"
                } else {
                    ""
                },
        )
        Row(Modifier.horizontalScroll(rememberScrollState())) {
            TextButton(enabled = enabled, onClick = {
                edit(
                    AllocationForm(
                        if (row.monthly) {
                            AllocationKind.SUBSCRIPTION
                        } else {
                            AllocationKind.INSTALLMENT
                        },
                        row.id,
                        row.name,
                        row.account,
                        amount = euros(row.amountMinor),
                        date = row.due,
                        billingDay = row.billingDay,
                    ),
                )
            }) { Text(if (row.paid) "Επαναφορά / διόρθωση" else "Διόρθωση") }
            TextButton(enabled = enabled && !row.paid, onClick = {
                paid(row)
            }) { Text("Πληρώθηκε") }
            TextButton(enabled = enabled, onClick = { remove(row) }) { Text("Διαγραφή") }
        }
    }
}

@Composable
private fun AllocationEditor(
    form: AllocationForm,
    accounts: List<String>,
    existingAccounts: List<String>,
    busy: Boolean,
    message: String,
    update: (AllocationForm) -> Unit,
    close: () -> Unit,
    save: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(form.kind.label) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val chooseExisting = form.kind == AllocationKind.ACCOUNT && !form.existing
                if (chooseExisting && existingAccounts.isNotEmpty()) {
                    AccountPicker("Υπάρχων λογαριασμός", form.name, existingAccounts) {
                        update(form.copy(name = it))
                    }
                }
                if (form.kind in setOf(
                        AllocationKind.ACCOUNT,
                        AllocationKind.ENVELOPE,
                        AllocationKind.INSTALLMENT,
                        AllocationKind.SUBSCRIPTION,
                    )
                ) {
                    OutlinedTextField(
                        form.name,
                        { update(form.copy(name = it)) },
                        enabled = !busy && !(form.kind == AllocationKind.ACCOUNT && form.existing),
                        label = { Text("Όνομα") },
                        singleLine = true,
                    )
                }
                if (form.kind !in setOf(AllocationKind.ACCOUNT, AllocationKind.PAYROLL)) {
                    AccountPicker("Λογαριασμός", form.account, accounts) {
                        update(form.copy(account = it))
                    }
                }
                if (form.kind == AllocationKind.TRANSFER) {
                    AccountPicker(
                        "Προς",
                        form.destination,
                        accounts.filter {
                            it != form.account
                        },
                    ) {
                        update(form.copy(destination = it))
                    }
                    Text(
                        "Μόνο πραγματική μεταφορά που δεν έχει εισαχθεί. " +
                            "Πιθανές διπλές κινήσεις μπλοκάρονται.",
                    )
                }
                OutlinedTextField(
                    form.amount,
                    { update(form.copy(amount = it)) },
                    label = {
                        Text(
                            if (form.kind ==
                                AllocationKind.ENVELOPE
                            ) {
                                "Δεσμευμένο ποσό €"
                            } else {
                                "Ποσό €"
                            },
                        )
                    },
                    singleLine = true,
                )
                if (form.kind == AllocationKind.ENVELOPE) {
                    OutlinedTextField(form.goal, {
                        update(form.copy(goal = it))
                    }, label = { Text("Στόχος €") })
                    Text("Μην δεσμεύεις εδώ ποσά που έχουν ήδη καταχωριστεί ως υποχρεώσεις.")
                } else {
                    OutlinedTextField(form.date, {
                        update(form.copy(date = it, billingDay = null))
                    }, label = { Text("ΕΕΕΕ-ΜΜ-ΗΗ") })
                }
                if (form.kind == AllocationKind.PAYROLL) PayrollConditions(form, update)
                if (form.kind == AllocationKind.ACCOUNT) {
                    Text(
                        "Ακριβές όνομα όπως στην τράπεζα ή cash για μετρητά. " +
                            "Υπόλοιπο πριν από τις κινήσεις της ημερομηνίας.",
                    )
                }
                Text(message)
            }
        },
        confirmButton = { Button(enabled = !busy, onClick = save) { Text("Αποθήκευση") } },
        dismissButton = { TextButton(enabled = !busy, onClick = close) { Text("Ακύρωση") } },
    )
}

@Composable
private fun AccountPicker(
    label: String,
    selected: String,
    accounts: List<String>,
    pick: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    TextButton(onClick = { open = true }) { Text("$label: " + selected.ifBlank { "Επιλογή" }) }
    DropdownMenu(open, { open = false }) {
        accounts.forEach { account ->
            DropdownMenuItem(
                text = { Text(account) },
                onClick = {
                    open = false
                    pick(account)
                },
            )
        }
    }
}

private suspend fun AppViewModel.applyAllocation(form: AllocationForm) {
    val amount = minor(form.amount)
    when (form.kind) {
        AllocationKind.ACCOUNT -> saveBudgetAccount(
            BudgetAccountRow(form.name.trim(), form.date, amount),
            form.existing,
        )

        AllocationKind.ENVELOPE ->
            saveEnvelope(
                EnvelopeRow(form.id, form.name.trim(), form.account, amount, minor(form.goal)),
            )

        AllocationKind.INSTALLMENT, AllocationKind.SUBSCRIPTION ->
            saveBudgetObligation(
                ObligationRow(
                    form.id,
                    form.name.trim(),
                    form.account,
                    amount,
                    form.date,
                    form.kind == AllocationKind.SUBSCRIPTION,
                    false,
                    form.billingDay ?: LocalDate.parse(form.date).dayOfMonth,
                ),
            )

        AllocationKind.TRANSFER -> recordAllocationTransfer(
            form.account,
            form.destination,
            amount,
            LocalDate.parse(form.date),
        )

        AllocationKind.PAYROLL -> savePayrollBudget(
            PayrollBudgetRow(
                payday = form.date,
                expectedMinor = amount,
                extraExpectedMinor = minorOrZero(form.extraIncome),
                possibleIncreaseMinor = minorOrZero(form.possibleIncrease),
                initialSavingsMinor = form.firstSavings.takeIf { it.isNotBlank() }?.let(::minor),
                dailyLimitMinor = minorOrZero(form.dailyLimit),
            ),
        )
    }
}

private fun minorOrZero(value: String): Long = if (value.isBlank()) 0L else minor(value)

@Composable
private fun PayrollConditions(form: AllocationForm, update: (AllocationForm) -> Unit) {
    Text("Το παραπάνω ποσό είναι ο βασικός καθαρός μισθός. Τα υπόλοιπα είναι προβλέψεις.")
    OutlinedTextField(
        form.extraIncome,
        { update(form.copy(extraIncome = it)) },
        label = { Text("Επιπλέον αναμενόμενα καθαρά έσοδα €") },
        singleLine = true,
    )
    OutlinedTextField(
        form.possibleIncrease,
        { update(form.copy(possibleIncrease = it)) },
        label = { Text("Πιθανή πρόσθετη αύξηση €") },
        singleLine = true,
    )
    OutlinedTextField(
        form.firstSavings,
        { update(form.copy(firstSavings = it)) },
        label = { Text("Αρχική αποταμίευση €") },
        singleLine = true,
    )
    Text("Κενό: όλο το υπόλοιπο στόχου. 0: μόνο στο τέλος, αν περισσέψουν.")
    OutlinedTextField(
        form.dailyLimit,
        { update(form.copy(dailyLimit = it)) },
        label = { Text("Προβλεπόμενα καθημερινά έξοδα €") },
        singleLine = true,
    )
}

@Composable
private fun PaydayProjectionSummary(projection: PaydayProjection) {
    Text("Πρόβλεψη μέχρι " + projection.nextPayday, style = MaterialTheme.typography.titleMedium)
    Text("Υπόλοιπο πριν τον μισθό: " + euros(projection.carryover) + " €")
    Text("Αρχική αποταμίευση: " + euros(projection.firstSavings) + " €")
    Text("Επόμενες υποχρεώσεις: " + euros(projection.nextObligations) + " €")
    Text("Καθημερινά έξοδα: " + euros(projection.nextDailyCosts) + " €")
    Text("Μόνο βασικός μισθός: " + euros(projection.baseRemainder) + " €")
    Text("Με πρόσθετα αναμενόμενα έσοδα: " + euros(projection.expectedRemainder) + " €")
    Text("Με πιθανή αύξηση: " + euros(projection.optimisticRemainder) + " €")
    Text("Υπόλοιπο στόχου για αργότερα: " + euros(projection.remainingGoal) + " €")
    Text("Αν συμπληρωθεί ο στόχος: " + euros(projection.afterGoal) + " €")
    Text("Εκτίμηση, όχι διαθέσιμα χρήματα. Δεν περιλαμβάνει μη καταχωρισμένα έξοδα.")
}
