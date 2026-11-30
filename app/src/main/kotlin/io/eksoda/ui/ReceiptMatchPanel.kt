package io.eksoda.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.eksoda.core.database.dao.ReceiptBankMatch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.YearMonth

@Composable
internal fun ReceiptMatchPanel(model: AppViewModel) {
    val current = YearMonth.now()
    var month by remember { mutableStateOf(current) }
    val stream = remember(model, month) { model.receiptMatches(month) }
    key(month) {
        val state by stream.collectAsStateWithLifecycle(initialValue = null)
        val scope = rememberCoroutineScope()
        var pending by remember { mutableStateOf<Pair<ReceiptBankMatch, Boolean>?>(null) }
        var busy by remember { mutableStateOf(false) }
        var message by remember { mutableStateOf("") }
        var page by remember { mutableIntStateOf(0) }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Αντιστοίχιση αποδείξεων", style = MaterialTheme.typography.headlineSmall)
            Row {
                TextButton(enabled = !busy, onClick = {
                    month = month.minusMonths(1)
                }) { Text("‹") }
                Text(month.toString())
                TextButton(enabled = !busy && month < current, onClick = {
                    month =
                        month.plusMonths(1)
                }) { Text("›") }
            }
            Text(
                "Ίδιο ποσό, ημερομηνία πληρωμής έως 3 ημέρες μετά. Έλεγξε τον έμπορο και την κίνηση πριν συνδέσεις.",
            )
            val result = state
            val data = result?.getOrNull()
            when {
                result == null -> Text("Φόρτωση…")

                data == null -> Text("Αδυναμία φόρτωσης.")

                else -> {
                    val (candidates, links) = data
                    val rows = links.map { it to true } + candidates.map { it to false }
                    Text("Συνδεδεμένες: ${links.size} · Πιθανές αντιστοιχίσεις: ${candidates.size}")
                    if (rows.isEmpty()) {
                        Text(
                            "Δεν υπάρχουν συνδέσεις ή προτάσεις για αυτόν τον μήνα.",
                        )
                    }
                    val start = page.coerceAtMost((rows.size - 1).coerceAtLeast(0) / 10) * 10
                    rows.drop(start).take(10).forEach { (match, linked) ->
                        Text(
                            match.merchant + " · " + match.receiptDay + " · " +
                                BigDecimal.valueOf(match.amountMinor, 2).toPlainString() + " €",
                        )
                        Text(match.account + " · " + match.bankDay + " · " + match.description)
                        TextButton(enabled = !busy, onClick = { pending = match to linked }) {
                            Text(if (linked) "Αποσύνδεση" else "Επιβεβαίωση σύνδεσης")
                        }
                    }
                    Row {
                        if (start >
                            0
                        ) {
                            TextButton(onClick = {
                                page = start / 10 - 1
                            }) { Text("Προηγούμενες") }
                        }
                        if (start + 10 <
                            rows.size
                        ) {
                            TextButton(onClick = { page = start / 10 + 1 }) { Text("Επόμενες") }
                        }
                    }
                }
            }
            Text(message)
        }
        pending?.let { pendingMatch ->
            ReceiptMatchDialog(
                pending = pendingMatch,
                busy = busy,
                onDismiss = { if (!busy) pending = null },
                onConfirm = {
                    busy = true
                    launchReceiptMatchAction(
                        scope = scope,
                        model = model,
                        match = pendingMatch.first,
                        linked = pendingMatch.second,
                        callbacks = ReceiptMatchActionCallbacks(
                            onMessage = { message = it },
                            onComplete = { pending = null },
                            onBusyChanged = { busy = it },
                        ),
                    )
                },
                onCancel = { pending = null },
            )
        }
    }
}

@Composable
private fun ReceiptMatchDialog(
    pending: Pair<ReceiptBankMatch, Boolean>,
    busy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val (match, linked) = pending
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (linked) "Αφαίρεση σύνδεσης;" else "Είναι η ίδια αγορά;") },
        text = {
            Text(
                match.merchant + " · " + match.receiptDay + "\n" +
                    match.account + " · " + match.bankDay + " · " + match.description +
                    "\nΗ σύνδεση δεν δημιουργεί νέα οικονομική κίνηση.",
            )
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = onConfirm) { Text("Επιβεβαίωση") }
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onCancel) { Text("Ακύρωση") }
        },
    )
}

private data class ReceiptMatchActionCallbacks(
    val onMessage: (String) -> Unit,
    val onComplete: () -> Unit,
    val onBusyChanged: (Boolean) -> Unit,
)

private fun launchReceiptMatchAction(
    scope: kotlinx.coroutines.CoroutineScope,
    model: AppViewModel,
    match: ReceiptBankMatch,
    linked: Boolean,
    callbacks: ReceiptMatchActionCallbacks,
) {
    scope.launch {
        try {
            if (linked) model.unlinkReceipt(match) else model.linkReceipt(match)
            callbacks.onMessage(if (linked) "Αποσυνδέθηκε." else "Συνδέθηκε.")
            callbacks.onComplete()
        } catch (e: CancellationException) {
            throw e
        } catch (e: IllegalArgumentException) {
            callbacks.onMessage(
                uiFailure(
                    "Η αλλαγή απέτυχε. Η κίνηση ίσως έχει αλλάξει ή συνδεθεί αλλού.",
                    e,
                ),
            )
            callbacks.onComplete()
        } finally {
            callbacks.onBusyChanged(false)
        }
    }
}
