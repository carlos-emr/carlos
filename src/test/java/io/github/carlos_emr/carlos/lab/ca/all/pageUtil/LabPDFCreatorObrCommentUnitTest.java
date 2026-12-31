/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.lab.ca.all.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.assertj.core.data.Offset;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.RETURNS_SMART_NULLS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Prints a TRUENORTH report's HTML OBR comment through {@link LabPDFCreator} (issue #5046).
 *
 * <p>The creator cast the elements {@code HTMLWorker.parseToList} returns to {@code String}, so a
 * TRUENORTH report with an OBR comment failed with a ClassCastException instead of printing, and
 * its text was in OpenPDF's default, non-embedded Helvetica. The comment is synthetic.
 *
 * <p>Also prints several plain OBR comments (issue #6925): each must sit on a row of its own at the
 * same indent. The comment span was read back from the shared cell and shrank by one column per
 * comment, so from the second comment on the rows no longer filled the table and comments shared
 * rows at shifting positions.
 */
@Tag("unit")
@Tag("report")
class LabPDFCreatorObrCommentUnitTest {
    @Test
    void shouldStyleRepeatedFlags_usingTheSameClassificationAsTheChart() {
        var handler = mock(MessageHandler.class);
        when(handler.getOBXAbnormalFlag(0, 0)).thenReturn("A~AA", "N~LL", "N");
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.RED, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.BLUE, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.BLACK, LabPDFCreator.getTextColor(handler, 0, 0));
    }

    @Test
    void shouldStyleHighAndLowWordFlags_consistentWithChartClassification() {
        var handler = mock(MessageHandler.class);
        when(handler.getOBXAbnormalFlag(0, 0)).thenReturn("HIGH", "LOW", "L~HIGH", "N~LOW", "HIGH~N");
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.RED, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.BLUE, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.RED, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.BLUE, LabPDFCreator.getTextColor(handler, 0, 0));
        org.junit.jupiter.api.Assertions.assertEquals(java.awt.Color.RED, LabPDFCreator.getTextColor(handler, 0, 0));
    }

    @Test
    @DisplayName("should print a TRUENORTH HTML comment's text in embedded fonts, in any script")
    void shouldPrintTrueNorthComment_withEmbeddedFonts() throws Exception {
        MessageHandler handler = mock(MessageHandler.class, RETURNS_SMART_NULLS);
        when(handler.getMsgType()).thenReturn("TRUENORTH");
        when(handler.getHeaders()).thenReturn(new ArrayList<>(List.of("CHEM")));
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBRName(0)).thenReturn("FAKE Chemistry");
        when(handler.getOBRCommentHeader(0)).thenReturn("CHEM");
        when(handler.getOBRCommentCount(0)).thenReturn(1);
        when(handler.getOBRComment(0, 0)).thenReturn("<p>FAKE-备注 &lt;5 mmol/L</p>"
                + "<img src='http://127.0.0.1:9876/image'/><img src='file:///etc/passwd'/>"
                + "<p>さくら <b>repeat</b></p>");
        when(handler.getPatientName()).thenReturn("FAKE-陈, 小明");

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(output);
        creator.setHandler(handler);
        // Intercept the OpenPDF entry point for both local files and network URLs.
        try (var images = org.mockito.Mockito.mockStatic(org.openpdf.text.Image.class)) {
            creator.printPdf();
            images.verify(() -> org.openpdf.text.Image.getInstance(org.mockito.ArgumentMatchers.anyString()),
                    org.mockito.Mockito.never());
            images.verify(() -> org.openpdf.text.Image.getInstance(org.mockito.ArgumentMatchers.any(java.net.URL.class)),
                    org.mockito.Mockito.never());
        }

        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            for (var page : pdf.getPages()) {
                for (var name : page.getResources().getFontNames()) {
                    assertThat(page.getResources().getFont(name).isEmbedded()).as("font %s", name).isTrue();
                }
            }
            assertThat(new PDFTextStripper().getText(pdf).replaceAll("\\s+", " "))
                    .contains("FAKE-备注 <5 mmol/L", "さくら repeat", "FAKE-陈, 小明");
        }
    }

    @Test
    @DisplayName("should print every OBR comment on its own full-width row at one indent")
    void shouldPrintEachObrComment_onOwnRowAtSameIndent() throws Exception {
        // Same length, digits only after a common prefix: the bundled face's digits share one width, so
        // the comments print at one position exactly when their cells do.
        List<String> comments = List.of("FAKE-NOTE-1111", "FAKE-NOTE-2222", "FAKE-NOTE-3333", "FAKE-NOTE-4444");
        MessageHandler handler = mock(MessageHandler.class, RETURNS_SMART_NULLS);
        when(handler.getMsgType()).thenReturn("CML");
        when(handler.getHeaders()).thenReturn(new ArrayList<>(List.of("CHEM")));
        when(handler.getOBRCount()).thenReturn(1);
        when(handler.getOBRName(0)).thenReturn("FAKE Chemistry");
        when(handler.getOBRCommentHeader(0)).thenReturn("CHEM");
        when(handler.getOBRCommentCount(0)).thenReturn(comments.size());
        for (int k = 0; k < comments.size(); k++) {
            when(handler.getOBRComment(0, k)).thenReturn(comments.get(k));
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(output);
        creator.setHandler(handler);
        creator.printPdf();

        Map<String, TextPosition> starts = firstGlyphOf(output.toByteArray(), comments);
        assertThat(starts).containsOnlyKeys(comments);
        TextPosition first = starts.get(comments.get(0));
        for (String comment : comments) {
            TextPosition start = starts.get(comment);
            assertThat(start.getXDirAdj()).as("indent of %s", comment).isCloseTo(first.getXDirAdj(), Offset.offset(0.5f));
        }
        assertThat(starts.values().stream().map(position -> Math.round(position.getYDirAdj())).distinct())
                .as("each comment on a row of its own").hasSize(comments.size());
    }

    @Test
    @DisplayName("should print OBX and OBR comments cleanly on a 3-column unstructured PATHL7 table")
    void shouldPrintObxAndObrComments_onThreeColumnUnstructuredPathl7Table() throws Exception {
        String hl7 = String.join("\r",
                "MSH|^~\\&|FAKELAB|TEST|CARLOS|CLINIC|20260310120000||ORU^R01|FAKE-PDF-1|P|2.3",
                "PID|1|9999999999|9999999999||FAKE^PATIENT||19800102|F",
                "OBR|1||FAKEACC|CELLPATH^CELLPATH|||20260310080000|||||||||||||||||CELLPATH|F",
                "NTE|1|L|FAKE-OBR-NOTE-1111",
                "OBX|1|FT|CODE1^Biopsy Line||FAKE biopsy line one||||||F|||20260310080000",
                "NTE|1|L|FAKE-OBX-NOTE-2222",
                "OBX|2|FT|CODE1^Biopsy Line||FAKE biopsy line two||||||F|||20260310080000") + "\r";
        var handler = new io.github.carlos_emr.carlos.lab.ca.all.parsers.PATHL7Handler();
        handler.init(hl7);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        LabPDFCreator creator = new LabPDFCreator();
        creator.setOs(output);
        creator.setHandler(handler);
        creator.printPdf();

        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            String text = new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
            assertThat(text).contains("FAKE biopsy line one", "FAKE biopsy line two",
                    "FAKE-OBX-NOTE-2222", "FAKE-OBR-NOTE-1111");
        }
    }

    /** The first glyph of each marker word, as PDFBox lays the page out. */
    private static Map<String, TextPosition> firstGlyphOf(byte[] pdfBytes, List<String> markers) throws IOException {
        Map<String, TextPosition> starts = new LinkedHashMap<>();
        try (var pdf = Loader.loadPDF(pdfBytes)) {
            PDFTextStripper stripper = new PDFTextStripper() {
                @Override
                protected void writeString(String text, List<TextPosition> positions) {
                    for (String marker : markers) {
                        int at = text.indexOf(marker);
                        if (at >= 0 && !starts.containsKey(marker)) {
                            starts.put(marker, positions.get(at));
                        }
                    }
                }
            };
            stripper.getText(pdf);
        }
        return starts;
    }
}
