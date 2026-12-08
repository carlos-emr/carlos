/* SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A scanned (image-only) page has no text, so a summary made from a PDF that holds one must never be silently short of it: the
 * disclosure names the pages that were not read (wording review of 3 Dec 2026). FAKE PDFs, built here, with a drawn picture
 * where a scan would be.
 */
@Tag("unit")
class ClinicalSummaryPdfEmptyPagesUnitTest {
    /** A PDF of {@code pages} pages: the ones in {@code imageOnly} hold only a picture, the rest one line of FAKE text. */
    private static byte[] pdf(int pages, Set<Integer> imageOnly) throws Exception {
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            BufferedImage scan = new BufferedImage(240, 140, BufferedImage.TYPE_INT_RGB);
            Graphics2D pen = scan.createGraphics();
            pen.setColor(Color.LIGHT_GRAY);
            pen.fillRect(0, 0, 240, 140);
            pen.setColor(Color.DARK_GRAY);
            pen.fillRect(20, 20, 200, 12);   // a "line of print" that is only pixels
            pen.dispose();
            for (int number = 1; number <= pages; number++) {
                var page = new PDPage();
                pdf.addPage(page);
                try (var stream = new PDPageContentStream(pdf, page)) {
                    if (imageOnly.contains(number)) {
                        stream.drawImage(LosslessFactory.createFromImage(pdf, scan), 60, 600);
                    } else {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.newLineAtOffset(40, 700);
                        stream.showText("FAKE readable page " + number);
                        stream.endText();
                    }
                }
            }
            pdf.save(output);
            return output.toByteArray();
        }
    }

    private static ClinicalSummaryTextExtractor.Extract read(int pages, Set<Integer> imageOnly) throws Exception {
        return ClinicalSummaryTextExtractor.bytes(pdf(pages, imageOnly), "application/pdf");
    }

    private static final String VISUAL = "Images, handwriting and visual layout require review of the original.";

    @Test
    void shouldNameThePage_whenOneScannedPageHasNoText() throws Exception {
        var result = read(3, Set.of(2));
        assertThat(result.text()).contains("FAKE readable page 1", "FAKE readable page 3").doesNotContain("FAKE readable page 2");
        assertThat(result.complete()).isFalse();
        assertThat(result.reason()).isEqualTo("Page 2 had no readable text (a scan, for example) and is not in this summary. " + VISUAL);
    }

    @Test
    void shouldNameBothPages_whenTwoScannedPagesHaveNoText() throws Exception {
        var result = read(9, Set.of(3, 7));
        assertThat(result.reason()).isEqualTo(
                "Pages 3 and 7 had no readable text (a scan, for example) and are not in this summary. " + VISUAL);
        assertThat(result.text()).contains("FAKE readable page 1", "FAKE readable page 9");
    }

    @Test
    void shouldListThreePagesWithCommas_whenThreeScannedPagesHaveNoText() throws Exception {
        assertThat(read(7, Set.of(2, 4, 6)).reason()).startsWith("Pages 2, 4 and 6 had no readable text");
    }

    @Test
    void shouldNameTheFirstTenAndCountTheRest_whenManyPagesHaveNoText() throws Exception {
        var result = read(14, Set.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));
        assertThat(result.reason()).startsWith("Pages 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 and 2 more had no readable text");
        assertThat(result.text()).contains("FAKE readable page 13", "FAKE readable page 14");
    }

    @Test
    void shouldSayNothingWasRead_whenEveryPageIsAScan() throws Exception {
        var result = read(3, Set.of(1, 2, 3));
        assertThat(result.text()).isEmpty();
        assertThat(result.complete()).isFalse();
        // On #3630 alone this is the sentence below; on the chain #6454's NO_TEXT_LAYER answers first ("a scanned or image-only
        // document"). Either says it is a scan and neither claims the PDF was read, so the test holds in both places.
        assertThat(result.reason()).contains("scan").doesNotContain("extracted from every page").doesNotContain("not in this summary");
    }

    @Test
    void shouldSaySoPlainly_whenEveryPageHadText() throws Exception {
        var result = read(3, Set.of());
        assertThat(result.reason()).isEqualTo("PDF text was extracted from every page. " + VISUAL);
    }

    @Test
    void shouldNeverPutDocumentTextInTheDisclosure_onlyPageNumbers() throws Exception {
        assertThat(read(3, Set.of(2)).reason()).doesNotContain("FAKE");
    }
}
