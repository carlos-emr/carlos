/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.RequestPath;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.ServletRequestPathUtils;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.ClientAbort;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What a request gets from the page servlet, without a container around it. */
@Tag("unit")
@DisplayName("Page servlet")
class PageDispatcherServletUnitTest {

    private static final String ERROR_PAGE = "/WEB-INF/jsp/error/errorpage.jsp";
    private static final String REFUSAL_PAGE = "/WEB-INF/jsp/error/securityError.jsp";
    private static final String SECRET = "FAKE-Patient 1234567890";

    private static final List<String> RUNS = new ArrayList<>();

    private PageServletFixture pages;

    @BeforeEach
    void start() {
        RUNS.clear();
        pages = new PageServletFixture(Answers.class, Methods.class, Failures.class, Form.class, CheckedForm.class,
                Upload.class, Bare.class, Box.class, BrokenConstructor.class);
    }

    @AfterEach
    void stop() {
        pages.close();
        assertThat(PageRequestContext.current()).as("page request left behind on the thread").isNull();
        assertThat(LocaleContextHolder.getLocaleContext()).as("language left behind on the thread").isNull();
        assertThat(RequestContextHolder.getRequestAttributes()).as("request left behind on the thread").isNull();
    }

    /** One handler per kind of answer. */
    @PageController
    @PublicPage
    public static class Answers {

        private static int created;
        private final int number = ++created;

        @GetOrPostMapping("/answer/page")
        @Outcome(view = "/WEB-INF/jsp/answer.jsp")
        public String page(HttpServletRequest request) {
            RUNS.add("page " + (PageRequestContext.current().request() == request));
            request.setAttribute("number", number);
            return "success";
        }

        @GetOrPostMapping("/answer/other")
        @Outcome(forward = "/answer/page?again=1")
        public String other() {
            return "success";
        }

        @GetOrPostMapping("/answer/redirect")
        @Outcome(redirect = "/answer/page?a=1")
        public String redirect() {
            return "success";
        }

        @GetOrPostMapping("/answer/computed")
        public String computed(HttpServletRequest request) {
            return "redirect:" + request.getParameter("to");
        }

        @GetOrPostMapping("/answer/status")
        @Outcome(status = 204)
        public String status() {
            return "success";
        }

        @GetOrPostMapping("/answer/error")
        @Outcome(name = "gone", error = 410)
        public String error() {
            return "gone";
        }

        @GetOrPostMapping("/answer/written")
        public String written(HttpServletResponse response) throws IOException {
            response.setContentType("text/plain");
            response.getWriter().write("r\u00e9sum\u00e9");
            return "none";
        }

        @GetOrPostMapping("/answer/empty")
        public String empty() {
            return null;
        }

        @GetOrPostMapping("/answer/nothing")
        public void nothing(HttpServletRequest request, HttpServletResponse response) {
            RUNS.add("nothing");
        }

        @GetOrPostMapping("/answer/undeclared")
        @Outcome(view = "/WEB-INF/jsp/answer.jsp")
        public String undeclared(HttpServletRequest request) {
            return request.getParameter("outcome");
        }
    }

    /** Handlers that accept only some methods. */
    @PageController
    @PublicPage
    public static class Methods {

        @GetMapping("/method/read")
        @Outcome(view = "/WEB-INF/jsp/read.jsp")
        public String read(HttpServletRequest request) {
            RUNS.add(request.getMethod());
            return "success";
        }

        @PostMapping("/method/write")
        @Outcome(view = "/WEB-INF/jsp/written.jsp")
        public String write() {
            RUNS.add("write");
            return "success";
        }
    }

    /** Handlers that fail. */
    @PageController
    @PublicPage
    public static class Failures {

        @PageAttribute
        public String getTitle() {
            return "FAKE title";
        }

        @GetOrPostMapping("/fail/refused")
        public String refused() {
            throw new SecurityException("missing required sec object (_demographic)");
        }

        @GetOrPostMapping("/fail/refusedWithText")
        public String refusedWithText() {
            throw new SecurityException(SECRET);
        }

        @GetOrPostMapping("/fail/fault")
        public String fault(HttpServletResponse response) throws IOException {
            response.setContentType("application/pdf");
            response.setHeader("Content-Disposition", "attachment; filename=FAKE.pdf");
            response.getWriter().write("half a file");
            throw new IllegalStateException(SECRET);
        }

