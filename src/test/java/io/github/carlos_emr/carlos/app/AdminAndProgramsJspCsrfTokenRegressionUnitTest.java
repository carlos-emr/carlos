/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.app;

import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterConfig;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;
import org.owasp.csrfguard.CsrfGuard;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

/**
 * Verifies that every admin (Issue Editor, Clinic Messages) and Clinical Programs JSP
 * carrying a same-origin POST form receives the CSRFGuard client script through
 * {@link CsrfGuardScriptInjectionFilter} (or explicitly includes {@code csrf-token.jspf}).
 *
 * <p>Replaces the retired {@code CaisicoreJspCsrfTokenRegressionUnitTest} after moving
 * Issue Editor, Clinic Messages, and Clinical Programs out of {@code caisicore}.
 *
 * @since 2026-12-13
 */
@DisplayName("Admin and Clinical Programs JSPs with a POST form receive the CSRFGuard client")
@Tag("unit")
@Tag("security")
@Tag("regression")
class AdminAndProgramsJspCsrfTokenRegressionUnitTest {

    private static final List<Path> SCANNED_DIRS = List.of(
            Path.of("src/main/webapp/WEB-INF/jsp/admin/issues"),
            Path.of("src/main/webapp/WEB-INF/jsp/admin/messages"),
            Path.of("src/main/webapp/WEB-INF/jsp/programs"));
    private static final String CONTEXT = "/carlos";
    private static final String CLIENT_SCRIPT = "<script src=\"" + CONTEXT + "/csrfguard\"></script>";
    private static final String TOKEN_BOOTSTRAP = "/WEB-INF/jspf/csrf-token.jspf";
    private static final Pattern TOKEN_BOOTSTRAP_INCLUDE = Pattern.compile(
            "<%@\\s*include\\s+file\\s*=\\s*([\"'])" + Pattern.quote(TOKEN_BOOTSTRAP) + "\\1\\s*%>");

    /** Every admin/issues, admin/messages, and programs JSP with a real POST form, in path order. */
    static Stream<Path> pagesWithPostForms() throws IOException {
        List<Path> pages = new ArrayList<>();
        for (Path dir : SCANNED_DIRS) {
            try (Stream<Path> files = Files.list(dir)) {
                files.filter(path -> path.getFileName().toString().endsWith(".jsp"))
                        .filter(path -> hasRealPostForm(rendered(read(path))))
                        .forEach(pages::add);
            }
        }
        pages.sort(Comparator.comparing(Path::toString));
        return pages.stream();
    }

    @Test
    @DisplayName("should include Issue Editor, Clinic Messages, and Clinical Programs POST pages in scanned pages")
    void shouldIncludeAdminAndProgramForms_inScannedPages() throws IOException {
        assertThat(pagesWithPostForms().map(path -> path.getFileName().toString()))
                .as("Admin and Clinical Programs JSPs with a real POST form")
                .contains("issueAdminForm.jsp",
                        "clinicMessageForm.jsp", "clinicMessageList.jsp",
                        "programAdminForm.jsp", "programAdminList.jsp",
                        "programReferralForm.jsp", "programWaitlist.jsp");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("pagesWithPostForms")
    @DisplayName("should receive the CSRFGuard client, or bootstrap the token itself, when it has a POST form")
    void shouldReceiveCsrfGuardClient_whenPageHasPostForm(Path page) throws Exception {
        String source = read(page);
        if (hasActiveTokenBootstrap(source)) {
            return;
        }

        String served = serveThroughFilter(rendered(source));

        assertThat(served)
                .as("%s must render </head> or </body> so the filter adds the CSRFGuard client", page.getFileName())
                .contains(CLIENT_SCRIPT);
    }

    @Test
    @DisplayName("should report a POST form left as a fragment without head or body closing tags")
    void shouldReportMissingClient_forPostFormFragment() throws Exception {
        String fragment = "<title>Issue Details</title>\n"
                + "<form action=\"/carlos/issueAdmin\" method=\"post\"><input type=\"submit\" value=\"Save\"/></form>";

        assertThat(hasRealPostForm(fragment)).isTrue();
        assertThat(serveThroughFilter(fragment)).doesNotContain(CLIENT_SCRIPT).isEqualTo(fragment);
    }

    private static boolean hasActiveTokenBootstrap(String source) {
        String active = source.replaceAll("(?s)<%--.*?--%>", "")
                .replaceAll("(?s)<!--.*?-->", "");
        return TOKEN_BOOTSTRAP_INCLUDE.matcher(active).find();
    }

    private static boolean hasRealPostForm(String html) {
        for (Element form : Jsoup.parse(html).select("form")) {
            String method = form.attr("method").trim().toLowerCase(Locale.ROOT);
            String action = form.attr("action").trim().toLowerCase(Locale.ROOT);
            if ("post".equals(method) && !action.isEmpty() && !action.startsWith("javascript:")) {
                return true;
            }
        }
        return false;
    }

    private static String rendered(String jsp) {
        return jsp.replaceAll("(?s)<%--.*?--%>", "")
                .replaceAll("(?s)<%=.*?%>", "x")
                .replaceAll("(?s)<%.*?%>", "");
    }

    private static String serveThroughFilter(String body) throws Exception {
        CsrfGuardScriptInjectionFilter filter = new CsrfGuardScriptInjectionFilter();
        filter.init(mock(FilterConfig.class));
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/issueAdmin");
        request.setContextPath(CONTEXT);
        request.setDispatcherType(DispatcherType.REQUEST);
        MockHttpServletResponse response = new MockHttpServletResponse();

        CsrfGuard csrfGuard = mock(CsrfGuard.class);
        when(csrfGuard.isEnabled()).thenReturn(true);
        try (MockedStatic<CsrfGuard> csrfGuardMock = mockStatic(CsrfGuard.class)) {
            csrfGuardMock.when(CsrfGuard::getInstance).thenReturn(csrfGuard);
            filter.doFilter(request, response, (servletRequest, servletResponse) -> {
                servletResponse.setContentType("text/html;charset=UTF-8");
                servletResponse.getWriter().write(body);
            });
        }
        return response.getContentAsString();
    }

    private static String read(Path path) {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read " + path, e);
        }
    }
}
