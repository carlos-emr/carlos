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
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import org.apache.pdfbox.pdfwriter.compress.CompressParameters;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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

/**
 * The raw-byte scan that runs before PDFBox opens a PDF (#3630 review F2): a PDF whose page tree sits in an object
 * stream that decodes to hundreds of megabytes must be refused without PDFBox seeing it, ordinary PDF 1.5 files with
 * small object streams must still read, and syntax tricks must not hide a stream from the scan. FAKE, synthetic data.
 */
@Tag("unit")
class PdfDecodedSizeCheckUnitTest {
    private static final long LIMIT = 16L * 1024 * 1024;
    private static final int MIB = 1024 * 1024;

    private static byte[] deflateZeros(int mebibytes, byte[] prefix) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(out, new Deflater(Deflater.BEST_COMPRESSION))) {
            deflate.write(prefix);
            byte[] zeros = new byte[MIB];
            for (int block = 0; block < mebibytes; block++) deflate.write(zeros);
        }
        return out.toByteArray();
    }

    private static byte[] ascii(String text) {
        return text.getBytes(StandardCharsets.ISO_8859_1);
    }

    private static byte[] concat(byte[]... parts) {
        var out = new ByteArrayOutputStream();
        for (byte[] part : parts) out.writeBytes(part);
        return out.toByteArray();
    }

    /** A PDF 1.5 shell holding one stream object whose dictionary text and data are given. */
    private static byte[] streamObject(String dictionaryText, byte[] data) {
        return concat(ascii("%PDF-1.5\n1 0 obj\n" + dictionaryText + "\nstream\n"), data, ascii("\nendstream\nendobj\n"));
    }

    /** Agent 4's blocker shape: objects 2 and 3 (the page tree) live in an object stream, reached through an XRef stream. */
    private static byte[] pageTreeInsideAnObjectStream(int decodedMebibytes) throws Exception {
        String pages = "<< /Type /Pages /Kids [3 0 R] /Count 1 >>";
        String page = "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Resources << /Font << /F1 6 0 R >> >> /Contents 4 0 R >>";
        String header = "2 0 3 " + (pages.length() + 1) + " ";
        byte[] objectStreamData = deflateZeros(decodedMebibytes, ascii(header + pages + "\n" + page + "\n"));
        byte[] text = ascii("BT /F1 12 Tf 72 720 Td (FAKE object stream document.) Tj ET\n");
        var body = new ByteArrayOutputStream();
        var offsets = new int[8];
        body.writeBytes(ascii("%PDF-1.5\n"));
        offsets[1] = body.size();
        body.writeBytes(ascii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n"));
        offsets[4] = body.size();
        body.writeBytes(concat(ascii("4 0 obj\n<< /Length " + text.length + " >>\nstream\n"), text, ascii("\nendstream\nendobj\n")));
        offsets[5] = body.size();
        body.writeBytes(concat(ascii("5 0 obj\n<< /Type /ObjStm /N 2 /First " + header.length() + " /Filter /FlateDecode /Length "
                + objectStreamData.length + " >>\nstream\n"), objectStreamData, ascii("\nendstream\nendobj\n")));
        offsets[6] = body.size();
        body.writeBytes(ascii("6 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n"));
        offsets[7] = body.size();
        var entries = new ByteArrayOutputStream();
        entries.writeBytes(new byte[] {0, 0, 0, 0, 0, (byte) 0xff, (byte) 0xff});
        for (int number = 1; number < 8; number++) {
            if (number == 2 || number == 3) {
                entries.writeBytes(new byte[] {2, 0, 0, 0, 5, 0, (byte) (number - 2)});
            } else {
                int offset = offsets[number];
                entries.writeBytes(new byte[] {1, (byte) (offset >>> 24), (byte) (offset >>> 16), (byte) (offset >>> 8), (byte) offset, 0, 0});
            }
        }
        body.writeBytes(concat(ascii("7 0 obj\n<< /Type /XRef /Size 8 /W [1 4 2] /Index [0 8] /Root 1 0 R /Length " + entries.size()
                + " >>\nstream\n"), entries.toByteArray(), ascii("\nendstream\nendobj\nstartxref\n" + offsets[7] + "\n%%EOF\n")));
        return body.toByteArray();
    }

    private static Path store(Path root, String name, byte[] pdf) throws Exception {
        Path documents = Files.createDirectories(root.resolve("documents"));
        Files.write(documents.resolve(name), pdf);
        return documents;
    }

    @Test
    void shouldRefuseWithoutOpeningTheFile_whenThePageTreeSitsInAnObjectStreamThatDecodesToHundredsOfMebibytes(@TempDir Path root)
            throws Exception {
        byte[] pdf = pageTreeInsideAnObjectStream(256);
        assertThat(pdf.length).isLessThan(2 * MIB);
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(pdf, LIMIT)).isFalse();
        Path documents = store(root, "pagetree-bomb.pdf", pdf);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("pagetree-bomb.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).isEmpty();
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
        assertThat(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() - heapBefore).isLessThan(64L * MIB);
    }

    /** The single-document route (part 1's AiDocumentSummary2Action) calls this two-argument overload. */
    @Test
    void shouldRefuseABombThroughTheTwoArgumentEntryPoint_thatTheSingleDocumentRouteUses(@TempDir Path root) throws Exception {
        Path documents = store(root, "route-bomb.pdf", pageTreeInsideAnObjectStream(256));
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("route-bomb.pdf", "application/pdf");
            assertThat(result.text()).isEmpty();
            assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        }
    }

    /** The reviewed summary reads bytes it already holds; that entry point used to open any PDF with no limit at all. */
    @Test
    void shouldRefuseABombThroughTheInMemoryEntryPoint_thatTheReviewedRouteUses() throws Exception {
        byte[] pdf = pageTreeInsideAnObjectStream(256);
        long heapBefore = Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
        var result = ClinicalSummaryTextExtractor.bytes(pdf, "application/pdf");
        assertThat(result.text()).isEmpty();
        assertThat(result.complete()).isFalse();
        assertThat(result.reason()).isEqualTo(ClinicalSummaryTextExtractor.DECODED_LIMIT_REASON);
        assertThat(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() - heapBefore).isLessThan(64L * MIB);
    }

    /**
     * The reviewed route's exact-bytes capture (DocumentSummaryReviewBinding.captureOwned) extracts through the in-memory
     * entry point: a bomb is captured as unreadable, and no review draft can be prepared from it, so no model is asked.
     */
    @Test
    void shouldCaptureABombAsUnreadable_andRefuseToPrepareAReviewFromIt() throws Exception {
        byte[] pdf = pageTreeInsideAnObjectStream(256);
        var scope = new DocumentSummaryReviewBinding.Scope("FAKE-clinic", 7, 11);
        var metadata = new DocumentSummaryReviewBinding.Metadata("FAKE-bomb.pdf", "application/pdf", "FAKE bomb", 1234L);
        var summary = ClinicalSummaryAgentProtocol.JSON.createObjectNode().put("overview", "FAKE object stream document.");
        summary.putArray("points").addObject().put("text", "FAKE object stream document.")
                .putArray("evidence").add("FAKE object stream document.");
        try (var captured = DocumentSummaryReviewBinding.captureOwned(scope, metadata, pdf)) {
            // SHA-256 of the empty string: nothing was extracted from the bomb.
            assertThat(captured.source().extractedTextSha256())
                    .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
            assertThatThrownBy(() -> new DocumentSummaryReviewBinding().prepare(captured.source(),
                    new DocumentSummary(summary), "FAKE-local-test", "en"))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Readable source text is required");
        }
    }

    @Test
    void shouldRefuseMoreThan150Pages_throughTheInMemoryEntryPoint() throws Exception {
        byte[] pdf;
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (int page = 0; page < 151; page++) document.addPage(new PDPage());
            document.save(output);
            pdf = output.toByteArray();
        }
        var result = ClinicalSummaryTextExtractor.bytes(pdf, "application/pdf");
        assertThat(result.text()).isEmpty();
        assertThat(result.reason()).contains("more pages");
    }

    @Test
    void shouldAcceptTheSameShape_whenTheObjectStreamIsSmall() throws Exception {
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(pageTreeInsideAnObjectStream(1), LIMIT)).isTrue();
    }

    @Test
    void shouldStillReadAnOrdinaryPdf15WithObjectStreams(@TempDir Path root) throws Exception {
        byte[] pdf;
        try (var document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            var page = new PDPage();
            document.addPage(page);
            try (var stream = new PDPageContentStream(document, page)) {
                stream.beginText();
                stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                stream.newLineAtOffset(40, 700);
                stream.showText("Synthetic compressed note: no known allergies");
                stream.endText();
            }
            document.save(output, CompressParameters.DEFAULT_COMPRESSION);
            pdf = output.toByteArray();
        }
        assertThat(new String(pdf, StandardCharsets.ISO_8859_1)).contains("/ObjStm");
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(pdf, LIMIT)).isTrue();
        Path documents = store(root, "ordinary15.pdf", pdf);
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("DOCUMENT_DIR")).thenReturn(documents.toString());
        try (MockedStatic<CarlosProperties> settings = mockStatic(CarlosProperties.class)) {
            settings.when(CarlosProperties::getInstance).thenReturn(properties);
            var result = ClinicalSummaryTextExtractor.document("ordinary15.pdf", "application/pdf", ExtractionBudget.display());
            assertThat(result.text()).contains("no known allergies");
        }
    }

    @Test
    void shouldRefuseAFilterThatIsNotADirectNameOrArrayOfNames() {
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(
                streamObject("<< /Filter 9 0 R /Length 3 >>", ascii("abc")), LIMIT)).isFalse();
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(
                streamObject("<< /Filter (FlateDecode) /Length 3 >>", ascii("abc")), LIMIT)).isFalse();
    }

    @Test
    void shouldNotBeFooledBySyntax_thatHidesAFilterFromAPlainSearch() throws Exception {
        byte[] bomb = deflateZeros(64, new byte[0]);
        // A name written with #xx escapes, a string holding "obj" and ">>" before the filter, a comment between the
        // dictionary and "stream", a filter array: each must still be seen as a 64 MiB deflate stream.
        String[] dictionaries = {
            "<< /Fil#74er /Fl#61teDecode >>",
            "<< /Title (see 1 0 obj >> stream) /Filter /FlateDecode >>",
            "<< /Filter [ /FlateDecode ] >>",
            "<< /Filter /FlateDecode >> % a comment\n",
            "<< /Filter /FlateDecode /Nested << /A [ 1 2 (x) ] >> >>"
        };
        for (String dictionary : dictionaries) {
            assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject(dictionary, bomb), LIMIT)).as(dictionary).isFalse();
        }
    }

    @Test
    void shouldRefuseAnUnboundableChain_orADeflateHiddenBehindAnotherFilter() throws Exception {
        byte[] bomb = deflateZeros(64, new byte[0]);
        for (String dictionary : new String[] {
                "<< /Filter [/ASCIIHexDecode /FlateDecode] >>", "<< /Filter [/LZWDecode] >>", "<< /Filter [/DCTDecode /FlateDecode] >>"}) {
            assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject(dictionary, bomb), LIMIT)).as(dictionary).isFalse();
        }
    }

    @Test
    void shouldRefuseAStreamCutShortByAPlantedEndstream() throws Exception {
        byte[] bomb = deflateZeros(64, new byte[0]);
        byte[] cut = concat(java.util.Arrays.copyOf(bomb, bomb.length / 2), ascii("\nendstream\n"), java.util.Arrays.copyOfRange(bomb, bomb.length / 2, bomb.length));
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject("<< /Filter /FlateDecode >>", cut), LIMIT)).isFalse();
    }

    @Test
    void shouldFindAnObjectStreamHiddenInsideAnotherStreamsData() throws Exception {
        // PDFBox follows xref offsets, and an offset may point into the middle of another stream's bytes: an object
        // stream header placed there is invisible to a scan that skips each stream's data.
        byte[] bomb = deflateZeros(64, new byte[0]);
        byte[] hidden = concat(ascii("5 0 obj\n<< /Type /ObjStm /N 1 /First 4 /Filter /FlateDecode >>\nstream\n"), bomb);
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject("<< /Length 9 >>", hidden), LIMIT)).isFalse();
        // The same hidden header with a small stream is read and passes.
        byte[] small = concat(ascii("5 0 obj\n<< /Type /ObjStm /N 1 /First 4 /Filter /FlateDecode >>\nstream\n"), deflateZeros(1, new byte[0]));
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject("<< /Length 9 >>", small), LIMIT)).isTrue();
    }

    /** Agent 2's probe shape: the header of a bomb object sits inside a literal string of another object. */
    @Test
    void shouldFindAnObjectHeaderInsideADictionaryString() throws Exception {
        // ASCIIHexDecode keeps the compressed bytes legal inside a string, as in the probe that opened a 600 MiB object
        // stream; the scan must read the hidden header (and refuse its unboundable filter chain), not skip the string.
        byte[] bomb = deflateZeros(64, new byte[0]);
        String hex = java.util.HexFormat.of().formatHex(bomb) + ">";
        byte[] hiddenBomb = ascii("1 0 obj\n<< /Note ( 4 0 obj\n<< /Type /ObjStm /N 1 /First 4 /Filter [/ASCIIHexDecode /FlateDecode] >>\n"
                + "stream\n" + hex + "\nendstream\nendobj\n) >>\nendobj\n");
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(concat(ascii("%PDF-1.5\n"), hiddenBomb), LIMIT)).isFalse();
        // A small, plainly bounded stream hidden the same way is read and passes.
        byte[] hiddenSmall = ascii("1 0 obj\n<< /Note ( 4 0 obj\n<< /Length 3 >>\nstream\nabc\nendstream\nendobj\n) >>\nendobj\n");
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(concat(ascii("%PDF-1.5\n"), hiddenSmall), LIMIT)).isTrue();
        // And one inside a hex string (the lexer skips to the closing >) is not mistaken for a header either way.
        byte[] hexString = ascii("%PDF-1.5\n1 0 obj\n<< /Note <4 0 obj 00> >>\nendobj\n");
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(hexString, LIMIT)).isTrue();
    }

    @Test
    void shouldRefuseWithinBoundedWork_whenEveryNestedHeaderReparsesTheRestOfTheFile() {
        // obj<< /S ( obj<< /S ( ... ) >> ) >>, k deep: each header inside the string parses a dictionary that runs to
        // its own closing parenthesis, so reading every one is quadratic; the work cap refuses it instead.
        int depth = 3000;
        var text = new StringBuilder("%PDF-1.5\n");
        for (int level = 0; level < depth; level++) text.append("1 0 obj<< /S (");
        for (int level = 0; level < depth; level++) text.append(") >> ");
        long started = System.nanoTime();
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(ascii(text.toString()), LIMIT)).isFalse();
        assertThat((System.nanoTime() - started) / 1_000_000).isLessThan(5_000);
    }

    @Test
    void shouldStillAcceptAFileOfManyOrdinaryObjects() throws Exception {
        byte[] small = deflateZeros(0, ascii("BT (FAKE) Tj ET"));
        var many = new ByteArrayOutputStream();
        many.writeBytes(ascii("%PDF-1.5\n"));
        for (int i = 1; i <= 5000; i++) {
            many.writeBytes(concat(ascii(i + " 0 obj\n<< /Filter /FlateDecode /Length " + small.length + " >>\nstream\n"), small,
                    ascii("\nendstream\nendobj\n")));
        }
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(many.toByteArray(), LIMIT)).isTrue();
    }

    @Test
    void shouldRefuseALongFilterArrayWithoutThrowing_andAcceptARealisticChain() throws Exception {
        // Agent 2's Probe1: a /Filter array of thousands of FlateDecode names raised StackOverflowError out of the scan.
        for (int layers : new int[] {5, 9, 3000, 100_000}) {
            var dictionary = new StringBuilder("<< /Filter [");
            for (int layer = 0; layer < layers; layer++) dictionary.append("/FlateDecode ");
            dictionary.append("] >>");
            assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject(dictionary.toString(), ascii("xxxxxxxxxx")), LIMIT))
                    .as(layers + " layers").isFalse();
        }
        assertThat(PdfDecodedSizeCheck.decodedSize(java.util.Collections.nCopies(5000, "FlateDecode"), 10,
                () -> new java.io.ByteArrayInputStream(new byte[10]), LIMIT)).isEqualTo(-1);
        // Four real deflate layers over a small payload are still read and counted.
        byte[] layered = ascii("FAKE");
        for (int layer = 0; layer < PdfDecodedSizeCheck.MAX_DEFLATE_LAYERS; layer++) {
            var out = new ByteArrayOutputStream();
            try (var deflate = new DeflaterOutputStream(out)) {
                deflate.write(layered);
            }
            layered = out.toByteArray();
        }
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(
                streamObject("<< /Filter [/FlateDecode /FlateDecode /FlateDecode /FlateDecode] >>", layered), LIMIT)).isTrue();
    }

    @Test
    void shouldCountEveryDeflateLayer() throws Exception {
        byte[] once = deflateZeros(64, new byte[0]);
        var twice = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(twice, new Deflater(Deflater.BEST_COMPRESSION))) {
            deflate.write(once);
        }
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(
                streamObject("<< /Filter [/FlateDecode /FlateDecode] >>", twice.toByteArray()), LIMIT)).isFalse();
    }

    @Test
    void shouldAcceptSmallStreams_andTotalThemAcrossTheDocument() throws Exception {
        byte[] small = deflateZeros(1, new byte[0]);
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(
                streamObject("<< /Filter /FlateDecode >>", small), LIMIT)).isTrue();
        // Twenty such streams decode to 20 MiB in all, past the 16 MiB total.
        var many = new ByteArrayOutputStream();
        many.writeBytes(ascii("%PDF-1.5\n"));
        for (int i = 1; i <= 20; i++) {
            many.writeBytes(concat(ascii(i + " 0 obj\n<< /Filter /FlateDecode >>\nstream\n"), small, ascii("\nendstream\nendobj\n")));
        }
        assertThat(PdfDecodedSizeCheck.rawStreamsWithinLimit(many.toByteArray(), LIMIT)).isFalse();
    }

    private static byte[] bytes(int... values) {
        var out = new ByteArrayOutputStream();
        for (int value : values) out.write(value);
        return out.toByteArray();
    }

    /** A one-component baseline frame header with the given size. */
    private static byte[] frame(int width, int height) {
        return bytes(0xFF, 0xC0, 0, 11, 8, height >> 8, height, width >> 8, width, 1, 1, 0x11, 0);
    }

    private static byte[] scanAndEnd() {
        return bytes(0xFF, 0xDA, 0, 8, 1, 1, 0, 0, 63, 0, 0, 0xFF, 0xD9);
    }

    /** A JPEG's headers up to its scan: an application segment, then a frame header with the given size. */
    private static byte[] jpegHeader(int width, int height) {
        return concat(bytes(0xFF, 0xD8, 0xFF, 0xE0, 0, 4, 0, 0), frame(width, height), scanAndEnd());
    }

    /** Two frame headers, arranged so that the decoder reads the first size and a walk over segments the second. */
    private static byte[] jpegWithTwoSizes(int decoderSize, int otherSize) {
        return concat(bytes(0xFF, 0xD8, 0xFF, 0, 0, 19), frame(decoderSize, decoderSize), bytes(0xFF, 0xFE, 0, 15),
                frame(otherSize, otherSize), scanAndEnd());
    }

    private static byte[] deflated(byte[] data) throws Exception {
        var out = new ByteArrayOutputStream();
        try (var deflate = new DeflaterOutputStream(out)) {
            deflate.write(data);
        }
        return out.toByteArray();
    }

    private static boolean accepted(String dictionaryText, byte[] data) {
        return PdfDecodedSizeCheck.rawStreamsWithinLimit(streamObject(dictionaryText, data), LIMIT);
    }

    @Test
    void shouldRefusePdf_whenAnObjectStreamUsesAnImageCodec() {
        assertThat(accepted("<< /Type /ObjStm /N 1 /First 4 /Filter /CCITTFaxDecode"
                + " /DecodeParms << /Columns 1000000 >> /Height 2000 /Length 4 >>", new byte[4])).isFalse();
        // The same refusal for an ordinary-sized picture: it is the kind of stream that is wrong.
        assertThat(accepted("<< /Type /ObjStm /N 1 /First 4 /Filter /DCTDecode >>", jpegHeader(10, 10))).isFalse();
        assertThat(accepted("<< /N 1 /First 4 /Filter /DCTDecode >>", jpegHeader(10, 10))).isFalse();
        assertThat(accepted("<< /W [1 2 1] /Filter /DCTDecode >>", jpegHeader(10, 10))).isFalse();
    }

    @Test
    void shouldRefusePdf_whenAFaxImageDeclaresMorePixelsThanAnyScan() throws Exception {
        for (String dictionary : new String[] {
                "<< /Filter /CCITTFaxDecode /DecodeParms << /Columns 1000000 >> /Height 2000 >>",
                "<< /Filter /CCF /DP << /Columns 1000000 >> /H 2000 >>",
                "<< /Filter /CCITTFaxDecode /DecodeParms << /Columns 1728 >> /Height 100 /DP << /Columns 1000000 >> >>",
                "<< /Filter /CCITTFaxDecode /DecodeParms << /Rows 1000000 >> >>",
                "<< /Filter /CCITTFaxDecode /Height 0 /H 1 /DecodeParms << /Rows 1000000 >> >>"}) {
            assertThat(accepted(dictionary, new byte[4])).as(dictionary).isFalse();
        }
        assertThat(accepted("<< /Filter [/FlateDecode /CCITTFaxDecode] /DecodeParms [null << /Columns 30000 >>] /Height 30000 >>",
                deflated(new byte[4]))).isFalse();
    }

    @Test
    void shouldRefusePdf_whenAJpegHeaderDeclaresMorePixelsThanAnyScan() throws Exception {
        assertThat(accepted("<< /Subtype /Image /Filter /DCTDecode >>", jpegHeader(20000, 20000))).isFalse();
        assertThat(accepted("<< /Filter [/FlateDecode /DCTDecode] >>", deflated(jpegHeader(20000, 20000)))).isFalse();
    }

    @Test
    void shouldRefusePdf_whenAPictureSizeCannotBeRead() {
        assertThat(accepted("<< /Filter /CCITTFaxDecode /DecodeParms << /Columns 9 0 R >> /Height 100 >>", new byte[4])).isFalse();
        assertThat(accepted("<< /Filter /CCITTFaxDecode /DecodeParms 9 0 R /Height 100 >>", new byte[4])).isFalse();
        assertThat(accepted("<< /Filter /CCITTFaxDecode /Height -4294000000 >>", new byte[4])).isFalse();
        assertThat(accepted("<< /Filter /DCTDecode >>", ascii("FAKE, not a JPEG"))).isFalse();
        assertThat(accepted("<< /Filter /DCTDecode >>", jpegHeader(2550, 0))).isFalse();
    }

    @Test
    void shouldStillAcceptScannedPages_atOrdinaryFaxAndJpegSizes() throws Exception {
        assertThat(accepted("<< /Subtype /Image /Width 1728 /Height 2200 /Filter /CCITTFaxDecode"
                + " /DecodeParms << /K -1 /Columns 1728 /Rows 2200 >> >>", new byte[4])).isTrue();
        assertThat(accepted("<< /Height 2200 /Filter [/FlateDecode /CCITTFaxDecode] /DecodeParms [null << /K -1 >>] >>",
                deflated(new byte[4]))).isTrue();
        assertThat(accepted("<< /Subtype /Image /Filter /DCTDecode >>", jpegHeader(2550, 3300))).isTrue();
        var picture = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(850, 1100,
                java.awt.image.BufferedImage.TYPE_BYTE_GRAY), "jpg", picture);
        assertThat(accepted("<< /Subtype /Image /Filter /DCTDecode >>", picture.toByteArray())).isTrue();
        assertThat(accepted("<< /Filter [/FlateDecode /DCTDecode] >>", deflated(picture.toByteArray()))).isTrue();
    }

    @Test
    void shouldRefusePdf_whenTheDecoderReadsALargerJpegThanItAppears() throws Exception {
        assertThat(accepted("<< /Filter /DCTDecode >>", jpegWithTwoSizes(20000, 10))).isFalse();
        assertThat(accepted("<< /Filter [/FlateDecode /DCTDecode] >>", deflated(jpegWithTwoSizes(20000, 10)))).isFalse();
        // The same layout is read, and accepted, when the size the decoder finds is small.
        assertThat(accepted("<< /Filter /DCTDecode >>", jpegWithTwoSizes(10, 10))).isTrue();
    }

    @Test
    void shouldStillAcceptAScannedJpeg_withALineFeedBeforeIt() throws Exception {
        var scan = new ByteArrayOutputStream();
        javax.imageio.ImageIO.write(new java.awt.image.BufferedImage(2550, 3300,
                java.awt.image.BufferedImage.TYPE_BYTE_GRAY), "jpg", scan);
        byte[] data = concat(ascii("\n"), scan.toByteArray());
        assertThat(accepted("<< /Subtype /Image /Filter /DCTDecode >>", data)).isTrue();
        assertThat(accepted("<< /Filter [/FlateDecode /DCTDecode] >>", deflated(data))).isTrue();
    }

    @Test
    void shouldStillAcceptLargeScans_andFaxRowsThatDisagreeWithTheHeight() {
        // 600 dpi legal.
        assertThat(accepted("<< /Filter /DCTDecode >>", jpegHeader(5100, 8400))).isTrue();
        assertThat(accepted("<< /Filter /CCITTFaxDecode /Height 2200 /DecodeParms << /Rows 100000 >> >>", new byte[4])).isTrue();
        assertThat(accepted("<< /Filter /CCITTFaxDecode /Height 2200 /DecodeParms << /K -1 /Rows -1 >> >>", new byte[4])).isTrue();
    }
}
