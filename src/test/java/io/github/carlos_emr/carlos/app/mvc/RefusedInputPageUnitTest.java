/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequestWrapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.bind.annotation.PostMapping;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.PostedForm;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * A file or number that cannot be used is answered before the handler runs. The page that the handler has for
 * that may hold what its right protects, such as the names of roles or templates.
 */
@DisplayName("Page for input that cannot be used")
@Tag("unit")
class RefusedInputPageUnitTest {

    private static final String OWN_PAGE = "/WEB-INF/jsp/form.jsp";
    private static final List<String> RUNS = new ArrayList<>();

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);

    @BeforeEach
    void forget() {
        RUNS.clear();
    }

    /** The same page behind every way to say who may use an address. */
    @PageController
    public static class Pages extends PageSupport implements UploadReceiver {

        @FormField
        private Integer amount;

        public void setAmount(Integer amount) {
            this.amount = amount;
        }

        @Override
        public void withUploadedFiles(List<UploadedFile> files) {
            RUNS.add("files");
        }

        @PostMapping("/unmarked")
        @Outcome(name = "input", view = OWN_PAGE)
        public String unmarked() {
            return run();
        }

        @PostMapping("/signIn")
        @RequiresSignIn("FAKE: the handler asks for the right")
        @Outcome(name = "input", view = OWN_PAGE)
        public String signIn() {
            return run();
        }

        @PostMapping("/right")
        @RequiresPrivilege("_fake")
        @Outcome(name = "input", view = OWN_PAGE)
        public String right() {
            return run();
        }

        @PostMapping("/public")
        @PublicPage
        @Outcome(name = "input", view = OWN_PAGE)
        public String everybody() {
            return run();
        }

        @PostMapping("/status")
        @RequiresSignIn("FAKE: the handler asks for the right")
        @Outcome(name = "input", status = 409)
        public String status() {
            return run();
        }

        private String run() {
            RUNS.add("handler " + amount);
            return NONE;
        }
    }

    @ParameterizedTest
    @CsvSource({"/unmarked, false", "/signIn, false", "/right, true", "/public, true"})
    @DisplayName("should show the handler's own page only where its right was asked before")
    void shouldShowOwnPage_whereRightWasAsked(String address, boolean own) throws Exception {
        when(rights.hasPrivilege(any(), any(), any(), any())).thenReturn(true);

        try (PageServletFixture pages = PageServletFixture.with(rights, Pages.class, Pages::new)) {
            MockHttpServletResponse file = pages.send(withEmptyFile(pages, address));
            MockHttpServletResponse number = pages.send(withUnreadableNumber(pages, address));

            assertThat(file.getStatus()).isEqualTo(own ? 200 : 400);
            assertThat(file.getForwardedUrl()).isEqualTo(own ? OWN_PAGE : "/WEB-INF/jsp/common/uploadRejected.jsp");
            assertThat(number.getStatus()).isEqualTo(own ? 200 : 400);
            assertThat(number.getForwardedUrl()).isEqualTo(own ? OWN_PAGE : null);
        }
        assertThat(RUNS).isEmpty();
    }

    @Test
    @DisplayName("should send the handler's own status in any case, because it shows nothing")
    void shouldSendOwnStatus_forEveryMark() throws Exception {
        try (PageServletFixture pages = PageServletFixture.with(rights, Pages.class, Pages::new)) {
            assertThat(pages.send(withEmptyFile(pages, "/status")).getStatus()).isEqualTo(409);
            assertThat(pages.send(withUnreadableNumber(pages, "/status")).getStatus()).isEqualTo(409);
        }
        assertThat(RUNS).isEmpty();
    }

    /** All addresses of the application that take files, or have a page for input that cannot be used. */
    @Test
    @DisplayName("should refuse a user without the declared right before the form is read")
    void shouldAskForRight_beforeFormIsRead() throws Exception {
        Map<PageRoutes.Route, Class<?>> routes = new LinkedHashMap<>();
        for (PageRoutes.Route route : PageRoutes.all()) {
            if (route.flags().stream().anyMatch(flag -> flag.startsWith("right:")) && (route.flags().contains("uploads")
                    || route.outcomes().containsKey(Outcome.INPUT))) {
                routes.put(route, route.controllerType());
            }
        }
        assertThat(routes).as("addresses to try").hasSizeGreaterThan(20);
        // Elsewhere the pages of BC billing do not exist: 404 for everybody.
        CarlosProperties properties = mock(CarlosProperties.class);
        when(properties.getProperty("billregion", "")).thenReturn("BC");

        List<String> open = new ArrayList<>();
        for (Class<?> controller : new LinkedHashSet<>(routes.values())) {
            try (PageServletFixture pages = withMock(rights, controller);
                 MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
                configuration.when(CarlosProperties::getInstance).thenReturn(properties);
                for (Map.Entry<PageRoutes.Route, Class<?>> route : routes.entrySet()) {
                    if (route.getValue() == controller) {
                        MockHttpServletRequest request = pages.signedIn(method(route.getKey()), route.getKey().address());
                        request.setContentType(PostedForm.TYPE);
                        MockHttpServletResponse response = pages.send(unread(request));
                        if (response.getStatus() != 403 || !isRefusalPage(response.getForwardedUrl())) {
                            open.add(route.getKey().address() + " " + response.getStatus() + " " + response.getForwardedUrl());
                        }
                    }
                }
            }
        }

        assertThat(open).isEmpty();
    }

    private static boolean isRefusalPage(String page) {
        return page == null || page.equals("/WEB-INF/jsp/error/securityError.jsp");
    }

    private static String method(PageRoutes.Route route) {
        return route.methods().isEmpty() || route.methods().contains("POST") ? "POST" : route.methods().iterator().next();
    }

    /** The handler would do nothing; the right is asked by the servlet. */
    private static <T> PageServletFixture withMock(SecurityInfoManager rights, Class<T> controller) {
        Supplier<T> nothing = () -> mock(controller);
        return PageServletFixture.with(rights, controller, nothing);
    }

    private static HttpServletRequestWrapper unread(MockHttpServletRequest request) {
        return new HttpServletRequestWrapper(request) {
            @Override
            public ServletInputStream getInputStream() {
                throw new AssertionError("The body was read");
            }
        };
    }

    private static MockHttpServletRequest withEmptyFile(PageServletFixture pages, String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.setContentType(PostedForm.TYPE);
        request.setContent(PostedForm.body(PostedForm.text("amount", "1"), PostedForm.file("scan", "a.txt", null, "")));
        return request;
    }

    private static MockHttpServletRequest withUnreadableNumber(PageServletFixture pages, String address) {
        MockHttpServletRequest request = pages.signedIn("POST", address);
        request.addParameter("amount", "abc");
        return request;
    }
}
