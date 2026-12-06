package io.eksoda.ui

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.eksoda.core.database.entity.BankRow
import io.eksoda.engine.finance.BankCsv
import io.eksoda.engine.finance.BankWorkbook
import io.eksoda.engine.finance.CsvMapping
import io.eksoda.engine.finance.LegacyBankWorkbook
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal

private const val ZIP_SIGNATURE_FIRST: Byte = 80
private const val ZIP_SIGNATURE_SECOND: Byte = 75
private const val BANK_IMPORT_MAX_BYTES = 4_000_000
private const val ZIP_SIGNATURE_LENGTH = 4
private const val BANK_MAPPING_COLUMN_COUNT = 4
private const val BANK_AMOUNT_COLUMN_INDEX = 2
private const val BANK_REFERENCE_COLUMN_INDEX = 3

@Composable
internal fun BankImportForm(model: AppViewModel) {
    var account by remember { mutableStateOf("") }
    var columns by remember { mutableStateOf("1,2,3,4") }
    var delimiter by remember { mutableStateOf(";") }
    var decimal by remember { mutableStateOf(",") }
    var pattern by remember { mutableStateOf("dd/MM/uuuu") }
    var preview by remember { mutableStateOf(emptyList<BankRow>()) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    val history by remember(account, model) { model.bankHistory(account.trim()) }
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            busy = true
            preview = emptyList()
            scope.launch {
                try {
                    val mapping = bankMapping(columns, delimiter, decimal, pattern)
                    val result = readBankPreview(resolver, uri, model, mapping, account.trim())
                    val problem = result.problems.firstOrNull()
                    if (problem != null) {
                        message = "Έλεγξε την εγγραφή " + problem.line
                    } else if (result.movements.any { it.sourceId == null }) {
                        message = "Απαιτείται αναγνωριστικό τράπεζας " +
                            "σε κάθε εγγραφή."
                    } else {
                        preview = result.movements.map {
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
                        message = "Εγγραφές για έλεγχο   " + preview.size
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    message = uiFailure(
                        "Έλεγξε τη μορφή CSV/XLS/XLSX, τις στήλες και το μέγεθος του αρχείου.",
                        e,
                    )
                } finally {
                    busy = false
                }
            }
        }
    }
    Text("Τραπεζικές κινήσεις σε ευρώ")
    val accounts by model.bankAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
    var showAccounts by remember { mutableStateOf(false) }
    if (accounts.isNotEmpty()) {
        androidx.compose.foundation.layout.Box {
            androidx.compose.material3.TextButton(enabled = !busy, onClick = {
                showAccounts = true
            }) {
                Text("Αποθηκευμένοι λογαριασμοί")
            }
            androidx.compose.material3.DropdownMenu(showAccounts, { showAccounts = false }) {
                accounts.forEach { name ->
                    androidx.compose.material3.DropdownMenuItem(text = { Text(name) }, onClick = {
                        account = name
                        preview = emptyList()
                        message = ""
                        showAccounts = false
                    })
                }
            }
        }
    }
    OutlinedTextField(account, {
        account = it
        preview = emptyList()
    }, enabled = !busy, label = { Text("Όνομα λογαριασμού") })
    Text(
        "CSV UTF-8 ή Excel (XLS/XLSX) ενός φύλλου, με επικεφαλίδες " +
            "και τιμές χωρίς τύπους. Δώσε τις θέσεις των στηλών ξεκινώντας από το 1.",
    )
    OutlinedTextField(
        columns,
        {
            columns = it
            preview = emptyList()
        },
        enabled = !busy,
        label = { Text("Ημερομηνία, περιγραφή, ποσό, κωδικός") },
    )
    OutlinedTextField(delimiter, {
        delimiter = it
        preview = emptyList()
    }, enabled = !busy, label = { Text("Διαχωριστικό στηλών") })
    OutlinedTextField(decimal, {
        decimal = it
        preview = emptyList()
    }, enabled = !busy, label = { Text("Δεκαδικό σύμβολο") })
    OutlinedTextField(pattern, {
        pattern = it
        preview = emptyList()
    }, enabled = !busy, label = { Text("Μορφή ημερομηνίας") })
    Button(enabled = !busy && account.isNotBlank(), onClick = {
        picker.launch(arrayOf("*/*"))
    }) { Text("Επιλογή CSV ή Excel") }
    PastedBankCsv(
        enabled = !busy && account.isNotBlank(),
        onPreview = { pasted ->
            preview = emptyList()
            val result = runCatching {
                val mapping = bankMapping(columns, delimiter, decimal, pattern)
                BankCsv.preview(pasted, account.trim(), mapping)
            }.getOrNull()
            if (result == null || result.problems.isNotEmpty()) {
                message = "Έλεγξε το κείμενο και τη μορφή στηλών."
            } else if (result.movements.any { it.sourceId == null }) {
                message = "Απαιτείται αναγνωριστικό τράπεζας σε κάθε εγγραφή."
            } else {
                preview = result.movements.map {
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
                message = "Εγγραφές για έλεγχο   " + preview.size
            }
        },
    )
    Text(message)
    preview.take(10).forEach {
        Text(it.day + "   " + it.description + "   " + BigDecimal.valueOf(it.amount, 2) + " €")
    }
    if (preview.isNotEmpty()) {
        Button(enabled = !busy, onClick = {
            busy = true
            scope.launch {
                try {
                    val count = model.saveBank(preview)
                    message =
                        "Νέες κινήσεις   " + count + "   Ήδη καταχωρισμένες   " +
                        (preview.size - count)
                    preview = emptyList()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IllegalArgumentException) {
                    message =
                        uiFailure("Η εισαγωγή ακυρώθηκε. Έλεγξε για αντικρουόμενους κωδικούς.", e)
                } finally {
                    busy = false
                }
            }
        }) { Text("Αποθήκευση όλων (" + preview.size + ")") }
    }
    if (history.isNotEmpty()) BankHistory(history, model)
}

private suspend fun readBankPreview(
    resolver: ContentResolver,
    uri: Uri,
    model: AppViewModel,
    mapping: CsvMapping,
    account: String,
) = withContext(model.ioDispatcher) {
    val data = requireNotNull(resolver.openInputStream(uri)).use {
        BankWorkbook.readLimited(it, BANK_IMPORT_MAX_BYTES)
    }
    if (data.size >= ZIP_SIGNATURE_LENGTH &&
        data[0] == ZIP_SIGNATURE_FIRST && data[1] == ZIP_SIGNATURE_SECOND
    ) {
        val rows = BankWorkbook.rows(
            data,
            mapping.date,
            mapping.amount,
            mapping.decimalSeparator,
            mapping.datePattern,
        )
        BankCsv.previewRows(rows, account, mapping)
    } else if (LegacyBankWorkbook.matches(data)) {
        val rows = LegacyBankWorkbook.rows(
            data,
            mapping.date,
            mapping.amount,
            mapping.decimalSeparator,
            mapping.datePattern,
        )
        BankCsv.previewRows(rows, account, mapping)
    } else {
        val csv = Charsets.UTF_8.newDecoder().decode(
            java.nio.ByteBuffer.wrap(data),
        ).toString()
        BankCsv.preview(csv, account, mapping)
    }
}

private fun bankMapping(
    columns: String,
    delimiter: String,
    decimal: String,
    pattern: String,
): CsvMapping {
    val indices = columns.split(',').map { it.trim().toInt() - 1 }
    require(
        indices.size == BANK_MAPPING_COLUMN_COUNT &&
            indices.distinct().size == BANK_MAPPING_COLUMN_COUNT && indices.all {
                it >= 0
            },
    )
    return CsvMapping(
        indices[0],
        indices[1],
        indices[BANK_AMOUNT_COLUMN_INDEX],
        indices[BANK_REFERENCE_COLUMN_INDEX],
        delimiter.single(),
        decimal.single(),
        pattern,
    )
}

@Composable
private fun PastedBankCsv(enabled: Boolean, onPreview: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    androidx.compose.material3.TextButton(onClick = { expanded = !expanded }) {
        Text("Επικόλληση CSV")
    }
    if (expanded) {
        Text("Επικόλλησε CSV με επικεφαλίδες και τις ίδιες ρυθμίσεις στηλών.")
        OutlinedTextField(
            pasted,
            { pasted = it },
            enabled = enabled,
            label = { Text("Κείμενο CSV") },
        )
        Button(
            enabled = enabled && pasted.isNotBlank() && pasted.length <= BANK_IMPORT_MAX_BYTES,
            onClick = { onPreview(pasted) },
        ) { Text("Έλεγχος πριν την εισαγωγή") }
    }
}
