/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.clinical.summary;

import io.github.carlos_emr.CarlosProperties;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.util.HexFormat;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.apache.pdfbox.cos.COSArray;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.common.PDStream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;
import static io.github.carlos_emr.carlos.clinical.summary.ClinicalSummaryTextExtractor.ExtractionBudget;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** What one chart overview may spend on reading stored documents (#3630 review F2). Synthetic text only. */
@Tag("unit")
class ClinicalSummaryExtractionBudgetUnitTest {
    @Test
    void shouldRefuseTheNextDocument_whenTheDocumentCountIsReached() {
        var budget = new ExtractionBudget(2, 1_000_000, Duration.ofMinutes(1));
        assertThat(budget.tryStart(10)).isTrue();
        assertThat(budget.tryStart(10)).isTrue();
        assertThat(budget.tryStart(10)).isFalse();
    }

    @Test
    void shouldRefuseADocument_whenItsBytesWouldPassTheLimitAndReserveNothing() {
        var budget = new ExtractionBudget(10, 100, Duration.ofMinutes(1));
        assertThat(budget.tryStart(60)).isTrue();
        assertThat(budget.tryStart(60)).isFalse();
        // The refused document reserved nothing, so a smaller one still fits.
        assertThat(budget.tryStart(40)).isTrue();
    }

    @Test
    void shouldRefuseEverything_whenTheTimeIsUsedUp() {
        var budget = new ExtractionBudget(10, 1_000_000, Duration.ZERO);
        assertThat(budget.timeLeft()).isFalse();
        assertThat(budget.tryStart(1)).isFalse();
    }

    @Test
    void shouldNotReadAnUnchangedFileAgain_whenItIsViewedASecondTime(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        Path note = documents.resolve("budget-note.txt");
        Files.writeString(note, "Synthetic cached note.");
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var first = new ExtractionBudget(1, 1_000_000, Duration.ofMinutes(1));
            assertThat(ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", first).text())
                    .contains("Synthetic cached note.");
            // A budget with nothing left still gets the cached text: a repeat view costs a stat, not a read.
            var spent = new ExtractionBudget(0, 0, Duration.ofMinutes(1));
            assertThat(ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", spent).text())
                    .contains("Synthetic cached note.");
            // A replaced file (another size) does not match the old entry, and the spent budget now refuses it.
            Files.writeString(note, "Synthetic cached note, replaced with a longer text.");
            var refused = ClinicalSummaryTextExtractor.document("budget-note.txt", "text/plain", spent);
            assertThat(refused.text()).isEmpty();
            assertThat(refused.reason()).isEqualTo(ClinicalSummaryTextExtractor.LIMIT_REASON);
        }
    }

    @Test
    void shouldCaptureChangedPlainText_whenBytesChangeWithoutNewFileStat(@TempDir Path root) throws Exception {
        Path note = root.resolve("FAKE-chart-review.txt");
        Files.writeString(note, "FAKE chart source A.");
        var modified = Files.getLastModifiedTime(note);
        var size = Files.size(note);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(root.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var first = ClinicalSummaryTextExtractor.captureDocument(note.getFileName().toString(), "text/plain");
            assertThat(first.extract().complete()).isTrue();
            assertThat(first.extract().text()).isEqualTo("FAKE chart source A.");
            Files.writeString(note, "FAKE chart source B.");
            Files.setLastModifiedTime(note, modified);
            assertThat(Files.size(note)).isEqualTo(size);
            assertThat(Files.getLastModifiedTime(note)).isEqualTo(modified);
            var changed = ClinicalSummaryTextExtractor.captureDocument(note.getFileName().toString(), "text/plain");
            assertThat(changed.extract().complete()).isTrue();
            assertThat(changed.extract().text()).isEqualTo("FAKE chart source B.");
            assertThat(changed.originalSha256()).isNotEqualTo(first.originalSha256());
            assertThat(changed.originalSha256()).isEqualTo(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(Files.readAllBytes(note))));
        }
    }

    @Test
    void shouldCaptureSameTextButDifferentOriginal_whenPdfChangesWithoutNewFileStat(@TempDir Path root) throws Exception {
        Path note = root.resolve("FAKE-chart-review.pdf");
        byte[] pdfBytes;
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            pdf.addPage(page);
            try (var stream = new PDPageContentStream(pdf, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(72, 720);
                stream.showText("FAKE chart review text.");
                stream.endText();
            }
            pdf.save(output);
            output.writeBytes("\n% FAKE version A\n".getBytes(StandardCharsets.US_ASCII));
            pdfBytes = output.toByteArray();
        }
        Files.write(note, pdfBytes);
        var modified = Files.getLastModifiedTime(note);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(root.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var first = ClinicalSummaryTextExtractor.captureDocument(note.getFileName().toString(), "application/pdf");
            // A PDF can have readable text while still requiring visual review of the original.
            assertThat(first.extract().complete()).isFalse();
            assertThat(first.extract().reason()).contains("Images, handwriting");
            assertThat(first.extract().text()).contains("FAKE chart review text.");
            assertThat(first.originalSha256()).isEqualTo(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(pdfBytes)));
            assertThat(ClinicalSummaryTextExtractor.captureDocument(note.getFileName().toString(), "application/pdf"))
                    .isEqualTo(first);

            pdfBytes[pdfBytes.length - 2] = 'B';
            Files.write(note, pdfBytes);
            Files.setLastModifiedTime(note, modified);
            assertThat(Files.size(note)).isEqualTo(pdfBytes.length);
            assertThat(Files.getLastModifiedTime(note)).isEqualTo(modified);
            var changed = ClinicalSummaryTextExtractor.captureDocument(note.getFileName().toString(), "application/pdf");
            assertThat(changed.extract()).isEqualTo(first.extract());
            assertThat(changed.originalSha256()).isNotEqualTo(first.originalSha256());
            assertThat(changed.originalSha256()).isEqualTo(HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(pdfBytes)));
        }
    }

    @Test
    void shouldRefuseALargeFileWithoutReadingItOrSpendingTheBudget(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        Path large = documents.resolve("budget-large.txt");
        try (var out = Files.newOutputStream(large)) {
            out.write(new byte[9 * 1024 * 1024]);
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var budget = new ExtractionBudget(1, 1_000_000_000L, Duration.ofMinutes(1));
            var result = ClinicalSummaryTextExtractor.document("budget-large.txt", "text/plain", budget);
            assertThat(result.text()).isEmpty();
            assertThat(result.reason()).isEqualTo("This file is too large for the AI to read; open the original.");
            // Nothing was reserved, so the one allowed document is still available.
            assertThat(budget.tryStart(1)).isTrue();
        }
    }

    @Test
    void shouldLeaveALongPdfUnread_whenItHasMorePagesThanTheOverviewReads(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int page = 0; page < 151; page++) pdf.addPage(new PDPage());
            pdf.save(output);
            Files.write(documents.resolve("budget-long.pdf"), output.toByteArray());
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-long.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.complete()).isFalse();
            assertThat(result.reason()).contains("more pages than the AI reads");
        }
    }

    @Test
    void shouldStopAtTheDecodedLimit_whenAPdfStreamInflatesFarBeyondItsSize(@TempDir Path root) throws Exception {
        // A synthetic "decompression bomb": 96 MiB of zero bytes, deflated to well under a megabyte, as the content
        // stream of the only page. Generated here; nothing else is read or kept.
        var compressed = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(compressed, new Deflater(Deflater.BEST_COMPRESSION))) {
            byte[] zeros = new byte[1024 * 1024];
            for (int block = 0; block < 96; block++) deflate.write(zeros);
        }
        assertThat(compressed.size()).isLessThan(1_000_000);
        Path documents = Files.createDirectory(root.resolve("documents"));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            pdf.addPage(page);
            var content = new PDStream(pdf);
            try (var raw = content.getCOSObject().createRawOutputStream()) {
                raw.write(compressed.toByteArray());
            }
            content.getCOSObject().setItem(COSName.FILTER, COSName.FLATE_DECODE);
            page.setContents(content);
            pdf.save(output);
            Files.write(documents.resolve("budget-bomb.pdf"), output.toByteArray());
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-bomb.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.complete()).isFalse();
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
        // The stream was never decoded in full: far less than its 96 MiB was ever held.
        long heapAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        assertThat(heapAfter - heapBefore).isLessThan(64L * 1024 * 1024);
    }

    @Test
    void shouldRefuseTheBomb_whenTwoDeflateLayersHideIt(@TempDir Path root) throws Exception {
        assertLayeredBombRefused(root, 2);
    }

    @Test
    void shouldRefuseTheBomb_whenThreeDeflateLayersHideIt(@TempDir Path root) throws Exception {
        assertLayeredBombRefused(root, 3);
    }

    @Test
    void shouldRefuseAChain_whenAnUnboundableFilterFollowsADeflateLayer(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        var filters = new COSArray();
        filters.add(COSName.FLATE_DECODE);
        filters.add(COSName.RUN_LENGTH_DECODE);
        writePdfWithContent(documents.resolve("budget-chain.pdf"), deflate(new byte[] {1, 2, 3}), filters);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-chain.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
    }

    /** 256 MiB of zeros deflated {@code layers} times: a few kilobytes on disk, far past the limit once decoded. */
    private void assertLayeredBombRefused(Path root, int layers) throws Exception {
        var first = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(first, new Deflater(Deflater.BEST_COMPRESSION))) {
            byte[] zeros = new byte[1024 * 1024];
            for (int block = 0; block < 256; block++) deflate.write(zeros);
        }
        byte[] stored = first.toByteArray();
        for (int layer = 1; layer < layers; layer++) stored = deflate(stored);
        assertThat(stored.length).isLessThan(300_000);
        var filters = new COSArray();
        for (int layer = 0; layer < layers; layer++) filters.add(COSName.FLATE_DECODE);
        Path documents = Files.createDirectory(root.resolve("documents"));
        writePdfWithContent(documents.resolve("budget-layers.pdf"), stored, filters);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-layers.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.complete()).isFalse();
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
        long heapAfter = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        assertThat(heapAfter - heapBefore).isLessThan(64L * 1024 * 1024);
    }

    private static byte[] deflate(byte[] data) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(out, new Deflater(Deflater.BEST_COMPRESSION))) {
            deflate.write(data);
        }
        return out.toByteArray();
    }

    /** A one-page PDF whose only content stream is these raw bytes, with this /Filter entry (a name or an array). */
    private static void writePdfWithContent(Path file, byte[] raw, org.apache.pdfbox.cos.COSBase filter) throws Exception {
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            pdf.addPage(page);
            var content = new PDStream(pdf);
            try (var rawOut = content.getCOSObject().createRawOutputStream()) {
                rawOut.write(raw);
            }
            content.getCOSObject().setItem(COSName.FILTER, filter);
            page.setContents(content);
            pdf.save(output);
            Files.write(file, output.toByteArray());
        }
    }

    @Test
    void shouldLeaveAStreamUnread_whenItsFilterCannotBeBounded(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            pdf.addPage(page);
            var content = new PDStream(pdf);
            try (var raw = content.getCOSObject().createRawOutputStream()) {
                // RunLengthDecode can expand 64 to 1; this check cannot bound it, so the document is refused.
                raw.write(new byte[] {(byte) 129, 0, (byte) 128});
            }
            content.getCOSObject().setItem(COSName.FILTER, COSName.RUN_LENGTH_DECODE);
            page.setContents(content);
            pdf.save(output);
            Files.write(documents.resolve("budget-runlength.pdf"), output.toByteArray());
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-runlength.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
    }

    @Test
    void shouldStillReadAnOrdinaryPdf_withinTheDecodedLimit(@TempDir Path root) throws Exception {
        Path documents = Files.createDirectory(root.resolve("documents"));
        try (var pdf = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            pdf.addPage(page);
            try (var stream = new org.apache.pdfbox.pdmodel.PDPageContentStream(pdf, page)) {
                stream.beginText();
                stream.setFont(new org.apache.pdfbox.pdmodel.font.PDType1Font(
                        org.apache.pdfbox.pdmodel.font.Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(40, 700);
                stream.showText("Synthetic ordinary note: no known allergies");
                stream.endText();
            }
            pdf.save(output);
            Files.write(documents.resolve("budget-ordinary.pdf"), output.toByteArray());
        }
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("budget-ordinary.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).contains("no known allergies");
        }
    }
}
