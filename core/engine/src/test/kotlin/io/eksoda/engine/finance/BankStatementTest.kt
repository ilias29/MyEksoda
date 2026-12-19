package io.eksoda.engine.finance

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class BankStatementTest {
    @Test
    fun infersGreekColumnsWithBomAndQuotedSemicolon() {
        val input = "\uFEFFΚωδικός;Ποσό;Περιγραφή;Ημερομηνία\r\n" +
            "0001;-2,50;\"Αγορά; καφέ\";5/1/2026\r\n"
        val row = BankStatement.preview(input.toByteArray(), "test").movements.single()
        assertEquals(LocalDate.parse("2026-01-05"), row.date)
        assertEquals("Αγορά; καφέ", row.description)
        assertEquals("0001", row.sourceId)
        assertEquals(-250L, row.amountMinor)
    }

    @Test
    fun recognizesIsoCommaAndEuropeanTabFormats() {
        val csv = "transaction_id,description,date,amount\nA,Salary,2026-11-01,75.20"
        val income = BankStatement.previewCsv(csv, "bank").movements.single()
        assertEquals(7520L, income.amountMinor)
        assertEquals(MovementKind.INCOME, income.kind)
        for (day in listOf("1.11.2026", "01-11-2026")) {
            val text = "date\tamount\tID\tdetails\n$day\t-10\t002\tLunch"
            val row = BankStatement.previewCsv(text, "bank").movements.single()
            assertEquals(income.date, row.date)
            assertEquals(-1000L, row.amountMinor)
        }
    }

    @Test
    fun rejectsAmbiguityAndKeepsExplicitMapping() {
        val ambiguous = "date;description;amount;id;amount\n25/11/2026;Rent;-1;abc;-2"
        assertThrows(IllegalArgumentException::class.java) {
            BankStatement.previewCsv(ambiguous, "bank")
        }
        val mapping = CsvMapping(0, 1, 2, 3)
        val manual = BankStatement.previewCsv(ambiguous, "bank", mapping)
        assertEquals(-100L, manual.movements.single().amountMinor)
        val mixed = "date;description;amount;id\n25/11/2026;X;-1.50;A\n26/11/2026;X;-2,10;B"
        assertThrows(IllegalArgumentException::class.java) {
            BankStatement.previewCsv(mixed, "bank")
        }
        val bad = "date;description;amount;id\n31/11/2026;Rent;-1;abc"
        assertFalse(BankStatement.previewCsv(bad, "bank").canCommit)
    }

    @Test
    fun detectsReorderedXlsxBeforeConvertingNumericDatesAndAmounts() {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("xl/workbook.xml"))
            zip.write("<workbook><sheets><sheet/></sheets></workbook>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            val sheet = """
                <worksheet><sheetData>
                <row><c r="A1" t="str"><v>id</v></c><c r="B1" t="str"><v>amount</v></c>
                <c r="C1" t="str"><v>date</v></c><c r="D1" t="str"><v>description</v></c></row>
                <row><c r="A2" t="str"><v>0007</v></c><c r="B2"><v>-2.50</v></c>
                <c r="C2"><v>46023</v></c><c r="D2" t="str"><v>Coffee</v></c></row>
                </sheetData></worksheet>
            """.trimIndent()
            zip.write(sheet.toByteArray())
            zip.closeEntry()
        }
        val input = bytes.toByteArray()
        val movement = BankStatement.preview(input, "bank").movements.single()
        assertEquals(-250L, movement.amountMinor)
        assertEquals("0007", movement.sourceId)
        assertEquals(LocalDate.parse("2026-01-01"), movement.date)
        val manual = BankStatement.preview(input, "bank", CsvMapping(2, 3, 1, 0))
        assertEquals(movement, manual.movements.single())
    }
}
