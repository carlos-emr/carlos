/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.stream.Stream;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/** Which handler answers an address, and which declarations stop the start. */
@Tag("unit")
@DisplayName("Page addresses")
class PageHandlerMappingUnitTest {

    /** A wildcard, an address below it, and one address with two handlers. */
    @PageController
    @PublicPage
    public static class Addresses {

        @GetOrPostMapping("/form/*")
        public void any(HttpServletRequest request) {
            request.setAttribute("ran", "any");
        }

        @PostMapping("/form/save")
        public void save(HttpServletRequest request) {
            request.setAttribute("ran", "save");
        }

        @GetMapping({"/both", "/other name.do"})
        public void read(HttpServletRequest request) {
            request.setAttribute("ran", "read");
        }

        @PostMapping("/both")
        public void write(HttpServletRequest request) {
            request.setAttribute("ran", "write");
        }

        @GetOrPostMapping({"/alike", "/alike/too"})
        public void alike(HttpServletRequest request) {
            request.setAttribute("ran", "alike");
        }
    }

    /** Inherits a handler and adds one. */
    @PageController
    @PublicPage
    public static class More extends Addresses {
        @GetMapping("/more")
        public void more(HttpServletRequest request) {
            request.setAttribute("ran", getClass().getSimpleName());
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "GET|/form/anything|200|any", "POST|/form/save|200|save", "GET|/form/save|405|NULL",
            "GET|/form|404|NULL", "GET|/form/|200|any", "GET|/form/a/b|404|NULL",
            "GET|/both|200|read", "HEAD|/both|200|read", "POST|/both|200|write", "PUT|/both|405|NULL",
            "GET|/alike|200|alike", "HEAD|/alike|200|alike", "POST|/alike/too|200|alike", "PUT|/alike|405|NULL",
            "GET|/other name.do|200|read", "GET|/more|200|More"})
    @DisplayName("should find the handler by address and method")
    void shouldFindHandler_byAddressAndMethod(String method, String address, int status, String ran) throws Exception {
        try (PageServletFixture pages = new PageServletFixture(Addresses.class, More.class)) {
            HttpServletRequest request = pages.request(method, address);

            assertThat(pages.send(request).getStatus()).isEqualTo(status);
            assertThat(request.getAttribute("ran")).isEqualTo(ran);
        }
    }

    @Test
    @DisplayName("should name both methods of a shared address")
    void shouldAllowBothMethods_forSharedAddress() throws Exception {
        try (PageServletFixture pages = new PageServletFixture(Addresses.class)) {
            assertThat(pages.send(pages.request("PUT", "/both")).getHeader("Allow")).isEqualTo("GET, HEAD, POST");
        }
    }

    /** What only Ontario has. */
    @Controller
    @OnlyInProvince(Province.ONTARIO)
    @RequiresPrivilege("_admin")
    public static class OntarioPages {

        @PostMapping("/ontario/save")
        public void save(HttpServletResponse response) {
        }
    }

    /** The user has no right. So 403 is the answer of an address that exists. */
    @ParameterizedTest
    @CsvSource({"ON,POST,403", "' on ',POST,403", "BC,POST,404", "'',POST,404",
            "ON,GET,405", "BC,GET,404", "ON,OPTIONS,200", "BC,OPTIONS,404"})
    @DisplayName("should know an address of one province only there, whoever asks and with whatever method")
    void shouldFindAddressOfOneProvince_onlyThere(String region, String method, int status) throws Exception {
        CarlosProperties settings = mock(CarlosProperties.class);
        when(settings.getProperty("billregion", "")).thenReturn(region);
        try (PageServletFixture pages = PageServletFixture.with(
                mock(SecurityInfoManager.class), OntarioPages.class, OntarioPages::new);
             MockedStatic<CarlosProperties> configuration = mockStatic(CarlosProperties.class)) {
            configuration.when(CarlosProperties::getInstance).thenReturn(settings);

            assertThat(pages.send(pages.signedIn(method, "/ontario/save")).getStatus()).isEqualTo(status);
        }
    }

    static Stream<Arguments> mistakes() {
        return Stream.of(
                Arguments.of(SameAddress.class, "GET /same, which already belongs to"),
                Arguments.of(RelativeAddress.class, "must start with one slash"),
                Arguments.of(NoAddress.class, "no address"),
                Arguments.of(AnyMethod.class, "say which HTTP methods it answers"),
                Arguments.of(OpenToWhom.class, "nothing says who may use it"),
                Arguments.of(ByParameter.class, "params can only refuse a parameter"),
                Arguments.of(ByHeader.class, "chosen by address and HTTP method only"),
                Arguments.of(OnClass.class, "write the whole address on the method"),
                Arguments.of(TwoMappings.class, "only the first of its 2 mappings would count"),
                Arguments.of(NoHeadOnPost.class, "@NoHead belongs only on a @GetMapping"),
                Arguments.of(Options.class, "OPTIONS is answered"), Arguments.of(Trace.class, "TRACE for none"),
                Arguments.of(Hidden.class, "public instance method"),
                Arguments.of(OtherArgument.class, "nothing says where the argument String"),
                Arguments.of(OtherResult.class, "returns the name of its answer"),
                Arguments.of(Protected.class, "nothing acts on @PreAuthorize"),
                Arguments.of(InTransaction.class, "nothing acts on @Transactional"),
                Arguments.of(TwoTargets.class, "needs exactly one target, not 2"),
                Arguments.of(NoTarget.class, "needs exactly one target, not 0"),
                Arguments.of(TwiceNamed.class, "declared twice"),
                Arguments.of(NamedNone.class, "\"none\" cannot be the name of an outcome"),
                Arguments.of(NamedBlank.class, "\" \" cannot be the name of an outcome"),
                Arguments.of(NamedRedirect.class, "\"redirect:/page\" cannot be the name of an outcome"),
                Arguments.of(ForeignRedirect.class, "is not a page or address of this application"),
                Arguments.of(ConfigurationAsPage.class, "is not a page or address of this application"),
                Arguments.of(StrangeStatus.class, "not a status"),
                Arguments.of(BadField.class, "BadField"),
                Arguments.of(BadValue.class, "@PageAttribute belongs on a public getter"));
    }