        @GetOrPostMapping("/fail/error")
        public String error() {
            throw new StackOverflowError(SECRET);
        }

        @GetOrPostMapping("/fail/ownPage")
        @Outcome(name = "failed", view = "/WEB-INF/jsp/own.jsp", onFailure = true)
        public String ownPage() {
            throw new IllegalStateException(SECRET);
        }

        @GetOrPostMapping("/fail/browserGone")
        public String browserGone() {
            throw new UncheckedIOException(new ClientAbortException());
        }

        @GetOrPostMapping("/fail/halfSent")
        public String halfSent(HttpServletRequest request, HttpServletResponse response) throws IOException {
            response.setContentType(request.getParameter("type"));
            response.getWriter().write("half");
            response.flushBuffer();
            throw new IllegalStateException(SECRET);
        }

        @GetOrPostMapping("/fail/unknown")
        public String unknown() {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        @GetOrPostMapping("/fail/halfSentThenUnknown")
        public String halfSentThenUnknown(HttpServletResponse response) throws IOException {
            response.flushBuffer();
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
    }

    /** A box of a larger page: it shows a page of its own where it stands. */
    @Controller
    @PublicPage
    public static class Box {

        @GetMapping("/fail/box")
        public String fail() {
            throw new IllegalStateException(SECRET);
        }

        @ExceptionHandler(PageFault.class)
        public String failed() {
            return "encounter/LeftNavBarError";
        }
    }

    /** Fails before any handler can run. */
    @PageController
    @PublicPage
    public static class BrokenConstructor {

        public BrokenConstructor() {
            throw new IllegalStateException(SECRET);
        }

        @GetOrPostMapping("/fail/constructor")
        public void never() {
            RUNS.add("never");
        }
    }

    /** A form with one number. */
    @PageController
    @PublicPage
    public static class Form extends PageSupport {

        @FormField
        private Integer amount;
        private String note = "note";

        public void setAmount(Integer amount) {
            this.amount = amount;
        }

        @PageAttribute
        public String getNote() {
            return note;
        }

        @GetOrPostMapping("/form/save")
        @PublicPage
        @Outcome(view = "/WEB-INF/jsp/saved.jsp")
        @Outcome(name = "input", view = "/WEB-INF/jsp/form.jsp")
        public String save() {
            RUNS.add("save " + amount);
            note = "saved " + amount;
            addActionMessage("Saved");
            return "success";
        }

        @GetOrPostMapping("/form/withoutInput")
        public String withoutInput() {
            RUNS.add("withoutInput " + amount);
            return null;
        }
    }

    /** Not for everybody. */
    @PageController
    @PublicPage
    public static class CheckedForm extends PageSupport {

        @GetOrPostMapping("/checkedForm/save")
        @RequiresSignIn("FAKE reason")
        public String save() {
            RUNS.add("checkedForm");
            return null;
        }
    }

    /** Takes files. */
    @PageController
    @PublicPage
    public static class Upload extends PageSupport implements UploadReceiver {

        @FormField
        private String title;

        @PageAttribute
        public String getTitle() {
            return title;
        }

        public void setTitle(String title) {
            this.title = title;
        }

        @Override
        public void withUploadedFiles(List<UploadedFile> files) {
            RUNS.add("files");
        }

        @GetOrPostMapping("/upload")
        @PublicPage
        @Outcome(name = "input", view = "/WEB-INF/jsp/form.jsp")
        public String save() {
            RUNS.add("upload");
            return null;
        }
    }

    /** Answers another server, not a browser. */
    @PageController
    @PublicPage
    public static class Bare {

        @BarePage
        @GetOrPostMapping("/bare/keys")
        public String keys() {
            RUNS.add("keys");
            return null;
        }
    }

    @Nested
    @DisplayName("answers")
    class AnswersOfHandlers {

        @Test
        @DisplayName("should forward to the page of the outcome")
        void shouldForwardToPage_forDeclaredOutcome() throws Exception {
            MockHttpServletResponse response = pages.send(pages.request("GET", "/answer/page"));

            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/answer.jsp");
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(RUNS).containsExactly("page true");
        }

        @Test
        @DisplayName("should create a new controller for every request")
        void shouldCreateController_forEveryRequest() throws Exception {
            MockHttpServletRequest first = pages.request("GET", "/answer/page");
            MockHttpServletRequest second = pages.request("GET", "/answer/page");
            pages.send(first);
            pages.send(second);

            assertThat(first.getAttribute("number")).isNotNull().isNotEqualTo(second.getAttribute("number"));
        }

        @Test
        @DisplayName("should include the page when the request itself is an include")
        void shouldIncludePage_whenRequestIsIncluded() throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/outer");
            request.setAttribute("jakarta.servlet.include.servlet_path", "/answer/page");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getIncludedUrl()).isEqualTo("/WEB-INF/jsp/answer.jsp");
            assertThat(response.getForwardedUrl()).isNull();
        }

