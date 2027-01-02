/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.when;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.constraints.NotBlank;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.commn.model.Clinic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** What a controller written in Spring's own form can take and answer. */
@DisplayName("Standard page controller")
@Tag("unit")
class StandardControllerUnitTest {

    private static Pages last;

    private PageServletFixture pages;

    /** One handler per kind of answer and argument. */
    @Controller
    @PublicPage
    public static class Pages {

        private Object seen;

        public Pages() {
            last = this;
        }

        @GetMapping("/page")
        public String page(Model model) {
            model.addAttribute("clinicName", "FAKE Clinic");
            return "admin/clinicAdmin";
        }

        @GetMapping("/go-on")
        public String goOn(Model model) {
            model.addAttribute("clinicName", "FAKE Clinic");
            return "forward:/page?a=1";
        }

        @GetOrPostMapping("/shown-after")
        public String shownAfter() {
            return "admin/clinicAdmin";
        }

        @PostMapping("/send-away")
        public String sendAway(@RequestParam("to") String address, Model model) {
            model.addAttribute("clinicName", "not for the address");
            return "redirect:" + address;
        }

        /** The mistake that the check of page names is there for. */
        @GetMapping("/page-by-parameter")
        public String pageByParameter(@RequestParam("page") String name) {
            return name;
        }

        @GetMapping("/written")
        public void written(HttpServletResponse response) throws IOException {
            response.getWriter().write("done");
        }

        @GetMapping("/written-sometimes")
        public String writtenSometimes(@RequestParam(name = "write", defaultValue = "false") boolean write,
                                       HttpServletResponse response) throws IOException {
            if (write) {
                response.getWriter().write("done");
                return null;
            }
            return "admin/clinicAdmin";
        }

        @GetMapping("/forgotten")
        public String forgotten() {
            return null;
        }

        @GetMapping("/arguments")
        public void arguments(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
                              Locale language, Model model) {
            seen = List.of(request.getServletPath(), user == null ? "nobody" : user.getLoggedInProviderNo(), language);
        }

        @GetMapping("/messages")
        public String messages(PageMessages messages) {
            messages.addError("upload.refused.emptyFile", "FAKE.txt");
            messages.addNoteText("A note.");
            messages.addFieldErrorText("name", "A name is missing.");
            return "admin/clinicAdmin";
        }

        @PostMapping(path = "/no-longer", params = {"!method", "!action"})
        public void noLonger(HttpServletResponse response) {
            seen = "ran";
        }

        @GetMapping(path = "/some-no-longer", params = {"method!=save", "method!=Settle Bill"})
        public void someNoLonger(HttpServletResponse response) {
            seen = "ran";
        }

        @GetOrPostMapping(value = "/only-shows", params = "!method")
        public void onlyShows(HttpServletResponse response) {
            seen = "ran";
        }
    }

    /** On the way from the older form to the standard one: outcomes, but already with arguments and a right. */
    @PageController
    @RequiresSignIn("the test needs a user only")
    public static class HalfWay extends PageSupport {

        @GetMapping("/half-way")
        @Outcome(view = "/WEB-INF/jsp/admin/clinicAdmin.jsp")
        public String show(LoggedInInfo user, PageMessages messages, Model model) {
            messages.addErrorText("An error for " + user.getLoggedInProviderNo());
            model.addAttribute("clinicName", "FAKE Clinic");
            return SUCCESS;
        }

        @GetMapping("/half-way-fails")
        public String fail() {
            throw new IllegalStateException("not for the page");
        }

        /** Names its page as in the standard form: outcomes are declared for addresses only. */
        @ExceptionHandler
        public String failed(IllegalStateException failure, PageMessages messages) {
            messages.addErrorText("It did not work.");
            return "admin/clinicAdmin";
        }
    }

    /** Takes some parameters no longer, and not everybody may use it. */
    @Controller
    @RequiresPrivilege("_admin")
    public static class Restricted {

        @GetOrPostMapping(value = "/restricted", params = {"!method", "kind!=old"})
        public void show(HttpServletResponse response) throws IOException {
            response.getWriter().write("shown");
        }

