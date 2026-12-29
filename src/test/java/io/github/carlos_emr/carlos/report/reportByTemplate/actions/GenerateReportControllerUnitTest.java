/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportTemplatesDao;
import io.github.carlos_emr.carlos.commn.model.ReportTemplates;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportCsvDownloads;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportFactory;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportObject;
import io.github.carlos_emr.carlos.report.reportByTemplate.Reporter;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Running a Report by Template report derives its reporter type from the stored active
 * {@link ReportTemplates} record and keeps its CSV on the server (issues #6628, #6882).
 */
@DisplayName("GenerateReportController stored template dispatch and CSV downloads")
@Tag("unit")
@Tag("report")
class GenerateReportControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";

    private MockedStatic<CurrentRequest> servletActionContextMock;
    private MockedStatic<ReportFactory> reportFactoryMock;
    private MockHttpServletRequest request;
    private ReportTemplatesDao reportTemplatesDao;
    private ReportTemplates activeTemplate;
    private Reporter reporter;

    @BeforeEach
    void setUp() {
        SecurityInfoManager securityInfoManager = mock(SecurityInfoManager.class);
        registerMock(SecurityInfoManager.class, securityInfoManager);
        reportTemplatesDao = mock(ReportTemplatesDao.class);
        registerMock(ReportTemplatesDao.class, reportTemplatesDao);
        LoggedInInfo loggedInInfo = mock(LoggedInInfo.class);
        when(loggedInInfo.getLoggedInProviderNo()).thenReturn(PROVIDER);
        when(securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)).thenReturn(true);

        activeTemplate = new ReportTemplates();
        activeTemplate.setId(42);
        activeTemplate.setActive(1);
        activeTemplate.setType("sql");
        when(reportTemplatesDao.find(42)).thenReturn(activeTemplate);

        request = new MockHttpServletRequest("POST", "/oscarReport/reportByTemplate/GenerateReportAction");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), loggedInInfo);
        request.setParameter("templateId", "42");
        request.setParameter("type", "sql");
        servletActionContextMock = mockStatic(CurrentRequest.class);
        servletActionContextMock.when(CurrentRequest::getRequest).thenReturn(request);
        servletActionContextMock.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());

        reporter = mock(Reporter.class);
        reportFactoryMock = mockStatic(ReportFactory.class);
        reportFactoryMock.when(() -> ReportFactory.getReporter("sql")).thenReturn(reporter);
    }

    @AfterEach
    void tearDown() {
        reportFactoryMock.close();
        servletActionContextMock.close();
    }

    @Test
    @DisplayName("should keep the report's CSV for this session and give the result page only its token")
    void shouldKeepCsvAndPublishToken_whenReportSucceeds() throws Exception {
        ReportObject report = mock(ReportObject.class);
        when(reporter.generateReport(any())).thenAnswer(invocation -> {
            request.setAttribute("reportobject", report);
            request.setAttribute("csv", "name\r\nFAKE-synthetic\r\n");
            return true;
        });

        assertThat(newController(GenerateReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        String token = (String) request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE);
        assertThat(token).isNotBlank();
        assertThat(request.getAttribute("csv")).isNull();
        ByteArrayOutputStream kept = new ByteArrayOutputStream();
        ReportCsvDownloads.find(request.getSession(false), PROVIDER, token, "0").orElseThrow().writeTo(kept);
        assertThat(kept.toString(StandardCharsets.UTF_8)).isEqualTo("name\r\nFAKE-synthetic\r\n");
    }

    @Test
    @DisplayName("should ignore untrusted request type parameter and dispatch from stored template")
    void shouldIgnoreRequestTypeParameter_andDispatchStoredTemplateType() throws Exception {
        request.setParameter("type", "thirdAppt");
        Reporter untrustedReporter = mock(Reporter.class);
        reportFactoryMock.when(() -> ReportFactory.getReporter("thirdAppt")).thenReturn(untrustedReporter);
        when(reporter.generateReport(any())).thenReturn(true);

        assertThat(newController(GenerateReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);

        verify(reporter).generateReport(request);
        verify(untrustedReporter, never()).generateReport(any());
    }

    @Test
    @DisplayName("should fail when template is inactive, missing, malformed, or unsupported")
    void shouldFail_whenTemplateIsInactiveOrMissing() throws Exception {
        activeTemplate.setActive(0);
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("unavailable");
        assertThat(request.getAttribute("errormsg")).isEqualTo("Report template not found or inactive.");

        request.setParameter("templateId", "   ");
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("unavailable");

        request.setParameter("templateId", "abc");
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("unavailable");

        request.setParameter("templateId", "-1");
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("unavailable");

        activeTemplate.setActive(1);
        activeTemplate.setType("unknown");
        request.setParameter("templateId", "42");
        reportFactoryMock.when(() -> ReportFactory.getReporter("unknown")).thenReturn(null);
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("fail");
        assertThat(request.getAttribute("errormsg")).isEqualTo("Unsupported report template type.");
        assertThat(request.getAttribute("templateid")).isEqualTo("42");

        verify(reporter, never()).generateReport(any());
    }

    @Test
    @DisplayName("should keep nothing when the report is refused")
    void shouldKeepNothing_whenReportFails() throws Exception {
        when(reporter.generateReport(any())).thenAnswer(invocation -> {
            request.setAttribute("csv", "");
            return false;
        });

        assertThat(newController(GenerateReportController.class).execute()).isEqualTo("fail");

        assertThat(request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE)).isNull();
    }

    @Test
    void shouldRequireAnExistingSessionToRunTheReport() {
        request.getSession(false).invalidate();
        assertThatThrownBy(() -> newController(GenerateReportController.class).execute()).isInstanceOf(SecurityException.class);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void shouldRecognizeLogoutWhileReadingTheSignedInProvider() {
        HttpSession original = request.getSession(false);
        original.invalidate();
        GenerateReportController action = newController(GenerateReportController.class);
        action.request = mock(jakarta.servlet.http.HttpServletRequest.class);
        when(action.request.getSession(false)).thenReturn(original);
        assertThatThrownBy(action::execute).isInstanceOf(SecurityException.class)
                .hasCauseInstanceOf(IllegalStateException.class);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldDiscardTheCsvWhenTheOriginalSessionEndsDuringGeneration(boolean signInAgain) {
        HttpSession original = request.getSession(false);
        when(reporter.generateReport(any())).thenAnswer(invocation -> {
            original.invalidate();
            if (signInAgain) request.getSession(true);
            request.setAttribute("csv", "synthetic\r\n");
            return true;
        });
        assertThat(newController(GenerateReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);
        assertThat(request.getAttribute("csv")).isNull();
        assertThat(request.getAttribute(ReportCsvDownloads.TOKEN_ATTRIBUTE)).isNull();
        assertThat(request.getAttribute(ReportCsvDownloads.DOWNLOADS_ATTRIBUTE)).isEqualTo(List.of(false));
        if (signInAgain) {
            assertThat(request.getSession(false)).isNotNull().isNotSameAs(original);
            assertThat(request.getSession(false).getAttributeNames().hasMoreElements()).isFalse();
        } else {
            assertThat(request.getSession(false)).isNull();
        }
    }
}