        @Test
        @DisplayName("should forward to another address with its query")
        void shouldForwardToAddress_withQuery() throws Exception {
            assertThat(pages.send(pages.request("POST", "/answer/other")).getForwardedUrl())
                    .isEqualTo("/answer/page?again=1");
        }

        @Test
        @DisplayName("should redirect inside the application")
        void shouldRedirect_withContextPath() throws Exception {
            MockHttpServletResponse response = pages.send(pages.request("POST", "/answer/redirect"));

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/answer/page?a=1");
        }

        @ParameterizedTest
        @ValueSource(strings = {"/answer/page", "/answer/page?a=1&b=%2F%2F+c", "/r\u00e9sum\u00e9"})
        @DisplayName("should redirect to a computed address without changing it")
        void shouldRedirect_toComputedAddress(String address) throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/answer/computed");
            request.addParameter("to", address);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(302);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos" + address);
        }

        @ParameterizedTest
        @ValueSource(strings = {"//evil.example", "/\\evil.example", "https://evil.example/", "answer/page", "",
                "/page\r\nSet-Cookie: FAKE=1", "javascript:alert(1)"})
        @DisplayName("should not redirect anywhere else")
        void shouldFail_forComputedAddressOutside(String address) throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/answer/computed");
            request.addParameter("to", address);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getForwardedUrl()).isEqualTo(ERROR_PAGE);
            assertThat(response.getHeaderNames()).doesNotContain("Location", "Set-Cookie");
        }

        @Test
        @DisplayName("should send a status with or without the error page")
        void shouldSendStatus_forStatusOutcomes() throws Exception {
            MockHttpServletResponse plain = pages.send(pages.request("POST", "/answer/status"));
            MockHttpServletResponse error = pages.send(pages.request("POST", "/answer/error"));

            assertThat(plain.getStatus()).isEqualTo(204);
            assertThat(plain.isCommitted()).as("sendError used").isFalse();
            assertThat(error.getStatus()).isEqualTo(410);
            assertThat(error.isCommitted()).as("sendError used").isTrue();
        }

        @Test
        @DisplayName("should leave a written response alone and write UTF-8")
        void shouldKeepResponse_whenHandlerWroteIt() throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/answer/written");
            request.addHeader("Accept-Language", "fr-CA");
            request.addPreferredLocale(java.util.Locale.CANADA_FRENCH);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getContentAsString()).isEqualTo("r\u00e9sum\u00e9");
            assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
            assertThat(response.getHeader("Content-Language")).isEqualTo("fr-CA");
        }

        @ParameterizedTest
        @ValueSource(strings = {"/answer/empty", "/answer/nothing"})
        @DisplayName("should keep an empty answer empty")
        void shouldKeepAnswerEmpty_withoutOutcome(String address) throws Exception {
            MockHttpServletResponse response = pages.send(pages.request("GET", address));

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getContentAsByteArray()).isEmpty();
            assertThat(response.getForwardedUrl()).isNull();
        }

        @ParameterizedTest
        @ValueSource(strings = {"other", "", "Success", "redirect:https://evil.example/", "forward:/WEB-INF/web.xml",
                "/WEB-INF/jsp/answer.jsp"})
        @DisplayName("should never take an undeclared outcome for an address")
        void shouldFail_forUndeclaredOutcome(String outcome) throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/answer/undeclared");
            request.addParameter("outcome", outcome);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getForwardedUrl()).isEqualTo(ERROR_PAGE);
            assertThat(response.getRedirectedUrl()).isNull();
        }
    }

    @Nested
    @DisplayName("addresses and methods")
    class AddressesAndMethods {

        @ParameterizedTest
        @ValueSource(strings = {"/unknown", "/answer", "/answer/", "/answer/page/", "/ANSWER/page", "/answer/page.do",
                "/answer/page.json", "/answer/p%61ge"})
        @DisplayName("should answer 404 for an address nobody declared")
        void shouldAnswerNotFound_forUnknownAddress(String address) throws Exception {
            MockHttpServletResponse response = pages.send(pages.signedIn("GET", address));

            assertThat(response.getStatus()).isEqualTo(404);
            assertThat(response.getHeader("Vary")).isNull();
            assertThat(RUNS).isEmpty();
        }

        @Test
        @DisplayName("should answer 405 with the accepted methods, after the other checks")
        void shouldAnswerMethodNotAllowed_forWrongMethod() throws Exception {
            MockHttpServletResponse get = pages.send(pages.request("GET", "/method/write"));
            MockHttpServletResponse delete = pages.send(pages.request("DELETE", "/method/read"));
            MockHttpServletRequest crossSite = pages.request("GET", "/method/write");
            crossSite.addHeader("Sec-Fetch-Site", "cross-site");

            assertThat(get.getStatus()).isEqualTo(405);
            assertThat(get.getHeader("Allow")).isEqualTo("POST");
            assertThat(get.getHeader("Vary")).isNotNull();
            assertThat(delete.getStatus()).isEqualTo(405);
            assertThat(delete.getHeader("Allow")).isEqualTo("GET, HEAD");
            assertThat(pages.send(crossSite).getStatus()).isEqualTo(403);
            assertThat(RUNS).isEmpty();
        }

        @Test
        @DisplayName("should answer HEAD wherever GET is answered")
        void shouldAnswerHead_forGetAddress() throws Exception {
            assertThat(pages.send(pages.request("HEAD", "/method/read")).getStatus()).isEqualTo(200);
            assertThat(RUNS).containsExactly("HEAD");
        }

        @ParameterizedTest
        @CsvSource(delimiter = '|', value = {"/method/read|GET, HEAD, OPTIONS", "/method/write|POST, OPTIONS",
                "/answer/page|GET, HEAD, POST, OPTIONS"})
        @DisplayName("should answer OPTIONS without creating the controller")
        void shouldDescribeAddress_forOptions(String address, String allowed) throws Exception {
            MockHttpServletRequest preFlight = pages.request("OPTIONS", address);
            preFlight.addHeader("Origin", "https://evil.example");
            preFlight.addHeader("Access-Control-Request-Method", "POST");

            MockHttpServletResponse response = pages.send(preFlight);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getHeader("Allow")).isEqualTo(allowed);
            assertThat(response.getHeader("Access-Control-Allow-Origin")).isNull();
            assertThat(RUNS).isEmpty();
        }

        @Test
        @DisplayName("should answer 404 to OPTIONS for an unknown address")
        void shouldAnswerNotFound_forUnknownOptions() throws Exception {
            assertThat(pages.send(pages.request("OPTIONS", "/unknown")).getStatus()).isEqualTo(404);
        }

        @Test
        @DisplayName("should refuse OPTIONS from another web site like every other method")
        void shouldRefuseOptions_fromOtherSite() throws Exception {
            MockHttpServletRequest preFlight = pages.request("OPTIONS", "/method/write");
            preFlight.addHeader("Origin", "https://evil.example");
            preFlight.addHeader("Access-Control-Request-Method", "POST");
            preFlight.addHeader("Sec-Fetch-Site", "cross-site");
            preFlight.addHeader("Sec-Fetch-Mode", "cors");

            MockHttpServletResponse response = pages.send(preFlight);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getHeader("Allow")).isNull();
            assertThat(RUNS).isEmpty();
        }

        @ParameterizedTest
        @ValueSource(strings = {"GET", "OPTIONS"})
        @DisplayName("should leave the path of the page around it as it was")
        void shouldRestorePath_ofOuterDispatch(String method) throws Exception {
            MockHttpServletRequest nested = pages.request(method, "/method/read");
            RequestPath outer = RequestPath.parse("/outer", null);
            ServletRequestPathUtils.setParsedRequestPath(outer, nested);

            assertThat(pages.send(nested).getStatus()).isEqualTo(200);

            assertThat(ServletRequestPathUtils.getParsedRequestPath(nested)).isSameAs(outer);
        }
    }

    @Nested
    @DisplayName("browser headers")
    class BrowserHeaders {

        @ParameterizedTest
        @CsvSource(value = {
                "POST,NULL,NULL,NULL,200", "POST,'',NULL,NULL,200", "POST,same-origin,cors,empty,200",
                "POST,Same-Site,navigate,document,200", "POST,none,navigate,document,200",
                "POST,cross-site,navigate,document,403", "GET,cross-site,navigate,document,200",
                "HEAD,cross-site,Navigate,NULL,200", "GET,cross-site,navigate,embed,403",
                "GET,cross-site,navigate,Object,403", "GET,cross-site,no-cors,image,403",
                "GET,cross-site,NULL,NULL,403", "GET,anything,cors,empty,403"}, nullValues = "NULL")
        @DisplayName("should refuse what another web site sent")
        void shouldDecide_byFetchMetadata(String method, String site, String mode, String destination, int status)
                throws Exception {
            MockHttpServletRequest request = pages.signedIn(method, "/answer/page");
            header(request, "Sec-Fetch-Site", site);
            header(request, "Sec-Fetch-Mode", mode);
            header(request, "Sec-Fetch-Dest", destination);

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(RUNS).hasSize(status == 200 ? 1 : 0);
            assertThat(response.getHeader("Vary"))
                    .isEqualTo("Sec-Fetch-Dest,Sec-Fetch-Mode,Sec-Fetch-Site,Sec-Fetch-User");
            assertThat(response.getHeader("Cross-Origin-Embedder-Policy-Report-Only")).isEqualTo("require-corp");
            assertThat(response.getHeader("Content-Security-Policy-Report-Only")).matches(
                    "object-src 'none'; script-src 'nonce-[A-Za-z0-9_-]{24}' 'strict-dynamic' http: https:; base-uri 'none'; ");
        }

        private void header(MockHttpServletRequest request, String name, String value) {
            if (value != null) {
                request.addHeader(name, value);
            }
        }

        @Test
        @DisplayName("should use a new nonce each time and none without a session")
        void shouldCreateNonce_forEachAnswerInSession() throws Exception {
            String name = "Content-Security-Policy-Report-Only";
            String first = pages.send(pages.signedIn("GET", "/answer/page")).getHeader(name);
            String second = pages.send(pages.signedIn("GET", "/answer/page")).getHeader(name);

            assertThat(first).isNotNull().isNotEqualTo(second);
            MockHttpServletRequest anonymous = pages.request("GET", "/answer/page");
            assertThat(pages.send(anonymous).getHeader(name)).isNull();
            assertThat(anonymous.getSession(false)).as("session created").isNull();
        }

        @Test
        @DisplayName("should leave a bare page without them")
        void shouldSkipHeaders_forBarePage() throws Exception {
            MockHttpServletRequest request = pages.signedIn("POST", "/bare/keys");
            request.addHeader("Sec-Fetch-Site", "cross-site");

            MockHttpServletResponse response = pages.send(request);

            assertThat(RUNS).containsExactly("keys");
            assertThat(response.getHeaderNames()).isNotEmpty().doesNotContain("Vary", "Content-Security-Policy-Report-Only",
                    "Cross-Origin-Embedder-Policy-Report-Only");
        }
    }

    @Nested
    @DisplayName("forms")
    class Forms {

        @Test
        @DisplayName("should fill the form, run the handler and publish its values")
        void shouldFillForm_beforeHandlerRuns() throws Exception {
            MockHttpServletRequest request = pages.request("POST", "/form/save");
            request.addParameter("amount", "12");

            MockHttpServletResponse response = pages.send(request);

            assertThat(RUNS).containsExactly("save 12");
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/saved.jsp");
            assertThat(request.getAttribute("note")).isEqualTo("saved 12");
            assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("Saved"));
            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of());
            assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of());
        }

        @Test
        @DisplayName("should show the form again when a value cannot be read")
        void shouldAnswerWithInput_whenValueIsUnreadable() throws Exception {
            MockHttpServletRequest request = pages.request("POST", "/form/save");
            request.addPreferredLocale(java.util.Locale.FRENCH);
            request.addParameter("amount", "twelve");

            MockHttpServletResponse response = pages.send(request);

            assertThat(RUNS).isEmpty();
            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form.jsp");
            assertThat(request.getAttribute("note")).isEqualTo("note");
            assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("amount",
                    List.of("La valeur du champ \u00ab amount \u00bb n'a pas pu \u00eatre lue.")));
        }

        @Test
        @DisplayName("should refuse a form that did not arrive whole, also where nobody expects files")
        void shouldRefuseForm_whenIncomplete() throws Exception {
            MockHttpServletRequest request = halfForm("/answer/page");

            MockHttpServletResponse response = pages.send(request);

            assertThat(RUNS).isEmpty();
            assertThat(response.getStatus()).isEqualTo(400);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/uploadRejected.jsp");
            assertThat(request.getAttribute("actionErrors"))
                    .isEqualTo(List.of("The form could not be received. Please try again."));
        }

        @Test
        @DisplayName("should keep what the user typed when only a file is refused, and hand over no file")
        void shouldKeepTexts_whenFileIsRefused() throws Exception {
            MockHttpServletRequest request = form("/upload", PostedForm.body(PostedForm.text("title", "FAKE title"),
                    PostedForm.file("a", "a.txt", null, "a"), PostedForm.file("b", "b.txt", null, "")));

            MockHttpServletResponse response = pages.send(request);

            assertThat(RUNS).isEmpty();
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/form.jsp");
            assertThat(request.getAttribute("title")).isEqualTo("FAKE title");
            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("The file \"b.txt\" is empty."));
        }

        @Test
        @DisplayName("should leave a form alone that another servlet has accepted and forwards")
        void shouldRunHandler_whenFormIsForwarded() throws Exception {
            MockHttpServletRequest request = halfForm("/answer/page");
            request.setDispatcherType(DispatcherType.FORWARD);

            assertThat(pages.send(request).getStatus()).isEqualTo(200);
            assertThat(RUNS).hasSize(1);
        }

        @ParameterizedTest
        @CsvSource({"/unknown, 404", "/method/read, 405", "/checkedForm/save, 403", "/bare/keys, 200"})
        @DisplayName("should not read the body before address, method and right are known")
        void shouldNotReadBody_beforeRequestIsChecked(String address, int status) throws Exception {
            MockHttpServletRequest request = pages.request("POST", address);
            request.setContentType(PostedForm.TYPE);
            HttpServletRequestWrapper unread = new HttpServletRequestWrapper(request) {
                @Override
                public ServletInputStream getInputStream() {
                    throw new AssertionError("The body was read");
                }
            };

            assertThat(pages.send(unread).getStatus()).isEqualTo(status);
        }

        private MockHttpServletRequest halfForm(String address) {
            byte[] whole = PostedForm.body(PostedForm.text("amount", "12"));
            return form(address, Arrays.copyOf(whole, whole.length - 6));
        }

        private MockHttpServletRequest form(String address, byte[] body) {
            MockHttpServletRequest request = pages.signedIn("POST", address);
            request.setContentType(PostedForm.TYPE);
            request.setContent(body);
            return request;
        }

        @Test
        @DisplayName("should answer 400 when the handler has no page for refused input")
        void shouldAnswerBadRequest_withoutInputOutcome() throws Exception {
            MockHttpServletRequest request = pages.request("POST", "/form/withoutInput");
            request.addParameter("amount", "1,5");

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
            assertThat(RUNS).isEmpty();
        }
    }

    @Nested
    @DisplayName("failures")
    class FailuresOfHandlers {

        @ParameterizedTest
        @ValueSource(strings = {"/fail/refused", "/fail/refusedWithText"})
        @DisplayName("should answer a missing right with 403")
        void shouldAnswerForbidden_forSecurityException(String address) throws Exception {
            try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
                MockHttpServletRequest request = pages.signedIn("GET", address);
                MockHttpServletResponse response = pages.send(request);

                assertThat(response.getStatus()).isEqualTo(403);
                assertThat(response.getForwardedUrl()).isEqualTo(REFUSAL_PAGE);
                assertThat(response.getHeader("Content-Security-Policy-Report-Only")).isNotNull();
                String incident = (String) request.getAttribute("carlosIncidentId");
                assertThat(log.messages()).singleElement().asString()
                        .contains(incident, Failures.class.getName(), "(GET)").doesNotContain(SECRET);
                assertHidden(request);
            }
        }

        @ParameterizedTest
        @ValueSource(strings = {"/fail/fault", "/fail/error", "/fail/constructor"})
        @DisplayName("should answer a fault with the error page and log it once without its text")
        void shouldAnswerServerError_forFault(String address) throws Exception {
            try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
                MockHttpServletRequest request = pages.signedIn("GET", address);
                MockHttpServletResponse response = pages.send(request);

                assertThat(response.getStatus()).isEqualTo(500);
                assertThat(response.getForwardedUrl()).isEqualTo(ERROR_PAGE);
                assertThat(response.getContentAsString()).isEmpty();
                assertThat(response.getHeader("Content-Disposition")).isNull();
                String incident = (String) request.getAttribute("carlosIncidentId");
                assertThat(log.messages()).singleElement().asString().contains(incident).doesNotContain(SECRET);
                assertHidden(request);
            }
            assertThat(RUNS).isEmpty();
        }

        private void assertHidden(MockHttpServletRequest request) {
            for (String name : java.util.Collections.list(request.getAttributeNames())) {
                assertThat(String.valueOf(request.getAttribute(name))).as(name).doesNotContain(SECRET);
            }
        }

        @Test
        @DisplayName("should use the page a handler declares for its failures")
        void shouldAnswerWithOwnPage_whenDeclared() throws Exception {
            MockHttpServletResponse response = pages.send(pages.request("GET", "/fail/ownPage"));

            assertThat(response.getStatus()).isEqualTo(500);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/own.jsp");
        }

        @Test
        @DisplayName("should show the page of a box in the place of the box")
        void shouldIncludePageOfController_whenABoxFails() throws Exception {
            MockHttpServletRequest request = pages.signedIn("GET", "/outer");
            request.setAttribute("jakarta.servlet.include.request_uri", "/carlos/fail/box");
            request.setAttribute("jakarta.servlet.include.servlet_path", "/fail/box");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getIncludedUrl()).isEqualTo("/WEB-INF/jsp/encounter/LeftNavBarError.jsp");
            assertThat(response.getForwardedUrl()).isNull();
            assertHidden(request);
        }

        @ParameterizedTest
        @CsvSource({"/fail/ownPage, FAKE title", "/fail/fault,", "/fail/refused,"})
        @DisplayName("should hand the values of a controller that failed only to the page it declares for that")
        void shouldHandOverValues_toOwnPageOnly(String address, String title) throws Exception {
            MockHttpServletRequest request = pages.signedIn("GET", address);

            pages.send(request);

            assertThat(request.getAttribute("title")).isEqualTo(title);
        }

        @Test
        @DisplayName("should leave with the abort itself, and without an incident, when the browser is gone")
        void shouldLeaveWithAbort_whenBrowserIsGone() {
            MockHttpServletRequest request = pages.request("GET", "/fail/browserGone");
            try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
                assertThatThrownBy(() -> pages.send(request)).matches(ClientAbort::isClientAbort);

                assertThat(log.messages()).isEmpty();
                assertThat(request.getAttribute(IncidentLog.ATTRIBUTE)).isNull();
            }
        }

        @Test
        @DisplayName("should break off a half-sent file instead of completing it")
        void shouldLeaveWithException_whenFileIsHalfSent() {
            MockHttpServletRequest request = pages.request("GET", "/fail/halfSent");
            request.addParameter("type", "application/pdf");

            assertThatThrownBy(() -> pages.send(request)).isInstanceOf(ServletException.class)
                    .hasNoCause().message().doesNotContain(SECRET);
        }

        @Test
        @DisplayName("should treat a refusal like any other failure once a part of the answer has left")
        void shouldLeaveWithException_whenRefusalComesTooLate() {
            try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
                assertThatThrownBy(() -> pages.send(pages.request("GET", "/fail/halfSentThenUnknown")))
                        .isInstanceOf(ServletException.class);

                assertThat(log.messages()).hasSize(1);
            }
        }

        @Test
        @DisplayName("should log nothing when the browser has left before it got its refusal")
        void shouldLogNothing_whenRefusalCannotBeSent() throws Exception {
            MockHttpServletResponse response = new MockHttpServletResponse() {
                @Override
                public void sendError(int status) throws IOException {
                    throw new IOException("FAKE broken pipe");
                }
            };
            MockHttpServletRequest request = pages.request("GET", "/fail/unknown");
            try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
                pages.servlet().service(request, response);

                assertThat(log.messages()).isEmpty();
            }
        }

        @Test
        @DisplayName("should add the error page to a half-sent page")
        void shouldIncludeErrorPage_whenPageIsHalfSent() throws Exception {
            MockHttpServletRequest request = pages.request("GET", "/fail/halfSent");
            request.addParameter("type", "text/html");

            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getContentAsString()).isEqualTo("half");
            assertThat(response.getIncludedUrl()).isEqualTo(ERROR_PAGE);
        }
    }
}
