/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.hospitalReportManager.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMPDFCreator;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.HrmAttachmentNotPrintableException;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.parallel.Isolated;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;
import org.springframework.test.util.ReflectionTestUtils;

@Tag("unit")
@Tag("hrm")
@Isolated
class HrmReportPrintServiceUnitTest extends CarlosUnitTestBase {

    private static final byte[] PDF = "%PDF-1.4 FAKE".getBytes(StandardCharsets.US_ASCII);

    private final LoggedInInfo user = new LoggedInInfo();
    private final HRMDocumentToDemographicDao patientLinks = mock(HRMDocumentToDemographicDao.class);
    private final HrmReportPrintService prints = new HrmReportPrintService(patientLinks);
    private String previousDocumentDir;

    @TempDir
    private Path tempDir;

    @BeforeEach
    void setUp() {
        file(101, 1);
        file(102, 2);
        when(patientLinks.findByHrmDocumentId(103)).thenReturn(List.of());
        previousDocumentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", tempDir.toString());
    }

    @AfterEach
    void leaveNoPageOnTheDisk() {
        if (previousDocumentDir == null) {
            CarlosProperties.getInstance().remove("DOCUMENT_DIR");
        } else {
            CarlosProperties.getInstance().setProperty("DOCUMENT_DIR", previousDocumentDir);
        }
        assertThat(tempDir.toFile().list((_, name) -> name.startsWith("hrm-report-"))).isEmpty();
    }

    private void file(int report, int patient) {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(patient);
        when(patientLinks.findByHrmDocumentId(report)).thenReturn(List.of(link));
    }

    private static void merges(MockedStatic<ConcatPDF> merger, int reports) {
        merger.when(() -> ConcatPDF.concatRequired(any(List.class), any(OutputStream.class))).thenAnswer(call -> {
            assertThat(call.<List<Object>>getArgument(0)).hasSize(reports)
                    .allSatisfy(part -> assertThat(Path.of((String) part)).exists());
            call.<OutputStream>getArgument(1).write(PDF);
            return null;
        });
    }

    @Test
    void shouldRecordEachReportWithItsPatient_whenThePacketIsComplete() throws Exception {
        try (MockedConstruction<HRMPDFCreator> creators = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> merger = mockStatic(ConcatPDF.class)) {
            merges(merger, 3);

            assertThat(prints.print(user, List.of(101, 102, 103))).isEqualTo(PDF);

            assertThat(creators.constructed()).hasSize(3);
        }
        logActionMock.verify(() -> LogAction.addLogStrict(user, "print", "hrm", "101", "1", null));
        logActionMock.verify(() -> LogAction.addLogStrict(user, "print", "hrm", "102", "2", null));
        logActionMock.verify(() -> LogAction.addLogStrict(user, "print", "hrm", "103", null, null));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    void shouldGiveNoPdf_whenThePrintCannotBeRecorded() {
        logActionMock.when(() -> LogAction.addLogStrict(any(LoggedInInfo.class), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("audit unavailable"));
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> merger = mockStatic(ConcatPDF.class)) {
            merges(merger, 1);

            List<Integer> one = List.of(101);
            assertThatThrownBy(() -> prints.print(user, one)).isInstanceOf(IllegalStateException.class);
        }
    }

    @Test
    void shouldRecordNoPrint_whenTheReportsCannotBeMerged() {
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class);
                MockedStatic<ConcatPDF> merger = mockStatic(ConcatPDF.class)) {
            merger.when(() -> ConcatPDF.concatRequired(any(List.class), any(OutputStream.class)))
                    .thenThrow(new RuntimeException("merge failed"));

            List<Integer> two = List.of(101, 102);
            assertThatThrownBy(() -> prints.print(user, two)).hasMessage("merge failed");
        }
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldMergeNothing_whenOneReportCannotBePrinted() {
        try (MockedConstruction<HRMPDFCreator> ignored = mockConstruction(HRMPDFCreator.class,
                (creator, _) -> doThrow(new PDFGenerationException("could not be converted")).when(creator).printPdf());
                MockedStatic<ConcatPDF> merger = mockStatic(ConcatPDF.class)) {

            List<Integer> one = List.of(101);
            assertThatThrownBy(() -> prints.print(user, one)).isInstanceOf(PDFGenerationException.class);

            merger.verifyNoInteractions();
        }
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldSayThatTheAttachmentIsNeverPrinted_whenItIsRichText() {
        SecurityInfoManager security = mock(SecurityInfoManager.class);
        when(security.isAllowedAccessToPatientRecord(user, 1)).thenReturn(true);
        when(security.hasPrivilege(user, "_demographic", "r", "1")).thenReturn(true);
        when(security.hasPrivilege(user, "_hrm", "r", "1")).thenReturn(true);
        registerMock(SecurityInfoManager.class, security);
        registerMock(HRMDocumentToDemographicDao.class, patientLinks);
        HRMDocument stored = new HRMDocument();
        stored.setReportFile("FAKE-rich-text.xml");
        HRMDocumentDao documents = mock(HRMDocumentDao.class);
        when(documents.findById(101)).thenReturn(List.of(stored));
        registerMock(HRMDocumentDao.class, documents);
        ReflectionTestUtils.setField(prints, "securityInfoManager", security);
        ReflectionTestUtils.setField(prints, "hrmDocumentDao", documents);
        HRMReport report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getFileExtension()).thenReturn(".rtf");
        when(report.getBinaryContent()).thenReturn("{\\rtf1 FAKE report}".getBytes(StandardCharsets.US_ASCII));

        try (MockedStatic<HRMReportParser> parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(user, "FAKE-rich-text.xml")).thenReturn(report);

            List<Integer> one = List.of(101);
            assertThatThrownBy(() -> prints.print(user, one))
                    .isInstanceOf(HrmAttachmentNotPrintableException.class);
        }
        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldRejectMissingDocumentDirectory_beforeCreatingTempFiles() {
        Path missingDir = tempDir.resolve("missing-document-dir");

        String missing = missingDir.toString();
        assertThatThrownBy(() -> HrmReportPrintService.validatedDocumentDirectory(missing))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not an existing directory");
    }

    @Test
    void shouldRejectBlankDocumentDirectory_beforeCreatingTempFiles() {
        assertThatThrownBy(() -> HrmReportPrintService.validatedDocumentDirectory(" "))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not configured");
    }

    @Test
    void shouldRejectInvalidDocumentDirectoryPath_beforeCreatingTempFiles() {
        assertThatThrownBy(() -> HrmReportPrintService.validatedDocumentDirectory("bad\u0000path"))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not a valid path");
    }

    @Test
    void shouldRejectFileConfiguredAsDocumentDirectory_beforeCreatingTempFiles() throws IOException {
        Path notDirectory = Files.createFile(tempDir.resolve("document-dir-file"));

        String file = notDirectory.toString();
        assertThatThrownBy(() -> HrmReportPrintService.validatedDocumentDirectory(file))
                .isInstanceOf(IOException.class)
                .hasMessageContaining("DOCUMENT_DIR is not an existing directory");
    }

    @Test
    void shouldReturnNormalizedAbsoluteDocumentDirectory_whenDirectoryExists() throws IOException {
        Path configuredDirectory = Files.createDirectory(tempDir.resolve("document-dir"));

        assertThat(HrmReportPrintService.validatedDocumentDirectory(configuredDirectory.toString()))
                .isEqualTo(configuredDirectory.toAbsolutePath().normalize());
    }
}
