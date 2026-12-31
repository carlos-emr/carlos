/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.access;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletResponse;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.mvc.IncidentLog;
import io.github.carlos_emr.carlos.app.mvc.InvalidPageException;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

@DisplayName("Who may use an address")
@Tag("unit")
class AccessInterceptorUnitTest {

    private static final List<String> RUNS = new ArrayList<>();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private PageServletFixture pages;

    /** A form that notes that it was made. */
    public static class Form {
        public Form() {
            RUNS.add("form");
        }

        public void setName(String name) {
        }
    }

    /** One right for the class, and an own declaration for some of its handlers. */
    @Controller
    @RequiresPrivilege("_admin")
    public static class Pages {

        public Pages() {
            RUNS.add("controller");
        }

        @GetMapping("/of-class")
        public void ofClass(HttpServletResponse response) {
            RUNS.add("of-class");
        }

        @PostMapping("/write")
        @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
        public void write(@ModelAttribute Form form, HttpServletResponse response) {
            RUNS.add("write");
        }

        @GetMapping("/either")
        @RequiresPrivilege({"_report", "_admin.reporting"})
        public void either(HttpServletResponse response) {
            RUNS.add("either");
        }

        @GetMapping("/anybody-signed-in")
        @RequiresSignIn("shows the user's own notes")
        public void anybodySignedIn(HttpServletResponse response) {
            RUNS.add("anybody-signed-in");
        }

        @GetMapping("/public")
        @PublicPage
        public void everybody(HttpServletResponse response) {
            RUNS.add("public");
        }
    }

    @BeforeEach
    void start() {
        pages = new PageServletFixture(PageServletFixture.root(rights), Pages.class);
        RUNS.clear();
    }

    @AfterEach
    void stop() {
        pages.close();
        assertThat(SecurityContextHolder.getContext().getAuthentication()).as("left behind on the thread").isNull();
    }

    private void grant(String objects, String level) {
        when(rights.hasPrivilege(any(LoggedInInfo.class), eq(objects), eq(level), isNull())).thenReturn(true);
    }

