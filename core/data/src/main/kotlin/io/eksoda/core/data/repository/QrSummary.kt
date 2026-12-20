package io.eksoda.core.data.repository

import io.eksoda.engine.canonical.CanonicalReceipt
import io.eksoda.engine.finance.ReceiptTextParser
import io.eksoda.engine.mydata.DocumentKind
import io.eksoda.engine.persist.documentNumber
import io.eksoda.engine.providers.aadefhm.PROVIDER_CODE
import java.time.LocalDate

/** Only a checked AADE cash-register sale may receive user-reviewed product lines. */
class QrSummary(internal val receipt: CanonicalReceipt) {
    val merchant: String = receipt.issuer.legalName
    val vat: String = receipt.issuer.vatNumber
    val date: LocalDate = receipt.document.issuedDate
    val number: String = documentNumber(receipt.document)
    val vatMinor: Long? = receipt.totals.vat?.movePointRight(2)?.longValueExact()
    val total: Long = receipt.totals.gross.movePointRight(2).longValueExact()

    init {
        require(receipt.providerCode == PROVIDER_CODE && receipt.notices.isEmpty())
        require(!receipt.coverage.lineItems && receipt.lines.isEmpty())
        require(receipt.document.kind == DocumentKind.SALE && receipt.document.currency == "EUR")
        require(receipt.identity.sourceKey?.startsWith("fhm:") == true && total > 0)
    }

    internal fun withPhoto(text: String): CanonicalReceipt {
        require(text.length <= MAX_RECEIPT_TEXT_LENGTH)
        val parsed = ReceiptTextParser.parse(text)
        require(parsed.reconciles && parsed.totalMinor == total)
        parsed.vatMinor?.let { printed ->
            require(vatMinor == printed)
        }
        // Keep official totals, payments, issuer, source identity and VAT unchanged.
        return receipt.copy(
            parserVersion = receipt.parserVersion + "+reviewed_ocr/1",
            lines = reviewedLines(parsed),
            coverage = receipt.coverage.copy(lineItems = true),
        )
    }
}
