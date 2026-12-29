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
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.report.pageUtil;

import java.nio.charset.StandardCharsets;
import java.util.Set;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportLettersDao;
import io.github.carlos_emr.carlos.commn.model.ReportLetters;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.letter.PatientLetterPdfService;
import io.github.carlos_emr.carlos.report.letter.PatientLetterRenderException;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateDto;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTokenLoader;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Unit tests for {@link PreviewPatientLetterController}.
 *
 * @since 2026-12-04
 */
@DisplayName("PreviewPatientLetterController")
@Tag("unit")
@Tag("report")
class PreviewPatientLetterControllerUnitTest extends CarlosUnitTestBase {

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager securityInfoManager;
    private ReportLettersDao reportLettersDao;
    private PatientLetterTokenLoader tokenLoader;
    private PatientLetterPdfService pdfService;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        reportLettersDao = mock(ReportLettersDao.class);
        tokenLoader = mock(PatientLetterTokenLoader.class);
        pdfService = mock(PatientLetterPdfService.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(tokenLoader.knownTokens()).thenReturn(Set.of("today"));

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ReportLettersDao.class, reportLettersDao);
        registerMock(PatientLetterTokenLoader.class, tokenLoader);
        registerMock(PatientLetterPdfService.class, pdfService);

        request = new MockHttpServletRequest("GET", "/carlos/report/PreviewLetter");
        request.addParameter("reportID", "7");
        response = new MockHttpServletResponse();

        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        loggedInInfoMock = mockStatic(LoggedInInfo.class);
        loggedInInfoMock.when(() -> LoggedInInfo.getLoggedInInfoFromSession(any(HttpServletRequest.class)))
                .thenReturn(loggedInInfo);

        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.reporting"), eq("w"), isNull()))
                .thenReturn(true);
    }

    @AfterEach
    void tearDown() {
        if (loggedInInfoMock != null) {
            loggedInInfoMock.close();
        }
        if (servletActionContextMock != null) {
            servletActionContextMock.close();
        }
    }

    @Test
    void shouldThrowSecurityException_whenCallerHasOnlyReportRights() {
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin.reporting"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_admin"), eq("w"), isNull()))
                .thenReturn(false);
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("r"), isNull()))
                .thenReturn(true);

        var action = newController(PreviewPatientLetterController.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(PatientLetterTemplateAccess.DENIED_MESSAGE);
        verifyNoInteractions(reportLettersDao, pdfService);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "DELETE"})
    void shouldReturn405_whenMethodIsNotGetOrHead(String method) {
        request.setMethod(method);

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        assertThat(response.getHeader("Allow")).isEqualTo("GET, HEAD");
        verifyNoInteractions(reportLettersDao, pdfService);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "0", "-1", "abc", "7 OR 1=1"})
    void shouldSendBadRequest_whenTemplateIdIsMalformed(String id) {
        request.removeParameter("reportID");
        if (id != null) {
            request.addParameter("reportID", id);
        }

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(reportLettersDao, pdfService);
    }

    @Test
    void shouldSendNotFound_whenTemplateIsUnknown() {
        when(reportLettersDao.find(7)).thenReturn(null);

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(pdfService);
    }

    @Test
    void shouldSendPdf_forUsableTemplate() throws Exception {
        byte[] html = "<!DOCTYPE html><html><body><p>${today}</p></body></html>".getBytes(StandardCharsets.UTF_8);
        ReportLetters row = new ReportLetters();
        row.setId(7);
        row.setReportFile(html);
        when(reportLettersDao.find(7)).thenReturn(row);
        byte[] pdf = "%PDF-1.4\npreview".getBytes(StandardCharsets.US_ASCII);
        when(pdfService.preview(any(PatientLetterTemplateDto.class))).thenReturn(pdf);

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("application/pdf");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("inline; filename=\"letter-preview.pdf\"");
        assertThat(response.getHeader("Cache-Control")).isEqualTo("no-store");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getContentAsByteArray()).isEqualTo(pdf);
    }

    @Test
    void shouldSendConflict_whenStoredTemplateIsNotAccepted() throws Exception {
        ReportLetters row = new ReportLetters();
        row.setId(7);
        try (var stream = getClass().getResourceAsStream("/patient-letter-templates/legacy/java-expression.jrxml")) {
            assertThat(stream).isNotNull();
            row.setReportFile(stream.readAllBytes());
        }
        when(reportLettersDao.find(7)).thenReturn(row);

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_CONFLICT);
        verifyNoInteractions(pdfService);
    }

    @Test
    void shouldSendServiceUnavailable_whenRendererIsBusy() throws Exception {
        byte[] html = "<!DOCTYPE html><html><body><p>${today}</p></body></html>".getBytes(StandardCharsets.UTF_8);
        ReportLetters row = new ReportLetters();
        row.setId(7);
        row.setReportFile(html);
        when(reportLettersDao.find(7)).thenReturn(row);
        when(pdfService.preview(any(PatientLetterTemplateDto.class)))
                .thenThrow(new PatientLetterRenderException(PatientLetterRenderException.Reason.BUSY));

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
    }

    @Test
    void shouldSendNotFound_whenTemplateIsArchived() {
        ReportLetters archived = new ReportLetters();
        archived.setId(7);
        archived.setArchive("1");
        archived.setReportFile("<!DOCTYPE html><html><body><p>${today}</p></body></html>".getBytes(StandardCharsets.UTF_8));
        when(reportLettersDao.find(7)).thenReturn(archived);

        assertThat(newController(PreviewPatientLetterController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        verifyNoInteractions(pdfService);
    }
}