    @ParameterizedTest
    @MethodSource("mistakes")
    @DisplayName("should not start with a declaration that cannot work")
    void shouldStopStart_forMistake(Class<?> controller, String reason) {
        assertThatThrownBy(() -> new PageServletFixture(controller)).rootCause()
                .isInstanceOf(InvalidPageException.class).hasMessageContaining(reason);
    }

    // One mistake each.

    @PageController
    @PublicPage
    public static class SameAddress {
        @GetMapping("/same")
        public void first() {
        }

        @GetOrPostMapping("/same")
        public void second() {
        }
    }

    @PageController
    @PublicPage
    public static class RelativeAddress {
        @GetMapping("page")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class NoAddress {
        @GetMapping
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class AnyMethod {
        @RequestMapping("/page")
        public void page() {
        }
    }

    @PageController
    public static class OpenToWhom {
        @GetMapping("/page")
        public String page() {
            return null;
        }
    }

    @PageController
    @PublicPage
    public static class ByParameter {
        @GetMapping(path = "/page", params = "method=save")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class ByHeader {
        @GetMapping(path = "/page", headers = "X-Requested-With")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    @RequestMapping("/section")
    public static class OnClass {
        @GetMapping("/page")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class TwoMappings {
        @GetMapping("/page")
        @PostMapping("/save")
        public void page() {
        }
    }

    @Controller
    @RequiresPrivilege("_admin")
    public static class NoHeadOnPost {
        @PostMapping("/save")
        @NoHead
        public void save(HttpServletResponse response) {
        }
    }

    @PageController
    @PublicPage
    public static class Options {
        @RequestMapping(path = "/page", method = RequestMethod.OPTIONS)
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class Trace {
        @RequestMapping(path = "/page", method = {RequestMethod.GET, RequestMethod.TRACE})
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class Hidden {
        @GetMapping("/page")
        void page() {
        }
    }

    @PageController
    @PublicPage
    public static class OtherArgument {
        @GetMapping("/page")
        public void page(String name) {
        }
    }

    @PageController
    @PublicPage
    public static class OtherResult {
        @GetMapping("/page")
        public Object page() {
            return "";
        }
    }

    @PageController
    @PublicPage
    public static class Protected {
        @PreAuthorize("denyAll")
        @GetMapping("/page")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    @Transactional
    public static class InTransaction {
        @GetMapping("/page")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class TwoTargets {
        @GetMapping("/page")
        @Outcome(view = "/WEB-INF/jsp/a.jsp", status = 200)
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class NoTarget {
        @GetMapping("/page")
        @Outcome
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class TwiceNamed {
        @GetMapping("/page")
        @Outcome(view = "/WEB-INF/jsp/a.jsp")
        @Outcome(view = "/WEB-INF/jsp/b.jsp")
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class NamedBlank {
        @GetMapping("/page")
        @Outcome(name = " ", view = "/WEB-INF/jsp/a.jsp")
        public String page() {
            return " ";
        }
    }

    @PageController
    @PublicPage
    public static class NamedRedirect {
        @GetMapping("/page")
        @Outcome(name = "redirect:/page", view = "/WEB-INF/jsp/a.jsp")
        public String page() {
            return "redirect:/page";
        }
    }

    @PageController
    @PublicPage
    public static class NamedNone {
        @GetMapping("/page")
        @Outcome(name = "none", view = "/WEB-INF/jsp/a.jsp")
        public String page() {
            return "none";
        }
    }

    @PageController
    @PublicPage
    public static class ForeignRedirect {
        @GetMapping("/page")
        @Outcome(redirect = "//evil.example/")
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class ConfigurationAsPage {
        @GetMapping("/page")
        @Outcome(forward = "/WEB-INF/web.xml")
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class StrangeStatus {
        @GetMapping("/page")
        @Outcome(status = 99)
        public String page() {
            return "success";
        }
    }

    @PageController
    @PublicPage
    public static class BadField {
        @FormField
        private Object anything;

        public void setAnything(Object anything) {
            this.anything = anything;
        }

        @GetMapping("/page")
        public void page() {
        }
    }

    @PageController
    @PublicPage
    public static class BadValue {
        @PageAttribute
        public String value(String name) {
            return name;
        }

        @GetMapping("/page")
        public void page() {
        }
    }
}