        @PostMapping("/restricted-write")
        public void write(LoggedInInfo user, HttpServletResponse response) throws IOException {
            response.getWriter().write("written by " + user);
        }
    }

    /** Answers its exceptions, one in each way. */
    @Controller
    @PublicPage
    public static class Failing {

        @GetMapping("/fails/with-page")
        public String withPage() {
            throw new IllegalStateException("not for the page");
        }

        @GetMapping("/fails/with-text")
        public String withText() {
            throw new UnsupportedOperationException();
        }

        @GetMapping("/fails/forgotten")
        public String forgotten() {
            throw new ArithmeticException();
        }

        @GetMapping("/fails/forgotten-after-message")
        public String forgottenAfterMessage() {
            throw new IllegalArgumentException();
        }

        @ExceptionHandler
        public String page(IllegalStateException failure) {
            return "admin/clinicAdmin";
        }

        @ExceptionHandler
        public void text(UnsupportedOperationException failure, HttpServletResponse response) throws IOException {
            response.getWriter().write("done");
        }

        @ExceptionHandler
        public String nothing(ArithmeticException failure) {
            return null;
        }

        @ExceptionHandler
        public String nothing(IllegalArgumentException failure, PageMessages messages) {
            messages.addErrorText("It did not work.");
            return null;
        }
    }

    @BeforeEach
    void start() {
        last = null;
        pages = new PageServletFixture(Pages.class);
    }

    @AfterEach
    void stop() {
        pages.close();
    }

