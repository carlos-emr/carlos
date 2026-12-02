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
