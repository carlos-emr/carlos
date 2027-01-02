/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.hospitalReportManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.integration.hrm.service.HrmReportStatusBanner;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.io.ByteArrayOutputStream;
import java.util.List;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * What the printed HRM report says about the report's status. Only status S may be printed as
 * signed (OntarioMD HRM 4.3, data element 77).
 */
@Tag("unit")
@DisplayName("HRM report PDF result status")
class HRMPDFCreatorResultStatusUnitTest extends CarlosUnitTestBase {

    private static final String SIGNED =
            "Signed by the responsible author and Released by health records";

    private SecurityInfoManager security;
    private HRMDocumentToDemographicDao links;

    @BeforeEach
    void registerAccessCollaborators() {
        security = mock(SecurityInfoManager.class);
        links = mock(HRMDocumentToDemographicDao.class);
        registerMock(SecurityInfoManager.class, security);
        registerMock(HRMDocumentToDemographicDao.class, links);
    }

    @ParameterizedTest(name = "status {0}")
    @CsvSource({
            "S, " + SIGNED,
            "s, " + SIGNED,
            "C, Cancelled",
            "P, 'Preliminary, subject to final revision'",
            "D, 'D (not defined by the HRM standard, check with the sending facility)'",
            ", Not stated by the sending facility"})
    void shouldPrintTheStatusItself_whenReportIsPrinted(String status, String expected) throws Exception {
        String text = printedText(status);

        assertThat(text).contains("Result Status: " + expected);
        if (!SIGNED.equals(expected)) {
            assertThat(text).doesNotContain("Signed by");
        }
        // The page and its printout must agree about a cancelled report.
        assertThat(text.contains("Result Status: Cancelled"))
                .isEqualTo(HrmReportStatusBanner.isCancelled(status));
    }

    private String printedText(String status) throws Exception {
        HRMDocument stored = new HRMDocument();
        stored.setReportFile("synthetic-status.xml");
        HRMDocumentDao dao = mock(HRMDocumentDao.class);
        when(dao.findById(7129)).thenReturn(List.of(stored));
        registerMock(HRMDocumentDao.class, dao);
        HRMReport report = mock(HRMReport.class);
        when(report.getLegalName()).thenReturn("FAKE-Patient, FAKE-Alice");
        when(report.getFirstReportTextContent()).thenReturn("FAKE report text");
        when(report.getResultStatus()).thenReturn(status);
        LoggedInInfo user = mock(LoggedInInfo.class);
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (var parser = mockStatic(HRMReportParser.class)) {
            parser.when(() -> HRMReportParser.parseReport(user, "synthetic-status.xml")).thenReturn(report);
            new HRMPDFCreator(output, 7129, user,
                    new HRMPDFCreator.Collaborators(security, links, dao, null)).printPdf();
        }
        try (var pdf = Loader.loadPDF(output.toByteArray())) {
            return new PDFTextStripper().getText(pdf).replaceAll("\\s+", " ");
        }
    }
}