    @Test
    @DisplayName("should show the page a handler names, with its values")
    void shouldShowPage_byName() throws Exception {
        MockHttpServletRequest request = pages.request("GET", "/page");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");
        assertThat(request.getAttribute("clinicName")).isEqualTo("FAKE Clinic");
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "HEAD", "POST"})
    @DisplayName("should show a page after a write as after a click on a link")
    void shouldShowPage_forGetAndPost(String method) throws Exception {
        assertThat(pages.send(pages.request(method, "/shown-after")).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");
    }

    @Test
    @DisplayName("should go on to another address inside the server")
    void shouldForward_toOtherAddress() throws Exception {
        MockHttpServletRequest request = pages.request("GET", "/go-on");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/page?a=1");
        assertThat(request.getAttribute("clinicName")).isEqualTo("FAKE Clinic");
    }

    @Test
    @DisplayName("should send the browser to another address without adding or replacing anything")
    void shouldRedirect_toExactAddress() throws Exception {
        MockHttpServletResponse response = redirect("/page?name={clinicName}&x=%C3%A9");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/page?name={clinicName}&x=%C3%A9");
    }

    @ParameterizedTest
    @CsvSource({"//evil.example/", "https://evil.example/", "/\\evil.example", "page"})
    @DisplayName("should not send the browser to another site")
    void shouldFail_forForeignRedirect(String address) throws Exception {
        MockHttpServletResponse response = redirect(address);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    private MockHttpServletResponse redirect(String address) throws Exception {
        MockHttpServletRequest request = pages.request("POST", "/send-away");
        request.addParameter("to", address);
        return pages.send(request);
    }

    @ParameterizedTest
    @CsvSource({"../web", "/admin/clinicAdmin", "forward:/WEB-INF/web.xml", "forward:/x/../META-INF/MANIFEST.MF"})
    @DisplayName("should not show a file that is no page, even if a handler names it")
    void shouldFail_forNameOfOtherFile(String name) throws Exception {
        MockHttpServletRequest request = pages.request("GET", "/page-by-parameter");
        request.addParameter("page", name);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(500);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/errorpage.jsp");
    }

    @Test
    @DisplayName("should add nothing to an answer that the handler wrote itself")
    void shouldLeaveResponse_whenHandlerWroteIt() throws Exception {
        MockHttpServletRequest sometimes = pages.request("GET", "/written-sometimes");
        sometimes.addParameter("write", "true");

        for (MockHttpServletResponse response : List.of(pages.send(pages.request("GET", "/written")), pages.send(sometimes))) {
            assertThat(response.getContentAsString()).isEqualTo("done");
            assertThat(response.getForwardedUrl()).isNull();
        }
        assertThat(pages.send(pages.request("GET", "/written-sometimes")).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");
    }

    @Test
    @DisplayName("should report a handler that answers nothing, instead of showing an empty page")
    void shouldFail_withoutAnswer() throws Exception {
        assertThat(pages.send(pages.request("GET", "/forgotten")).getStatus()).isEqualTo(500);
    }

    @Test
    @DisplayName("should use one controller for all requests, created for the first of them")
    void shouldShareController_betweenRequests() throws Exception {
        assertThat(last).isNull();
        pages.send(pages.request("GET", "/page"));
        Pages first = last;

        pages.send(pages.request("GET", "/page"));

        assertThat(last).isNotNull().isSameAs(first);
    }

    @Test
    @DisplayName("should give a handler the user, the language, the request and the response")
    void shouldPassArguments_byType() throws Exception {
        MockHttpServletRequest signedIn = pages.signedIn("GET", "/arguments");
        signedIn.addPreferredLocale(Locale.CANADA_FRENCH);
        pages.send(signedIn);
        assertThat(last.seen).isEqualTo(List.of("/arguments", "999998", Locale.CANADA_FRENCH));

        MockHttpServletRequest anonymous = pages.request("GET", "/arguments");
        pages.send(anonymous);
        assertThat(last.seen).isEqualTo(List.of("/arguments", "nobody", Locale.ENGLISH));
        assertThat(anonymous.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should show messages in the language of the user")
    void shouldPublishMessages_forPage() throws Exception {
        MockHttpServletRequest request = pages.request("GET", "/messages");
        request.addPreferredLocale(Locale.FRENCH);

        pages.send(request);

        assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("Le fichier \u00ab FAKE.txt \u00bb est vide."));
        assertThat(request.getAttribute("actionMessages")).isEqualTo(List.of("A note."));
        assertThat(request.getAttribute("fieldErrors")).isEqualTo(Map.of("name", List.of("A name is missing.")));
    }

    @Test
    @DisplayName("should pass arguments, check the right and hand over the model in the older form as well")
    void shouldServeOlderForm_withStandardArguments() throws Exception {
        try (PageServletFixture older = new PageServletFixture(
                PageServletFixture.root(mock(SecurityInfoManager.class)), HalfWay.class)) {
            MockHttpServletRequest request = older.signedIn("GET", "/half-way");

            assertThat(older.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");
            assertThat(request.getAttribute("clinicName")).isEqualTo("FAKE Clinic");
            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("An error for 999998"));
            assertThat(older.send(older.request("GET", "/half-way")).getForwardedUrl())
                    .isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
        }
    }

    @Test
    @DisplayName("should let a controller of the older form answer its own exceptions")
    void shouldShowPage_ofExceptionHandlerInOlderForm() throws Exception {
        try (PageServletFixture older = new PageServletFixture(
                PageServletFixture.root(mock(SecurityInfoManager.class)), HalfWay.class)) {
            MockHttpServletRequest request = older.signedIn("GET", "/half-way-fails");

            assertThat(older.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/admin/clinicAdmin.jsp");
            assertThat(request.getAttribute("actionErrors")).isEqualTo(List.of("It did not work."));
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"with-page, 200, /WEB-INF/jsp/admin/clinicAdmin.jsp, ''", "with-text, 200, -, done",
            "forgotten, 500, /WEB-INF/jsp/error/errorpage.jsp, ''",
            "forgotten-after-message, 500, /WEB-INF/jsp/error/errorpage.jsp, ''"})
    @DisplayName("should give the answer of a method for exceptions, and the error page when it has none")
    void shouldAnswer_asMethodForExceptionsSays(String address, int status, String page, String text) throws Exception {
        try (PageServletFixture failing = new PageServletFixture(Failing.class)) {
            MockHttpServletResponse response = failing.send(failing.request("GET", "/fails/" + address));

            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getForwardedUrl()).isEqualTo(page);
            assertThat(response.getContentAsString()).isEqualTo(text);
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "POST, /no-longer, -, 200, -", "POST, /no-longer, method, 400, -", "POST, /no-longer, action, 400, -",
            "GET, /no-longer, -, 405, POST", "GET, /no-longer, method, 405, POST",
            "GET, /only-shows, -, 200, -", "HEAD, /only-shows, -, 200, -", "POST, /only-shows, -, 200, -",
            "GET, /only-shows, method, 400, -", "POST, /only-shows, method, 400, -",
            "PUT, /only-shows, -, 405, 'GET, HEAD, POST'"})
    @DisplayName("should refuse a parameter that the address no longer takes")
    void shouldRefuse_retiredParameter(String method, String address, String retired, int status, String allow)
            throws Exception {
        MockHttpServletRequest request = pages.request(method, address);
        if (retired != null) {
            request.addParameter(retired, "FAKE-Patient");
        }
        try (LogCapture log = LogCapture.forLogger(RetiredParameterInterceptor.class)) {
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(status);
            assertThat(response.getHeader("Allow")).isEqualTo(allow);
            assertThat(log.events()).filteredOn(event -> event.getLevel().isMoreSpecificThan(Level.INFO))
                    .hasSize(status == 400 ? 1 : 0).allSatisfy(event ->
                            assertThat(event.getMessage().getFormattedMessage()).contains(address));
            assertThat(log.events()).noneMatch(event -> event.getMessage().getFormattedMessage().contains("FAKE-Patient"));
        }
        assertThat(last == null ? null : last.seen).isEqualTo(status == 200 ? "ran" : null);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"-, 200", "view, 200", "'', 200", "SAVE, 200", "save, 400", "Settle Bill, 400", "view;save, 400"})
    @DisplayName("should refuse only the values that the address no longer takes")
    void shouldRefuse_retiredValues(String values, int status) throws Exception {
        MockHttpServletRequest request = pages.request("GET", "/some-no-longer");
        if (values != null) {
            request.addParameter("method", values.split(";"));
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(status);
        assertThat(last == null ? null : last.seen).isEqualTo(status == 200 ? "ran" : null);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {"GET, same-origin, no", "POST, same-origin, no", "POST, cross-site, yes", "GET, -, no"})
    @DisplayName("should refuse a request without looking at its parameters when its sender may not make it")
    void shouldReadNoParameter_beforeTheRight(String method, String sender, String hasRight) throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn("yes".equals(hasRight));
        try (PageServletFixture restricted = PageServletFixture.with(rights, Restricted.class, Restricted::new)) {
            MockHttpServletRequest request = spy(restricted.signedIn(method, "/restricted"));
            request.addParameter("method", "FAKE");
            if (sender != null) {
                request.addHeader("Sec-Fetch-Site", sender);
            }

            assertThat(restricted.send(request).getStatus()).isEqualTo(403);
            assertThat(mockingDetails(request).getInvocations()).extracting(call -> call.getMethod().getName())
                    .isNotEmpty()
                    .doesNotContain("getParameter", "getParameterValues", "getParameterMap", "getParameterNames");
        }
    }

    @Test
    @DisplayName("should refuse a parameter that the address no longer takes when the user has the right")
    void shouldRefuseRetiredParameter_afterTheRight() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenReturn(true);
        try (PageServletFixture restricted = PageServletFixture.with(rights, Restricted.class, Restricted::new)) {
            MockHttpServletRequest retired = restricted.signedIn("GET", "/restricted");
            retired.addParameter("method", "FAKE");
            MockHttpServletRequest other = restricted.signedIn("GET", "/restricted");
            other.addParameter("kind", "new");

            assertThat(restricted.send(retired).getStatus()).isEqualTo(400);
            assertThat(restricted.send(other).getContentAsString()).isEqualTo("shown");
        }
    }

    @Test
    @DisplayName("should not run a handler when the session ends after the right was checked")
    void shouldRefuse_whenSessionEndsBeforeTheHandler() throws Exception {
        SecurityInfoManager rights = mock(SecurityInfoManager.class);
        try (PageServletFixture restricted = PageServletFixture.with(rights, Restricted.class, Restricted::new)) {
            MockHttpServletRequest request = restricted.signedIn("POST", "/restricted-write");
            when(rights.hasPrivilege(any(), eq("_admin"), eq("r"), isNull())).thenAnswer(asked -> {
                request.getSession(false).invalidate();
                return true;
            });

            MockHttpServletResponse response = restricted.send(request);

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getContentAsString()).isEmpty();
        }
    }

    static Stream<Arguments> mistakes() {
        return Stream.of(
                Arguments.of(OpenToWhom.class, "nothing says who may use it"),
                Arguments.of(Chooses.class, "params can only refuse a parameter"),
                Arguments.of(ChoosesByName.class, "params can only refuse a parameter"),
                Arguments.of(ChoosesForBoth.class, "params can only refuse a parameter"),
                Arguments.of(LeavesOpen.class, "use @GetMapping, @PostMapping or @GetOrPostMapping"),
                Arguments.of(OtherMethod.class, "use @GetMapping, @PostMapping or @GetOrPostMapping"),
                Arguments.of(Session.class, "nothing says where the argument HttpSession"),
                Arguments.of(Unnamed.class, "nothing says where the argument String"),
                Arguments.of(EntityAsForm.class, "Clinic is not a class made for a form"),
                Arguments.of(NumberInForm.class, "NumberForm.count is a int, but an empty field has no number"),
                Arguments.of(ObjectInForm.class, "ObjectForm.user cannot be read from a request as LoggedInInfo"),
                Arguments.of(NothingInForm.class, "EmptyForm has no field that a request can fill in"),
                Arguments.of(MissingNumber.class, "there is no int for that"),
                Arguments.of(StrangeParameter.class, "cannot be read from a request as Clinic"),
                Arguments.of(Silent.class, "needs the response to write its answer to"),
                Arguments.of(SilentAboutException.class, "failed: a handler that returns nothing needs the response"),
                Arguments.of(DataAboutException.class, "failed: a handler returns the name of its answer, or nothing"),
                Arguments.of(FormAboutException.class, "failed: a method for exceptions cannot take NumberForm form"),
                Arguments.of(NumberAboutException.class, "failed: a method for exceptions cannot take int count"),
                Arguments.of(TextAboutException.class, "failed: a method for exceptions cannot take String note"),
                Arguments.of(RuleAboutException.class, "failed: nothing checks @NotBlank on the argument note"),
                Arguments.of(ProblemsAboutException.class, "cannot take BindingResult problems"),
                Arguments.of(EveryThrowable.class, "answer a refusal as well, because it takes Throwable"),
                Arguments.of(EveryException.class, "answer a refusal as well, because it takes Exception"),
                Arguments.of(EveryRuntimeException.class, "answer a refusal as well, because it takes RuntimeException"),
                Arguments.of(RefusalOfCarlos.class, "answer a refusal as well, because it takes SecurityException"),
                Arguments.of(RefusalOfSpring.class, "answer a refusal as well, because it takes AccessDeniedException"),
                Arguments.of(OneKindOfRefusal.class, "answer a refusal as well, because it takes FileValidationException"),
                Arguments.of(Data.class, "or nothing if it writes the answer itself: JSON with JsonResponseWriter"),
                Arguments.of(InTransaction.class, "nothing acts on @Transactional"),
                Arguments.of(Mixed.class, "nothing acts on @Outcome"),
                Arguments.of(ListInForm.class, "ListForm.files cannot be read from a request as List<File>"),
                Arguments.of(OpenListInForm.class, "OpenListForm.values cannot be read from a request as List"),
                Arguments.of(ListsInForm.class, "ListsForm.rows cannot be read from a request as List<List<String>>"),
                Arguments.of(StrangeList.class, "cannot be read from a request as List<Clinic>"),
                Arguments.of(AbstractForm.class, "UnfinishedForm is not a class made for a form"),
                Arguments.of(EnumForm.class, "Colour is not a class made for a form"),
                Arguments.of(EntityByInheritance.class, "ClinicForm is not a class made for a form"),
                Arguments.of(ConstructorInForm.class, "ConstructedForm needs a constructor without arguments"),
                Arguments.of(ChoiceOfConstructors.class, "TwiceConstructedForm needs a constructor without arguments"),
                Arguments.of(SeveralInAddress.class, "id cannot be read from an address as String[]"),
                Arguments.of(ListInAddress.class, "id cannot be read from an address as List<String>"),
                Arguments.of(FileInAddress.class, "id cannot be read from an address as MultipartFile"),
                Arguments.of(ProblemsOfNothing.class, "BindingResult belongs directly after the form object"),
                Arguments.of(ProblemsBefore.class, "BindingResult belongs directly after the form object"),
                Arguments.of(ProblemsLater.class, "BindingResult belongs directly after the form object"));
    }

    @ParameterizedTest
    @MethodSource("mistakes")
    @DisplayName("should not start with a declaration that cannot work")
    void shouldStopStart_forMistake(Class<?> controller, String reason) {
        assertThatThrownBy(() -> new PageServletFixture(controller)).rootCause()
                .isInstanceOf(InvalidPageException.class).hasMessageContaining(reason);
    }

    // One mistake each.

    @Controller
    public static class OpenToWhom {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Chooses {
        @GetMapping(path = "/mistake", params = "method=save")
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class ChoosesByName {
        @GetMapping(path = "/mistake", params = "save")
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class ChoosesForBoth {
        @GetOrPostMapping(value = "/mistake", params = {"!method", "method=save"})
        public String page() {
            return "admin/clinicAdmin";
        }
    }

    @Controller
    @PublicPage
    public static class LeavesOpen {
        @RequestMapping(path = "/mistake", method = {RequestMethod.GET, RequestMethod.POST})
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class OtherMethod {
        @PutMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Session {
        @GetMapping("/mistake")
        public String page(HttpSession session) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Unnamed {
        @GetMapping("/mistake")
        public String page(String name) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class EntityAsForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute Clinic clinic) {
            return "page";
        }
    }

    public record NumberForm(int count) {
    }

    @Controller
    @PublicPage
    public static class NumberInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute NumberForm form) {
            return "page";
        }
    }

    public record ObjectForm(LoggedInInfo user) {
    }

    @Controller
    @PublicPage
    public static class ObjectInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute ObjectForm form) {
            return "page";
        }
    }

    /** Has a getter only. */
    public static class EmptyForm {
        public String getName() {
            return null;
        }
    }

    @Controller
    @PublicPage
    public static class NothingInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute EmptyForm form) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class MissingNumber {
        @GetMapping("/mistake")
        public String page(@RequestParam(name = "count", required = false) int count) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class StrangeParameter {
        @GetMapping("/mistake")
        public String page(@RequestParam("clinic") Clinic clinic) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Silent {
        @GetMapping("/mistake")
        public void page() {
        }
    }

    @Controller
    @PublicPage
    public static class SilentAboutException {

        @GetMapping("/mistake")
        public String page() {
            return "admin/clinicAdmin";
        }

        @ExceptionHandler
        public void failed(IllegalStateException failure) {
            // Says nothing to the user.
        }
    }

    @ControllerAdvice
    public static class DataAboutException {

        @ExceptionHandler
        public ResponseEntity<String> failed(IllegalStateException failure) {
            return ResponseEntity.ok("");
        }
    }

    @ControllerAdvice
    public static class FormAboutException {

        @ExceptionHandler
        public String failed(IllegalStateException failure, @ModelAttribute NumberForm form) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class NumberAboutException {

        @ExceptionHandler
        public String failed(IllegalStateException failure, @RequestParam(defaultValue = "1") int count) {
            return "page";
        }
    }

    /** Would fail for every request without the parameter. */
    @ControllerAdvice
    public static class TextAboutException {

        @ExceptionHandler
        public String failed(IllegalStateException failure, @RequestParam String note) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class RuleAboutException {

        @ExceptionHandler
        public String failed(IllegalStateException failure, @RequestParam(required = false) @NotBlank String note) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class ProblemsAboutException {

        @ExceptionHandler
        public String failed(IllegalStateException failure, BindingResult problems) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class EveryThrowable {

        @ExceptionHandler
        public String failed(Throwable failure) {
            return "page";
        }
    }

    /** The annotation decides, not the argument. */
    @ControllerAdvice
    public static class EveryException {

        @ExceptionHandler({IllegalStateException.class, Exception.class})
        public String failed(HttpServletRequest request) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class EveryRuntimeException {

        @ExceptionHandler
        public String failed(RuntimeException failure) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class RefusalOfCarlos {

        @GetMapping("/mistake")
        public String page() {
            return "page";
        }

        @ExceptionHandler
        public String failed(SecurityException failure) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class RefusalOfSpring {

        @ExceptionHandler
        public String failed(AccessDeniedException failure) {
            return "page";
        }
    }

    @ControllerAdvice
    public static class OneKindOfRefusal {

        @ExceptionHandler
        public String failed(FileValidationException failure) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Data {
        @GetMapping("/mistake")
        @ResponseBody
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    @Transactional
    public static class InTransaction {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class Mixed {
        @GetMapping("/mistake")
        @Outcome(view = "/WEB-INF/jsp/page.jsp")
        public String page() {
            return "success";
        }
    }

    public record ListForm(List<File> files) {
    }

    @Controller
    @PublicPage
    public static class ListInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute ListForm form) {
            return "page";
        }
    }

    @SuppressWarnings("rawtypes")
    public record OpenListForm(List values) {
    }

    @Controller
    @PublicPage
    public static class OpenListInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute OpenListForm form) {
            return "page";
        }
    }

    public static class ListsForm {
        public void setRows(List<List<String>> rows) {
            // Never called.
        }
    }

    @Controller
    @PublicPage
    public static class ListsInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute ListsForm form) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class StrangeList {
        @GetMapping("/mistake")
        public String page(@RequestParam("clinics") List<Clinic> clinics) {
            return "page";
        }
    }

    public abstract static class UnfinishedForm {
        public void setName(String name) {
            // Never called.
        }
    }

    @Controller
    @PublicPage
    public static class AbstractForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute UnfinishedForm form) {
            return "page";
        }
    }

    public enum Colour {
        RED;

        public void setName(String name) {
            // Never called.
        }
    }

    @Controller
    @PublicPage
    public static class EnumForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute Colour form) {
            return "page";
        }
    }

    public static class ClinicForm extends Clinic {
    }

    @Controller
    @PublicPage
    public static class EntityByInheritance {
        @GetMapping("/mistake")
        public String page(@ModelAttribute ClinicForm form) {
            return "page";
        }
    }

    /** Spring would fill in what the constructor takes. */
    public static class ConstructedForm {
        public ConstructedForm(LoggedInInfo user) {
            // Never called.
        }

        public void setName(String name) {
            // Never called.
        }
    }

    @Controller
    @PublicPage
    public static class ConstructorInForm {
        @GetMapping("/mistake")
        public String page(@ModelAttribute ConstructedForm form) {
            return "page";
        }
    }

    public static class TwiceConstructedForm extends ConstructedForm {
        public TwiceConstructedForm(LoggedInInfo user) {
            super(user);
        }

        public TwiceConstructedForm(LoggedInInfo user, String name) {
            super(user);
        }
    }

    @Controller
    @PublicPage
    public static class ChoiceOfConstructors {
        @GetMapping("/mistake")
        public String page(@ModelAttribute TwiceConstructedForm form) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class SeveralInAddress {
        @GetMapping("/mistake/{id}")
        public String page(@PathVariable("id") String[] id) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class ListInAddress {
        @GetMapping("/mistake/{id}")
        public String page(@PathVariable("id") List<String> id) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class FileInAddress {
        @GetMapping("/mistake/{id}")
        public String page(@PathVariable("id") MultipartFile id) {
            return "page";
        }
    }

    @Controller
    @PublicPage
    public static class ProblemsOfNothing {
        @GetMapping("/mistake")
        public String page(BindingResult problems) {
            return "page";
        }
    }

    public record NameForm(String name) {
    }

    @Controller
    @PublicPage
    public static class ProblemsBefore {
        @GetMapping("/mistake")
        public String page(BindingResult problems, @ModelAttribute NameForm form) {
            return "page";
        }
    }

    /** The messages come into the model between the two. */
    @Controller
    @PublicPage
    public static class ProblemsLater {
        @GetMapping("/mistake")
        public String page(@ModelAttribute NameForm form, PageMessages messages, BindingResult problems) {
            return "page";
        }
    }
}
