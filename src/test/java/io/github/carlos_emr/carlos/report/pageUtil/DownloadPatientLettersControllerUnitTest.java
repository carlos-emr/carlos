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
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateAccess;
import io.github.carlos_emr.carlos.report.letter.PatientLetterTemplateParser;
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
 * Unit tests for {@link DownloadPatientLettersController}.
 *
 * @since 2026-12-04
 */
@DisplayName("DownloadPatientLettersController")
@Tag("unit")
@Tag("report")
class DownloadPatientLettersControllerUnitTest extends CarlosUnitTestBase {

    private static final Set<String> STARTER_TOKENS = Set.of(
            "clinic_name", "clinic_addressLineFull", "clinic_phone", "today",
            "first_last_name", "addressline", "patient_nameF", "next_appt_date", "doctor");

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<LoggedInInfo> loggedInInfoMock;
    private SecurityInfoManager securityInfoManager;
    private ReportLettersDao reportLettersDao;
    private PatientLetterTokenLoader tokenLoader;
    private LoggedInInfo loggedInInfo;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;

    @BeforeEach
    void setUp() {
        securityInfoManager = mock(SecurityInfoManager.class);
        reportLettersDao = mock(ReportLettersDao.class);
        tokenLoader = mock(PatientLetterTokenLoader.class);
        loggedInInfo = mock(LoggedInInfo.class);
        when(tokenLoader.knownTokens()).thenReturn(STARTER_TOKENS);

        registerMock(SecurityInfoManager.class, securityInfoManager);
        registerMock(ReportLettersDao.class, reportLettersDao);
        registerMock(PatientLetterTokenLoader.class, tokenLoader);

        request = new MockHttpServletRequest("GET", "/carlos/report/DownloadLetter");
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
        when(securityInfoManager.hasPrivilege(eq(loggedInInfo), eq("_report"), eq("w"), isNull()))
                .thenReturn(true);

        var action = newController(DownloadPatientLettersController.class);
        assertThatThrownBy(action::execute)
                .isInstanceOf(SecurityException.class)
                .hasMessage(PatientLetterTemplateAccess.DENIED_MESSAGE);

        verifyNoInteractions(reportLettersDao);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"1 OR 1=1", "", "0", "-5", "abc"})
    void shouldSendBadRequest_whenTemplateIdIsMalformed(String reportId) {
        request.removeParameter("reportID");
        if (reportId != null) {
            request.addParameter("reportID", reportId);
        }

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_BAD_REQUEST);
        verifyNoInteractions(reportLettersDao);
    }

    @Test
    void shouldSendNotFound_whenTemplateIdIsUnknown() {
        when(reportLettersDao.find(7)).thenReturn(null);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldSendNotFound_whenTemplateBlobIsNull() {
        ReportLetters row = new ReportLetters();
        row.setId(7);
        row.setReportFile(null);
        when(reportLettersDao.find(7)).thenReturn(row);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
    }

    @Test
    void shouldSendStarterTemplate_whenStarterIsRequested() throws Exception {
        request.removeParameter("reportID");
        request.addParameter("starter", "true");

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);

        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"letter-template-starter.html\"");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox; default-src 'none'");
        verifyNoInteractions(reportLettersDao);

        byte[] downloaded = response.getContentAsByteArray();
        assertThat(new PatientLetterTemplateParser(STARTER_TOKENS).accepts(downloaded)).isTrue();
    }

    @Test
    void shouldNameFileByFormat_forStoredTemplate() throws Exception {
        byte[] jrxml = "<jasperReport name=\"FAKE\"/>".getBytes(StandardCharsets.UTF_8);
        ReportLetters legacyRow = new ReportLetters();
        legacyRow.setId(7);
        legacyRow.setFileName("attacker\"header\r\ninjected.html");
        legacyRow.setReportFile(jrxml);
        when(reportLettersDao.find(7)).thenReturn(legacyRow);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getContentType()).isEqualTo("application/octet-stream");
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"letter-template-7.jrxml\"");
        assertThat(response.getHeader("X-Content-Type-Options")).isEqualTo("nosniff");
        assertThat(response.getHeader("Content-Security-Policy")).isEqualTo("sandbox; default-src 'none'");
        assertThat(response.getContentAsByteArray()).isEqualTo(jrxml);

        byte[] html = "<!DOCTYPE html><html><body><p>Hello ${today}</p></body></html>".getBytes(StandardCharsets.UTF_8);
        ReportLetters htmlRow = new ReportLetters();
        htmlRow.setId(8);
        htmlRow.setFileName("clinic.html");
        htmlRow.setReportFile(html);
        when(reportLettersDao.find(8)).thenReturn(htmlRow);
        request.setParameter("reportID", "8");
        response = new MockHttpServletResponse();
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(response);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"letter-template-8.html\"");
        assertThat(response.getContentAsByteArray()).isEqualTo(html);
    }

    @Test
    void shouldSendNotFound_whenTemplateIsArchived() {
        ReportLetters archived = new ReportLetters();
        archived.setId(7);
        archived.setArchive("1");
        archived.setReportFile("<!DOCTYPE html><html><body><p>Hello</p></body></html>".getBytes(StandardCharsets.UTF_8));
        when(reportLettersDao.find(7)).thenReturn(archived);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_NOT_FOUND);
        assertThat(response.getContentAsByteArray()).isEmpty();
    }

    @Test
    void shouldKeepHtmlExtension_whenStoredHtmlReferencesRetiredToken() {
        byte[] staleHtml = "<!DOCTYPE html><html><body><p>Hello ${retired_token}</p></body></html>"
                .getBytes(StandardCharsets.UTF_8);
        ReportLetters row = new ReportLetters();
        row.setId(7);
        row.setArchive("0");
        row.setReportFile(staleHtml);
        when(reportLettersDao.find(7)).thenReturn(row);

        assertThat(newController(DownloadPatientLettersController.class).execute()).isEqualTo(PageSupport.NONE);
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_OK);
        assertThat(response.getHeader("Content-Disposition"))
                .isEqualTo("attachment; filename=\"letter-template-7.html\"");
        assertThat(response.getContentAsByteArray()).isEqualTo(staleHtml);
    }
}
