/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.app;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.FilterChain;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

/**
 * {@link LegacyPageRedirectFilter}: the closed list of OSCAR 19 page addresses that installed
 * eForms still open, and nothing beyond it.
 */
@Tag("unit")
@Tag("eform")
@DisplayName("LegacyPageRedirectFilter")
class LegacyPageRedirectFilterUnitTest {

    private static final Path WEB_XML = Path.of("src/main/webapp/WEB-INF/web.xml");
    private static final Path STRUTS_CONFIG_DIR = Path.of("src/main/webapp/WEB-INF/classes");

    private final LegacyPageRedirectFilter filter = new LegacyPageRedirectFilter();
    private final MockHttpServletResponse response = new MockHttpServletResponse();
    private final FilterChain chain = mock(FilterChain.class);

    /** A request as Tomcat presents one for a path the {@code *.jsp} mapping claims. */
    private static MockHttpServletRequest request(String method, String pathWithinContext) {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos" + pathWithinContext);
        request.setContextPath("/carlos");
        request.setServletPath(pathWithinContext);
        return request;
    }

    @ParameterizedTest(name = "{0} -> {1}")
    @CsvSource({
            "/oscarPrevention/index.jsp, /carlos/prevention/ViewPreventionIndex",
            "/oscarEncounter/oscarConsultationRequest/ConsultationFormRequest.jsp, "
                    + "/carlos/encounter/oscarConsultationRequest/ViewConsultationFormRequest",
            "/eform/efmformadd_data.jsp, /carlos/eform/efmformadd_data"
    })
    @DisplayName("should redirect each listed OSCAR 19 page to the route that replaced it")
    void shouldRedirectToReplacementRoute_forEachListedLegacyPage(String legacyPage, String route) throws Exception {
        MockHttpServletRequest request = request("GET", legacyPage);

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo(route);
        verifyNoInteractions(chain);
    }

    @ParameterizedTest
    @ValueSource(strings = {"formmentalhealth", "formmhreferral", "formmhassessment", "formmhoutcome",
            "formmhreferralprint", "formmhassessmentprint", "formmhoutcomeprint"})
    void shouldKeepThePatientAndVersion_whenFollowingARetiredFormBookmark(String view) throws Exception {
        MockHttpServletRequest request = request("GET", "/form/" + view + ".jsp");
        request.addParameter("demographic_no", "72");
        request.addParameter("formId", "19");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/form/" + view + "?demographic_no=72&formId=19");
        verifyNoInteractions(chain);
    }

    @Test
    @DisplayName("should carry the Rourke form's query parameters across in order")
    void shouldCarryQueryParametersAcross_whenLegacyPageHasQuery() throws Exception {
        MockHttpServletRequest request =
                request("GET", "/oscarEncounter/oscarConsultationRequest/ConsultationFormRequest.jsp");
        request.addParameter("de", "42");
        request.addParameter("service", "Speech & Language");
        request.addParameter("specialist", "9001");
        request.addParameter("source", "2 months");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo(
                "/carlos/encounter/oscarConsultationRequest/ViewConsultationFormRequest"
                        + "?de=42&service=Speech%20%26%20Language&specialist=9001&source=2%20months");
    }

    @Test
    @DisplayName("should encode every parameter name and value it writes to the Location header")
    void shouldEncodeNamesAndValues_whenParametersCarryReservedCharacters() throws Exception {
        MockHttpServletRequest request = request("GET", "/eform/efmformadd_data.jsp");
        request.addParameter("fid", "7\r\nSet-Cookie: x=1");
        request.addParameter("a&b=c", "//evil.example/?x=#y");
        request.addParameter("repeat", "1", "2");

        filter.doFilter(request, response, chain);

        String location = response.getRedirectedUrl();
        assertThat(location).isEqualTo("/carlos/eform/efmformadd_data"
                + "?fid=7%0D%0ASet-Cookie%3A%20x%3D1"
                + "&a%26b%3Dc=%2F%2Fevil.example%2F%3Fx%3D%23y"
                + "&repeat=1&repeat=2");
        assertThat(location).doesNotContain("\r").doesNotContain("\n");
    }

    @Test
    @DisplayName("should answer HEAD the same way as GET")
    void shouldRedirect_whenMethodIsHead() throws Exception {
        MockHttpServletRequest request = request("HEAD", "/oscarPrevention/index.jsp");
        request.addParameter("demographic_no", "42");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/prevention/ViewPreventionIndex?demographic_no=42");
    }

    @Test
    @DisplayName("should answer 400 without a redirect when the container cannot decode the query")
    void shouldRefuseWithBadRequest_whenQueryCannotBeDecoded() throws Exception {
        // Tomcat 11 throws on the first parameter read of a query with a stray "%"
        // (fid=1&x=%zz); the filter must answer it, not let it escape as a 500.
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/oscarPrevention/index.jsp") {
            @Override
            public java.util.Map<String, String[]> getParameterMap() {
                throw new InvalidParameterException("synthetic undecodable query");
            }
        };
        request.setContextPath("/carlos");
        request.setServletPath("/oscarPrevention/index.jsp");

