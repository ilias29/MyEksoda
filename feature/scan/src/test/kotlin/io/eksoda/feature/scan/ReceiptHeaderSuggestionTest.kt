package io.eksoda.feature.scan

import io.eksoda.engine.mydata.PaymentMethod
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class ReceiptHeaderSuggestionTest {
    private val today = LocalDate.of(2026, 11, 26)

    @Test
    fun prefillsLabelledGreekReceiptWithoutGuessingItsTotals() {
        val result = ReceiptHeaderParser.suggest(
            """ΕΠΩΝΥΜΙΑ: ΔΟΚΙΜΑΣΤΙΚΟ ΚΑΤΑΣΤΗΜΑ
                |Α.Φ.Μ.: 123456783
                |ΗΜΕΡΟΜΗΝΙΑ: 26/11/2026 12:45
                |ΑΡ. ΑΠΟΔΕΙΞΗΣ: A-001
                |MARK: 123456789012
                |ΓΑΛΑ 2,50
                |ΣΥΝΟΛΟ 2,50
                |ΚΑΡΤΑ 2,50
            """.trimMargin(),
            today,
        )
        assertEquals("ΔΟΚΙΜΑΣΤΙΚΟ ΚΑΤΑΣΤΗΜΑ", result.merchant)
        assertEquals("123456783", result.vat)
        assertEquals("2026-11-26", result.date)
        assertEquals("A-001", result.number)
        assertEquals("123456789012", result.mark)
        assertEquals(PaymentMethod.CARD, result.payment)
    }

    @Test
    fun suggestsFirstMerchantLineAndEnglishFields() {
        val result = ReceiptHeaderParser.suggest(
            """My Shop
                |VAT NO: 123456783
                |DATE: 2026-11-25
                |RECEIPT NO: 002
                |CASH 3.50
            """.trimMargin(),
            today,
        )
        assertEquals("My Shop", result.merchant)
        assertEquals("123456783", result.vat)
        assertEquals("2026-11-25", result.date)
        assertEquals("002", result.number)
        assertEquals(PaymentMethod.CASH, result.payment)
    }

    @Test
    fun leavesAmbiguousOrInvalidValuesForReview() {
        val result = ReceiptHeaderParser.suggest(
            """ΑΠΟΔΕΙΞΗ ΛΙΑΝΙΚΗΣ
                |ΑΦΜ: 123456784
                |ΗΜΕΡΟΜΗΝΙΑ 27/11/2026
                |ΑΡ. ΑΠΟΔΕΙΞΗΣ: A-001
                |ΑΡ. ΑΠΟΔΕΙΞΗΣ: A-002
                |ΚΑΡΤΑ 3,50
                |ΜΕΤΡΗΤΑ 3,50
            """.trimMargin(),
            today,
        )
        assertEquals("", result.merchant)
        assertEquals("", result.vat)
        assertEquals("", result.date)
        assertEquals("", result.number)
        assertEquals(PaymentMethod.UNKNOWN, result.payment)
    }

    @Test
    fun ignoresShortYearAndCardNumber() {
        val result = ReceiptHeaderParser.suggest(
            """ΚΑΤΑΣΤΗΜΑ: ΜΑΡΚΕΤ
                |ΗΜ/ΝΙΑ: 26/11/26
                |Α/Α: 1234567890123456
                |MARK: 000000
            """.trimMargin(),
            today,
        )
        assertEquals("ΜΑΡΚΕΤ", result.merchant)
        assertEquals("", result.date)
        assertEquals("", result.number)
        assertEquals("", result.mark)
    }

    @Test
    fun conflictingValidVatNumbersAreNotSuggested() {
        val result = ReceiptHeaderParser.suggest(
            "ΑΦΜ: 123456783\nΑΦΜ: 094014201",
            today,
        )
        assertEquals("", result.vat)
    }
}
