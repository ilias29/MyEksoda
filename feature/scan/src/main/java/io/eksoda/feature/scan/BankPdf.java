package io.eksoda.feature.scan;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.PDPage;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Local, in-memory reader. Call on the same IO dispatcher as the workbook reader. */
public final class BankPdf {
    private static final byte[] SIGNATURE = "%PDF-".getBytes(StandardCharsets.US_ASCII);
    private static final int MAX_PAGES = 100;

    private BankPdf() {}

    public static boolean matches(byte[] data) {
        if (data.length < SIGNATURE.length) return false;
        for (int i = 0; i < SIGNATURE.length; i++) {
            if (data[i] != SIGNATURE[i]) return false;
        }
        return true;
    }

    /** Do not propagate document text, account details or library errors to the UI. */
    public static final class Unreadable extends IOException {
        private Unreadable() {
            super("Unsupported or inconsistent PDF");
        }
    }

    public static List<List<String>> rows(Context context, byte[] data) throws Unreadable {
        PDFBoxResourceLoader.init(context.getApplicationContext());
        try (PDDocument document = PDDocument.load(data)) {
            int count = document.getNumberOfPages();
            if (document.isEncrypted() || count < 1 || count > MAX_PAGES) throw new Unreadable();
            PositionReader reader = new PositionReader();
            reader.getText(document);
            return reader.statement.result(count);
        } catch (IOException | RuntimeException invalid) {
            throw new Unreadable();
        }
    }

    private static final class PositionReader extends PDFTextStripper {
        final PiraeusStatement statement = new PiraeusStatement();

        PositionReader() throws IOException {
            super();
        }

        @Override protected void startPage(PDPage page) throws IOException {
            if (page.getRotation() != 0 || Math.abs(page.getCropBox().getWidth() - 595) > 1
                    || Math.abs(page.getCropBox().getHeight() - 842) > 1) {
                throw new Unreadable();
            }
        }

        @Override protected void processTextPosition(TextPosition glyph) {
            statement.glyph(glyph.getXDirAdj(), glyph.getYDirAdj(), glyph.getUnicode());
        }

        @Override protected void endPage(PDPage page) {
            statement.finishPage();
        }
    }
}
