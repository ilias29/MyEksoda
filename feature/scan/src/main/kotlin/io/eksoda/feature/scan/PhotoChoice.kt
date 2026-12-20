package io.eksoda.feature.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.eksoda.core.data.repository.QrSummary
import io.eksoda.core.data.repository.ReviewedReceiptResult
import io.eksoda.engine.finance.ReceiptTextParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate

@Composable
internal fun PhotoActions(
    onCapture: (() -> Unit)?,
    onPick: () -> Unit,
    onQr: () -> Unit,
    onAllow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.padding(24.dp).verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            stringResource(R.string.photo_hint),
            color = Color.White,
            textAlign = TextAlign.Center,
        )
        Button(onClick = onCapture ?: onAllow, modifier = Modifier.fillMaxWidth()) {
            val label = if (onCapture == null) R.string.scan_camera_allow else R.string.scan_capture
            Text(stringResource(label))
        }
        Button(onClick = onPick, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.from_gallery))
        }
        Button(onClick = onQr, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.qr_scan))
        }
    }
}

@Composable
internal fun PhotoChoice(
    state: ScanUiState,
    photo: ReceiptPhoto,
    onEvent: (ScanEvent) -> Unit,
    save: (suspend (QrSummary, String, Boolean) -> ReviewedReceiptResult)?,
    onView: (String) -> Unit,
) {
    val dismiss = { onEvent(ScanEvent.OcrDismissed) }
    val summary = state.summary
    if (summary != null && photo.text != null && save != null) {
        CombinedReview(summary, photo.text, save, dismiss) {
            dismiss()
            onView(it)
        }
        return
    }
    AlertDialog(
        onDismissRequest = { if (!state.readingPhoto) dismiss() },
        title = { Text(stringResource(R.string.choose_receipt)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (state.readingPhoto) {
                    CircularProgressIndicator()
                } else {
                    if (state.summaryFailed) Text(stringResource(R.string.summary_failed))
                    if (photo.canCombine && save != null) {
                        Text(stringResource(R.string.summary_hint))
                        Button(onClick = { onEvent(ScanEvent.CombinePhoto) }) {
                            Text(stringResource(R.string.combine_photo))
                        }
                    }
                    if (photo.text != null) {
                        TextButton(onClick = { onEvent(ScanEvent.UsePhotoText) }) {
                            Text(stringResource(R.string.only_photo))
                        }
                    }
                    TextButton(onClick = { onEvent(ScanEvent.UsePhotoCode) }) {
                        Text(stringResource(R.string.only_qr))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss, enabled = !state.readingPhoto) {
                Text(stringResource(R.string.scan_cancel))
            }
        },
    )
}

@Composable
private fun CombinedReview(
    summary: QrSummary,
    recognized: String,
    save: suspend (QrSummary, String, Boolean) -> ReviewedReceiptResult,
    close: () -> Unit,
    saved: (String) -> Unit,
) {
    var text by remember(recognized) { mutableStateOf(recognized) }
    var checked by remember { mutableStateOf(false) }
    var possible by remember { mutableStateOf(false) }
    var distinct by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val matches = remember(text, summary) { matchesSummary(summary, text) }
    AlertDialog(
        onDismissRequest = { if (!busy) close() },
        title = { Text(stringResource(R.string.combine_photo)) },
        text = {
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                Text(summary.merchant + " · " + summary.vat)
                Text(summary.date.toString() + " · " + summary.number)
                Text("QR · " + BigDecimal.valueOf(summary.total, 2).toPlainString() + " €")
                OutlinedTextField(
                    value = text,
                    onValueChange = {
                        text = it
                        checked = false
                        possible = false
                        distinct = false
                        error = false
                    },
                    maxLines = 5,
                    enabled = !busy,
                    label = { Text(stringResource(R.string.scan_ocr_title)) },
                )
                ReceiptTextReview(text)
                if (!matches) Text(stringResource(R.string.summary_mismatch))
                Text(stringResource(R.string.confirm_same))
                Checkbox(checked, { checked = it }, enabled = matches && !busy)
                if (possible) {
                    Text(stringResource(R.string.confirm_distinct))
                    Checkbox(distinct, { distinct = it }, enabled = !busy)
                }
                if (error) Text(stringResource(R.string.feedback_failed))
            }
        },
        confirmButton = {
            Button(
                enabled = matches && checked && !busy && (!possible || distinct),
                onClick = {
                    busy = true
                    scope.launch {
                        try {
                            when (val result = save(summary, text, distinct)) {
                                is ReviewedReceiptResult.Saved -> saved(result.id)
                                ReviewedReceiptResult.PossibleDuplicate -> possible = true
                            }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (_: Exception) {
                            error = true
                        } finally {
                            busy = false
                        }
                    }
                },
            ) { Text(stringResource(R.string.confirm_items)) }
        },
        dismissButton = {
            TextButton(onClick = close, enabled = !busy) {
                Text(stringResource(R.string.scan_cancel))
            }
        },
    )
}

internal fun matchesSummary(summary: QrSummary, text: String): Boolean {
    val printed = ReceiptHeaderParser.suggest(text, LocalDate.now())
    val parsed = ReceiptTextParser.parse(text)
    return parsed.reconciles && parsed.totalMinor == summary.total &&
        (parsed.vatMinor == null || parsed.vatMinor == summary.vatMinor) &&
        (printed.vat.isEmpty() || printed.vat == summary.vat) &&
        (printed.date.isEmpty() || printed.date == summary.date.toString())
}
