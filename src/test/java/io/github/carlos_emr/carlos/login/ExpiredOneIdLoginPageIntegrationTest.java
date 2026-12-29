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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.service.AcceptableUseAgreementManager;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsImportMaintenanceService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdProfileStatus;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLaunchNonceValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdLoginController;
import io.github.carlos_emr.carlos.test.web.JspRenderServer;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.jsoup.nodes.Document;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * A workstation left on the login page past the ONE ID launch nonce lifetime. The shipped
 * CSRF filter passes the form to the login action, which redirects to a fresh login page.
 * The legacy filter fallback is tested separately. FAKE data only.
 */
@Tag("integration")
@Tag("security")
@Tag("oneid")
@DisplayName("ONE ID button of a login page that was open too long")
class ExpiredOneIdLoginPageIntegrationTest {

    private static final String LOGIN_PAGE = "/WEB-INF/jsp/login/index.jsp";
    private static final String DEPLOYMENT = "synthetic-deployment";
    private static final OneIdKeyring KEYRING = OneIdKeyring.generate(1, new SecureRandom());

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
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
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
                .bean("oneIdKeyring", KEYRING)
                .start();
    }

    @AfterAll
    static void stop() throws Exception {
        OneIdLoginPageBootstrap.invalidateCache();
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
    void shouldKeepDirectLoginHidden_whenMaintenanceBeginsOrItsStatusIsUnavailable() {
        var maintenance = mock(CdsImportMaintenanceService.class);
        when(maintenance.isClinicalAccessBlocked()).thenReturn(true)
                .thenThrow(new IllegalStateException("maintenance status unavailable"));
        try (var beans = mockStatic(SpringUtils.class)) {
            beans.when(() -> SpringUtils.getBean(CdsImportMaintenanceService.class)).thenReturn(maintenance);
            for (int attempt = 0; attempt < 2; attempt++) {
                var request = new MockHttpServletRequest("GET", "/index");
                assertThat(OneIdLoginPageBootstrap.prepare(request)).isEqualTo(OneIdLoginPageBootstrap.State.DISABLED);
                assertThat(request.getSession(false)).isNull();
            }
            org.mockito.Mockito.verify(maintenance, org.mockito.Mockito.times(2)).isClinicalAccessBlocked();
            beans.verify(() -> SpringUtils.getBean(OneIdProfileConfigDao.class), org.mockito.Mockito.never());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should offer a fresh login page for expired nonces and pre-upgrade forms under the shipped configuration")
    void shouldRedirectWithoutCreatingASession_whenTheLoginFormHasExpired(boolean legacy) throws Exception {
        // Without the servlet context listener, the fixture expands %servletContext% to the root.
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/oneId/login");
        request.setContextPath("");
        request.setServletPath("/oneId/login");
        request.setContentType("application/x-www-form-urlencoded");
        request.addHeader("Sec-Fetch-Site", "same-origin");
        request.addHeader("Origin", "null");
        if (legacy) {
            request.setParameter("CSRF-TOKEN", "FAKE-OLD-SESSION-TOKEN");
        } else {
            Instant issued = Instant.now().minus(OneIdLoginPageBootstrap.LAUNCH_TOKEN_TTL).minusSeconds(10);
            request.setParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, KEYRING.mintLaunchNonce(DEPLOYMENT, issued));
        }
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new CarlosCsrfGuardFilter().doFilter(request, response, chain);

        assertThat(chain.getRequest()).as("the shipped exemption must reach the action").isNotNull();
        try (MockedStatic<CurrentRequest> struts = mockStatic(CurrentRequest.class)) {
            struts.when(CurrentRequest::getRequest).thenReturn((HttpServletRequest) chain.getRequest());
            struts.when(CurrentRequest::getResponse).thenReturn((HttpServletResponse) chain.getResponse());
            newController(OneIdLoginController.class, new OneIdFeatureAvailability(),
                    new OneIdLaunchNonceValidator(KEYRING, Clock.systemUTC())).execute();
        }
        assertThat(response.getStatus()).isEqualTo(HttpServletResponse.SC_SEE_OTHER);
        assertThat(response.getHeader("Location")).isEqualTo("/index?login=oneIdExpired");
        assertThat(request.getSession(false)).isNull();
    }

    @Test
    @DisplayName("should use the legacy filter fallback when CSRFGuard still protects the launch route")
    void shouldOpenAFreshLoginPage_whenItsSessionHasEnded() throws Exception {
        MockHttpServletRequest press = legacyPress("/oneId/login", "same-origin", false);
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
    @DisplayName("should limit the legacy filter fallback to same-origin launches without a session")
    void shouldRefuseTheRequest_whenItIsNotTheButtonOfAnExpiredPage(String path, String from, boolean session)
            throws Exception {
        MockHttpServletResponse answer = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain();

        new CarlosCsrfGuardFilter().doFilter(legacyPress(path, from, session), answer, chain);

        assertThat(answer.getStatus()).isEqualTo(403);
        assertThat(answer.getHeader("Location")).isNull();
        assertThat(chain.getRequest()).isNull();
    }

    @Test
    @DisplayName("should say in the user's language that the page was open too long, beside a button that works")
    void shouldExplainWhatHappened_onTheFreshLoginPage() throws Exception {
        OneIdLoginPageBootstrap.invalidateCache();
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
        OneIdLoginPageBootstrap.invalidateCache();
        profile.setDirectLoginEnabled(true);
        assertThat(loginPage("somethingElse", "en").select(".login-error")).isEmpty();
        profile.setDirectLoginEnabled(false);
        OneIdLoginPageBootstrap.invalidateCache();
        Document withoutOneId = loginPage("oneIdExpired", "en");
        assertThat(withoutOneId.select(".login-error")).isEmpty();
        assertThat(withoutOneId.getElementById("oneIdSignInBtn")).isNull();
    }

    private static Document loginPage(String reason, String language) throws Exception {
        return server.request(LOGIN_PAGE).parameter("login", reason).header("Accept-Language", language)
                .render(request -> { }).assertOk().document();
    }

    // The /carlos prefix deliberately misses the fixture's root-context exemption, exercising
    // the fallback for a deployment whose CSRFGuard configuration still protects /oneId/login.
    private static MockHttpServletRequest legacyPress(String path, String from, boolean withSession) {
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
