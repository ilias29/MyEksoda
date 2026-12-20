package io.eksoda.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.eksoda.core.database.entity.BankRow
import io.eksoda.engine.finance.BankCsv
import io.eksoda.engine.finance.BankImportPreview
import io.eksoda.engine.finance.BankStatement
import io.eksoda.engine.finance.BankWorkbook
import io.eksoda.engine.finance.CsvMapping
import io.eksoda.feature.scan.BankPdf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val BANK_IMPORT_MAX_BYTES = 4_000_000
private const val BANK_MAPPING_COLUMN_COUNT = 4
private const val BANK_AMOUNT_COLUMN_INDEX = 2
private const val BANK_REFERENCE_COLUMN_INDEX = 3

private data class BankOptions(
    val manual: Boolean = false,
    val columns: String = "1,2,3,4",
    val delimiter: String = ";",
    val decimal: String = ",",
    val pattern: String = "dd/MM/uuuu",
) {
    fun mapping(): CsvMapping? {
        if (!manual) return null
        val indices = columns.split(',').map { it.trim().toInt() - 1 }
        require(indices.size == BANK_MAPPING_COLUMN_COUNT && indices.all { it >= 0 })
        require(indices.distinct().size == BANK_MAPPING_COLUMN_COUNT)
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
}

internal fun pdfPreview(rows: List<List<String>>, account: String): BankImportPreview {
    val mapping = CsvMapping(
        date = 0,
        description = 1,
        amount = BANK_AMOUNT_COLUMN_INDEX,
        sourceId = BANK_REFERENCE_COLUMN_INDEX,
        decimalSeparator = '.',
        datePattern = "uuuu-MM-dd",
        hasHeader = false,
    )
    return BankCsv.previewRows(rows, account, mapping)
}

private fun previewDocument(
    context: Context,
    uri: Uri,
    account: String,
    settings: BankOptions,
): BankImportPreview {
    val data = requireNotNull(context.contentResolver.openInputStream(uri)).use {
        BankWorkbook.readLimited(it, BANK_IMPORT_MAX_BYTES)
    }
    return if (BankPdf.matches(data)) {
        pdfPreview(BankPdf.rows(context, data), account)
    } else {
        BankStatement.preview(data, account, settings.mapping())
    }
}

@Composable
internal fun BankImportForm(model: AppViewModel) {
    var account by remember { mutableStateOf("") }
    var options by remember { mutableStateOf(BankOptions()) }
    var review by remember { mutableStateOf(BankReview()) }
    var busy by remember { mutableStateOf(false) }
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val selected = account.trim()
    val enabled = !busy && selected.isNotBlank()
    fun prepare(load: (BankOptions) -> BankImportPreview) {
        busy = true
        review = BankReview("Έλεγχος κινήσεων…")
        val settings = options
        scope.launch {
            try {
                review = withContext(model.ioDispatcher) {
                    val result = load(settings)
                    bankReview(result, model.bankHistory(selected).first())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: BankPdf.Unreadable) {
                review = BankReview(
                    "Το PDF δεν επαληθεύτηκε. Διάλεξε πλήρες ψηφιακό αντίγραφο Πειραιώς " +
                        "σε ευρώ, χωρίς κωδικό ή σάρωση, έως 100 σελίδες. Δοκίμασε και Excel.",
                )
            } catch (_: Exception) {
                review = BankReview(
                    "Αδυναμία ανάγνωσης. Έλεγξε το αρχείο ή επίλεξε χειροκίνητες ρυθμίσεις.",
                )
            } finally {
                busy = false
            }
        }
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && enabled) {
            prepare { previewDocument(context, uri, selected, it) }
        }
    }
    Text("Τραπεζικές κινήσεις σε ευρώ")
    val accounts by model.bankAccounts.collectAsStateWithLifecycle(initialValue = emptyList())
    BankAccount(accounts, account, !busy) {
        account = it
        review = BankReview()
    }
    Text("PDF Πειραιώς με κείμενο · έλεγξε λογαριασμό, ημερομηνίες και ποσά πριν την αποθήκευση.")
    Text("CSV UTF-8 ή Excel ενός φύλλου, με επικεφαλίδες και τιμές χωρίς τύπους.")
    BankSettings(options, !busy) {
        options = it
        review = BankReview()
    }
    Button(enabled = enabled, onClick = {
        picker.launch(arrayOf("*/*"))
    }) { Text("Επιλογή PDF, CSV ή Excel") }
    PastedBankCsv(
        enabled = enabled,
        onChange = { review = BankReview() },
        onPreview = { pasted ->
            prepare { BankStatement.previewCsv(pasted, selected, it.mapping()) }
        },
    )
    Text(review.message)
    if (review.rows.isNotEmpty()) {
        PreviewRows(review.rows, !busy) {
            val rows = review.rows
            busy = true
            scope.launch {
                try {
                    val count = model.saveBank(rows)
                    val skipped = rows.size - count
                    review = BankReview("Αποθηκεύτηκαν · $count   Ήδη καταχωρισμένες · $skipped")
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    review = BankReview("Η εισαγωγή απέτυχε. Έλεγξε για αντικρουόμενους κωδικούς.")
                } finally {
                    busy = false
                }
            }
        }
    }
    key(selected) {
        val history by remember(selected, model) { model.bankHistory(selected) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        if (history.isNotEmpty()) BankHistory(history, model)
    }
}

@Composable
private fun BankAccount(
    accounts: List<String>,
    account: String,
    enabled: Boolean,
    onChange: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    if (accounts.isNotEmpty()) {
        Box {
            TextButton(enabled = enabled, onClick = { expanded = true }) {
                Text("Αποθηκευμένοι λογαριασμοί")
            }
            DropdownMenu(expanded, { expanded = false }) {
                accounts.forEach { name ->
                    DropdownMenuItem(text = { Text(name) }, onClick = {
                        onChange(name)
                        expanded = false
                    })
                }
            }
        }
    }
    OutlinedTextField(
        account,
        onChange,
        enabled = enabled,
        label = { Text("Όνομα λογαριασμού") },
    )
}

@Composable
private fun BankSettings(value: BankOptions, enabled: Boolean, change: (BankOptions) -> Unit) {
    TextButton(enabled = enabled, onClick = { change(value.copy(manual = !value.manual)) }) {
        Text(if (value.manual) "Αυτόματη αναγνώριση" else "Ρυθμίσεις CSV και Excel")
    }
    if (!value.manual) {
        Text("Αυτόματη αναγνώριση στηλών · ημέρα/μήνας/έτος ή έτος-μήνας-ημέρα")
        return
    }
    Text("Θέσεις στηλών με αρίθμηση από το 1")
    OutlinedTextField(
        value.columns,
        { change(value.copy(columns = it)) },
        enabled = enabled,
        label = { Text("Ημερομηνία, περιγραφή, ποσό, κωδικός") },
    )
    OutlinedTextField(
        value.delimiter,
        { change(value.copy(delimiter = it)) },
        enabled = enabled,
        label = { Text("Διαχωριστικό στηλών") },
    )
    OutlinedTextField(
        value.decimal,
        { change(value.copy(decimal = it)) },
        enabled = enabled,
        label = { Text("Δεκαδικό σύμβολο") },
    )
    OutlinedTextField(
        value.pattern,
        { change(value.copy(pattern = it)) },
        enabled = enabled,
        label = { Text("Μορφή ημερομηνίας") },
    )
}

@Composable
private fun PreviewRows(rows: List<BankRow>, enabled: Boolean, onSave: () -> Unit) {
    var start by remember(rows) { mutableIntStateOf(0) }
    val end = minOf(start + 10, rows.size)
    Text("Προεπισκόπηση · ${start + 1}–$end από ${rows.size}")
    rows.subList(start, end).forEach {
        Text(it.day + "   " + it.description + "   " + euro(it.amount))
    }
    if (start > 0) TextButton(onClick = { start -= 10 }) { Text("Προηγούμενες") }
    if (end < rows.size) TextButton(onClick = { start = end }) { Text("Επόμενες") }
    Button(enabled = enabled, onClick = onSave) { Text("Αποθήκευση όλων (${rows.size})") }
}

@Composable
private fun PastedBankCsv(enabled: Boolean, onChange: () -> Unit, onPreview: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var pasted by remember { mutableStateOf("") }
    TextButton(onClick = { expanded = !expanded }) { Text("Επικόλληση CSV") }
    if (expanded) {
        Text("Επικόλλησε CSV με επικεφαλίδες.")
        OutlinedTextField(
            pasted,
            {
                pasted = it
                onChange()
            },
            enabled = enabled,
            label = { Text("Κείμενο CSV") },
        )
        Button(
            enabled = enabled && pasted.isNotBlank() && pasted.length <= BANK_IMPORT_MAX_BYTES,
            onClick = { onPreview(pasted) },
        ) { Text("Έλεγχος πριν την εισαγωγή") }
    }
}
