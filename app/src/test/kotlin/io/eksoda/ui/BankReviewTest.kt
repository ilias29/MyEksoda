package io.eksoda.ui

import io.eksoda.engine.finance.BankStatement
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BankReviewTest {
    private val header = "date;description;amount;id\n"
    private val payment = "25/11/2026;Rent;-50,00;001\n"

    private fun preview(rows: String, account: String = "a") =
        BankStatement.previewCsv(header + rows, account)

    @Test
    fun pdfUsesTheSameAccountReferenceAndConflictChecks() {
        val row = listOf("2026-11-25", "Rent", "-50.00", "001")
        val pdf = pdfPreview(listOf(row), "a")
        val first = bankReview(pdf, emptyList())
        assertEquals(-5000L, first.rows.single().amount)
        assertTrue(bankReview(pdf, first.rows).rows.isEmpty())
        assertTrue(bankReview(preview(payment), first.rows).rows.isEmpty())
        val changed = pdfPreview(listOf(row.toMutableList().apply { set(2, "50.00") }), "a")
        assertTrue(bankReview(changed, first.rows).rows.isEmpty())
    }

    @Test
    fun countsOnlyFreshRowsBeforeSaving() {
        val first = bankReview(preview(payment + payment), emptyList())
        assertEquals("001", first.rows.single().reference)
        val corrected = first.rows.single().copy(kind = "TRANSFER", category = "UNCLASSIFIED")
        assertTrue(bankReview(preview(payment), listOf(corrected)).rows.isEmpty())
        assertEquals(1, bankReview(preview(payment, "b"), first.rows).rows.size)
        val another = payment.replace("001", "002")
        val fresh = bankReview(preview(payment + another), first.rows)
        assertEquals("002", fresh.rows.single().reference)
    }

    @Test
    fun blocksWholeBatchOnConflictMissingIdOrBadDate() {
        val history = bankReview(preview(payment), emptyList()).rows
        val changed = payment.replace("50,00", "51,00")
        assertTrue(bankReview(preview(changed), history).rows.isEmpty())
        assertTrue(bankReview(preview(payment + changed), emptyList()).rows.isEmpty())
        val missing = payment.replace("001", "")
        assertTrue(bankReview(preview(payment + missing), emptyList()).rows.isEmpty())
        val wrongDay = payment.replace("25/11", "31/11")
        assertTrue(bankReview(preview(payment + wrongDay), emptyList()).rows.isEmpty())
        assertTrue(bankReview(preview(""), emptyList()).rows.isEmpty())
    }
}
