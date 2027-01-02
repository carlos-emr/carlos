/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.sec;

import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import jakarta.servlet.RequestDispatcher;
import org.apache.catalina.session.StandardSession;
import org.apache.jasper.JasperException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * A page whose session a logout ended while it rendered is answered as signed out, not as a 500.
 * The refusal used here is Tomcat's own: a real {@link StandardSession} made invalid and then read.
 */
@Tag("unit")
@Tag("fast")
@DisplayName("SessionEndedDuringRequest")
class SessionEndedDuringRequestUnitTest extends CarlosUnitTestBase {

    private static final String ERROR_PAGE_URI = "/carlos/WEB-INF/jsp/error/errorpage.jsp";
    private static final String SCHEDULE_URI = "/carlos/provider/providercontrol";

    @Test
    @DisplayName("should redirect to the sign-in page, not the logout page, when a logout ended the session while the schedule rendered")
    void shouldRedirectToSignInPage_whenAnotherRequestEndedTheSessionMidPage() throws Exception {
        // The day sheet is included, so Jasper hands the error page its failure wrapped.
        JasperException failure = new JasperException(tomcatRefusal());
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (LogCapture capture = LogCapture.forLogger(SessionEndedDuringRequest.class)) {
            assertThat(SessionEndedDuringRequest.answer(failure, request, response)).isTrue();

            assertThat(response.getStatus()).isEqualTo(302);
            // Not /logoutPage: its logout POST would end a sign-in the clinician has made since.
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/index");
            assertThat(capture.events()).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getThrown()).isNull();
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("method=GET", "uri=" + SCHEDULE_URI)
                        .doesNotContain("errorpage.jsp");
            });
        }
    }

    @Test
    @DisplayName("should answer 401 when the request whose session ended was a script's")
    void shouldAnswer401_whenTheEndedRequestWasAjax() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        request.addHeader("X-Requested-With", "XMLHttpRequest");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(tomcatRefusal(), request, response)).isTrue();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should decide on the address the client asked for, not the error page's")
    void shouldAnswerWithStatus_forDownloadRouteTheClientRequested() throws Exception {
        MockHttpServletRequest request = endedSessionRequest("/carlos/servlet/BackupDownload/report.pdf");
        request.addHeader("Accept", "text/html");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(tomcatRefusal(), request, response)).isTrue();

        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("An expired ID alone cannot explain an error when neither exception is present")
    void shouldLeaveErrorPageUnchanged_whenNoExceptionWasRecorded() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(null, request, response)).isFalse();
        assertThat(response.isCommitted()).isFalse();
    }

    @Test
    @DisplayName("should read the recorded error exception when the page passes none")
    void shouldReadRecordedErrorException_whenPageExceptionIsNull() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        request.setAttribute(RequestDispatcher.ERROR_EXCEPTION, tomcatRefusal());
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(null, request, response)).isTrue();

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/index");
    }

    @Test
    @DisplayName("should leave the failure to the error page while the session is still live")
    void shouldLeaveFailureToErrorPage_whenSessionIsStillLive() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        request.setRequestedSessionIdValid(true);
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (LogCapture capture = LogCapture.forLogger(SessionEndedDuringRequest.class)) {
            assertThat(SessionEndedDuringRequest.answer(tomcatRefusal(), request, response)).isFalse();
            assertThat(capture.events()).isEmpty();
        }
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should leave the failure to the error page when the request arrived without a session")
    void shouldLeaveFailureToErrorPage_whenRequestArrivedWithoutSession() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        request.setRequestedSessionId(null);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(tomcatRefusal(), request, response)).isFalse();

        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should leave any other IllegalStateException to the error page")
    void shouldLeaveFailureToErrorPage_whenIllegalStateIsNotTomcatsSessionRefusal() throws Exception {
        MockHttpServletRequest request = endedSessionRequest(SCHEDULE_URI);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(SessionEndedDuringRequest.answer(
                new JasperException(new IllegalStateException("FAKE page state")), request, response)).isFalse();
        assertThat(SessionEndedDuringRequest.answer(new RuntimeException("FAKE"), request, response)).isFalse();

        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should report the session ended only when the session the request carried is gone")
    void shouldReportSessionEnded_onlyWhenRequestedSessionIsGone() {
        MockHttpServletRequest ended = endedSessionRequest(SCHEDULE_URI);
        MockHttpServletRequest live = endedSessionRequest(SCHEDULE_URI);
        live.setRequestedSessionIdValid(true);
        MockHttpServletRequest neverSignedIn = endedSessionRequest(SCHEDULE_URI);
        neverSignedIn.setRequestedSessionId(null);
        neverSignedIn.setRequestedSessionIdValid(false);

        assertThat(SessionEndedDuringRequest.sessionEnded(ended)).isTrue();
        assertThat(SessionEndedDuringRequest.sessionEnded(live)).isFalse();
        assertThat(SessionEndedDuringRequest.sessionEnded(neverSignedIn)).isFalse();
    }

    @Test
    @DisplayName("should stop walking a cyclic cause chain")
    void shouldReturnFalse_forCyclicCauseChain() {
        RuntimeException first = new RuntimeException("FAKE first");
        RuntimeException second = new RuntimeException("FAKE second", first);
        first.initCause(second);

        assertThat(SessionEndedDuringRequest.refusedByEndedSession(first)).isFalse();
    }

    @Test
    @DisplayName("should stop walking a cause chain at its bound")
    void shouldReturnFalse_whenRefusalLiesBeyondCauseBound() {
        Throwable failure = tomcatRefusal();
        for (int depth = 0; depth < 100; depth++) {
            failure = new RuntimeException("FAKE wrapper", failure);
        }

        assertThat(SessionEndedDuringRequest.refusedByEndedSession(failure)).isFalse();
    }

    @Test
    @DisplayName("should not take an IllegalStateException without a stack trace for Tomcat's refusal")
    void shouldReturnFalse_forIllegalStateWithoutStackTrace() {
        // The JVM can drop the trace of an exception it throws often; nothing then says who threw it.
        IllegalStateException traceless = new IllegalStateException("FAKE");
        traceless.setStackTrace(new StackTraceElement[0]);

        assertThat(SessionEndedDuringRequest.refusedByEndedSession(traceless)).isFalse();
    }

    @Test
    @DisplayName("should decide on the request's own address when it was not forwarded from another")
    void shouldAnswerWithStatus_whenErrorPageRequestWasNotForwarded() throws Exception {
        MockHttpServletRequest direct = endedSessionRequest(SCHEDULE_URI);
        direct.setRequestURI("/carlos/servlet/BackupDownload/report.pdf");
        direct.removeAttribute(RequestDispatcher.FORWARD_REQUEST_URI);
        MockHttpServletRequest forwardedToItself = endedSessionRequest("/carlos/servlet/BackupDownload/report.pdf");
        forwardedToItself.setRequestURI("/carlos/servlet/BackupDownload/report.pdf");

        for (MockHttpServletRequest request : new MockHttpServletRequest[] {direct, forwardedToItself}) {
            MockHttpServletResponse response = new MockHttpServletResponse();

            assertThat(SessionEndedDuringRequest.answer(tomcatRefusal(), request, response)).isTrue();

            assertThat(response.getStatus()).isEqualTo(401);
            assertThat(response.getRedirectedUrl()).isNull();
        }
    }

    /** What Tomcat throws when a page reads a session that another request has invalidated. */
    private static IllegalStateException tomcatRefusal() {
        StandardSession session = new StandardSession(null);
        session.setValid(false);
        try {
            session.getAttribute("userrole");
        } catch (IllegalStateException refusal) {
            assertThat(refusal.getStackTrace()[0].getClassName())
                    .startsWith(SessionEndedDuringRequest.TOMCAT_SESSION_PACKAGE);
            return refusal;
        }
        throw new AssertionError("Tomcat read an invalidated session without refusing");
    }

    /** The error page's request: forwarded from the client's route, whose session has since ended. */
    private static MockHttpServletRequest endedSessionRequest(String clientUri) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", ERROR_PAGE_URI);
        request.setContextPath("/carlos");
        request.setRequestURI(ERROR_PAGE_URI);
        request.setAttribute(RequestDispatcher.FORWARD_REQUEST_URI, clientUri);
        request.setRequestedSessionId("FAKE-ENDED-SESSION");
        request.setRequestedSessionIdValid(false);
        request.setRemoteAddr("127.0.0.1");
        return request;
    }
}
