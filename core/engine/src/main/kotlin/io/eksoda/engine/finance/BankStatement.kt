package io.eksoda.engine.finance

import java.nio.ByteBuffer
import java.text.Normalizer
import java.util.Locale

/** Recognize only unambiguous headers. The existing parsers still validate every row. */
public object BankStatement {
    private const val ZIP_FIRST: Byte = 80
    private const val ZIP_SECOND: Byte = 75
    private const val UNMAPPED = -1
    private val dates = setOf("DATE", "TRANSACTION DATE", "ΗΜΕΡΟΜΗΝΙΑ", "ΗΜΕΡΟΜΗΝΙΑ ΣΥΝΑΛΛΑΓΗΣ")
    private val descriptions = setOf("DESCRIPTION", "DETAILS", "ΠΕΡΙΓΡΑΦΗ", "ΑΙΤΙΟΛΟΓΙΑ")
    private val amounts = setOf("AMOUNT", "AMOUNT EUR", "ΠΟΣΟ", "ΠΟΣΟ EUR", "ΠΟΣΟ ΣΕ ΕΥΡΩ")
    private val references = setOf(
        "ID",
        "REFERENCE",
        "TRANSACTION ID",
        "ΚΩΔΙΚΟΣ",
        "ΚΩΔΙΚΟΣ ΣΥΝΑΛΛΑΓΗΣ",
        "ΑΡΙΘΜΟΣ ΣΥΝΑΛΛΑΓΗΣ",
        "ΑΡΙΘΜΟΣ ΑΝΑΦΟΡΑΣ",
    )
    private val accents = Regex("\\p{M}+")
    private val spaces = Regex("[\\s_]+")
    private val iso = Regex("[0-9]{4}-[0-9]{2}-[0-9]{2}")

    public fun preview(
        data: ByteArray,
        account: String,
        manual: CsvMapping? = null,
    ): BankImportPreview {
        val xlsx = data.size >= 2 && data[0] == ZIP_FIRST && data[1] == ZIP_SECOND
        if (!xlsx && !LegacyBankWorkbook.matches(data)) {
            val text = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(data)).toString()
            return previewCsv(text, account, manual)
        }
        fun read(date: Int, amount: Int, decimal: Char, pattern: String) = if (xlsx) {
            BankWorkbook.rows(data, date, amount, decimal, pattern)
        } else {
            LegacyBankWorkbook.rows(data, date, amount, decimal, pattern)
        }
        // Numeric Excel dates need their column position before the reader converts them.
        val mapping = manual ?: columns(
            read(UNMAPPED, UNMAPPED, ',', "dd/MM/uuuu").firstOrNull().orEmpty(),
        )
        val rows = read(mapping.date, mapping.amount, mapping.decimalSeparator, mapping.datePattern)
        return BankCsv.previewRows(rows, account, manual ?: detectFormat(mapping, rows))
    }

    public fun previewCsv(
        text: String,
        account: String,
        manual: CsvMapping? = null,
    ): BankImportPreview {
        if (manual != null) return BankCsv.preview(text, account, manual)
        val csv = text.removePrefix("\uFEFF")
        val header = csv.lineSequence().first()
        val mapping = listOf(';', ',', '\t').mapNotNull { delimiter ->
            runCatching {
                columns(BankCsv.rows(header, delimiter).single()).copy(delimiter = delimiter)
            }.getOrNull()
        }.singleOrNull()
        requireNotNull(mapping)
        val rows = BankCsv.rows(csv, mapping.delimiter)
        return BankCsv.previewRows(rows, account, detectFormat(mapping, rows))
    }

    private fun columns(header: List<String>): CsvMapping {
        val names = header.map {
            Normalizer.normalize(it.trim(), Normalizer.Form.NFD)
                .replace(accents, "").uppercase(Locale.ROOT).replace(spaces, " ")
        }
        fun position(aliases: Set<String>): Int =
            requireNotNull(names.indices.singleOrNull { names[it] in aliases })
        return CsvMapping(
            position(dates),
            position(descriptions),
            position(amounts),
            position(references),
        )
    }

    private fun detectFormat(mapping: CsvMapping, rows: List<List<String>>): CsvMapping {
        val sample = rows.asSequence().drop(1).firstOrNull { row -> row.any { it.isNotBlank() } }
        val date = sample?.getOrNull(mapping.date)?.trim().orEmpty()
        val pattern = when {
            iso.matches(date) -> "uuuu-MM-dd"
            '-' in date -> "d-M-uuuu"
            '.' in date -> "d.M.uuuu"
            else -> "d/M/uuuu"
        }
        val decimal = rows.asSequence().drop(1).mapNotNull { it.getOrNull(mapping.amount) }
            .mapNotNull { value -> value.firstOrNull { it == ',' || it == '.' } }
            .distinct().toList()
        require(decimal.size <= 1)
        return mapping.copy(datePattern = pattern, decimalSeparator = decimal.singleOrNull() ?: ',')
    }
}
