/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.ConvertToEdoc;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

/**
 * The HTML branch of {@link HRMPDFCreator#printPdf()}: a conversion that fails must be reported to the
 * caller as a {@link PDFGenerationException}, not as the {@code NullPointerException} that
 * {@code Files.readAllBytes(null)} used to throw, and the temporary PDF that the conversion leaves must
 * not outlive the copy. Everything here is synthetic.
 */
@Tag("unit")
@Tag("hrm")
@DisplayName("HRMPDFCreator HTML report conversion failures")
class HRMPDFCreatorHtmlFailureUnitTest extends CarlosUnitTestBase {

    private static final int HRM_ID = 8120;
    private static final String REPORT_FILE = "synthetic-html-report.xml";
    private static final String FAILURE_MESSAGE = "HTML HRM report could not be converted to PDF";
    private static final String REPORT_HTML = "<html><body><p>FAKE-Nguyễn ≥ 5</p></body></html>";

    @TempDir
    Path tempDir;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();

    private HRMPDFCreator creatorForHtmlReport(MockedStatic<HRMReportParser> parser, OutputStream target) {
        return creatorForReport(parser, target, ".html", REPORT_HTML.getBytes(StandardCharsets.UTF_8));
    }

    private HRMPDFCreator creatorForReport(MockedStatic<HRMReportParser> parser, OutputStream target,
            String extension, byte[] content) {
        var dao = mock(HRMDocumentDao.class);
        var stored = new HRMDocument();
        stored.setReportFile(REPORT_FILE);
        when(dao.findById(HRM_ID)).thenReturn(List.of(stored));
        registerMock(HRMDocumentDao.class, dao);
        // The creator decides patient access before it reads the report; this one is filed to no patient.
        var security = mock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class);
        var links = mock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class);
        registerMock(io.github.carlos_emr.carlos.managers.SecurityInfoManager.class, security);
        registerMock(io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao.class, links);

        var report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getFileExtension()).thenReturn(extension);
        when(report.getBinaryContent()).thenReturn(content);
        parser.when(() -> HRMReportParser.parseReport(user, REPORT_FILE)).thenReturn(report);
        return new HRMPDFCreator(target, HRM_ID, user,
                new HRMPDFCreator.Collaborators(security, links, dao, null));
    }

    @Test
    void shouldPrintEveryPage_whenSenderProvidesUppercaseTiff() throws Exception {
        var writer = javax.imageio.ImageIO.getImageWritersByFormatName("TIFF").next();
        var tiff = new ByteArrayOutputStream();
        try (var stream = new javax.imageio.stream.MemoryCacheImageOutputStream(tiff)) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            for (int width : new int[] {12, 24}) {
                var page = new java.awt.image.BufferedImage(width, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
                writer.writeToSequence(new javax.imageio.IIOImage(page, null, null), null);
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
        try (var parser = mockStatic(HRMReportParser.class)) {
            creatorForReport(parser, output, ".TIFF", tiff.toByteArray()).printPdf();
        }
        try (var pdf = org.apache.pdfbox.Loader.loadPDF(output.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(2);
            for (var page : pdf.getPages()) {
                assertThat(page.getResources().getXObjectNames()).hasSize(1);
            }
        }
    }

    /** The viewer shows these as ordinary images, so they must print as well. */
    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"png", "PNG", ".png", "..png", " png ", "png 1.2", ".PNG/1.2", "tiff", "TIF 6.0"})
    void shouldPrintTheImage_howeverTheSenderWroteItsExtension(String extension) throws Exception {
        var image = new java.awt.image.BufferedImage(12, 8, java.awt.image.BufferedImage.TYPE_INT_RGB);
        var bytes = new ByteArrayOutputStream();
        String format = extension.toLowerCase(java.util.Locale.ROOT).contains("tif") ? "TIFF" : "PNG";
        assertThat(javax.imageio.ImageIO.write(image, format, bytes)).isTrue();

        try (var parser = mockStatic(HRMReportParser.class)) {
            creatorForReport(parser, output, extension, bytes.toByteArray()).printPdf();
        }

        try (var pdf = org.apache.pdfbox.Loader.loadPDF(output.toByteArray())) {
            assertThat(pdf.getNumberOfPages()).isEqualTo(1);
            assertThat(pdf.getPage(0).getResources().getXObjectNames()).hasSize(1);
        }
    }

    @Test
    void shouldKeepOriginalAttachmentOutOfPrint_whenItIsRichText() {
        try (var parser = mockStatic(HRMReportParser.class)) {
            var creator = creatorForReport(parser, output, ".rtf", "{\\rtf1 A synthetic report}".getBytes(StandardCharsets.US_ASCII));
            assertThatThrownBy(creator::printPdf).isInstanceOf(PDFGenerationException.class)
                    .isInstanceOf(HrmAttachmentNotPrintableException.class);
            assertThat(output.size()).isZero();
        }
    }

    @Test
    void shouldReportADamagedPdf_asAFailedPrint() {
        try (var parser = mockStatic(HRMReportParser.class)) {
            var creator = creatorForReport(parser, output, ".pdf", "%PDF-1.4 FAKE cut off".getBytes(StandardCharsets.US_ASCII));
            assertThatThrownBy(creator::printPdf).isExactlyInstanceOf(PDFGenerationException.class);
            assertThat(output.size()).isZero();
        }
    }

    @Test
    @DisplayName("should throw PDFGenerationException, not NullPointerException, when the conversion returns null")
    void shouldThrowPdfGenerationException_whenHtmlConversionReturnsNull() {
        try (var parser = mockStatic(HRMReportParser.class);
                var edoc = mockStatic(ConvertToEdoc.class)) {
            edoc.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class), any())).thenReturn(null);
            HRMPDFCreator creator = creatorForHtmlReport(parser, output);

            assertThatThrownBy(creator::printPdf)
                    .isExactlyInstanceOf(PDFGenerationException.class)
                    .hasMessage(FAILURE_MESSAGE)
                    .hasNoCause();
        }
        assertThat(output.size()).as("nothing is written for a failed conversion").isZero();
    }

    @Test
    @DisplayName("should pass the HTML to the conversion as UTF-8 form data")
    void shouldConvertReportHtml_asUtf8FormData() throws Exception {
        Path converted = Files.write(tempDir.resolve("temporaryPDF1.pdf"), new byte[] {'%', 'P', 'D', 'F'});
        try (var parser = mockStatic(HRMReportParser.class);
                var edoc = mockStatic(ConvertToEdoc.class)) {
            edoc.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class), any())).thenReturn(converted);
            creatorForHtmlReport(parser, output).printPdf();

            edoc.verify(() -> ConvertToEdoc.saveAsTempPDF(
                    org.mockito.ArgumentMatchers.argThat((EFormData data) -> REPORT_HTML.equals(data.getFormData())),
                    any()));
        }
    }

    @Test
    @DisplayName("should copy the converted PDF to the output and delete the temporary file")
    void shouldDeleteTempPdf_afterCopyingHtmlReport() throws Exception {
        byte[] pdf = "%PDF-1.4 synthetic converted report".getBytes(StandardCharsets.US_ASCII);
        Path converted = Files.write(tempDir.resolve("temporaryPDF2.pdf"), pdf);

        try (var parser = mockStatic(HRMReportParser.class);
                var edoc = mockStatic(ConvertToEdoc.class)) {
            edoc.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class), any())).thenReturn(converted);
            creatorForHtmlReport(parser, output).printPdf();
        }

        assertThat(output.toByteArray()).isEqualTo(pdf);
        assertThat(converted).doesNotExist();
    }

    @Test
    @DisplayName("should delete the temporary file even when the output cannot be written")
    void shouldDeleteTempPdf_whenOutputCannotBeWritten() throws Exception {
        Path converted = Files.write(tempDir.resolve("temporaryPDF3.pdf"), "%PDF-1.4 synthetic".getBytes(StandardCharsets.US_ASCII));
        OutputStream failing = new OutputStream() {
            @Override
            public void write(int b) throws IOException {
                throw new IOException("synthetic: client went away");
            }
        };

        try (var parser = mockStatic(HRMReportParser.class);
                var edoc = mockStatic(ConvertToEdoc.class)) {
            edoc.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class), any())).thenReturn(converted);
            HRMPDFCreator creator = creatorForHtmlReport(parser, failing);

            // A failed copy must be visible to the packet that requested this report.
            assertThatThrownBy(creator::printPdf).isInstanceOf(PDFGenerationException.class);
        }

        assertThat(converted).doesNotExist();
    }

    @Test
    @DisplayName("should log a fixed warning, with no path and no stack trace, when the temporary file cannot be deleted")
    void shouldWarnWithoutPath_whenTempPdfCannotBeDeleted() throws Exception {
        // Preserve the read failure and keep the path out of the cleanup warning.
        Path undeletable = Files.createDirectory(tempDir.resolve("temporaryPDF-undeletable"));
        Files.writeString(undeletable.resolve("keep"), "x");

        try (var parser = mockStatic(HRMReportParser.class);
                var edoc = mockStatic(ConvertToEdoc.class);
                LogCapture capture = LogCapture.forLogger(HRMPDFCreator.class)) {
            edoc.when(() -> ConvertToEdoc.saveAsTempPDF(any(EFormData.class), any())).thenReturn(undeletable);
            HRMPDFCreator creator = creatorForHtmlReport(parser, output);

            assertThatThrownBy(creator::printPdf).isInstanceOf(PDFGenerationException.class);

            assertThat(capture.events())
                    .filteredOn(event -> event.getLevel() == Level.WARN)
                    .singleElement()
                    .satisfies(event -> {
                        assertThat(event.getMessage().getFormattedMessage())
                                .startsWith("Could not delete the temporary PDF of an HRM report")
                                .doesNotContain("temporaryPDF")
                                .doesNotContain(tempDir.toString());
                        assertThat(event.getThrown()).as("the exception message names the file").isNull();
                    });
        }
    }
}
