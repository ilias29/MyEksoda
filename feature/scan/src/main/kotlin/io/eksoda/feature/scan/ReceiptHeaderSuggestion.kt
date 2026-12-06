package io.eksoda.feature.scan

import io.eksoda.engine.mydata.PaymentMethod
import java.text.Normalizer
import java.time.LocalDate
import java.util.Locale

internal data class ReceiptHeaderSuggestion(
    val merchant: String = "",
    val vat: String = "",
    val date: String = "",
    val number: String = "",
    val mark: String = "",
    val payment: PaymentMethod = PaymentMethod.UNKNOWN,
)

/** Suggestions from printed receipt labels; missing or conflicting fields stay empty. */
internal object ReceiptHeaderParser {
    private const val VAT_LENGTH = 9
    private const val VAT_MODULUS = 11
    private const val DECIMAL_RADIX = 10
    private const val YEAR_WIDTH = 4
    private const val MIN_MERCHANT = 3
    private const val MAX_MERCHANT = 200
    private const val MAX_NUMBER = 80
    private const val MAX_MARK = 30
    private const val HEADER_LINES = 8

    private val vatLabel = Regex(
        """(?:^|\s)(?:Α\.?\s*Φ\.?\s*Μ\.?|VAT(?:\s*(?:NO|NUMBER))?)\s*[:#-]?\s*((?:\d[ .]?){9})""",
    )
    private val dateLabel = Regex(
        """(?:ΗΜΕΡΟΜΗΝΙΑ|ΗΜ/?ΝΙΑ|DATE)\s*[:#-]?\s*(\d{1,4}[-/.]\d{1,2}[-/.]\d{2,4})""",
    )
    private val numberLabel = Regex(
        """^(?:ΑΡ\.?\s*(?:ΑΠΟΔΕΙΞΗΣ|ΠΑΡΑΣΤΑΤΙΚΟΥ)|Α/?Α|""" +
            """RECEIPT\s*(?:NO\.?|NUMBER))\s*(?:[:#-]\s*|\s+)""" +
            """([A-ZΑ-Ω0-9][A-ZΑ-Ω0-9 ./-]*)$""",
    )
    private val markLabel = Regex("""\bMARK\s*[:#-]?\s*(\d{1,30})\b""")
    private val merchantLabel = Regex("""^(?:ΕΠΩΝΥΜΙΑ|ΚΑΤΑΣΤΗΜΑ|MERCHANT)\s*[:#-]\s*(.+)$""")
    private val cardLabel = Regex("""(?U)^(?:ΚΑΡΤΑ|CARD|VISA|MASTERCARD)\b""")
    private val cashLabel = Regex("""(?U)^(?:ΜΕΤΡΗΤΑ|CASH)\b""")
    private val heading = Regex(
        """(?U)^(?:ΑΠΟΔΕΙΞΗ|ΠΑΡΑΣΤΑΤΙΚΟ|ΤΙΜΟΛΟΓΙΟ|RECEIPT|ΑΦΜ|VAT|""" +
            """ΗΜΕΡΟΜΗΝΙΑ|DATE|ΣΥΝΟΛΟ|TOTAL|ΤΑΜΕΙΟ|ΕΥΧΑΡΙΣΤΟΥΜΕ|ΕΠΩΝΥΜΙΑ|""" +
            """ΚΑΤΑΣΤΗΜΑ|MERCHANT)\b""",
    )

    fun suggest(text: String, today: LocalDate): ReceiptHeaderSuggestion {
        val original = text.lines().map { it.trim() }.filter { it.isNotBlank() }
        val lines = original.map(::normalize)
        val named = lines.mapNotNull { merchantLabel.find(it)?.groupValues?.get(1) }
            .mapNotNull(::merchantValue).distinct()
        val merchant = if (named.isEmpty()) fallbackMerchant(original) else named.singleOrNull()
        val card = lines.any { cardLabel.containsMatchIn(it) }
        val cash = lines.any { cashLabel.containsMatchIn(it) }
        return ReceiptHeaderSuggestion(
            merchant = merchant.orEmpty(),
            vat = unique(lines, vatLabel, ::validVat).orEmpty(),
            date = unique(lines, dateLabel) { parseDate(it, today) }.orEmpty(),
            number = unique(lines, numberLabel, ::documentValue).orEmpty(),
            mark = unique(lines, markLabel, ::validMark).orEmpty(),
            payment = when {
                card && !cash -> PaymentMethod.CARD
                cash && !card -> PaymentMethod.CASH
                else -> PaymentMethod.UNKNOWN
            },
        )
    }

    private fun unique(lines: List<String>, label: Regex, value: (String) -> String?): String? =
        lines.mapNotNull { line ->
            label.find(line)?.groupValues?.get(1)?.let(value)
        }.distinct().singleOrNull()

    private fun fallbackMerchant(lines: List<String>): String? = lines.take(HEADER_LINES)
        .firstOrNull { line ->
            val normalized = normalize(line)
            line.length in MIN_MERCHANT..MAX_MERCHANT && line.any { it.isLetter() } &&
                line.none { it.isDigit() } && !heading.containsMatchIn(normalized) &&
                !normalized.startsWith("WWW.")
        }

    private fun merchantValue(value: String): String? = value.trim()
        .takeIf { it.length in MIN_MERCHANT..MAX_MERCHANT && it.any { char -> char.isLetter() } }

    private fun documentValue(value: String): String? = value.trim()
        .takeIf {
            it.length in 1..MAX_NUMBER &&
                !Regex("""\d(?:[ -]?\d){12,18}""").containsMatchIn(it)
        }

    private fun validMark(value: String): String? = value
        .takeIf { it.length <= MAX_MARK && it.any { digit -> digit != '0' } }

    private fun validVat(value: String): String? {
        val digits = value.filter { it.isDigit() }
        if (digits.length != VAT_LENGTH || digits.all { it == '0' }) return null
        val sum = digits.dropLast(1).mapIndexed { index, digit ->
            digit.digitToInt() * (1 shl (VAT_LENGTH - index - 1))
        }.sum()
        return digits.takeIf { sum % VAT_MODULUS % DECIMAL_RADIX == digits.last().digitToInt() }
    }

    private fun parseDate(value: String, today: LocalDate): String? = runCatching {
        val parts = value.split(Regex("[-/.]"))
        val yearFirst = parts.first().length == YEAR_WIDTH
        require(yearFirst || parts.last().length == YEAR_WIDTH)
        LocalDate.of(
            (if (yearFirst) parts.first() else parts.last()).toInt(),
            (if (yearFirst) parts[1] else parts.first()).toInt(),
            (if (yearFirst) parts.last() else parts[1]).toInt(),
        )
    }.getOrNull()?.takeUnless { it.isAfter(today) }?.toString()

    private fun normalize(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").uppercase(Locale.ROOT)
}
