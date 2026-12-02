/* Copyright (c) 2026 CARLOS Contributors. Licensed under GPL-2.0-or-later. */
package io.github.carlos_emr.carlos.clinical.summary;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Reading order of a PDF page: a two-column page is read column by column, anything else is left exactly as PDFBox
 * returns it. The PDFs are built here from positioned text lines (FAKE words only).
 */
@Tag("unit")
class PdfPageTextComposerUnitTest {
    private record Line(float x, float y, String text) { }

    private static final List<String> LEFT = List.of(
            "The patient reports three days of cough", "and fever with chills at night. She denies",
            "chest pain and shortness of breath at", "rest. No recent travel or sick contacts at",
            "home. Past history of asthma on a", "daily inhaler, otherwise well and active.");
    private static final List<String> RIGHT = List.of(
            "On examination the chest is clear with", "no wheeze. Temperature 38.1 and pulse 96.",
            "Plan: oral antibiotics for five days and", "review in one week or sooner if she",
            "becomes more short of breath or the", "fever does not settle with treatment.");

    private static PDDocument page(List<Line> lines) throws Exception {
        PDDocument pdf = new PDDocument();
        PDPage page = new PDPage();
        pdf.addPage(page);
        try (PDPageContentStream stream = new PDPageContentStream(pdf, page)) {
            stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 10);
            for (Line line : lines) {
                stream.beginText();
                stream.newLineAtOffset(line.x(), line.y());
                stream.showText(line.text());
                stream.endText();
            }
        }
        // reload so the text positions are those of a saved file
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        pdf.save(bytes);
        pdf.close();
        return Loader.loadPDF(bytes.toByteArray());
    }

    private static List<Line> columns(boolean rowByRow) {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        lines.add(new Line(54, 740, "Consultation note: respiratory clinic, full width title line across the page and past the middle"));
        if (rowByRow) {
            for (int i = 0; i < LEFT.size(); i++) {
                lines.add(new Line(54, 700 - 14 * i, LEFT.get(i)));
                lines.add(new Line(312, 700 - 14 * i, RIGHT.get(i)));
            }
        } else {
            for (int i = 0; i < LEFT.size(); i++) lines.add(new Line(54, 700 - 14 * i, LEFT.get(i)));
            for (int i = 0; i < RIGHT.size(); i++) lines.add(new Line(312, 700 - 14 * i, RIGHT.get(i)));
        }
        lines.add(new Line(54, 60, "Page footer: this document contains confidential information for the care team only"));
        return lines;
    }

    @Test
    void shouldReadTheLeftColumnThenTheRight_whenLinesAreWrittenRowByRow() throws Exception {
        try (PDDocument pdf = page(columns(true))) {
            String text = PdfPageTextComposer.pageText(pdf, 1);
            String left = String.join("\n", LEFT);
            String right = String.join("\n", RIGHT);
            assertThat(text).contains(left + "\n" + right);
            assertThat(text.indexOf("Consultation note")).isLessThan(text.indexOf(LEFT.get(0)));
            assertThat(text.indexOf(RIGHT.get(5))).isLessThan(text.indexOf("Page footer"));
            // PDFBox's own order interleaves the two
            assertThat(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED)).doesNotContain(left);
        }
    }

    @Test
    void shouldKeepTheStoredText_whenColumnsAreAlreadyInReadingOrder() throws Exception {
        try (PDDocument pdf = page(columns(false))) {
            String text = PdfPageTextComposer.pageText(pdf, 1);
            assertThat(text).contains(String.join("\n", LEFT) + "\n" + String.join("\n", RIGHT));
        }
    }

    @Test
    void shouldKeepPdfBoxText_whenThePageIsOneColumn() throws Exception {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < 10; i++) {
            lines.add(new Line(54, 700 - 14 * i, LEFT.get(i % 6) + " " + RIGHT.get(i % 6)));
        }
        try (PDDocument pdf = page(lines)) {
            assertThat(PdfPageTextComposer.pageText(pdf, 1))
                    .isEqualTo(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED));
        }
    }

    @Test
    void shouldKeepPdfBoxText_whenARowIsALabelAndAValue() throws Exception {
        String[][] rows = {{"Allergies", "None known to any drug or food at present"}, {"Medications", "Ramipril 5 mg daily and aspirin 81 mg daily"},
            {"Smoking", "Former smoker, stopped ten years ago after thirty years"}, {"Alcohol", "Two drinks a week on average, no binge drinking"},
            {"Occupation", "Retired teacher living with her husband at home"}, {"Mobility", "Walks unaided and drives, no recent falls reported"}};
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < rows.length; i++) {
            lines.add(new Line(54, 700 - 14 * i, rows[i][0]));
            lines.add(new Line(250, 700 - 14 * i, rows[i][1]));
        }
        try (PDDocument pdf = page(lines)) {
            assertThat(PdfPageTextComposer.pageText(pdf, 1))
                    .isEqualTo(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED));
        }
    }

    @Test
    void shouldKeepAShortFooterAfterBothColumns_whenItIsSetApartByAGap() throws Exception {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>(columns(true));
        lines.removeIf(line -> line.text().startsWith("Page footer"));
        lines.add(new Line(54, 60, "FAKE page footer text"));
        try (PDDocument pdf = page(lines)) {
            String text = PdfPageTextComposer.pageText(pdf, 1);
            assertThat(text).contains(String.join("\n", LEFT) + "\n" + String.join("\n", RIGHT));
            assertThat(text.indexOf("FAKE page footer text")).isGreaterThan(text.indexOf(RIGHT.get(5)));
        }
    }

    // FAKE PDFs made by other tools than the evaluation's own generator (Chromium print-to-PDF, ReportLab, fpdf2) from one
    // development note; each file has a .truth.txt with the clean text, one line per block that must stay contiguous
    // (blocks may come in any order). Order kept = share of the 6-word windows of those blocks found in the text.
    private static final List<String> REAL_TOOL_PDFS = List.of(
            "chromium-two-columns", "chromium-three-columns", "chromium-unequal-columns", "chromium-sidebar-body",
            "chromium-two-column-table", "chromium-label-value-form", "reportlab-two-columns", "reportlab-three-columns",
            "reportlab-rowwise", "fpdf2-two-columns");

    private static String realToolText(String name, PdfPageTextComposer.Mode mode) throws Exception {
        try (var input = PdfPageTextComposerUnitTest.class.getResourceAsStream(
                "/clinical/summary/column-order/" + name + "-NHSSYN006.pdf");
             PDDocument pdf = Loader.loadPDF(input.readAllBytes())) {
            StringBuilder text = new StringBuilder();
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                text.append(PdfPageTextComposer.pageText(pdf, page, mode)).append('\n');
            }
            return String.join(" ", text.toString().toLowerCase().split("\\s+"));
        }
    }

    private static double orderKept(String name, String text) throws Exception {
        String truth = new String(PdfPageTextComposerUnitTest.class.getResourceAsStream(
                "/clinical/summary/column-order/" + name + "-NHSSYN006.truth.txt").readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        int found = 0;
        int total = 0;
        for (String block : truth.split("\n")) {
            String[] words = String.join(" ", block.toLowerCase().split("\\s+")).split(" ");
            for (int i = 0; i + 6 <= words.length; i++) {
                total++;
                if (text.contains(String.join(" ", java.util.Arrays.copyOfRange(words, i, i + 6)))) found++;
            }
        }
        return total == 0 ? 1.0 : (double) found / total;
    }

    @Test
    void shouldNeverOrderWorseThanPdfBox_forAnyRealToolPdf() throws Exception {
        for (String name : REAL_TOOL_PDFS) {
            double stored = orderKept(name, realToolText(name, PdfPageTextComposer.Mode.AS_STORED));
            double composed = orderKept(name, realToolText(name, PdfPageTextComposer.Mode.COLUMNS));
            assertThat(composed).as(name).isGreaterThanOrEqualTo(stored - 0.005);
            assertThat(composed).as(name).isGreaterThan(0.9);
        }
    }

    @Test
    void shouldReadAReportWritersRowByRowColumnsInOrder_forAReportLabCanvasPdf() throws Exception {
        assertThat(orderKept("reportlab-rowwise", realToolText("reportlab-rowwise", PdfPageTextComposer.Mode.AS_STORED)))
                .isLessThan(0.6);
        assertThat(orderKept("reportlab-rowwise", realToolText("reportlab-rowwise", PdfPageTextComposer.Mode.COLUMNS)))
                .isGreaterThan(0.98);
    }

    @Test
    void shouldLeavePdfBoxTextAlone_forThreeColumnsASidebarAndALabelValueForm() throws Exception {
        for (String name : List.of("chromium-three-columns", "reportlab-three-columns", "chromium-sidebar-body",
                "chromium-label-value-form")) {
            assertThat(realToolText(name, PdfPageTextComposer.Mode.COLUMNS))
                    .as(name).isEqualTo(realToolText(name, PdfPageTextComposer.Mode.AS_STORED));
        }
    }

    /** A table of PAIRS (Problem | Plan): each cell of two lines, a gap of 26 points between rows, both cells on one baseline. */
    private static List<Line> pairedTable() {
        String[][] pairs = {
            {"1. Type 2 diabetes: HbA1c 62 mmol/mol,|above target on metformin 500 mg daily.", "Increase metformin to 1000 mg twice|daily and repeat HbA1c in 3 months."},
            {"2. Hypertension: BP 148/92 on two|readings, ramipril 5 mg daily.", "Increase ramipril to 10 mg daily,|recheck BP and U&E in 2 weeks."},
            {"3. Chest infection: cough, fever,|crackles at the right base.", "Start amoxicillin 500 mg three times|daily for 5 days, chest x-ray."},
            {"4. Low mood: PHQ-9 score of 12,|no thoughts of self harm.", "Offer talking therapy referral and|review in 4 weeks."}};
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        lines.add(new Line(54, 740, "Problem list and plan (FAKE) written across the whole width of the page for the title line"));
        float y = 700;
        for (String[] pair : pairs) {
            String[] left = pair[0].split("\\|");
            String[] right = pair[1].split("\\|");
            for (int i = 0; i < 2; i++) {
                lines.add(new Line(54, y - 14 * i, left[i]));
                lines.add(new Line(312, y - 14 * i, right[i]));
            }
            y -= 14 + 26;
        }
        return lines;
    }

    @Test
    void shouldKeepPdfBoxText_whenThePageIsATableOfPairs() throws Exception {
        try (PDDocument pdf = page(pairedTable())) {
            assertThat(PdfPageTextComposer.pageText(pdf, 1))
                    .isEqualTo(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED));
        }
    }

    @Test
    void shouldStillReadTwoColumnsInOrder_whenTheirParagraphsDoNotStartOnTheSameLines() throws Exception {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        lines.add(new Line(54, 740, "Consultation note: respiratory clinic, full width title line across the page and past the middle"));
        // paragraph breaks (a 26-point gap) fall after row 2 on the left and after row 4 on the right
        float left = 700;
        for (int i = 0; i < LEFT.size(); i++) {
            lines.add(new Line(54, left, LEFT.get(i)));
            left -= i == 1 ? 14 + 12 : 14;
        }
        float right = 700;
        for (int i = 0; i < RIGHT.size(); i++) {
            lines.add(new Line(312, right, RIGHT.get(i)));
            right -= i == 3 ? 14 + 12 : 14;
        }
        try (PDDocument pdf = page(lines)) {
            assertThat(PdfPageTextComposer.pageText(pdf, 1))
                    .contains(String.join("\n", LEFT) + "\n" + String.join("\n", RIGHT));
        }
    }

    @Test
    void shouldKeepPdfBoxText_forTheRealToolTablesOfPairs() throws Exception {
        for (String name : List.of("paired-reportlab-grid", "paired-reportlab-nogrid", "paired-chromium")) {
            try (var input = PdfPageTextComposerUnitTest.class.getResourceAsStream("/clinical/summary/column-order/" + name + ".pdf");
                 PDDocument pdf = Loader.loadPDF(input.readAllBytes())) {
                assertThat(PdfPageTextComposer.pageText(pdf, 1)).as(name)
                        .isEqualTo(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED));
            }
        }
    }

    @Test
    void shouldKeepPdfBoxText_whenThePageHasTooFewLinesToTellColumns() throws Exception {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        for (int i = 0; i < 3; i++) {
            lines.add(new Line(54, 700 - 14 * i, LEFT.get(i)));
            lines.add(new Line(312, 700 - 14 * i, RIGHT.get(i)));
        }
        try (PDDocument pdf = page(lines)) {
            assertThat(PdfPageTextComposer.pageText(pdf, 1))
                    .isEqualTo(PdfPageTextComposer.pageText(pdf, 1, PdfPageTextComposer.Mode.AS_STORED));
        }
    }
}
