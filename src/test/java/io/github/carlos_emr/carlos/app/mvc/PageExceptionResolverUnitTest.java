/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.ServletException;

import org.apache.catalina.connector.ClientAbortException;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.layout.PatternLayout;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.stubbing.Answer;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingDataLoadException;
import io.github.carlos_emr.carlos.billings.ca.on.service.BillingFileWriteException;
import io.github.carlos_emr.carlos.billings.ca.on.validator.BillingValidationException;
import io.github.carlos_emr.carlos.billings.ca.on.web.OntarioBillingFailures;
import io.github.carlos_emr.carlos.integration.mcedt.McedtFailures;
import io.github.carlos_emr.carlos.integration.mcedt.McedtResourceIdException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.data.ReportBusyNotice;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.RETURNS_DEFAULTS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * What the user and the log get to know about a failure. {@link PageDispatcherServletUnitTest} has the
 * answers themselves; this test has the wording that the log tools read, and what must stay out of it.
 */
@Tag("unit")
@Tag("fast")
@Tag("security")
@DisplayName("Failures of pages")
class PageExceptionResolverUnitTest {

    private static final String UUID = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";
    private static final String CONTROLLER = Failing.class.getName();

    private static Exception failure;
    private static Throwable second;

    private PageServletFixture pages;
    private LogCapture log;

    /** Fails with what the test wants. */
    @PageController
    @PublicPage
    public static class Failing {

        @GetOrPostMapping("/failing")
        public String fail() throws Exception {
            throw failure;
        }
    }

    /** Has a method for exceptions that fails as well. */
    @PageController
    @PublicPage
    public static class FailingTwice {

        @GetOrPostMapping("/failingTwice")
        public String fail() throws Exception {
            throw failure;
        }

        @ExceptionHandler
        public String explain(IllegalStateException first) throws Throwable {
            throw second;
        }
    }

    /** Fails with what the test wants, with a page of its own for that. */
    @Controller
    @PublicPage
    public static class FailingBox {

        @GetOrPostMapping("/failingBox")
        public String fail() throws Exception {
            throw failure;
        }

        @ExceptionHandler(PageFault.class)
        public String failed() {
            return "encounter/LeftNavBarError";
        }
    }

    @BeforeEach
    void start() {
        pages = new PageServletFixture(Failing.class, FailingTwice.class, FailingBox.class,
                OntarioBillingFailures.class, McedtFailures.class);
        log = LogCapture.forLogger(IncidentLog.class);
    }

    @AfterEach
    void stop() {
        log.close();
        pages.close();
    }

    @Test
    @DisplayName("should log a fault once as an error, with what is needed to find it")
    void shouldLogFault_withIncidentAndController() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/failing");

        assertThat(send(request, new IllegalArgumentException("Identifier may not be null")).getStatus()).isEqualTo(500);