        filter.doFilter(request, response, chain);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(response.getRedirectedUrl()).isNull();
        verifyNoInteractions(chain);
    }

    @Test
    @DisplayName("should decide on the path the container serves, not on the raw request URI")
    void shouldRedirect_whenRawUriSpellsLegacyPageDifferently() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(
                "GET", "/carlos/eform/%65fmformadd_data.jsp;jsessionid=abc");
        request.setContextPath("/carlos");
        request.setServletPath("/eform/efmformadd_data.jsp");

        filter.doFilter(request, response, chain);

        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/eform/efmformadd_data");
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"POST", "PUT", "DELETE", "OPTIONS"})
    @DisplayName("should leave a listed page alone for any method that is not a page view")
    void shouldPassThrough_whenMethodIsNotAView(String method) throws Exception {
        MockHttpServletRequest request = request(method, "/eform/efmformadd_data.jsp");

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {
            // Not listed: there is no rewrite from ".jsp" to a guessed route.
            "/form/formOther.jsp",
            "/form/formmentalhealth",
            "/form/formmentalhealth.jsp/extra",
            "/oscarPrevention/AddPreventionData.jsp",
            "/eform/efmshowform_data.jsp",
            "/oscarRx/choosePatient.jsp",
            // The list is exact: no case folding, no prefix or suffix match.
            "/oscarprevention/index.jsp",
            "/oscarPrevention/index.jsp/extra",
            "/x/oscarPrevention/index.jsp",
            // The routes themselves are left to Struts.
            "/eform/efmformadd_data",
            "/prevention/ViewPreventionIndex",
            "/WEB-INF/jsp/prevention/index.jsp"
    })
    @DisplayName("should leave every path that is not on the list to the rest of the chain")
    void shouldPassThrough_whenPathIsNotListed(String path) throws Exception {
        MockHttpServletRequest request = request("GET", path);

        filter.doFilter(request, response, chain);

        verify(chain).doFilter(request, response);
        assertThat(response.getRedirectedUrl()).isNull();
    }

    @Test
    @DisplayName("should point every legacy page at an action Struts really maps")
    void shouldTargetMappedStrutsActions_forEveryListedRoute() throws IOException {
        StringBuilder struts = new StringBuilder();
        try (var files = Files.list(STRUTS_CONFIG_DIR)) {
            for (Path file : files.filter(f -> f.getFileName().toString().matches("struts-.*\\.xml")).toList()) {
                struts.append(Files.readString(file, StandardCharsets.UTF_8));
            }
        }

        assertThat(LegacyPageRedirectFilter.LEGACY_PAGES).isNotEmpty().allSatisfy((legacyPage, route) -> {
            assertThat(legacyPage).startsWith("/").endsWith(".jsp");
            assertThat(struts.toString())
                    .as("route for %s", legacyPage)
                    .contains("<action name=\"" + route.substring(1) + "\"");
        });
    }

    @Test
    @DisplayName("should sit after the login filter and before Struts in web.xml, on REQUEST only")
    void shouldBeMappedBetweenLoginFilterAndStruts_inWebXml() throws IOException {
        String webXml = Files.readString(WEB_XML, StandardCharsets.UTF_8);
        List<String> order = new ArrayList<>();
        String ownMapping = null;
        Matcher mapping = Pattern.compile("<filter-mapping>(.*?)</filter-mapping>", Pattern.DOTALL).matcher(webXml);
        while (mapping.find()) {
            Matcher name = Pattern.compile("<filter-name>\\s*([^<\\s]+)\\s*</filter-name>").matcher(mapping.group(1));
            assertThat(name.find()).isTrue();
            order.add(name.group(1));
            if ("LegacyPageRedirectFilter".equals(name.group(1))) {
                ownMapping = mapping.group(1);
            }
        }

        assertThat(order).containsOnlyOnce("LegacyPageRedirectFilter");
        int own = order.indexOf("LegacyPageRedirectFilter");
        // A visitor without a session must reach the login page, not learn which paths are known.
        assertThat(own).isGreaterThan(order.indexOf("LoginFilter"));
        assertThat(own).isLessThan(order.indexOf("struts2-prepare"));
        assertThat(ownMapping)
                .contains("<url-pattern>/*</url-pattern>")
                .contains("<dispatcher>REQUEST</dispatcher>")
                .doesNotContain("FORWARD")
                .doesNotContain("INCLUDE");
        assertThat(webXml).contains(
                "<filter-class>io.github.carlos_emr.carlos.app.LegacyPageRedirectFilter</filter-class>");
    }
}
