package io.eksoda.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

// Refresh at local midnight and each time the app returns to the foreground.
private val calendarDay = flow {
    while (true) {
        val now = ZonedDateTime.now()
        val tomorrow = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
        emit(now.toLocalDate())
        delay(Duration.between(now, tomorrow).toMillis().coerceAtLeast(1L))
    }
}

@Composable
internal fun DailyFinancePanel(model: AppViewModel) {
    val today by calendarDay.collectAsStateWithLifecycle(initialValue = LocalDate.now())
    key(today) {
        val stream = remember(model, today) { model.dailyFinance(today) }
        val state by stream.collectAsStateWithLifecycle(initialValue = null)
        val data = state?.getOrNull()
        when {
            state == null -> Text("Φόρτωση κινήσεων…")
            data == null -> Text("Δεν ήταν δυνατή η φόρτωση των οικονομικών.")
            else -> DailyAmounts(data)
        }
    }
}

@Composable
private fun DailyAmounts(data: DailyFinance) {
    Text(
        "Έξοδα σήμερα · " + euro(data.spentMinor),
        style = MaterialTheme.typography.titleLarge,
    )
    if (data.refundsMinor > 0) Text("Επιστροφές σήμερα · " + euro(data.refundsMinor))
    val left = data.budgetLeftMinor
    when {
        left == null -> Text("Δεν έχει οριστεί όριο εξόδων μήνα.")

        left.signum() < 0 -> Text(
            "Υπέρβαση ορίου μήνα · " + planEuro(left.abs()),
            color = MaterialTheme.colorScheme.error,
        )

        else -> Text("Απομένουν από το όριο μήνα · " + planEuro(left))
    }
    Text("Κινήσεις τραπεζών και μετρητών", style = MaterialTheme.typography.bodySmall)
    val confirmed = data.confirmedBalanceMinor
    if (confirmed == null) {
        Text("Δεν έχει επιβεβαιωθεί σημερινό υπόλοιπο.")
    } else {
        Text("Υπόλοιπο που δήλωσες σήμερα · " + euro(confirmed))
    }
    data.projectedSpendingMinor?.let {
        Text("Εκτίμηση καθαρών εξόδων μήνα · " + planEuro(it))
    }
}
