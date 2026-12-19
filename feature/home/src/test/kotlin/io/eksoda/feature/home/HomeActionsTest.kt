package io.eksoda.feature.home

import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.eksoda.core.designsystem.theme.EksodaTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "el-rGR")
class HomeActionsTest {
    @get:Rule
    val compose = createComposeRule()

    @Test
    fun quickActionsAreIndependentAndAvailableWhileReceiptsLoad() {
        var expenses = 0
        var scans = 0
        compose.setContent {
            EksodaTheme {
                HomeScreen(
                    state = HomeUiState(),
                    onReceiptsClick = {},
                    onInsightsClick = {},
                    onBudgetsOverClick = {},
                    onReviewClick = {},
                    onImportsClick = {},
                    onReceiptClick = {},
                    onSettingsClick = {},
                    onRetry = {},
                    onFinanceClick = { expenses++ },
                    onScanClick = { scans++ },
                    financeSummary = { Text("Σημερινές κινήσεις") },
                )
            }
        }
        compose.onNodeWithText("Σάρωση απόδειξης").assertIsDisplayed().performClick()
        assertEquals(1, scans)
        assertEquals(0, expenses)
        compose.onNodeWithText("Νέο έξοδο").assertIsDisplayed().performClick()
        assertEquals(1, expenses)
        assertEquals(1, scans)
        compose.onNodeWithText("Σημερινές κινήσεις").assertIsDisplayed()
    }
}