    @ParameterizedTest
    @CsvSource({"GET, /of-class, _admin, r", "POST, /write, _admin, w",
            "GET, /either, _report, r", "GET, /either, _admin.reporting, r"})
    @DisplayName("should ask for exactly the declared right, for the user of the session")
    void shouldLetIn_withDeclaredRight(String method, String address, String objects, String level) throws Exception {
        grant(objects, level);
        MockHttpServletRequest request = pages.signedIn(method, address);

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(RUNS).last().isEqualTo(address.substring(1));
        verify(rights).hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), objects, level, (String) null);
    }

    @ParameterizedTest
    @CsvSource({"GET, /of-class, _admin", "POST, /write, _admin", "GET, /either, _report"})
    @DisplayName("should refuse before the form is made, and name the missing right in the log only")
    void shouldRefuse_withoutDeclaredRight(String method, String address, String named) throws Exception {
        grant("_admin", "x");
        try (LogCapture log = LogCapture.forLogger(IncidentLog.class)) {
            var response = pages.send(pages.signedIn(method, address));

            assertThat(response.getStatus()).isEqualTo(403);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
            assertThat(log.events()).singleElement().satisfies(event -> assertThat(event.getMessage().getFormattedMessage())
                    .contains("Authorization refused").endsWith(": missing required sec object (" + named + ")"));
        }
        assertThat(RUNS).doesNotContain("form", address.substring(1));
    }

    @Test
    void shouldRefuseWithoutCreatingASession_whenTheHandlerNeedsASignedInUser() {
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThatThrownBy(() -> SignedInUser.require(request)).isInstanceOf(SecurityException.class);
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    void shouldRequireTheCurrentUser_whenASessionExists() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        var session = request.getSession();
        assertThatThrownBy(() -> SignedInUser.require(request)).isInstanceOf(SecurityException.class);

        PageServletFixture.signIn(session);
        assertThat(SignedInUser.require(request)).isSameAs(LoggedInInfo.getLoggedInInfoFromSession(session));
        assertThat(request.getSession(false)).isSameAs(session);
    }

    @Test
    @DisplayName("should refuse a user whose rights cannot be read")
    void shouldRefuse_whenRightsFail() throws Exception {
        when(rights.hasPrivilege(any(LoggedInInfo.class), any(), any(), isNull())).thenThrow(new IllegalStateException());

        assertThat(pages.send(pages.signedIn("GET", "/of-class")).getStatus()).isGreaterThanOrEqualTo(403);
        assertThat(RUNS).doesNotContain("of-class");
    }

    @Test
    @DisplayName("should refuse everybody where nothing says who may use the address")
    void shouldRefuse_withoutMark() throws Exception {
        var undeclared = new HandlerMethod(new Object(), Object.class.getMethod("hashCode"));
        MockHttpServletRequest request = pages.signedIn("GET", "/undeclared");
        AccessInterceptor gate = new AccessInterceptor(PageServletFixture.root(rights));

        assertThatThrownBy(() -> gate.preHandle(request, new MockHttpServletResponse(), undeclared))
                .isInstanceOf(SecurityException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/of-class", "/either", "/anybody-signed-in"})
    @DisplayName("should refuse somebody who is not signed in without asking for a right")
    void shouldRefuse_withoutUser(String address) throws Exception {
        assertThat(pages.send(pages.request("GET", address)).getStatus()).isEqualTo(403);

        assertThat(RUNS).doesNotContain(address.substring(1));
        verifyNoInteractions(rights);
    }

    @Test
    @DisplayName("should let in every signed-in user, and everybody, where that is declared")
    void shouldLetIn_withoutRight() throws Exception {
        assertThat(pages.send(pages.signedIn("GET", "/anybody-signed-in")).getStatus()).isEqualTo(200);
        assertThat(pages.send(pages.signedIn("GET", "/public")).getStatus()).isEqualTo(200);
        assertThat(pages.send(pages.request("GET", "/public")).getStatus()).isEqualTo(200);

        assertThat(RUNS).containsSubsequence("anybody-signed-in", "public", "public");
        verifyNoInteractions(rights);
    }

    /** Two marks in one place. */
    @RequiresPrivilege("_admin")
    @PublicPage
    static class Contradiction {
        @RequiresSignIn("why")
        public void clear() {
        }

        public void contradictory() {
        }
    }

    @Test
    @DisplayName("should not accept two marks in one place, but let the method decide over the class")
    void shouldFindOneMark_forHandler() throws Exception {
        Class<?> type = Contradiction.class;

        assertThat(AccessInterceptor.mark(type.getMethod("clear"), type)).get()
                .extracting(mark -> mark.getType()).isEqualTo(RequiresSignIn.class);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> AccessInterceptor.mark(type.getMethod("contradictory"), type));
        assertThat(AccessInterceptor.mark(Object.class.getMethod("notify"), Object.class)).isEmpty();
    }

    static Stream<Arguments> mistakes() {
        return Stream.of(
                Arguments.of(TwoMarks.class, "more than one mark says who may use it"),
                Arguments.of(TwoMarksInOlderForm.class, "more than one mark says who may use it"),
                Arguments.of(NoRight.class, "@RequiresPrivilege names no right"),
                Arguments.of(NoRightInOlderForm.class, "@RequiresPrivilege names no right"),
                Arguments.of(NoName.class, "\"\" is not the name of a right"),
                Arguments.of(OtherName.class, "\"admin\" is not the name of a right"),
                Arguments.of(SecondName.class, "\"_admin, _report\" is not the name of a right"),
                Arguments.of(OtherLevel.class, "\"write\" is not a level a right can have"),
                Arguments.of(NoRightsLevel.class, "\"o\" is not a level a right can have"),
                Arguments.of(MarkOfSuperclass.class, "says who may use it, not the handler or its class"),
                Arguments.of(MarkOfSuperclassInOlderForm.class, "says who may use it, not the handler or its class"),
                Arguments.of(MarkOfInterface.class, "says who may use it, not the handler or its class"),
                Arguments.of(MarkOfOverriddenHandler.class, "says who may use it, not the handler or its class"));
    }

    @ParameterizedTest
    @MethodSource("mistakes")
    @DisplayName("should not start with a declaration that would refuse everybody, fail, or count for others")
    void shouldStopStart_forMistake(Class<?> controller, String reason) {
        assertThatThrownBy(() -> new PageServletFixture(PageServletFixture.root(rights), controller)).rootCause()
                .isInstanceOf(InvalidPageException.class).hasMessageContaining(reason);
    }

    @Test
    @DisplayName("should follow the mark of a handler that stands above another one")
    void shouldUseOwnMark_overInheritedOne() throws Exception {
        grant("_report", "r");
        try (PageServletFixture own = new PageServletFixture(PageServletFixture.root(rights), OwnMarks.class)) {
            assertThat(own.send(own.signedIn("GET", "/own-mark")).getStatus()).isEqualTo(200);
        }
        verify(rights).hasPrivilege(any(LoggedInInfo.class), eq("_report"), eq("r"), isNull());
    }

    // One mistake each.

    @Controller
    @RequiresPrivilege("_admin")
    @PublicPage
    public static class TwoMarks {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @PageController
    public static class TwoMarksInOlderForm {
        @GetMapping("/mistake")
        @RequiresPrivilege("_admin")
        @PublicPage
        public void page() {
        }
    }

    @Controller
    public static class NoRight {
        @GetMapping("/mistake")
        @RequiresPrivilege({})
        public String page() {
            return "page";
        }
    }

    @PageController
    @RequiresPrivilege({})
    public static class NoRightInOlderForm {
        @GetMapping("/mistake")
        public void page() {
        }
    }

    @Controller
    @RequiresPrivilege("")
    public static class NoName {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @RequiresPrivilege("admin")
    public static class OtherName {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @RequiresPrivilege({"_billing", "_admin, _report"})
    public static class SecondName {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @RequiresPrivilege(value = "_admin", level = "write")
    public static class OtherLevel {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @Controller
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.NORIGHTS)
    public static class NoRightsLevel {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    @RequiresPrivilege("_admin")
    public abstract static class Marked {
        @RequiresPrivilege("_admin")
        public String page() {
            return "page";
        }

        public String unmarked() {
            return "page";
        }
    }

    @Controller
    public static class MarkOfSuperclass extends Marked {
        @Override
        @GetMapping("/mistake")
        public String unmarked() {
            return "page";
        }
    }

    @PageController
    public static class MarkOfSuperclassInOlderForm extends Marked {
        @GetMapping("/mistake")
        public String other() {
            return null;
        }
    }

    @PublicPage
    public interface Everybody {
    }

    @Controller
    public static class MarkOfInterface implements Everybody {
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    /** Spring Security would ask for the right of the method above, not for the one of this class. */
    @Controller
    @RequiresPrivilege("_report")
    public static class MarkOfOverriddenHandler extends Marked {
        @Override
        @GetMapping("/mistake")
        public String page() {
            return "page";
        }
    }

    /** The way one controller of CARLOS extends another: every handler has a mark of its own. */
    @Controller
    public static class OwnMarks extends Marked {
        @Override
        @GetMapping("/own-mark")
        @RequiresPrivilege("_report")
        public String page() {
            return "page";
        }
    }
}
