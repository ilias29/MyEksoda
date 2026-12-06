package io.eksoda.feature.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.eksoda.core.data.repository.ReviewedReceiptInput
import io.eksoda.core.data.repository.ReviewedReceiptResult
import io.eksoda.engine.finance.ReceiptTextParser
import io.eksoda.engine.mydata.PaymentMethod
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.LocalDate

@Composable
internal fun ReviewedReceiptDialog(
    recognized: String,
    save: (suspend (ReviewedReceiptInput) -> ReviewedReceiptResult)?,
    onClose: () -> Unit,
    onSaved: (String) -> Unit,
) {
    val suggestion = remember(recognized) {
        ReceiptHeaderParser.suggest(recognized, LocalDate.now())
    }
    var text by remember(recognized) { mutableStateOf(recognized) }
    var merchant by remember(recognized) { mutableStateOf(suggestion.merchant) }
    var vat by remember(recognized) { mutableStateOf(suggestion.vat) }
    var date by remember(recognized) { mutableStateOf(suggestion.date) }
    var number by remember(recognized) { mutableStateOf(suggestion.number) }
    var mark by remember(recognized) { mutableStateOf(suggestion.mark) }
    var payment by remember(recognized) { mutableStateOf(suggestion.payment) }
    var checked by remember(recognized) { mutableStateOf(false) }
    var possible by remember(recognized) { mutableStateOf(false) }
    var distinct by remember(recognized) { mutableStateOf(false) }
    var busy by remember(recognized) { mutableStateOf(false) }
    var error by remember(recognized) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val parsed = remember(text) { ReceiptTextParser.parse(text) }
    fun reset() {
        checked = false
        possible = false
        distinct = false
        error = false
    }
    AlertDialog(
        onDismissRequest = { if (!busy) onClose() },
        title = { Text("Έλεγχος απόδειξης OCR") },
        text = {
            ReviewedReceiptContent(
                text = text,
                merchant = merchant,
                vat = vat,
                date = date,
                number = number,
                mark = mark,
                payment = payment,
                checked = checked,
                possible = possible,
                distinct = distinct,
                error = error,
                busy = busy,
                onText = {
                    text = it
                    reset()
                },
                onMerchant = {
                    merchant = it
                    reset()
                },
                onVat = {
                    vat = it
                    reset()
                },
                onDate = {
                    date = it
                    reset()
                },
                onNumber = {
                    number = it
                    reset()
                },
                onMark = {
                    mark = it
                    reset()
                },
                onPayment = {
                    payment = when (payment) {
                        PaymentMethod.UNKNOWN -> PaymentMethod.CASH
                        PaymentMethod.CASH -> PaymentMethod.CARD
                        else -> PaymentMethod.UNKNOWN
                    }
                    reset()
                },
                onChecked = { checked = it },
                onDistinct = { distinct = it },
            )
        },
        confirmButton = {
            ReviewedReceiptConfirmButton(
                save = save,
                enabled = !busy && checked && parsed.reconciles && (!possible || distinct),
                text = text,
                merchant = merchant,
                vat = vat,
                date = date,
                number = number,
                mark = mark,
                payment = payment,
                distinct = distinct,
                scope = scope,
                onBusy = { busy = it },
                onError = { error = it },
                onPossibleDuplicate = { possible = true },
                onSaved = onSaved,
            )
        },
        dismissButton = {
            TextButton(enabled = !busy, onClick = onClose) {
                Text(stringResource(R.string.scan_close))
            }
        },
    )
}

