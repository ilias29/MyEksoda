package io.eksoda.core.data.imports

import androidx.test.ext.junit.runners.AndroidJUnit4
import io.eksoda.core.data.repository.HouseholdZone
import io.eksoda.core.data.repository.QrSummary
import io.eksoda.core.data.repository.ReviewedReceiptResult
import io.eksoda.core.data.repository.ReviewedReceiptSaver
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import java.time.ZoneId

@RunWith(AndroidJUnit4::class)
class QrPhotoTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val page = "aade_fhm/ab_ilion_2024"
    private val text = "ΕΙΔΟΣ Α 10,00\nΕΙΔΟΣ Β 24,93\nΣΥΝΟΛΟ 34,93"

    private fun saver(app: ImportHarness) = ReviewedReceiptSaver(
        app.coordinator,
        app.persister,
        app.database.merchantDao(),
        app.database.receiptDao(),
        HouseholdZone(app.database.householdDao()),
        app.clock,
    )

    private suspend fun read(app: ImportHarness): QrSummary {
        app.fetcher.serve(page)
        return QrSummary(app.engine.read(app.engine.resolve(Fixtures.url(page))).receipt)
    }

    @Test
    fun enrichesExistingSummaryOnceWithoutChangingItsIdentityNoteOrAmount() = runTest {
        ImportHarness(folder.root).use { app ->
            val summary = read(app)
            val original = app.coordinator.write {
                app.persister.persist(summary.receipt, emptyList(), ZoneId.of("Europe/Athens"))
            }
            val id = original.receiptId
            app.repository.setNote(id, "keep").getOrThrow()
            val saver = saver(app)
            val first = saver.saveCombined(summary, text, false)
            assertEquals(ReviewedReceiptResult.Saved(id, false), first)
            val repeated = saver.saveCombined(summary, text, false)
            assertEquals(ReviewedReceiptResult.Saved(id, true), repeated)
            assertEquals(1L, app.count("SELECT COUNT(*) FROM receipt"))
            assertEquals(2L, app.count("SELECT COUNT(*) FROM receipt_item"))
            val detail = checkNotNull(app.repository.getReceipt(id).first())
            assertTrue(detail.hasLineItems)
            assertEquals("keep", detail.userNote)
            assertEquals("3493", app.text("SELECT gross_total_minor FROM receipt"))
        }
    }

    @Test
    fun mismatchedPhotoCannotWriteAndLaterQrDoesNotDuplicateReviewedReceipt() = runTest {
        ImportHarness(folder.root).use { app ->
            val summary = read(app)
            val saver = saver(app)
            val failed = runCatching { saver.saveCombined(summary, "ITEM 3.00\nTOTAL 3.00", true) }
            assertTrue(failed.isFailure)
            assertEquals(0L, app.count("SELECT COUNT(*) FROM receipt"))
            val saved = saver.saveCombined(summary, text, false) as ReviewedReceiptResult.Saved
            assertFalse(saved.duplicate)
            val later = app.coordinator.write {
                app.persister.persist(summary.receipt, emptyList(), ZoneId.of("Europe/Athens"))
            }
            assertEquals(saved.id, later.receiptId)
            assertEquals(1L, app.count("SELECT COUNT(*) FROM receipt"))
            assertEquals(2L, app.count("SELECT COUNT(*) FROM receipt_item"))
        }
    }
}
