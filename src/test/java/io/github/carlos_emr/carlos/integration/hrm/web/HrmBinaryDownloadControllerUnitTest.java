/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.OscarLogDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReport;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentDao;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocument;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.DelegatingServletOutputStream;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

/**
 * BDD unit tests for {@link HrmBinaryDownloadController} verifying strict inline disposition
 * allowlisting, duplicate-hash resolution without HTTP 500, patient-lockout enforcement prior
 * to disk reads, and {@code X-Content-Type-Options: nosniff}.
 *
 * @since 2026-12-20
 */
@Tag("unit")
@DisplayName("HrmBinaryDownloadController BDD unit tests")
class HrmBinaryDownloadControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager securityInfoManager;
    private HRMDocumentDao hrmDocumentDao;
    private HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private OscarLogDao oscarLogDao;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private MockedStatic<CurrentRequest> servletCtxMock;
    private LoggedInInfo loggedInInfo;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        hrmDocumentDao = mock(HRMDocumentDao.class);
        hrmDocumentToDemographicDao = mock(HRMDocumentToDemographicDao.class);
        oscarLogDao = mock(OscarLogDao.class);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(HRMDocumentDao.class, hrmDocumentDao);
        registerMock(HRMDocumentToDemographicDao.class, hrmDocumentToDemographicDao);
        registerMock(OscarLogDao.class, oscarLogDao);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        loggedInInfo = new LoggedInInfo();
        Provider p = new Provider();
        p.setProviderNo("999002");
        loggedInInfo.setLoggedInProvider(p);
        request.getSession(true).setAttribute(LoggedInInfo.class.getName() + ".LOGGED_IN_INFO_KEY", loggedInInfo);

        servletCtxMock = mockStatic(CurrentRequest.class);
        servletCtxMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        if (servletCtxMock != null) {
            servletCtxMock.close();
        }
    }

    private HrmBinaryDownloadController newAction() {
        return new HrmBinaryDownloadController(securityInfoManager, hrmDocumentDao, hrmDocumentToDemographicDao);
    }

    @Test
    void shouldEnforceStrictInlineAllowlist_inDispositionHelper() {
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "application/pdf")).isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "image/tiff")).isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "image/jpeg")).isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "image/gif")).isEqualTo("inline");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "image/png")).isEqualTo("inline");

        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "text/html")).isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "text/enriched")).isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "application/octet-stream")).isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor("inline", "image/svg+xml")).isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor("attachment", "application/pdf")).isEqualTo("attachment");
        assertThat(HrmBinaryDownloadController.dispositionFor(null, "application/pdf")).isEqualTo("attachment");
    }

    @Test
    void shouldMapExtensionsToExpectedContentTypes_includingVersionedTokens() {
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".pdf")).isEqualTo("application/pdf");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension("PDF 1.4")).isEqualTo("application/pdf");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".tif")).isEqualTo("image/tiff");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".tiff")).isEqualTo("image/tiff");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".rtf")).isEqualTo("text/enriched");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".jpg")).isEqualTo("image/jpeg");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".jpeg")).isEqualTo("image/jpeg");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".gif")).isEqualTo("image/gif");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".png")).isEqualTo("image/png");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".htm")).isEqualTo("text/html");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".html")).isEqualTo("text/html");
        assertThat(HrmBinaryDownloadController.contentTypeForExtension(".bin")).isEqualTo("application/octet-stream");
    }

    @Test
    void shouldRefuseLockedPatientBeforeReadingDocumentRowOrDiskFile_whenHrmDocumentIdProvided() {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        HRMDocumentToDemographic lockedLink = new HRMDocumentToDemographic();
        lockedLink.setDemographicNo(301);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(55))).thenReturn(List.of(lockedLink));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 301)).thenReturn(false);

        request.setParameter("hrmDocumentId", "55");
        assertThatThrownBy(() -> newAction().execute())
                .isInstanceOf(SecurityException.class)
                .hasMessageContaining("patient read access");
        verify(hrmDocumentDao, never()).find(anyInt());
    }

    @Test
    void shouldSelectLowestAccessibleIdOnDuplicateHash_andServePdfInlineWithNosniff() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        String dupHash = "fedcba9876543210fedcba9876543210";
        when(hrmDocumentDao.findByHash(dupHash)).thenReturn(List.of(205, 101, 102));

        // 101 is locked; 102 is accessible
        HRMDocumentToDemographic locked = new HRMDocumentToDemographic();
        locked.setDemographicNo(701);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(101))).thenReturn(List.of(locked));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 701)).thenReturn(false);

        HRMDocumentToDemographic open = new HRMDocumentToDemographic();
        open.setDemographicNo(702);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(102))).thenReturn(List.of(open));
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 702)).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_demographic", "r", "702")).thenReturn(true);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", "702")).thenReturn(true);

        HRMDocument doc102 = new HRMDocument();
        doc102.setId(102);
        doc102.setReportFile("fake-102.xml");
        doc102.setReportHash(dupHash);
        when(hrmDocumentDao.find(102)).thenReturn(doc102);

        byte[] pdfBytes = "%PDF-1.4\n%FAKE-BINARY\n".getBytes(StandardCharsets.UTF_8);
        HRMReport pdfReport = mock(HRMReport.class);
        when(pdfReport.isBinary()).thenReturn(true);
        when(pdfReport.getBinaryContent()).thenReturn(pdfBytes);
        when(pdfReport.getFileExtension()).thenReturn(".pdf");
        when(pdfReport.getLegalLastName()).thenReturn("FAKE-Last\r\nInjected");
        when(pdfReport.getLegalFirstName()).thenReturn("FAKE-First");
        when(pdfReport.getFirstReportClass()).thenReturn("Diagnostic Imaging Report");

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(any(), eq("fake-102.xml"))).thenReturn(pdfReport);

            request.setParameter("hash", dupHash);
            request.setParameter("disposition", "inline");
            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentType()).isEqualTo("application/pdf");
            assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
            assertThat(response.getHeader("Content-Disposition"))
                    .startsWith("inline;")
                    .doesNotContain("\r")
                    .doesNotContain("\n");
            assertThat(response.getContentAsByteArray()).isEqualTo(pdfBytes);
        }
    }

    @Test
    void shouldServeAndAuditTheRequestedReport_withoutStoredChecksum() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(322))).thenReturn(List.of());
        HRMDocument withoutChecksum = new HRMDocument();
        withoutChecksum.setId(322);
        withoutChecksum.setReportFile("fake-322.xml");
        when(hrmDocumentDao.find(322)).thenReturn(withoutChecksum);
        byte[] image = "FAKE image".getBytes(StandardCharsets.UTF_8);
        HRMReport report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getBinaryContent()).thenReturn(image);
        when(report.getFileExtension()).thenReturn(".png");

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(any(), eq("fake-322.xml"))).thenReturn(report);
            request.setParameter("hrmDocumentId", "322");
            newAction().execute();

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEqualTo(image);
            logActionMock.verify(() -> LogAction.addLogStrict(
                    loggedInInfo, "read", "hrm", "322", null, "download:attachment"));
        }
    }

    @Test
    void shouldAuditTheDownloadUnderThePatient_whenTheConnectionBreaks() throws Exception {
        HRMDocumentToDemographic link = new HRMDocumentToDemographic();
        link.setDemographicNo(702);
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(73))).thenReturn(List.of(link));
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), any(), eq("r"), any())).thenReturn(true);
        when(securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, 702)).thenReturn(true);
        HRMDocument document = new HRMDocument();
        document.setId(73);
        document.setReportFile("fake-73.xml");
        when(hrmDocumentDao.find(73)).thenReturn(document);
        HRMReport report = mock(HRMReport.class);
        when(report.isBinary()).thenReturn(true);
        when(report.getBinaryContent()).thenReturn("%PDF-FAKE".getBytes(StandardCharsets.UTF_8));
        when(report.getFileExtension()).thenReturn(".pdf");
        response = new MockHttpServletResponse() {
            @Override
            public ServletOutputStream getOutputStream() {
                return new DelegatingServletOutputStream(new OutputStream() {
                    @Override
                    public void write(int b) throws IOException {
                        throw new IOException("FAKE broken connection");
                    }
                });
            }
        };
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);

        try (MockedStatic<HRMReportParser> parserMock = mockStatic(HRMReportParser.class)) {
            parserMock.when(() -> HRMReportParser.parseReport(any(), eq("fake-73.xml"))).thenReturn(report);
            request.setParameter("hrmDocumentId", "73");

            assertThatThrownBy(() -> newAction().execute()).isInstanceOf(IOException.class);

            logActionMock.verify(() -> LogAction.addLogStrict(
                    loggedInInfo, "read", "hrm", "73", "702", "download:attachment"));
        }
    }

    @Test
    void shouldReturn400OnInvalidDocumentId_and404OnHashMismatch() throws Exception {
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_hrm", "r", null)).thenReturn(true);

        request.setParameter("hrmDocumentId", "not-a-number");
        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(400);

        response = new MockHttpServletResponse();
        servletCtxMock.when(CurrentRequest::getResponse).thenReturn(response);
        request.setParameter("hrmDocumentId", "88");
        request.setParameter("hash", "wronghash");
        when(hrmDocumentToDemographicDao.findByHrmDocumentId(Integer.valueOf(88))).thenReturn(List.of());
        HRMDocument doc = new HRMDocument();
        doc.setId(88);
        doc.setReportHash("actualhash");
        when(hrmDocumentDao.find(88)).thenReturn(doc);

        newAction().execute();
        assertThat(response.getStatus()).isEqualTo(404);
    }
}
