package io.eksoda.feature.scan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;
import androidx.test.ext.junit.runners.AndroidJUnit4;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream;
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle;
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font;

import org.junit.Test;
import org.junit.runner.RunWith;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.List;

/** Generate the fixture entirely from fictional data and the app's own Greek font. */
@RunWith(AndroidJUnit4.class)
public class BankPdfTest {
    private final Context context = ApplicationProvider.getApplicationContext();

    @Test public void readsBothColumnsAndCarriesPostingDateAcrossPages() throws Exception {
        byte[] pdf = fixture("12.34", "98.00ΠΙ", false);
        assertTrue(BankPdf.matches(pdf));
        List<List<String>> rows = BankPdf.rows(context, pdf);
        assertEquals(2, rows.size());
        assertEquals(Arrays.asList("2026-03-05", "ΑΓΟΡΑ", "-12.34", "0000TEST0000001"), rows.get(0));
        assertEquals(Arrays.asList("2026-03-05", "ΕΣΟΔΑ", "1000.00", "0000TEST0000002"), rows.get(1));
    }

    @Test public void blocksTheEntireFileOnBadBalanceOrAmbiguousAmount() throws Exception {
        byte[] broken = fixture("12.34", "99.00ΠΙ", false);
        byte[] doubleAmount = fixture("12.34", "98.00ΠΙ", true);
        byte[] malformed = fixture("1.234", "98.00ΠΙ", false);
        for (byte[] pdf : Arrays.asList(broken, doubleAmount, malformed, new byte[0])) {
            assertThrows(BankPdf.Unreadable.class, () -> BankPdf.rows(context, pdf));
        }
        assertFalse(BankPdf.matches(new byte[] {80, 75}));
    }

    @Test public void rejectsPagesWithoutATextTable() throws Exception {
        PDFBoxResourceLoader.init(context);
        try (PDDocument doc = new PDDocument()) {
            doc.addPage(new PDPage(new PDRectangle(595, 842)));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            assertThrows(BankPdf.Unreadable.class, () -> BankPdf.rows(context, out.toByteArray()));
        }
    }

    private byte[] fixture(String debit, String closing, boolean both) throws IOException {
        PDFBoxResourceLoader.init(context);
        try (PDDocument doc = new PDDocument();
             InputStream input = context.getResources().openRawResource(
                     io.eksoda.core.designsystem.R.font.inter_variable)) {
            PDType0Font font = PDType0Font.load(doc, input);
            for (int page = 1; page <= 2; page++) {
                PDPage sheet = new PDPage(new PDRectangle(595, 842));
                doc.addPage(sheet);
                try (PDPageContentStream out = new PDPageContentStream(doc, sheet)) {
                    out.setFont(font, 6);
                    header(out, page);
                    if (page == 1) {
                        put(out, 20, 410, "05/03/26");
                        put(out, 63, 410, "0000 TEST 0000001");
                        put(out, 162, 410, "ΑΓΟΡΑ");
                        put(out, 289, 410, "06/03/26");
                        put(out, 380, 410, debit);
                        if (both) put(out, 450, 410, "10.00");
                        put(out, 520, 410, "98.00ΠΙ");
                        put(out, 162, 434, "12,34 EUR");
                        put(out, 520, 814, closing);
                    } else {
                        put(out, 63, 410, "0000 TEST 0000002");
                        put(out, 162, 410, "ΕΣΟΔΑ");
                        put(out, 450, 410, "1,000.00");
                        put(out, 520, 410, "1,098.00ΠΙ");
                        put(out, 520, 814, "1,098.00ΠΙ");
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }

    private void header(PDPageContentStream out, int page) throws IOException {
        put(out, 550, 43, Integer.toString(page));
        put(out, 423, 96, "01/03/26");
        put(out, 518, 96, "31/03/26");
        put(out, 375, 145, "0000-000000-000");
        put(out, 375, 166, "ΠΕΙΡΑΙΩΣ");
        put(out, 375, 188, "ΕΥΡΩ");
        put(out, 20, 356, "Ημ/νία Κωδ. Αναφοράς Αιτιολογία Αξία Χρέωση Πίστωση Υπόλοιπο");
        put(out, 42, 378, "Προηγούμενο Υπόλοιπο");
        put(out, 520, 377, page == 1 ? "110.34ΠΙ" : "98.00ΠΙ");
        put(out, 31, 815, "Νέο Υπόλοιπο");
    }

    private void put(PDPageContentStream out, int x, int y, String text) throws IOException {
        out.beginText();
        out.newLineAtOffset(x, 842 - y);
        out.showText(text);
        out.endText();
    }
}