@Composable
private fun ReviewedReceiptContent(
    text: String,
    merchant: String,
    vat: String,
    date: String,
    number: String,
    mark: String,
    payment: PaymentMethod,
    checked: Boolean,
    possible: Boolean,
    distinct: Boolean,
    error: Boolean,
    busy: Boolean,
    onText: (String) -> Unit,
    onMerchant: (String) -> Unit,
    onVat: (String) -> Unit,
    onDate: (String) -> Unit,
    onNumber: (String) -> Unit,
    onMark: (String) -> Unit,
    onPayment: () -> Unit,
    onChecked: (Boolean) -> Unit,
    onDistinct: (Boolean) -> Unit,
) {
    val method = when (payment) {
        PaymentMethod.CASH -> "Μετρητά"
        PaymentMethod.CARD -> "Κάρτα"
        else -> "Άγνωστος"
    }
    Column(
        Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            "Τα στοιχεία που διαβάστηκαν συμπληρώθηκαν αυτόματα. Έλεγξε κάθε γραμμή, " +
                "διόρθωσε όσα λείπουν και μη συμπεριλάβεις στοιχεία κάρτας " +
                "ή προσωπικά στοιχεία.",
        )
        ReviewedTextField(text, busy, onText, 5, "Κείμενο")
        ReceiptTextReview(text)
        ReviewedTextField(merchant, busy, onMerchant, label = "Επωνυμία καταστήματος")
        ReviewedTextField(vat, busy, onVat, label = "ΑΦΜ καταστήματος (9 ψηφία)")
        ReviewedTextField(date, busy, onDate, label = "Ημερομηνία ΕΕΕΕ-ΜΜ-ΗΗ")
        ReviewedTextField(number, busy, onNumber, label = "Σειρά και αριθμός απόδειξης")
        ReviewedTextField(mark, busy, onMark, label = "MARK (αν αναγράφεται)")
        TextButton(enabled = !busy, onClick = onPayment) {
            Text("Τρόπος πληρωμής: $method · αλλαγή")
        }
        Text("Επιβεβαιώνω ότι όλα τα είδη και τα ποσά συμφωνούν με τη φωτογραφία.")
        Checkbox(checked, onChecked, enabled = !busy)
        if (possible) {
            Text(
                "Υπάρχει απόδειξη του ίδιου καταστήματος με ίδια ημερομηνία και ποσό. " +
                    "Συνέχισε μόνο αν είναι διαφορετική αγορά.",
            )
            Checkbox(distinct, onDistinct, enabled = !busy)
            Text("Επιβεβαιώνω ότι είναι διαφορετική απόδειξη.")
        }
        if (error) {
            Text(
                "Δεν αποθηκεύτηκε. Έλεγξε ΑΦΜ, ημερομηνία, αριθμό και ποσά ή πιθανή " +
                    "σύγκρουση MARK.",
            )
        }
        Text(
            "Δεν δημιουργείται τραπεζική ή ταμειακή κίνηση. Η αντιστοίχιση πληρωμής " +
                "θα γίνει χωριστά.",
        )
    }
}

@Composable
private fun ReviewedTextField(
    value: String,
    busy: Boolean,
    onValueChange: (String) -> Unit,
    maxLines: Int = 1,
    label: String,
) {
    OutlinedTextField(
        value,
        onValueChange,
        enabled = !busy,
        maxLines = maxLines,
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = maxLines == 1,
    )
}

@Composable
private fun ReviewedReceiptConfirmButton(
    save: (suspend (ReviewedReceiptInput) -> ReviewedReceiptResult)?,
    enabled: Boolean,
    text: String,
    merchant: String,
    vat: String,
    date: String,
    number: String,
    mark: String,
    payment: PaymentMethod,
    distinct: Boolean,
    scope: kotlinx.coroutines.CoroutineScope,
    onBusy: (Boolean) -> Unit,
    onError: (Boolean) -> Unit,
    onPossibleDuplicate: () -> Unit,
    onSaved: (String) -> Unit,
) {
    if (save == null) return
    Button(
        enabled = enabled,
        onClick = {
            val day = runCatching { LocalDate.parse(date) }.getOrNull()
            if (day == null) {
                onError(true)
                return@Button
            }
            val input = ReviewedReceiptInput(
                text,
                merchant,
                vat,
                day,
                number,
                mark,
                payment,
                distinct,
            )
            onBusy(true)
            onError(false)
            scope.launch {
                val result = runCatching { save(input) }
                    .also {
                        it.exceptionOrNull()?.let { exception ->
                            if (exception is CancellationException) throw exception
                        }
                    }
                result.onSuccess { saved ->
                    when (saved) {
                        is ReviewedReceiptResult.Saved -> onSaved(saved.id)
                        ReviewedReceiptResult.PossibleDuplicate -> onPossibleDuplicate()
                    }
                }.onFailure { onError(true) }
                onBusy(false)
            }
        },
    ) { Text("Αποθήκευση απόδειξης") }
}
