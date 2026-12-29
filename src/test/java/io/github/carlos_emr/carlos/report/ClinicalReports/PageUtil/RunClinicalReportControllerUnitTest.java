/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.ClinicalReports.*;
import io.github.carlos_emr.carlos.report.data.ConfiguredReportQuery;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import java.util.List;
import java.util.UUID;
import org.apache.logging.log4j.Level;
import org.mockito.MockedStatic;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

@Tag("unit")
@Tag("report")
class RunClinicalReportControllerUnitTest extends CarlosUnitTestBase {
    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD"})
    void shouldRequirePost_whenAnAdditionalNumeratorIsSelected(String method) throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest(method, "/RunClinicalReport");
        request.setParameter("numerator10", "customMeas");
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.NONE);
            assertThat(response.getStatus()).isEqualTo(405);
            assertThat(response.getHeader("Allow")).isEqualTo("POST");
            manager.verifyNoInteractions();
        }
    }

    @Test
    void shouldDisplayForm_whenOpenedWithoutASelection() throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest("GET", "/RunClinicalReport");
        var response = new MockHttpServletResponse();
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(response.getStatus()).isEqualTo(200);
            manager.verifyNoInteractions();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"numerator", "numerator0", "numerator10"})
    void shouldRefuseInvalidThreshold_beforeEvaluatingTheReport(String parameter) throws Exception {
        var request = reportRequest();
        request.setParameter(parameter, "invalid");
        request.setParameter(parameter + "_measurements", "WT");
        request.setParameter(parameter + "_value", "not a number");
        var history = List.of("existing history");
        request.getSession().setAttribute("ClinicalReports", history);
        var numerator = new DroolsNumerator2();
        numerator.setId("invalid");
        numerator.parseReplaceValues("measurements,value");
        var reports = mock(ClinicalReportManager.class);
        var denominator = mock(Denominator.class);
        when(reports.getDenominatorById("d")).thenReturn(denominator);
        when(reports.getNumeratorById("n")).thenReturn(mock(Numerator.class));
        when(reports.getNumeratorById("invalid")).thenReturn(numerator);
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            manager.when(ClinicalReportManager::getInstance).thenReturn(reports);
            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("clinicalReportInvalidValue")).isEqualTo(true);
            assertThat(request.getSession().getAttribute("ClinicalReports")).isSameAs(history);
            verify(denominator, never()).getDenominatorList();
        }
    }

    @Test
    void shouldRefuseReportWithoutPublishingState_whenReadPrivilegeIsMissing() {
        createAndRegisterMock(SecurityInfoManager.class);
        var request = new MockHttpServletRequest();
        try (var servlet = mockStatic(CurrentRequest.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(new MockHttpServletResponse());
            var action = newController(RunClinicalReportController.class);
            assertThatThrownBy(action::execute)
                    .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_report)");
            assertThat(request.getAttribute("csv")).isNull();
            assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
        }
    }

    @Test
    void shouldReturnSuccessWithReportAttributes_afterIndependentCountsAreEvaluated() throws Exception {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        var request = new MockHttpServletRequest("POST", "/RunClinicalReport"); request.setParameter("numerator", "n"); request.setParameter("denominator", "d");
        var response = new MockHttpServletResponse();
        var reports = mock(ClinicalReportManager.class);
        var denominator = mock(Denominator.class); when(denominator.getDenominatorList()).thenReturn(List.of("101"));
        when(denominator.getDenominatorName()).thenReturn("FAKE-denominator");
        var numerator = mock(Numerator.class); when(numerator.getNumeratorName()).thenReturn("FAKE-numerator");
        when(numerator.getOutputFields()).thenReturn(new String[0]);
        when(numerator.evaluate(any(), eq("101"))).thenReturn(true);
        when(reports.getDenominatorById("d")).thenReturn(denominator); when(reports.getNumeratorById("n")).thenReturn(numerator);
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            servlet.when(CurrentRequest::getResponse).thenReturn(response);
            manager.when(ClinicalReportManager::getInstance).thenReturn(reports);
            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.SUCCESS);
            assertThat(request.getAttribute("numerator")).isEqualTo("1");
            assertThat(request.getAttribute("denominator")).isEqualTo("1");
            assertThat(request.getAttribute("percentage")).isEqualTo("100");
            assertThat(request.getSession().getAttribute("ClinicalReports")).isInstanceOf(java.util.ArrayList.class);
            assertThat(response.getContentAsByteArray()).isEmpty();
        }
    }

    @Test
    void shouldNameTheLimitOnTheErrorPage_whenDenominatorIsRefusedByALimit() throws Exception {
        var request = reportRequest();
        var response = new MockHttpServletResponse();
        var refusal = identifierRefusal();
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class);
             var log = LogCapture.forLogger(RunClinicalReportController.class)) {
            failingReport(servlet, manager, request, response,
                    new IllegalStateException("Clinical report could not be completed; narrow the filters or retry", refusal));
            // The report still fails as a whole (no zero population, no partial result), on the error page ...
            assertThat(newController(RunClinicalReportController.class).execute()).isEqualTo(PageSupport.ERROR);
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(request.getAttribute("denominator")).isNull();
            assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
            // ... which is told which limit stopped it and which setting raises it, with an incident reference.
            assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.configured.limitIdentifiers");
            assertThat(request.getAttribute("carlosReportLimitValue")).isEqualTo(100_000);
            assertThat(request.getAttribute("carlosReportLimitSetting")).isEqualTo("configured_report.max_identifier_rows");
            String incidentId = (String) request.getAttribute(IncidentLog.ATTRIBUTE);
            assertThat(UUID.fromString(incidentId)).hasToString(incidentId);
            // A refusal is the user's to fix: one warning naming the setting and the incident, no trace, no error.
            assertThat(messages(log, Level.WARN)).containsExactly("Clinical report refused by its "
                    + "configured_report.max_identifier_rows limit of 100000 [incident " + incidentId + "]");
            assertThat(log.events()).allMatch(event -> event.getThrown() == null);
            assertThat(messages(log, Level.ERROR)).isEmpty();
        }
    }

    @Test
    void shouldNeitherWarnNorNameALimit_whenTheReportFailsForAnotherReason() throws Exception {
        var request = reportRequest();
        var failure = otherFailure();
        try (var servlet = mockStatic(CurrentRequest.class); var manager = mockStatic(ClinicalReportManager.class);
             var log = LogCapture.forLogger(RunClinicalReportController.class)) {
            failingReport(servlet, manager, request, new MockHttpServletResponse(), failure);
            assertThatThrownBy(() -> newController(RunClinicalReportController.class).execute()).isSameAs(failure);
            assertThat(request.getAttribute("carlosReportLimitKey")).isNull();
            assertThat(request.getAttribute(IncidentLog.ATTRIBUTE)).isNull();
            assertThat(messages(log, Level.WARN)).isEmpty();
        }
    }

    @Test
    void shouldLogNoErrorAnywhere_whenALimitRefusesTheRequest() throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(RunClinicalReportController.class);
             var manager = mockStatic(ClinicalReportManager.class);
             var actionLog = LogCapture.forLogger(RunClinicalReportController.class);
             var incidentLog = LogCapture.forLogger(IncidentLog.class)) {
            failingReport(manager, new IllegalStateException("Clinical report could not be completed; narrow the filters or retry",
                    identifierRefusal()));
            var request = reportRequest(pages.signedIn("POST", "/RunClinicalReport"));

            var response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(request.getAttribute(IncidentLog.ATTRIBUTE)).isNotNull();
            assertThat(request.getAttribute("carlosReportLimitKey")).isEqualTo("report.configured.limitIdentifiers");
            assertThat(messages(actionLog, Level.WARN)).hasSize(1);
            assertThat(incidentLog.events()).isEmpty();
            assertThat(actionLog.events()).allMatch(event -> event.getThrown() == null && event.getLevel() != Level.ERROR);
        }
    }

    @Test
    void shouldStillLogOneError_whenTheRequestFailsForAnotherReason() throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(RunClinicalReportController.class);
             var manager = mockStatic(ClinicalReportManager.class);
             var actionLog = LogCapture.forLogger(RunClinicalReportController.class);
             var incidentLog = LogCapture.forLogger(IncidentLog.class)) {
            failingReport(manager, otherFailure());
            var request = reportRequest(pages.signedIn("POST", "/RunClinicalReport"));

            var response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(request.getAttribute(IncidentLog.ATTRIBUTE)).isNotNull();
            assertThat(request.getAttribute("carlosReportLimitKey")).isNull();
            assertThat(messages(actionLog, Level.WARN)).isEmpty();
            assertThat(messages(actionLog, Level.ERROR)).isEmpty();
            assertThat(messages(incidentLog, Level.ERROR)).singleElement()
                    .satisfies(message -> assertThat(message).startsWith("Unhandled java.lang.IllegalStateException [incident "));
        }
    }

    @Test
    void shouldAskTheUserToTryAgain_whenEveryReportSessionIsInUse() throws Exception {
        try (var pages = PageServletFixture.withRegisteredMocks(RunClinicalReportController.class);
             var manager = mockStatic(ClinicalReportManager.class);
             var actionLog = LogCapture.forLogger(RunClinicalReportController.class);
             var incidentLog = LogCapture.forLogger(IncidentLog.class)) {
            failingReport(manager, new IllegalStateException("Clinical report could not be completed; narrow the filters or retry",
                    new ReportCapacityException()));
            var request = reportRequest(pages.signedIn("POST", "/RunClinicalReport"));

            var response = pages.send(request);

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
            assertThat(response.getStatus()).isEqualTo(503);
            assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
            assertThat(request.getAttribute("carlosReportLimitKey")).isNull();
            assertThat(request.getSession().getAttribute("ClinicalReports")).isNull();
            assertThat(actionLog.events()).isEmpty();
            assertThat(incidentLog.events()).singleElement()
                    .satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.WARN));
        }
    }

    /** A POST of the report form for one denominator and one numerator, with report read access. */
    private MockHttpServletRequest reportRequest() {
        return reportRequest(new MockHttpServletRequest("POST", "/RunClinicalReport"));
    }

    private MockHttpServletRequest reportRequest(MockHttpServletRequest request) {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_report"), eq("r"), isNull())).thenReturn(true);
        request.setParameter("numerator", "n");
        request.setParameter("denominator", "d");
        return request;
    }

    private static ConfiguredReportQuery.LimitExceededException identifierRefusal() {
        return new ConfiguredReportQuery.LimitExceededException(ConfiguredReportQuery.Limit.IDENTIFIERS, 100_000);
    }

    private static IllegalStateException otherFailure() {
        return new IllegalStateException("Clinical report could not be completed; narrow the filters or retry",
                new java.sql.SQLException("synthetic failure"));
    }

    /** Wires the servlet context and a report whose denominator query fails with {@code failure}. */
    private static void failingReport(MockedStatic<CurrentRequest> servlet, MockedStatic<ClinicalReportManager> manager,
                                      MockHttpServletRequest request, MockHttpServletResponse response,
                                      IllegalStateException failure) {
        servlet.when(CurrentRequest::getRequest).thenReturn(request);
        servlet.when(CurrentRequest::getResponse).thenReturn(response);
        failingReport(manager, failure);
    }

    /** A report whose denominator query fails with {@code failure}. */
    private static void failingReport(MockedStatic<ClinicalReportManager> manager, IllegalStateException failure) {
        var reports = mock(ClinicalReportManager.class);
        var denominator = mock(Denominator.class);
        when(denominator.getDenominatorList()).thenThrow(failure);
        when(reports.getDenominatorById("d")).thenReturn(denominator);
        when(reports.getNumeratorById("n")).thenReturn(mock(Numerator.class));
        manager.when(ClinicalReportManager::getInstance).thenReturn(reports);
    }

    /** The messages a capture holds at one level. */
    private static List<String> messages(LogCapture log, Level level) {
        return log.events().stream().filter(event -> event.getLevel() == level)
                .map(event -> event.getMessage().getFormattedMessage()).toList();
    }
}
