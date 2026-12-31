/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 */
package io.github.carlos_emr.carlos.login.gate;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.login.LoginCredentialCache;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static io.github.carlos_emr.carlos.login.LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR;
import static io.github.carlos_emr.carlos.login.LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * The page for a new password: it is shown only after the old password was checked, which a short-lived token in the session proves.
 */
@Tag("unit")
@Tag("security")
@DisplayName("ViewForcePasswordResetController")
class ViewForcePasswordResetControllerUnitTest {

    private static final String PAGE = "/WEB-INF/jsp/login/forcepasswordreset.jsp";
    private static final String SIGN_IN_AGAIN =
            "/carlos/loginfailed?errorCode=provider.providerchangepassword.errorSessionExpired";

    private PageServletFixture pages;
    private MockHttpServletRequest request;
    private String token;

    @BeforeEach
    void setUp() {
        pages = PageServletFixture.with(mock(SecurityInfoManager.class), ViewForcePasswordResetController.class,
                ViewForcePasswordResetController::new);
        request = pages.request("GET", "/forcepasswordreset");
        token = LoginCredentialCache.getInstance().store(
                new LoginCredentialCache.LoginCredentials("carlosdoc", "encoded", "2026", null));
    }

    @AfterEach
    void tearDown() {
        LoginCredentialCache.getInstance().invalidate(token);
        pages.close();
    }

    @Test
    void shouldRefusePost_withMethodNotAllowed() throws Exception {
        request.setMethod("POST");
        request.getSession(true).setAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR, token);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).contains("GET").doesNotContain("POST");
    }

    @Test
    void shouldLeadToSignIn_withoutMakingASession() throws Exception {
        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo(SIGN_IN_AGAIN);

        assertThat(request.getSession(false)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"stale-token", ""})
    void shouldLeadToSignIn_whenNoPasswordIsRemembered(String unknown) throws Exception {
        assertSignInAgainWith(unknown);
    }

    @Test
    void shouldLeadToSignIn_whenTheTokenIsNoText() throws Exception {
        assertSignInAgainWith(12345);
    }

    private void assertSignInAgainWith(Object unusable) throws Exception {
        HttpSession session = request.getSession(true);
        session.setAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR, unusable);
        session.setAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR, "retry error");

        assertThat(pages.send(request).getRedirectedUrl()).isEqualTo(SIGN_IN_AGAIN);

        assertThat(session.getAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
        assertThat(session.getAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR)).isNull();
    }

    @Test
    void shouldShowThePage_whilePasswordIsRemembered() throws Exception {
        request.getSession(true).setAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR, token);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("errormsg")).isNull();
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
    }

    @Test
    void shouldShowTheLastRefusal_once() throws Exception {
        HttpSession session = request.getSession(true);
        session.setAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR, token);
        session.setAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR, "retry error");

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("errormsg")).isEqualTo("retry error");
        assertThat(session.getAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR)).isNull();
    }

    @Test
    void shouldIgnoreTheLastRefusal_whenItIsNoText() throws Exception {
        HttpSession session = request.getSession(true);
        session.setAttribute(LOGIN_CREDENTIALS_TOKEN_ATTR, token);
        session.setAttribute(FORCE_PASSWORD_RESET_ERROR_ATTR, new Object());

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo(PAGE);

        assertThat(request.getAttribute("errormsg")).isNull();
    }
}
