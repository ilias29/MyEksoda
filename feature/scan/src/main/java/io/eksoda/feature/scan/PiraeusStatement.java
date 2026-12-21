package io.eksoda.feature.scan;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/** Piraeus EUR e-statement on a 595 x 842 point page. No flattened text or OCR guesses. */
final class PiraeusStatement {
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/uu", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final Pattern MONEY = Pattern.compile("(?:[0-9]{1,12}|[0-9]{1,3}(?:,[0-9]{3}){1,3})[.][0-9]{2}");
    private static final Pattern ACCOUNT = Pattern.compile("[0-9]{4}-[0-9]{6}-[0-9]{3}");
    private static final Pattern REFERENCE = Pattern.compile("[0-9]{4}[A-ZΑ-Ω0-9]{2,8}[0-9]{7,10}");
    private static final String HEADER = "Ημ/νίαΚωδ.ΑναφοράςΑιτιολογίαΑξίαΧρέωσηΠίστωσηΥπόλοιπο";
    private static final int REFERENCE_X = 56;
    private static final int DESCRIPTION_X = 152;
    private static final int VALUE_DATE_X = 287;
    private static final int DEBIT_X = 340;
    private static final int CREDIT_X = 420;
    private static final int BALANCE_X = 505;
    private static final int RIGHT = 595;
    private static final int MAX_GLYPHS = 30000;

    private final List<List<String>> rows = new ArrayList<>();
    private final Set<String> references = new HashSet<>();
    private final TreeMap<Integer, Line> lines = new TreeMap<>();
    private String account;
    private LocalDate postingDate;
    private LocalDate periodEnd;
    private long running;
    private int pages;
    private int glyphs;

    // The bank overprints glyphs at identical coordinates. Do not lose repeated adjacent digits.
    void glyph(float x, float y, String text) {
        require(++glyphs <= MAX_GLYPHS && text != null && text.length() <= 16);
        if (text.isEmpty()) return;
        Line line = lines.computeIfAbsent(Math.round(y), key -> new Line());
        int position = Math.round(x * 10);
        String previous = line.cells.put(position, text);
        require(previous == null || previous.equals(text));
    }

    private static final class Line {
        final TreeMap<Integer, String> cells = new TreeMap<>();

        String text(int left, int right) {
            StringBuilder result = new StringBuilder();
            for (String glyph : cells.subMap(left * 10, right * 10).values()) result.append(glyph);
            return result.toString().trim().replaceAll("\\s+", " ");
        }

        String compact(int left, int right) {
            return text(left, right).replace(" ", "");
        }
    }

    // Labels and numbers can be on slightly different baselines, even in the same header.
    private String band(int y, int left, int right) {
        StringBuilder text = new StringBuilder();
        for (Line line : lines.subMap(y - 2, y + 3).values()) text.append(line.compact(left, right));
        return text.toString();
    }

    void finishPage() {
        require(band(356, 0, RIGHT).equals(HEADER));
        require(band(166, 370, RIGHT).startsWith("ΠΕΙΡΑΙΩΣ") && band(188, 370, RIGHT).equals("ΕΥΡΩ"));
        require(band(43, 540, RIGHT).equals(Integer.toString(pages + 1)));
        String current = band(145, 370, RIGHT);
        require(ACCOUNT.matcher(current).matches() && (account == null || account.equals(current)));
        account = current;
        LocalDate start = date(band(96, 420, 470));
        LocalDate end = date(band(96, 510, RIGHT));
        require(!start.isAfter(end) && (periodEnd == null || end.equals(periodEnd)));
        periodEnd = end;
        require(band(378, 0, BALANCE_X).equals("ΠροηγούμενοΥπόλοιπο"));
        long opening = balance(band(378, BALANCE_X, RIGHT));
        require(pages == 0 || opening == running);
        running = opening;
        for (Map.Entry<Integer, Line> entry : lines.subMap(385, 808).entrySet()) {
            Line line = entry.getValue();
            // Wrapped narration, card details and foreign currency amounts stay in this column.
            if (line.compact(0, DESCRIPTION_X).isEmpty() && line.compact(DEBIT_X, RIGHT).isEmpty()) {
                require(!line.compact(DESCRIPTION_X, VALUE_DATE_X).isEmpty());
                continue;
            }
            readMovement(line, entry.getKey(), start);
        }
        require(band(815, 0, BALANCE_X).equals("ΝέοΥπόλοιπο"));
        require(balance(band(815, BALANCE_X, RIGHT)) == running);
        pages++;
        lines.clear();
        glyphs = 0;
    }

    private void readMovement(Line line, int y, LocalDate start) {
        String printed = line.compact(0, REFERENCE_X);
        if (!printed.isEmpty()) {
            LocalDate next = date(printed);
            require(postingDate == null || !next.isBefore(postingDate));
            postingDate = next;
        }
        require(postingDate != null && !postingDate.isBefore(start) && !postingDate.isAfter(periodEnd));
        String valueDate = line.compact(VALUE_DATE_X, DEBIT_X);
        if (!valueDate.isEmpty()) date(valueDate);
        String ref = line.compact(REFERENCE_X, DESCRIPTION_X);
        require(REFERENCE.matcher(ref).matches() && references.add(ref));
        String description = line.text(DESCRIPTION_X, VALUE_DATE_X);
        require(!description.isEmpty());
        String debit = line.compact(DEBIT_X, CREDIT_X);
        String credit = line.compact(CREDIT_X, BALANCE_X);
        require(debit.isEmpty() != credit.isEmpty());
        long change = debit.isEmpty() ? cents(credit) : -cents(debit);
        require(change != 0);
        running = Math.addExact(running, change);
        require(running == balance(line.compact(BALANCE_X, RIGHT)));
        rows.add(Arrays.asList(postingDate.toString(), description + detail(y),
                BigDecimal.valueOf(change, 2).toPlainString(), ref));
    }

    // Use the short merchant line following the reference detail, never the card/ID lines.
    private String detail(int y) {
        String metadata = band(y + 8, DESCRIPTION_X, DEBIT_X);
        if (!metadata.contains(":")) return "";
        for (Line next : lines.subMap(y + 13, y + 19).values()) {
            if (!next.compact(0, DESCRIPTION_X).isEmpty() || !next.compact(DEBIT_X, RIGHT).isEmpty()) break;
            String name = next.text(DESCRIPTION_X, DEBIT_X);
            if (name.matches("[\\p{L} ._&'/-]{3,48}")) return " · " + name;
        }
        return "";
    }

    List<List<String>> result(int expectedPages) {
        require(pages == expectedPages && !rows.isEmpty() && lines.isEmpty());
        return rows;
    }

    private static LocalDate date(String text) {
        require(text.matches("[0-9]{2}/[0-9]{2}/[0-9]{2}"));
        return LocalDate.parse(text, DATE);
    }

    private static long cents(String text) {
        require(MONEY.matcher(text).matches());
        return new BigDecimal(text.replace(",", "")).movePointRight(2).longValueExact();
    }

    private static long balance(String text) {
        require(text.endsWith("ΠΙ") || text.endsWith("ΧΡ"));
        long value = cents(text.substring(0, text.length() - 2));
        return text.endsWith("ΠΙ") ? value : -value;
    }

    private static void require(boolean valid) {
        if (!valid) throw new IllegalArgumentException("Unrecognized statement or inconsistent balance");
    }
}
