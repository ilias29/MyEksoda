package io.eksoda.feature.scan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReceiptPhotoTest {
    private val code = "https://www1.aade.gr/tameiakes/myweb/q1.php?SIG=" +
        "ABC0000000100000002ABCDEFGHIJKLMNOPQRST2.50"
    private val receipt = "ΓΑΛΑ 2,50\nΣΥΝΟΛΟ 2,50"

    @Test
    fun keepsBothSourcesAndIgnoresUnrelatedCodes() {
        assertEquals(code, receiptCode(listOf("LOYALTY", code, code)))
        val photo = ReceiptPhoto(receipt, code)
        assertTrue(photo.canCombine)
        assertEquals(receipt, photo.text)
        assertFalse(ReceiptPhoto(null, code).canCombine)
        assertFalse(ReceiptPhoto(receipt, "https://example.org").canCombine)
    }

    @Test
    fun doesNotGuessWhichReceiptToUse() {
        assertNull(receiptCode(listOf(code, code.replace("ABC", "DEF"))))
        assertNull(receiptCode(emptyList()))
    }
}
