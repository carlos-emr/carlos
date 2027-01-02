/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.util.Locale;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.view.InternalResourceView;

/** Which files and addresses a handler can name as its answer. */
@Tag("unit")
@DisplayName("Names of pages")
class PageViewResolverUnitTest {

    private final PageViewResolver pages = new PageViewResolver();

    @BeforeEach
    void start() {
        pages.setApplicationContext(new StaticWebApplicationContext());
    }

    private void assertRefused(String name) {
        // The name can come from the request by mistake, so the message does not repeat it.
        assertThatIllegalArgumentException().isThrownBy(() -> pages.resolveViewName(name, Locale.ENGLISH))
                .withMessage("A handler can only name a page or an address of this application");
    }

    @ParameterizedTest
    @ValueSource(strings = {"close", "tickler/ticklerMain", "billing/CA/ON/billingON-3", "provider/schedulePage.js",
            "encounter/oscarMeasurements/add_1"})
    @DisplayName("should find a page below /WEB-INF/jsp/")
    void shouldFindPage_byName(String name) throws Exception {
        assertThat(pages.resolveViewName(name, Locale.ENGLISH))
                .isInstanceOfSatisfying(InternalResourceView.class,
                        view -> assertThat(view.getUrl()).isEqualTo("/WEB-INF/jsp/" + name + ".jsp"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "/tickler/ticklerMain", "tickler/", "tickler//ticklerMain", "../web", "..",
            "tickler/../../classes/x", "tickler/./ticklerMain", "tickler/.hidden", "tickler\\ticklerMain",
            "tickler/ticklerMain?id=1", "tickler/ticklerMain#top", "tickler/ticklerMain;x=1", "tickler/%2e%2e/web",
            "tickler/tickler Main", "tickler/ticklerMain\n", "tickler/\u0000", "tickler/\u2025/web", "http://evil.example/x"})
    @DisplayName("should refuse a name that leads anywhere else, or is no name")
    void shouldRefuseName_ofAnythingElse(String name) {
        assertRefused(name);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/page", "/page?a=1", "/close.html", "/billing/CA/BC/billingSetup", "/tickler/",
            "/CaseManagementView?method=view", "/eform/efmshowform_data?name=A%20B&x=%2F..%2F&y=a/../b",
            "/WEB-INF/jsp/close.jsp", "/WEB-INF/jsp/encounter/Index2.jsp?saved=true&splitchart=true",
            "/WEB-INF/jsp/provider/setTicklerPreferences.jsp?error", "/WEB-INF/jsp/casemgmt/notePrintControl.jspf"})
    @DisplayName("should go on to an address or a page of this application")
    void shouldForward_toOwnAddress(String target) throws Exception {
        assertThat(pages.resolveViewName("forward:" + target, Locale.ENGLISH))
                .isInstanceOfSatisfying(InternalResourceView.class,
                        view -> assertThat(view.getUrl()).isEqualTo(target));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "/", "page", "//evil.example/", "/\\evil.example", "http://evil.example/", "?a=1",
            // Files that are no pages, in every spelling the container would take for them.
            "/WEB-INF/web.xml", "/WEB-INF", "/WEB-INF/", "/web-inf/web.xml", "/WEB-INF/classes/carlos.properties",
            "/META-INF/MANIFEST.MF", "/meta-inf/context.xml", "/%57EB-INF/web.xml", "/x/../WEB-INF/web.xml",
            "/./WEB-INF/web.xml", "/WEB-INF;x=1/web.xml", "/WEB-INF/jsp/../web.xml", "/WEB-INF/jsp/../classes/x.jsp",
            "/WEB-INF/jsp", "/WEB-INF/jsp/", "/WEB-INF/jsp/eform/Eform_dbtags", "/WEB-INF/jsp/.jsp", "/WEB-INF/jspf/x.jspf",
            "/WEB-INF/JSP/close.jsp", "/WEB-INF/jsp/close.jsp/", "/WEB-INF/jsp/notes.txt?x=.jsp", "/web-inf/jsp/close.jsp",
            "/tickler/..", "/tickler//list", "/a b", "/a\tb", "/page#top", "/page?a=1#top", "/page?a=\r\nx", "/page?a=\u0000"})
    @DisplayName("should refuse to go on to anything else")
    void shouldRefuseForward_toAnythingElse(String target) {
        assertRefused("forward:" + target);
    }

    @ParameterizedTest
    @CsvSource({"/page?name={clinicName}&x=%C3%A9", "/tickler/", "/"})
    @DisplayName("should leave the address of a redirect to the view, which refuses other sites")
    void shouldRedirect_toLocalAddress(String target) throws Exception {
        assertThat(pages.resolveViewName("redirect:" + target, Locale.ENGLISH)).isEqualTo(new LocalRedirectView(target));
    }
}