        assertThat(event().getLevel()).isEqualTo(Level.ERROR);
        assertThat(firstLine()).matches("Unhandled java\\.lang\\.IllegalArgumentException \\[incident " + UUID
                + "] in action \\Q" + CONTROLLER + "\\E \\(POST\\) provider=999998.*").contains(incident(request));
    }

    @Test
    @DisplayName("should keep the address, its query and the session out of the log")
    void shouldKeepRequest_outOfLog() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/failing");
        request.setRequestURI("/carlos/failing;jsessionid=FAKE-SESSION");
        request.setQueryString("hin=9876543210");
        request.addParameter("hin", "9876543210");

        send(request, new IllegalStateException("value was 9876543210"));

        assertThat(rendered()).contains("IllegalStateException")
                .doesNotContain("9876543210", "FAKE-SESSION", "/carlos/", "value was");
    }

    @Test
    @DisplayName("should log the trace of a fault without the text of any exception in it")
    void shouldWithholdText_fromWholeTrace() throws Exception {
        IllegalArgumentException cause = new IllegalArgumentException("FAKE-Patient cause");
        IllegalStateException top = new IllegalStateException("FAKE-Patient top", cause);
        top.addSuppressed(new IOException("FAKE-Patient suppressed"));
        cause.initCause(top); // Java allows a circle; logging it must end.

        send(pages.signedIn("GET", "/failing"), top);

        assertThat(rendered()).doesNotContain("FAKE-Patient")
                .contains("IllegalStateException", "IllegalArgumentException", "IOException",
                        "PageExceptionResolverUnitTest.shouldWithholdText_fromWholeTrace");
        assertThat(event().getThrown()).as("a layout would print its text").isNull();
        assertThat(top).hasMessage("FAKE-Patient top").hasCause(cause);
    }

    @Test
    @DisplayName("should ask the user to try again when every report session is in use, with one warning")
    void shouldSayServerIsBusy_whenReportQueueIsFull() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/failing");

        MockHttpServletResponse response = send(request, new IllegalStateException("FAKE-Patient report failed",
                new ReportCapacityException()));

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
        assertThat(event().getLevel()).isEqualTo(Level.WARN);
        assertThat(event().getThrown()).isNull();
        assertThat(rendered()).matches("Report refused \\[incident " + UUID + "]: all report sessions are in use "
                + "\\(setting db_report_max_active\\) in action \\Q" + CONTROLLER
                + "\\E \\(POST\\) provider=999998").contains(incident(request));
    }

    @Test
    @DisplayName("should show the page that a controller has for its faults, with status, number and log entry as always")
    void shouldShowPageOfController_forFault() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/failingBox");

        MockHttpServletResponse response = send(request, new IllegalStateException("FAKE-Patient"));

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/LeftNavBarError.jsp");
        assertThat(event().getLevel()).isEqualTo(Level.ERROR);
        assertThat(firstLine()).startsWith("Unhandled java.lang.IllegalStateException").contains(incident(request));
        assertThat(rendered()).doesNotContain("FAKE-Patient");
    }

    @Test
    @DisplayName("should tell the page of a controller from a busy server by the status")
    void shouldKeepStatusOfBusyServer_forPageOfController() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/failingBox");

        MockHttpServletResponse response = send(request, new ReportCapacityException());

        assertThat(response.getStatus()).isEqualTo(503);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/encounter/LeftNavBarError.jsp");
        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isEqualTo(true);
    }

    @Test
    @DisplayName("should refuse as everywhere when a controller has a page for its faults")
    void shouldShowRefusalPage_whenRightIsMissingInController() throws Exception {
        MockHttpServletResponse response = send(pages.signedIn("GET", "/failingBox"),
                new SecurityException("missing required sec object (_eChart)"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
    }

    @Test
    @DisplayName("should not blame a busy server for another fault")
    void shouldNotSayServerIsBusy_whenReportFailedOtherwise() throws Exception {
        MockHttpServletRequest request = pages.signedIn("POST", "/failing");

        assertThat(send(request, new IllegalStateException("report failed")).getStatus()).isEqualTo(500);

        assertThat(request.getAttribute(ReportBusyNotice.ATTRIBUTE)).isNull();
    }

    @Test
    @DisplayName("should name the missing right in one warning")
    void shouldLogRefusal_withSecurityObject() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/failing");

        MockHttpServletResponse response = send(request, new SecurityException("missing required sec object (_con)"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(event().getLevel()).isEqualTo(Level.WARN);
        assertThat(rendered()).matches("Authorization refused \\[incident " + UUID
                + "] java\\.lang\\.SecurityException in action \\Q" + CONTROLLER
                + "\\E \\(GET\\) provider=999998: missing required sec object \\(_con\\)").contains(incident(request));
    }

    static Stream<Exception> otherRefusals() {
        return Stream.of(new AccessDeniedException("FAKE-Patient"),
                new SecurityException("Invalid filename: FAKE-Patient-lab-report.pdf"),
                new SecurityException("missing required sec object (_con) FAKE-Patient"), new SecurityException(),
                new ServletException("FAKE-Patient", new SecurityException("FAKE-Patient")));
    }

    @ParameterizedTest
    @MethodSource("otherRefusals")
    @DisplayName("should refuse without repeating any other text")
    void shouldWithholdText_ofOtherRefusals(Exception refusal) throws Exception {
        MockHttpServletResponse response = send(pages.request("GET", "/failing"), refusal);

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        assertThat(rendered()).startsWith("Authorization refused").endsWith("provider=anonymous: refusal message withheld")
                .doesNotContain("FAKE-Patient");
    }

    static Stream<Arguments> expectedFailures() {
        String validation = "/WEB-INF/jsp/billing/CA/ON/billingValidationError.jsp";
        String file = "/WEB-INF/jsp/billing/CA/ON/billingFileWriteError.jsp";
        return Stream.of(
                Arguments.of("/admin/GstReport", new BillingValidationException("FAKE-Patient", hidden()), validation,
                        "Billing information could not be validated. Reload the chart and review the selected records,"
                                + " form values and existing entries before retrying."),
                Arguments.of("/admin/GstReport", new BillingFileWriteException("FAKE-Patient", "FAKE-Patient.txt",
                        hidden()), file, null),
                Arguments.of("/admin/GstReport", BillingFileWriteException.forReason(
                        BillingFileWriteException.Reason.BUSY, hidden()), file,
                        BillingFileWriteException.Reason.BUSY.publicMessage()),
                Arguments.of("/admin/GstReport", new BillingDataLoadException("FAKE-Patient", hidden(),
                        BillingDataLoadException.Phase.values()[0], Map.of("patient", "FAKE-Patient")), file, null));
    }

    private static Exception hidden() {
        return new IllegalStateException("FAKE-Patient");
    }

    @ParameterizedTest
    @MethodSource("expectedFailures")
    @DisplayName("should answer a known failure of Ontario billing with its page and a safe copy")
    void shouldShowOwnPage_forExpectedFailure(String address, Exception known, String page, String text)
            throws Exception {
        known.addSuppressed(hidden());
        assertOwnPage(address, known, known, page, text);
    }

    @ParameterizedTest
    @MethodSource("expectedFailures")
    @DisplayName("should answer it in the same way when other exceptions are around it")
    void shouldShowOwnPage_forExpectedFailureInsideOthers(String address, Exception known, String page, String text)
            throws Exception {
        assertOwnPage(address, known, new RuntimeException("FAKE-Patient", new IllegalStateException(known)), page, text);
    }

    private void assertOwnPage(String address, Exception known, Exception thrown, String page, String text)
            throws Exception {
        PageRoutes.Route route = PageRoutes.of(address);
        try (PageServletFixture billing = throwing(route, thrown)) {
            MockHttpServletRequest request = billing.signedIn("GET", address);

            MockHttpServletResponse response = billing.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo(page);
            assertThat(firstLine()).matches("Handled \\Q" + known.getClass().getName() + "\\E \\[incident " + UUID
                    + "] in action \\Q" + route.controllerType().getName() + "\\E \\(GET\\) provider=999998");
            assertThat(rendered()).contains(incident(request)).doesNotContain("FAKE-Patient");
            assertThat((Exception) request.getAttribute("exception")).isExactlyInstanceOf(known.getClass())
                    .isNotSameAs(known).hasNoCause().hasNoSuppressedExceptions()
                    .satisfies(copy -> assertThat(copy.getStackTrace()).isEmpty())
                    .message().isNotBlank().doesNotContain("FAKE-Patient")
                    .satisfies(message -> assertThat(message).isEqualTo(text == null ? message : text));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should answer an unknown mailbox resource with 400, also when another exception is around it")
    void shouldAnswerBadRequest_forUnknownMailboxResource(boolean inside) throws Exception {
        String address = "/mcedt/resourceInfo";
        Exception known = new McedtResourceIdException();
        try (PageServletFixture mailbox = throwing(PageRoutes.of(address), inside ? new RuntimeException(known) : known)) {
            MockHttpServletResponse response = mailbox.send(mailbox.signedIn("GET", address));

            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getErrorMessage()).isNull();
            assertThat(firstLine()).startsWith("Handled " + McedtResourceIdException.class.getName());
        }
    }

    @Test
    @DisplayName("should cut a file off, and log the unknown mailbox resource once, when a part of it has left")
    void shouldCutFileOff_forUnknownMailboxResourceHalfWay() throws Exception {
        String address = "/mcedt/resourceInfo";
        try (PageServletFixture mailbox = throwing(PageRoutes.of(address), new McedtResourceIdException())) {
            MockHttpServletResponse response = new MockHttpServletResponse();
            response.setContentType("application/pdf");
            response.flushBuffer();

            assertThatThrownBy(() -> mailbox.servlet().service(mailbox.signedIn("GET", address), response))
                    .isInstanceOf(ServletException.class).hasNoCause();

            assertThat(firstLine()).startsWith("Handled " + McedtResourceIdException.class.getName());
        }
    }

    @Test
    @Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    @DisplayName("should answer a failure whose causes run in a circle")
    void shouldAnswerServerError_forCircularCauses() throws Exception {
        ServletException first = new ServletException("FAKE-Patient");
        first.initCause(new ServletException("FAKE-Patient", first));

        assertThat(send(pages.signedIn("GET", "/failing"), first).getStatus()).isEqualTo(500);

        assertThat(firstLine()).startsWith("Unhandled " + ServletException.class.getName());
        assertThat(rendered()).doesNotContain("FAKE-Patient");
    }

    @ParameterizedTest
    @ValueSource(classes = {IllegalArgumentException.class, IOException.class, StackOverflowError.class})
    @DisplayName("should log what a method for exceptions throws, without its text, and answer the first failure")
    void shouldWithholdText_ofFailedMethodForExceptions(Class<? extends Throwable> type) throws Exception {
        second = type.getConstructor(String.class).newInstance("FAKE-Patient");
        second.addSuppressed(hidden());
        failure = hidden();
        try (LogCapture springs = LogCapture.forLogger(ExceptionHandlerExceptionResolver.class);
                LogCapture own = LogCapture.forLogger(DeclaredFailureResolver.class)) {
            assertThat(pages.send(pages.signedIn("GET", "/failingTwice")).getStatus()).isEqualTo(500);

            assertThat(springs.events()).isEmpty();
            assertThat(warnings(own)).singleElement().satisfies(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(rendered(event)).contains(FailingTwice.class.getName() + ".explain", type.getName())
                        .doesNotContain("FAKE-Patient");
            });
        }
        assertThat(firstLine()).startsWith("Unhandled " + IllegalStateException.class.getName());
    }

    @Test
    @DisplayName("should log nothing about a method for exceptions that passes the failure on")
    void shouldLogOnce_whenMethodForExceptionsDeclines() throws Exception {
        failure = hidden();
        second = failure;
        try (LogCapture own = LogCapture.forLogger(DeclaredFailureResolver.class)) {
            assertThat(pages.send(pages.signedIn("GET", "/failingTwice")).getStatus()).isEqualTo(500);

            assertThat(warnings(own)).isEmpty();
        }
        assertThat(firstLine()).startsWith("Unhandled " + IllegalStateException.class.getName());
    }

    @Test
    @DisplayName("should log nothing when the browser has left before a method for exceptions answered")
    void shouldLogNothing_whenBrowserLeavesMethodForExceptions() throws Exception {
        failure = hidden();
        second = new ClientAbortException();
        try (LogCapture own = LogCapture.forLogger(DeclaredFailureResolver.class)) {
            pages.send(pages.signedIn("GET", "/failingTwice"));

            assertThat(warnings(own)).isEmpty();
            assertThat(own.events()).as("also with the debug log").isNotEmpty()
                    .noneMatch(event -> rendered(event).contains("FAKE-Patient"));
        }
        assertThat(log.events()).isEmpty();
    }

    static Stream<Exception> expectedElsewhere() {
        return Stream.concat(expectedFailures().map(arguments -> (Exception) arguments.get()[1]),
                Stream.of(new McedtResourceIdException()));
    }

    @ParameterizedTest
    @MethodSource("expectedElsewhere")
    @DisplayName("should treat the same failure as a fault anywhere else")
    void shouldTreatAsFault_outsideItsModule(Exception known) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/failing");

        assertThat(send(request, known).getStatus()).isEqualTo(500);

        assertThat(request.getAttribute("exception")).isNull();
        assertThat(firstLine()).startsWith("Unhandled " + known.getClass().getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"error/securityError", "error/errorpage", "billing/CA/ON/billingValidationError",
            "billing/CA/ON/billingFileWriteError", "common/uploadRejected"})
    @DisplayName("should have the pages it shows")
    void shouldFindPage_forEachAnswer(String page) {
        assertThat(Path.of("src/main/webapp/WEB-INF/jsp", page + ".jsp")).isRegularFile();
    }

    @Test
    @DisplayName("should leave no page outside these rules")
    void shouldBeTheOnlyResolver_ofThePageServlet() {
        assertThat(pages.pages().getBeansOfType(org.springframework.web.servlet.HandlerExceptionResolver.class).values())
                .singleElement().isInstanceOf(PageExceptionResolver.class);
    }

    /** A page of the application whose handler fails. */
    private static PageServletFixture throwing(PageRoutes.Route route, Exception known) {
        Class<?> type = route.controllerType();
        return fixture(type, call -> {
            if (call.getMethod().getName().equals(route.handler())) {
                throw known;
            }
            return RETURNS_DEFAULTS.answer(call);
        });
    }

    private static <T> PageServletFixture fixture(Class<T> type, Answer<?> answer) {
        SecurityInfoManager everyRight = mock(SecurityInfoManager.class);
        when(everyRight.hasPrivilege(any(), any(), any(), nullable(String.class))).thenReturn(true);
        return PageServletFixture.with(everyRight, type, () -> mock(type, answer),
                OntarioBillingFailures.class, McedtFailures.class);
    }

    private MockHttpServletResponse send(MockHttpServletRequest request, Exception thrown) throws Exception {
        failure = thrown;
        return pages.send(request);
    }

    private static String incident(MockHttpServletRequest request) {
        return (String) request.getAttribute(IncidentLog.ATTRIBUTE);
    }

    private LogEvent event() {
        assertThat(log.events()).hasSize(1);
        return log.events().get(0);
    }

    private static List<LogEvent> warnings(LogCapture log) {
        return log.events().stream().filter(event -> event.getLevel().isMoreSpecificThan(Level.WARN)).toList();
    }

    private String rendered() {
        return rendered(event());
    }

    /** Everything that a log file would get. */
    private static String rendered(LogEvent event) {
        return PatternLayout.newBuilder().withPattern("%m%n%throwable").build().toSerializable(event).strip();
    }

    private String firstLine() {
        return rendered().lines().findFirst().orElseThrow();
    }
}
