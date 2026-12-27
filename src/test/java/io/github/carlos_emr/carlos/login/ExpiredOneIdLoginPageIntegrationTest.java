/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.CarlosCsrfGuardFilter;
import io.github.carlos_emr.carlos.app.CsrfGuardFixture;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The ONE ID button of a login page that has stood open longer than its anonymous session lives,
 * which is the normal state of a workstation nobody is using. The press cannot start a sign-in,
 * because its token went with the session: the user is taken to a fresh login page that says so.
 * Real CSRF filter with the shipped configuration, real login page. FAKE data only.
 */
@Tag("integration")
@Tag("security")
@Tag("oneid")
@DisplayName("ONE ID button of a login page that was open too long")
class ExpiredOneIdLoginPageIntegrationTest {

    private static final String LOGIN_PAGE = "/WEB-INF/jsp/login/index.jsp";

    @TempDir
    static Path directory;
    private static final Map<String, String> propertiesBefore = new HashMap<>();
    private static final OneIdProfileConfig profile = new OneIdProfileConfig();
    private static CsrfGuardFixture csrfGuard;
    private static JspRenderServer server;

    @BeforeAll
    static void startALoginPageWithDirectOneId() throws Exception {
        setProperty("billregion", "ON");
        setProperty("BASE_DOCUMENT_DIR", directory.toString());
        csrfGuard = CsrfGuardFixture.loadShippedConfiguration();
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn("synthetic-deployment");
        OneIdProfileConfigDao profiles = mock(OneIdProfileConfigDao.class);
        when(profiles.findByDeploymentId(any())).thenReturn(Optional.of(profile));
        profile.setProfileStatus(OneIdProfileStatus.ACTIVE.name());
        profile.setActiveProfileJson("{\"clientId\":\"synthetic-client\"}");
        server = JspRenderServer.builder(directory).jsp(LOGIN_PAGE)
                // These read their settings into static fields when they are loaded.
                .isolateClass(LoginResourceBean.class).isolateClass(AcceptableUseAgreementManager.class)
                .bean(PropertyDao.class, mock(PropertyDao.class))
                .bean(CdsImportMaintenanceService.class, mock(CdsImportMaintenanceService.class))
                .bean(OneIdDeploymentTrustRoots.class, roots)
                .bean(OneIdProfileConfigDao.class, profiles)
                .bean("oneIdKeyring", new io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring(
                        1, Map.of(1, new byte[]{
                                1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16,
                                17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32})))
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap.invalidateCache();
        if (server != null) {
            server.close();
        }
        if (csrfGuard != null) {
            csrfGuard.close();
        }
        propertiesBefore.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().setProperty(name, value);
            }
        });
    }

    @Test
    @DisplayName("should send the user to a fresh login page, and start neither a sign-in nor a session")
    void shouldOpenAFreshLoginPage_whenItsSessionHasEnded() throws Exception {
        MockHttpServletRequest press = press("/oneId/login", "same-origin", false);
        MockHttpServletResponse answer = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new CarlosCsrfGuardFilter().doFilter(press, answer, chain);

        assertThat(answer.getStatus()).isEqualTo(303);
        assertThat(answer.getHeader("Location")).isEqualTo("/carlos/index?login=oneIdExpired");
        assertThat(chain.getRequest()).as("the sign-in was started").isNull();
        assertThat(press.getSession(false)).isNull();
    }

    @ParameterizedTest(name = "{0} from {1}, session still there: {2}")
    @CsvSource({
            "/oneId/login, cross-site, false", "/oneId/login, same-site, false", "/oneId/login, none, false",
            "/oneId/login, , false", "/oneId/login, same-origin, true",
            "/oneId/start, same-origin, false", "/tickler/addTickler, same-origin, false"})
    @DisplayName("should go on refusing every other request without a valid token")
    void shouldRefuseTheRequest_whenItIsNotTheButtonOfAnExpiredPage(String path, String from, boolean session)
            throws Exception {
        MockHttpServletResponse answer = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new CarlosCsrfGuardFilter().doFilter(press(path, from, session), answer, chain);

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getHeader("Location")).isNull();
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    @DisplayName("should say in the user's language that the page was open too long, beside a button that works")
    void shouldExplainWhatHappened_onTheFreshLoginPage() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap.invalidateCache();
        profile.setDirectLoginEnabled(true);
        Set<String> texts = new HashSet<>();
        List<String> languages = List.of("en", "fr", "es", "pl", "pt-BR");
        for (String language : languages) {
            Document html = loginPage("oneIdExpired", language);

            assertThat(html.select(".login-error[role=alert]")).as(language).hasSize(1);
            String text = html.selectFirst(".login-error").text();
            assertThat(text).as(language).contains(html.getElementById("oneIdSignInBtn").text())
                    .doesNotContain("???");
            texts.add(text);
            assertThat(html.select("form[name=oneIdLoginForm] input[name=oneIdLaunchToken]").val()).isNotBlank();
            assertThat(html.select(".is-invalid")).as("nothing typed was wrong").isEmpty();
        }
        assertThat(texts).as("one translation for each language").hasSameSizeAs(languages);
    }

    @Test
    @DisplayName("should not mention an expired page on an ordinary login page or where the button is not offered")
    void shouldShowNoMessage_whenNoOneIdSignInExpired() throws Exception {
        io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap.invalidateCache();
        profile.setDirectLoginEnabled(true);
        assertThat(loginPage("somethingElse", "en").select(".login-error")).isEmpty();
        profile.setDirectLoginEnabled(false);
        io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap.invalidateCache();
        Document withoutOneId = loginPage("oneIdExpired", "en");
        assertThat(withoutOneId.select(".login-error")).isEmpty();
        assertThat(withoutOneId.getElementById("oneIdSignInBtn")).isNull();
    }

    private static Document loginPage(String reason, String language) throws Exception {
        return server.request(LOGIN_PAGE).parameter("login", reason).header("Accept-Language", language)
                .render(request -> { }).assertOk().document();
    }

    private static MockHttpServletRequest press(String path, String from, boolean withSession) {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos" + path);
        request.setContextPath("/carlos");
        request.setServletPath(path);
        request.setContentType("application/x-www-form-urlencoded");
        request.setParameter("CSRF-TOKEN", "FAKE-TOKEN-OF-A-SESSION-THAT-HAS-ENDED");
        if (from != null) {
            request.addHeader("Sec-Fetch-Site", from);
        }
        if (withSession) {
            request.getSession(true);
        }
        return request;
    }

    private static void setProperty(String name, String value) {
        propertiesBefore.put(name, CarlosProperties.getInstance().getProperty(name));
        CarlosProperties.getInstance().setProperty(name, value);
    }
}
