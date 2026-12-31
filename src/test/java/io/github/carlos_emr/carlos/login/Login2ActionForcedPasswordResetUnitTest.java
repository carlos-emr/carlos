/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.login;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.Forms;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.ProviderPreference;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.decisionSupport.service.DSService;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.AppManager;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.mobile.MobileBrowser;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.util.AlertTimer;
import io.github.carlos_emr.carlos.webserv.oauth.OAuthAuthorizationSessionState;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.parallel.Isolated;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.MockedConstruction;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.MockitoAnnotations;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.util.ReflectionTestUtils;

import java.net.URLDecoder;
import java.security.InvalidKeyException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * Regression coverage for the forced-password-reset security contract.
 *
 * <p>These tests intentionally exercise direct action POST behavior rather than relying on the
 * browser-side password policy JavaScript. The server must reject weak direct POSTs, preserve the
 * credential token for retryable validation errors, consume the token before terminal persistence,
 * and leave the account in a usable state after a valid reset.</p>
 *
 * <p>The same action also owns the pending-MFA handoff, so this class pins the session-state
 * invariants that keep a password/PIN-authenticated user from becoming fully authenticated until
 * OTP validation succeeds.</p>
 */
@Tag("unit")
@Tag("security")
@DisplayName("Login2Action forced password reset")
@Isolated
class Login2ActionForcedPasswordResetUnitTest extends CarlosUnitTestBase {

    private static final String USERNAME = "carlosdoc";
    private static final String ENCODED_OLD_PASSWORD = "encoded-old-password";
    private static final String OLD_PASSWORD = fixturePassword("old");
    private static final String VALID_PASSWORD = fixturePassword("valid");
    private static final String OTHER_PASSWORD = fixturePassword("other");
    private static final String WRONG_OLD_PASSWORD = String.join("-", "wrong", "old", "password");
    private static final String PENDING_MFA_PROVIDER_NO_ATTR = PendingMfaChallenges.PROVIDER_NO_ATTR;
    private static final String PENDING_MFA_TOKEN_ATTR = PendingMfaChallenges.TOKEN_ATTR;
    private static final String PENDING_MFA_ATTEMPTS_ATTR = PendingMfaChallenges.ATTEMPTS_ATTR;
    private static final String[] STR_AUTH = {"999998", "Test", "Provider", "", "doctor", "0"};
    /** MockHttpServletRequest's default remote address; not a local address unless configured. */
    private static final String LOOPBACK_ADDRESS = "127.0.0.1";
    /** A documentation-range (TEST-NET-3) address for the sign-in lockout tests. */
    private static final String WAN_ADDRESS = "203.0.113.9";

    private static String fixturePassword(String label) {
        return String.join("", "Unit", label, "2026", "!");
    }

    private AutoCloseable mockitoCloseable;
    private MockHttpServletRequest request;
    private MockHttpServletResponse response;
    private final List<String> pendingMfaTokens = new ArrayList<>();

    @Mock private ProviderManager providerManager;
    @Mock private AppManager appManager;
    @Mock private ProviderPreferenceDao providerPreferenceDao;
    @Mock private ProviderDao providerDao;
    @Mock private UserPropertyDAO userPropertyDao;
    @Mock private DSService dsService;
    @Mock private ServiceRequestTokenDao serviceRequestTokenDao;
    @Mock private SecurityManager securityManager;
    @Mock private SecurityDao securityDao;
    @Mock private UserSessionManager userSessionManager;
    @Mock private MfaManager mfaManager;
    @Mock private AccountAccessRevocationService accountAccessRevocationService;
    /** The form of the controller that was made last. */
    private Map<String, Object> form;

    @BeforeEach
    void setUp() {
        mockitoCloseable = MockitoAnnotations.openMocks(this);
        registerMock(ProviderManager.class, providerManager);
        registerMock(AppManager.class, appManager);
        registerMock(ProviderPreferenceDao.class, providerPreferenceDao);
        registerMock(ProviderDao.class, providerDao);
        registerMock(UserPropertyDAO.class, userPropertyDao);
        registerMock(DSService.class, dsService);
        registerMock(ServiceRequestTokenDao.class, serviceRequestTokenDao);
        registerMock(SecurityManager.class, securityManager);
        registerMock(SecurityDao.class, securityDao);
        when(securityDao.recordMfaAttempt(org.mockito.ArgumentMatchers.any(Security.class),
                org.mockito.ArgumentMatchers.nullable(Long.class))).thenAnswer(call ->
                call.getArgument(1) == null ? SecurityDao.MfaAttempt.INVALID : SecurityDao.MfaAttempt.ACCEPTED);
        registerMock(UserSessionManager.class, userSessionManager);
        registerMock(MfaManager.class, mfaManager);
        registerMock(AccountAccessRevocationService.class, accountAccessRevocationService);

        request = new MockHttpServletRequest();
        response = new MockHttpServletResponse();
        request.setMethod("POST");
        request.setContextPath("/carlos");
        request.setRequestURI("/carlos/forcepasswordresetSubmit");
        request.addHeader("user-agent", "Mozilla/5.0");
        request.addHeader("Accept", "text/html");
        request.addParameter("forcedpasswordchange", "true");
        request.getSession(true);

        clearSignInLockouts();
    }

    /**
     * Wrong MFA codes count in the shared {@link LoginList}, which outlives a test: remove what
     * these tests can put there, so one test's failures never lock another test out.
     */
    private static void clearSignInLockouts() {
        LoginList lockList = LoginList.getLoginListInstance();
        lockList.remove(LOOPBACK_ADDRESS);
        lockList.remove(WAN_ADDRESS);
        new LoginCheckLogin().unlock(USERNAME);
    }

    @AfterEach
    void tearDown() throws Exception {
        clearSignInLockouts();
        if (request != null) {
            try {
                if (request.getSession(false) != null) {
                    Object tokenAttr = request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR);
                    if (tokenAttr instanceof String) {
                        PendingMfaChallengeCache.getInstance().invalidate((String) tokenAttr);
                    }
                }
            } catch (IllegalStateException ignored) {
                // Session was invalidated by the action under test.
            }
        }
        pendingMfaTokens.forEach(token -> PendingMfaChallengeCache.getInstance().invalidate(token));
        pendingMfaTokens.clear();
        if (mockitoCloseable != null) {
            mockitoCloseable.close();
        }
    }

    @Test
    @DisplayName("should reject GET login before authentication")
    void shouldRejectGetLogin_beforeAuthentication() throws Exception {
        request.setMethod("GET");
        Login2Action action = newAction(null, null, null);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
    }

    @Test
    void shouldAuthorizeResetOnlyAfterEnrolledTotpWithoutAskingTwice() throws Exception {
        Security security = forcedResetSecurity();
        security.setUsingMfa(true);
        security.setMfaSecret("FAKE-encrypted-secret");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(securityDao.find(security.getId())).thenReturn(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        when(securityDao.recordMfaAttemptBeforeForcedReset(eq(security), org.mockito.ArgumentMatchers.nullable(Long.class)))
                .thenAnswer(call -> call.getArgument(1) == null ? SecurityDao.MfaAttempt.INVALID : SecurityDao.MfaAttempt.ACCEPTED);
        when(securityManager.encodePassword(OLD_PASSWORD)).thenReturn(ENCODED_OLD_PASSWORD);
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.encodePassword(VALID_PASSWORD)).thenReturn("encoded-new-password");
        stubSavedPasswordReset(security);
        stubSuccessfulProviderLogin();
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        try (var mfa = mockStatic(MfaManager.class);
             var checks = mockConstruction(LoginCheckLogin.class, (mock, context) -> {
                 when(mock.auth(eq(USERNAME), anyString(), eq("2026"), anyString())).thenReturn(STR_AUTH);
                 when(mock.getSecurity()).thenReturn(security);
             });
             var generator = mockTotpReturning("123456")) {
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action login = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", OLD_PASSWORD);
            form.put("pin", "2026");
            assertThat(login.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo("mfaHandler");
            assertThat(request.getSession().getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            Login2Action wrong = newAction(null, null, null);
            submitMfaCode(wrong, form, "999999");
            assertThat(wrong.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo("mfaHandler");
            assertThat(request.getSession().getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            verify(accountAccessRevocationService, never()).resetPasswordAndRevoke(any(), any(), any());

            Login2Action valid = newAction(null, null, null);
            submitMfaCode(valid, form, "123456");
            valid.execute(request, response, Forms.of(LoginForm.class, form));
            assertThat(response.getRedirectedUrl()).endsWith("/forcepasswordreset");
            assertThat(request.getSession().getAttribute("user")).isNull();
            response.setCommitted(false);
            response.reset();
            request.setRequestURI("/carlos/forcepasswordresetSubmit");
            request.setParameter("forcedpasswordchange", "true");
            assertThat(newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD).execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
            verify(accountAccessRevocationService).resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password"));
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
        }
    }

    @Test
    @DisplayName("should stage forced reset when mandatory reset property is enabled")
    void shouldStageForcedReset_whenMandatoryResetPropertyEnabled() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().setProperty("mandatory_password_reset", "true");
        when(securityManager.encodePassword(password)).thenReturn(ENCODED_OLD_PASSWORD);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR))
                    .isInstanceOf(String.class);
            // The provider that the audit log names when this reset is refused.
            assertThat(LoginCredentialCache.getInstance().peek((String) request.getSession(false)
                    .getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).getProviderNo()).isEqualTo("999998");
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should redirect with staging message when forced reset setup fails")
    void shouldRedirectWithStagingMessage_whenForcedResetSetupFails() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().setProperty("mandatory_password_reset", "true");
        when(securityManager.encodePassword(password)).thenThrow(new IllegalStateException("encoder unavailable"));
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.errorResetStaging");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should reject forced reset payload on login route")
    void shouldRejectForcedResetPayload_whenPostedToLoginRoute() throws Exception {
        cacheCredentials();
        request.setRequestURI("/carlos/login");
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertThat(decodedRedirect()).contains("errorCode=login.errorUnableToProcess");
        verify(securityManager, never()).matchesPassword(anyString(), anyString());
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                "forced_password_reset_wrong_route", request.getRemoteAddr()));
    }

    @Test
    @DisplayName("should redirect to login failure when credential token is missing")
    void shouldRedirectToLoginFailure_whenCredentialTokenMissing() throws Exception {
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertThat(decodedRedirect()).contains("errorCode=provider.providerchangepassword.errorSessionExpired");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should keep credential token when old password validation fails")
    void shouldKeepCredentialToken_whenOldPasswordValidationFails() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(WRONG_OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(false);
        Login2Action action = newAction(WRONG_OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR)).isNotNull();
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "old_password_mismatch"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should expire credential token when old password retries are exhausted")
    void shouldExpireCredentialToken_whenOldPasswordRetriesAreExhausted() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(WRONG_OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(false);

        String result = null;
        for (int attempt = 0; attempt < 5; attempt++) {
            response = new MockHttpServletResponse();
            Login2Action action = newAction(WRONG_OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

            result = action.execute(request, response, Forms.of(LoginForm.class, form));
        }

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "old_password_mismatch_limit"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should keep credential token when password confirmation mismatches")
    void shouldKeepCredentialToken_whenPasswordConfirmationMismatches() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, OTHER_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request,
                        "provider.providerchangepassword.errorConfirmPasswordMismatch"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "confirm_password_mismatch"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should keep credential token when new password matches old password")
    void shouldKeepCredentialToken_whenNewPasswordMatchesOldPassword() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        Login2Action action = newAction(OLD_PASSWORD, OLD_PASSWORD, OLD_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request,
                        "provider.providerchangepassword.errorNewPasswordSameAsOld"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "new_password_same_as_old"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should keep credential token and save nothing when the clinic's history rule forbids the new password")
    void shouldKeepCredentialToken_whenNewPasswordWasUsedBefore() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.checkPasswordAgainstPrevious(VALID_PASSWORD, "999998")).thenReturn(true);
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request,
                        "provider.providerchangepassword.errorNewPasswordUsedBefore"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "new_password_used_before"));
        verify(accountAccessRevocationService, never()).resetPasswordAndRevoke(any(), any(), any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should keep credential token and save nothing when the password history cannot be read")
    void shouldKeepCredentialToken_whenPasswordHistoryCannotBeRead() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.checkPasswordAgainstPrevious(VALID_PASSWORD, "999998"))
                .thenThrow(new RuntimeException("FAKE-history-failure"));
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request, "login.errorResetPersistence"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "password_history_unavailable"));
        verify(accountAccessRevocationService, never()).resetPasswordAndRevoke(any(), any(), any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should reject weak direct POST password server side and keep retry token")
    void shouldRejectWeakDirectPostPasswordServerSide_andKeepRetryToken() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        Login2Action action = newAction(OLD_PASSWORD, "weakpass", "weakpass");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .asString()
                .contains(LoginMessages.message(request, "password.policy.violation.msgPasswordStrengthError"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "password_policy_min_groups"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should reject too-short direct POST password server side and keep retry token")
    void shouldRejectTooShortDirectPostPasswordServerSide_andKeepRetryToken() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        Login2Action action = newAction(OLD_PASSWORD, "Aa1!", "Aa1!");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .asString()
                .contains(LoginMessages.message(request, "password.policy.violation.msgPasswordLengthError"));
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "password_policy_min_length"));
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should allow weak password when password requirements are ignored")
    void shouldAllowWeakPassword_whenPasswordRequirementsIgnored() throws Exception {
        String originalIgnoreSetting = CarlosProperties.getInstance().getProperty("IGNORE_PASSWORD_REQUIREMENTS");
        CarlosProperties.getInstance().setProperty("IGNORE_PASSWORD_REQUIREMENTS", "true");
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.emptyList());
        Login2Action action = newAction(OLD_PASSWORD, "weakpass", "weakpass");

        try {
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        } finally {
            if (originalIgnoreSetting == null) {
                CarlosProperties.getInstance().remove("IGNORE_PASSWORD_REQUIREMENTS");
            } else {
                CarlosProperties.getInstance().setProperty("IGNORE_PASSWORD_REQUIREMENTS", originalIgnoreSetting);
            }
        }
    }

    @Test
    @DisplayName("should fall back to English login message when locale bundle is missing")
    void shouldFallBackToEnglishLoginMessage_whenLocaleBundleMissing() {
        request.addPreferredLocale(java.util.Locale.GERMAN);

        assertThat(LoginMessages.message(request, "login.errorUnableToProcess"))
                .isEqualTo("Unable to process login at this time. Please try again.");
    }

    @Test
    @DisplayName("should return localized login message when locale bundle contains key")
    void shouldReturnLocalizedLoginMessage_whenLocaleBundleContainsKey() {
        request.addPreferredLocale(java.util.Locale.FRENCH);

        assertThat(LoginMessages.message(request, "login.errorInvalidCredentials"))
                .isEqualTo("Identifiants invalides.");
    }

    @Test
    @DisplayName("should consume credential token once validation passes before persistence")
    void shouldConsumeCredentialTokenOnceValidationPasses_beforePersistence() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.emptyList());
        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
        verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
    }

    @Test
    @DisplayName("should consume token and show persistence message when database save fails")
    void shouldConsumeTokenAndShowPersistenceMessage_whenDatabaseSaveFails() throws Exception {
        String token = cacheCredentials();
        String newPassword = VALID_PASSWORD;
        Security security = forcedResetSecurity();

        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.encodePassword(newPassword)).thenReturn("encoded-new-password");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(accountAccessRevocationService.resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password")))
                .thenThrow(new RuntimeException("database unavailable"));
        Login2Action action = newAction(OLD_PASSWORD, newPassword, newPassword);

        try (LogCapture capture = LogCapture.forLogger(Login2Action.class)) {
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.errorResetPersistence");
            assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Forced password reset failed before password persistence completed");
            });
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                    USERNAME, request.getRemoteAddr(), null, "persistence_failure"));
        }
    }

    @Test
    @DisplayName("should not persist when terminal credential consume returns null")
    void shouldNotPersist_whenTerminalCredentialConsumeReturnsNull() throws Exception {
        String token = "terminal-replay-token";
        LoginCredentialCache.LoginCredentials credentials =
                new LoginCredentialCache.LoginCredentials(USERNAME, ENCODED_OLD_PASSWORD, "2026", null);
        LoginCredentialCache credentialCache = mock(LoginCredentialCache.class);
        request.getSession().setAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR, token);
        when(credentialCache.peek(token)).thenReturn(credentials);
        when(credentialCache.consume(token)).thenReturn(null);
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);

        try (MockedStatic<LoginCredentialCache> credentialCacheMock = mockStatic(LoginCredentialCache.class)) {
            credentialCacheMock.when(LoginCredentialCache::getInstance).thenReturn(credentialCache);
            Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            verify(credentialCache).consume(token);
            verify(credentialCache).invalidate(token);
            verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
        }
    }

    @Test
    @DisplayName("should return error when MFA registration setup fails")
    void shouldReturnError_whenMfaRegistrationSetupFails() throws Exception {
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(mfaManager.isMfaRegistrationRequired(security.getId()))
                .thenThrow(new RuntimeException("qr setup failed"));

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             LogCapture capture = LogCapture.forLogger(Login2Action.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertThat(request.getAttribute("mfaRegistrationRequired")).isNull();
            assertThat(request.getAttribute("qrData")).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.ERROR);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Unable to prepare MFA registration");
            });
        }
    }

    @Test
    @DisplayName("should return error when MFA registration setup is unauthorized")
    void shouldReturnError_whenMfaRegistrationSetupUnauthorized() throws Exception {
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(security.getId()))
                .thenThrow(new SecurityException("missing required sec object (_security)"));

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getSession(false)).isNull();
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_failed",
                    "mfa_setup_failure", request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should return error when MFA registration setup has invalid state")
    void shouldReturnError_whenMfaRegistrationSetupHasInvalidState() throws Exception {
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(security.getId()))
                .thenThrow(new NullPointerException("mfa manager null state"));

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getSession(false)).isNull();
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_failed",
                    "mfa_setup_failure", request.getRemoteAddr()));
        }
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {true, false})
    void shouldRefuseNewChallenge_whenAccountBlockedOrAtCapacity(boolean blocked) throws Exception {
        String password = VALID_PASSWORD;
        Security security = spy(forcedResetSecurity());
        if (blocked) {
            org.mockito.Mockito.doReturn(5).when(security).recentMfaFailures(org.mockito.ArgumentMatchers.anyLong());
        } else {
            for (int i = 0; i < 3; i++) {
                stagePendingMfaChallenge(security.getSecurityNo(), security.getProviderNo(), STR_AUTH, null);
            }
        }
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);
        MockHttpSession originalSession = (MockHttpSession) request.getSession();
        originalSession.setAttribute("user", "already-authenticated");

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(security.getId())).thenReturn(false);

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(originalSession.isInvalid()).isTrue();
            assertThat(request.getSession().getAttribute(PENDING_MFA_TOKEN_ATTR)).isNull();
        }
    }

    @Test
    void shouldSkipAccountCounter_whenAnotherRequestAlreadyConsumedTheChallenge() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        String token = currentPendingMfaToken();
        when(mfaManager.getMfaSecret(security)).thenAnswer(call -> {
            PendingMfaChallengeCache.getInstance().consume(token);
            return "JBSWY3DPEHPK3PXP";
        });
        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
            verify(securityDao, never()).recordMfaAttempt(any(), any());
        }
    }

    @Test
    void shouldCloseFirstAttempt_whenAnotherSessionExhaustedAccountRetries() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        when(securityDao.recordMfaAttempt(security, null)).thenReturn(SecurityDao.MfaAttempt.BLOCKED);
        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("000000")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo("error");
            verify(securityDao).recordMfaAttempt(security, null);
            assertPendingMfaCleared();
        }
    }

    @Test
    @DisplayName("should not preserve authenticated session when MFA challenge starts")
    void shouldNotPreserveAuthenticatedSession_whenMfaChallengeStarts() throws Exception {
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);
        MockHttpSession originalSession = (MockHttpSession) request.getSession();
        originalSession.setAttribute("user", "already-authenticated");

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(security.getId())).thenReturn(false);

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(originalSession.isInvalid()).isTrue();
            assertThat(request.getSession().getAttribute("user")).isNull();
            assertThat(request.getSession().getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR)).isEqualTo(Boolean.TRUE);
            assertThat(request.getSession().getAttribute(PENDING_MFA_PROVIDER_NO_ATTR)).isEqualTo("999998");
            Object challengeToken = request.getSession().getAttribute(PENDING_MFA_TOKEN_ATTR);
            assertThat(challengeToken).isInstanceOf(String.class);
            pendingMfaTokens.add((String) challengeToken);
            assertThat(PendingMfaChallengeCache.getInstance().peek((String) challengeToken)).isNotNull();
            assertThat(request.getSession().getAttribute("pendingMfaSecurity")).isNull();
            assertThat(request.getSession().getAttribute("pendingMfaAuthResult")).isNull();
            assertThat(request.getSession().getAttribute("mfaSecret")).isNull();
            assertThat(request.getSession().getAttribute("pendingMfaLoginCheck")).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should start the MFA challenge on a new session when the sign-in arrives without one")
    void shouldStartMfaChallengeOnNewSession_whenSignInArrivesWithoutOne() throws Exception {
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        security.setUsingMfa(true);
        // A direct POST with no cookie: there is no session to rotate or to carry state from.
        request.getSession().invalidate();
        assertThat(request.getSession(false)).isNull();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(security.getId())).thenReturn(false);

        try (MockedStatic<MfaManager> mfaManagerStatic = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> loginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            mfaManagerStatic.when(MfaManager::isOscarMfaEnabled).thenReturn(true);
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(loginChecks.constructed()).hasSize(1);
            assertThat(request.getSession(false)).isNotNull();
            assertThat(request.getSession(false).getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR))
                    .isEqualTo(Boolean.TRUE);
            assertThat(request.getSession(false).getAttribute(PENDING_MFA_PROVIDER_NO_ATTR)).isEqualTo("999998");
            Object challengeToken = request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR);
            assertThat(challengeToken).isInstanceOf(String.class);
            pendingMfaTokens.add((String) challengeToken);
            assertThat(MobileBrowser.pending(request.getSession(false))).isEmpty();
        }
    }

    @Test
    @DisplayName("should redirect to login failure when MFA session is missing")
    void shouldRedirectToLoginFailure_whenMfaSessionIsMissing() throws Exception {
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
    }

    @Test
    @DisplayName("should clear stale partial pending MFA session when challenge is invalid")
    void shouldClearStalePartialPendingMfaSession_whenChallengeIsInvalid() throws Exception {
        request.getSession().setAttribute(Login2Action.PENDING_MFA_AUTH_ATTR, Boolean.TRUE);
        request.getSession().setAttribute("mfaSecret", "stale-secret");
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        try (LogCapture capture = LogCapture.forLogger(Login2Action.class)) {
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertPendingMfaCleared();
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.INFO);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("without valid pending challenge");
            });
        }
    }

    @Test
    @DisplayName("should clear pending MFA session when security record is missing")
    void shouldClearPendingMfaSession_whenSecurityRecordIsMissing() throws Exception {
        stagePendingMfaChallenge(12345, "999998", STR_AUTH, null);
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertPendingMfaCleared();
    }

    @Test
    @DisplayName("should clear pending MFA session when challenge token is expired")
    void shouldClearPendingMfaSession_whenChallengeTokenIsExpired() throws Exception {
        request.getSession().setAttribute(Login2Action.PENDING_MFA_AUTH_ATTR, Boolean.TRUE);
        request.getSession().setAttribute(PENDING_MFA_PROVIDER_NO_ATTR, "999998");
        request.getSession().setAttribute(PENDING_MFA_TOKEN_ATTR, "missing-token");
        request.getSession().setAttribute(PENDING_MFA_ATTEMPTS_ATTR, 2);
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertPendingMfaCleared();
    }

    @Test
    @DisplayName("should clear pending MFA session when challenge token was replayed")
    void shouldClearPendingMfaSession_whenChallengeTokenWasReplayed() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        String token = currentPendingMfaToken();
        assertThat(PendingMfaChallengeCache.getInstance().consume(token)).isNotNull();
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertPendingMfaCleared();
        verify(mfaManager, never()).getMfaSecret(security);
    }

    @Test
    @DisplayName("should clear pending MFA session when security lookup fails")
    void shouldClearPendingMfaSession_whenSecurityLookupFails() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(securityDao.find(security.getSecurityNo())).thenThrow(new IllegalStateException("db unavailable"));
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("errormsg")).isNotNull();
        assertPendingMfaCleared();
    }

    @Test
    @DisplayName("should clear pending MFA session when secret lookup fails")
    void shouldClearPendingMfaSession_whenSecretLookupFails() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenThrow(new IllegalStateException("secret lookup failed"));
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("errormsg")).isNotNull();
        assertPendingMfaCleared();
    }

    @Test
    @DisplayName("should ignore request registration flag when challenge has no registration secret")
    void shouldIgnoreRequestRegistrationFlag_whenChallengeHasNoRegistrationSecret() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("000000")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            form.put("mfaRegistrationFlow", true);

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(request.getAttribute("mfaRegistrationRequired")).isNull();
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR)).isInstanceOf(String.class);
            verify(mfaManager, never()).getQRCodeImageData(any(), anyString());
        }
    }

    @Test
    @DisplayName("should clear pending MFA session when TOTP key is invalid")
    void shouldClearPendingMfaSession_whenTotpKeyIsInvalid() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        String token = currentPendingMfaToken();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any()))
                                 .thenThrow(new InvalidKeyException("bad key"));
                     })) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertPendingMfaCleared();
        }
    }

    @Test
    @DisplayName("should clear pending MFA session when stored secret is malformed")
    void shouldClearPendingMfaSession_whenStoredSecretIsMalformed() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("");
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo("error");
        assertThat(request.getAttribute("errormsg")).isNotNull();
        assertPendingMfaCleared();
    }

    @Test
    @DisplayName("should keep pending MFA session when submitted code is invalid")
    void shouldKeepPendingMfaSession_whenSubmittedCodeIsInvalid() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        var mobileAttempt = new MobileBrowser.Attempt("a".repeat(43), Long.MAX_VALUE);
        MobileBrowser.restore(request.getSession(), List.of(mobileAttempt));
        request.setParameter("mobileRequest", mobileAttempt.id());
        String token = currentPendingMfaToken();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("654321");
                     })) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(MobileBrowser.pending(request.getSession(false))).containsExactly(mobileAttempt);
            assertThat(request.getSession(false).getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR))
                    .isEqualTo(Boolean.TRUE);
            assertThat(request.getSession(false).getAttribute(PENDING_MFA_ATTEMPTS_ATTR)).isEqualTo(1);
            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNotNull();
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_failed", "mfa",
                    request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should clear pending MFA session when invalid code attempts are exhausted")
    void shouldClearPendingMfaSession_whenInvalidCodeAttemptsAreExhausted() throws Exception {
        // A lockout-exempt (local) address: the sign-in lockout never applies there, so this pins
        // the per-challenge limit, which is all that stops code guessing from such an address.
        String originalLocalIp = CarlosProperties.getInstance().getProperty("login_local_ip");
        CarlosProperties.getInstance().setProperty("login_local_ip", LOOPBACK_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        var mobileAttempt = new MobileBrowser.Attempt("a".repeat(43), Long.MAX_VALUE);
        MobileBrowser.restore(request.getSession(), List.of(mobileAttempt));
        request.setParameter("mobileRequest", mobileAttempt.id());
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("654321")) {
            String result = null;
            for (int attempt = 0; attempt < 5; attempt++) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                result = action.execute(request, response, Forms.of(LoginForm.class, form));
            }

            assertThat(result).isEqualTo("error");
            assertPendingMfaCleared();
            assertThat(MobileBrowser.pending(request.getSession(false))).isEmpty();
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_locked", "mfa",
                    request.getRemoteAddr()));
            assertThat(LoginList.getLoginListInstance().get(LOOPBACK_ADDRESS)).isNull();
        } finally {
            restoreProperty("login_local_ip", originalLocalIp);
        }
    }

    @Test
    @DisplayName("should lock out the address when wrong MFA codes reach the sign-in failure limit")
    void shouldLockOutAddress_whenWrongMfaCodesReachSignInFailureLimit() throws Exception {
        request.setRemoteAddr(WAN_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("654321")) {
            // login_max_failed_times is 3: the same three failures that lock out wrong passwords.
            for (int attempt = 0; attempt < 3; attempt++) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo("mfaHandler");
            }
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_ADDRESS, USERNAME))
                .as("three wrong codes lock the address as three wrong passwords do")
                .isTrue();
    }

    @Test
    @DisplayName("should refuse even a correct MFA code when the address is locked out")
    void shouldRefuseCorrectMfaCode_whenAddressIsLockedOut() throws Exception {
        request.setRemoteAddr(WAN_ADDRESS);
        LoginCheckLogin passwordFailures = new LoginCheckLogin();
        for (int failure = 0; failure < 3; failure++) {
            passwordFailures.updateLoginList(WAN_ADDRESS, USERNAME);
        }
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isEqualTo(
                    LoginMessages.message(request, "login.errorAccountLocked"));
            assertThat(totp.constructed()).as("the code is never checked while locked out").isEmpty();
            assertPendingMfaCleared();
            assertThat(request.getSession(false).getAttribute("user")).isNull();
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_locked", "login_lockout",
                    WAN_ADDRESS));
        }
    }

    @Test
    @DisplayName("should refuse a correct MFA code when the account at this address is locked out by user name")
    void shouldRefuseCorrectMfaCode_whenAccountLockIsKeyedByUserName() throws Exception {
        // login_lock=true keys the lockout by (user name, address), with the name case-folded. Password
        // failures typed under another case of the name must lock the second-factor step too.
        String originalLoginLock = CarlosProperties.getInstance().getProperty("login_lock");
        CarlosProperties.getInstance().setProperty("login_lock", "true");
        try {
            request.setRemoteAddr(WAN_ADDRESS);
            LoginCheckLogin passwordFailures = new LoginCheckLogin();
            for (int failure = 0; failure < 3; failure++) {
                passwordFailures.updateLoginList(WAN_ADDRESS, "CarlosDoc");
            }
            assertThat(LoginList.getLoginListInstance().get(WAN_ADDRESS))
                    .as("in account mode nothing is kept under the bare address")
                    .isNull();
            Security security = forcedResetSecurity();
            security.setForcePasswordReset(Boolean.FALSE);
            stagePendingMfa(security);
            when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

            try (MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo("error");
                assertThat(request.getAttribute("errormsg")).isEqualTo(
                        LoginMessages.message(request, "login.errorAccountLocked"));
                assertThat(totp.constructed()).as("the code is never checked while locked out").isEmpty();
                assertPendingMfaCleared();
                assertThat(request.getSession(false).getAttribute("user")).isNull();
            }
        } finally {
            if (originalLoginLock == null) {
                CarlosProperties.getInstance().remove("login_lock");
            } else {
                CarlosProperties.getInstance().setProperty("login_lock", originalLoginLock);
            }
        }
    }

    @Test
    @DisplayName("should ask for the MFA code again, keeping the challenge, when the attempt slot is refused as busy")
    void shouldKeepMfaChallenge_whenAttemptSlotIsRefusedAsBusy() throws Exception {
        // Busy is not locked: nothing was counted and the code was not checked, so the challenge
        // stays and the user may submit a code again in a moment.
        request.setRemoteAddr(WAN_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        Object pendingToken = request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR);
        assertThat(pendingToken).as("the challenge is staged before the submission").isNotNull();

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.isBlockAndReserve(anyString(), anyString())).thenReturn(true);
                    when(mock.wasRefusedAsBusy()).thenReturn(true);
                });
             MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(request.getAttribute("mfaValidateCodeErr")).isEqualTo(
                    LoginMessages.message(request, "login.errorSignInBusy"));
            assertThat(totp.constructed()).as("the code is not checked while the slot is busy").isEmpty();
            assertThat(request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR))
                    .as("the challenge stays for another try")
                    .isEqualTo(pendingToken);
            assertThat(request.getSession(false).getAttribute("user")).isNull();
            assertThat(mockedLoginChecks.constructed()).as("the step asked for a slot").isNotEmpty();
            for (LoginCheckLogin check : mockedLoginChecks.constructed()) {
                verify(check, never()).updateLoginList(anyString(), anyString());
            }
            logActionMock.verify(() -> LogAction.addLog(anyString(), eq("login"), eq("mfa_locked"),
                    anyString(), anyString()), never());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BLOCKED", "INVALID"})
    @DisplayName("should count a matching MFA code toward the address lockout only when its step was already used")
    void shouldCountMatchingMfaCode_onlyWhenItsStepWasAlreadyUsed(String outcome) throws Exception {
        // The account keeps its own count of wrong codes (recordMfaAttempt). A code that matches
        // but is refused there as BLOCKED (the account changed, or is at its own limit) is not a
        // wrong guess: the reserved address slot is freed, not counted. A code that matches a
        // step the account already used comes back INVALID and is counted like a wrong code.
        request.setRemoteAddr(WAN_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        SecurityDao.MfaAttempt attempt = SecurityDao.MfaAttempt.valueOf(outcome);
        when(securityDao.recordMfaAttempt(org.mockito.ArgumentMatchers.eq(security),
                org.mockito.ArgumentMatchers.notNull(Long.class))).thenReturn(attempt);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class);
             MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            verify(securityDao).recordMfaAttempt(org.mockito.ArgumentMatchers.eq(security),
                    org.mockito.ArgumentMatchers.notNull(Long.class));
            assertThat(request.getSession(false) == null
                    ? null : request.getSession(false).getAttribute("user")).isNull();
            assertThat(mockedLoginChecks.constructed()).as("the step asked for a slot").hasSize(1);
            LoginCheckLogin check = mockedLoginChecks.constructed().getFirst();
            verify(check).isBlockAndReserve(WAN_ADDRESS, security.getUserName());
            if (attempt == SecurityDao.MfaAttempt.BLOCKED) {
                assertThat(result).isEqualTo("error");
                assertPendingMfaCleared();
                verify(check, never()).updateLoginList(anyString(), anyString());
            } else {
                assertThat(result).isEqualTo("mfaHandler");
                verify(check).updateLoginList(WAN_ADDRESS, security.getUserName());
            }
            verify(check).releaseReservedAttempt();
        }
    }

    @Test
    @DisplayName("should count a replayed MFA step toward the address lockout when it reaches the account's own limit")
    void shouldCountReplayedMfaStep_whenThatAttemptReachesTheAccountLimit() throws Exception {
        // recordMfaAttempt answers BLOCKED, not INVALID, for the failure that reaches the account's
        // limit. A code whose time step the account already used is still a wrong guess: the
        // address slot is counted, and the challenge ends as for any BLOCKED answer.
        request.setRemoteAddr(WAN_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        org.springframework.test.util.ReflectionTestUtils.setField(security, "lastUsedTotpStep", Long.MAX_VALUE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        when(securityDao.recordMfaAttempt(org.mockito.ArgumentMatchers.eq(security),
                org.mockito.ArgumentMatchers.notNull(Long.class))).thenReturn(SecurityDao.MfaAttempt.BLOCKED);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class);
             MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertPendingMfaCleared();
            assertThat(mockedLoginChecks.constructed()).as("the step asked for a slot").hasSize(1);
            LoginCheckLogin check = mockedLoginChecks.constructed().getFirst();
            verify(check).isBlockAndReserve(WAN_ADDRESS, security.getUserName());
            verify(check).updateLoginList(WAN_ADDRESS, security.getUserName());
            verify(check).releaseReservedAttempt();
        }
    }

    @ParameterizedTest(name = "login_lock={0}")
    @NullSource
    @ValueSource(strings = "true")
    @DisplayName("should keep counting wrong MFA codes across a new password sign-in")
    void shouldKeepCountingWrongMfaCodes_whenPasswordSignInStartsNewChallenge(String loginLock) throws Exception {
        // Unset, the lockout count is kept by address; with login_lock=true, by (user name, address).
        // A password sign-in must leave either one as it was.
        String originalLoginLock = CarlosProperties.getInstance().getProperty("login_lock");
        restoreProperty("login_lock", loginLock);
        try {
            keepCountingWrongMfaCodesAcrossPasswordSignIn();
        } finally {
            restoreProperty("login_lock", originalLoginLock);
        }
    }

    private void keepCountingWrongMfaCodesAcrossPasswordSignIn() throws Exception {
        request.setRemoteAddr(WAN_ADDRESS);
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        String originalMfaProp = CarlosProperties.getInstance().getProperty("mfa.enabled");
        CarlosProperties.getInstance().setProperty("mfa.enabled", "true");
        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("654321")) {
            for (int attempt = 0; attempt < 2; attempt++) {
                Login2Action action = newAction(null, null, null);
                Map<String, Object> actionForm = form;
                submitMfaCode(action, actionForm, "123456");
                assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm))).isEqualTo("mfaHandler");
            }
            assertThat(new LoginCheckLogin().isBlock(WAN_ADDRESS, USERNAME)).isFalse();

            // A fresh password sign-in, through the real password step: the lockout list
            // (LoginCheckLogin) is the real one, only the credential check itself is answered. It
            // starts a new challenge, whose own counter starts at 0; the lockout count must not.
            stubSuccessfulProviderLogin();
            when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(security));
            try (MockedConstruction<LoginCheckLoginBean> credentials = mockConstruction(
                    LoginCheckLoginBean.class,
                    (mock, context) -> when(mock.authenticate()).thenReturn(STR_AUTH))) {
                request.setRequestURI("/carlos/login");
                request.removeParameter("forcedpasswordchange");
                Login2Action passwordAction = newAction(null, null, null);
                Map<String, Object> passwordActionForm = form;
                passwordActionForm.put("username", USERNAME);
                passwordActionForm.put("password", VALID_PASSWORD);
                passwordActionForm.put("pin", "");
                assertThat(passwordAction.execute(request, response, Forms.of(LoginForm.class, passwordActionForm))).isEqualTo("mfaHandler");
                assertThat(credentials.constructed()).as("the password step ran").hasSize(1);
            }
            assertThat(currentPendingMfaToken()).as("a new challenge").isNotNull();
            assertThat(new LoginCheckLogin().isBlock(WAN_ADDRESS, USERNAME)).isFalse();

            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm2 = form;
            submitMfaCode(action, actionForm2, "123456");
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm2))).isEqualTo("mfaHandler");
        } finally {
            restoreProperty("mfa.enabled", originalMfaProp);
        }

        assertThat(new LoginCheckLogin().isBlock(WAN_ADDRESS, USERNAME))
                .as("the third wrong code locks, although it was the first of the new challenge")
                .isTrue();
    }

    @Test
    @DisplayName("should not count a correct MFA code toward the sign-in lockout")
    void shouldNotCountCorrectMfaCode_towardSignInLockout() throws Exception {
        request.setRemoteAddr(WAN_ADDRESS);
        LoginCheckLogin passwordFailures = new LoginCheckLogin();
        for (int failure = 0; failure < 2; failure++) {
            passwordFailures.updateLoginList(WAN_ADDRESS, USERNAME);
        }
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
        }

        LoginInfoBean entry = (LoginInfoBean) LoginList.getLoginListInstance().get(WAN_ADDRESS);
        assertThat(entry).isNotNull();
        assertThat(entry.getTimes()).as("still the two password failures").isEqualTo(2);
        assertThat(entry.getPending()).as("the code check's slot is released").isZero();
        assertThat(new LoginCheckLogin().isBlock(WAN_ADDRESS, USERNAME)).isFalse();
    }

    @Test
    @DisplayName("should regenerate QR data when MFA registration code is invalid")
    void shouldRegenerateQrData_whenMfaRegistrationCodeIsInvalid() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security, STR_AUTH, "JBSWY3DPEHPK3PXP");
        when(mfaManager.getQRCodeImageData(security.getId(), "JBSWY3DPEHPK3PXP")).thenReturn("qr-data");

        try (MockedConstruction<TotpGenerator> ignored =
                     mockTotpReturning("654321")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            form.put("mfaRegistrationFlow", true);

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(request.getAttribute("mfaRegistrationRequired")).isEqualTo(Boolean.TRUE);
            assertThat(request.getAttribute("qrData")).isEqualTo("qr-data");
            assertThat(request.getSession(false).getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR))
                    .isEqualTo(Boolean.TRUE);
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_failed", "mfa",
                    request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should complete login and clear pending MFA session when code is valid")
    void shouldCompleteLoginAndClearPendingMfaSession_whenCodeIsValid() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        String token = currentPendingMfaToken();
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("123456");
                     })) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(request.getSession(false).getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR)).isNull();
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNull();
        }
    }

    @Test
    void shouldResumeOnlyTheInitiatingMobileConsent_whenStaffMfaSucceeds() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        var first = new MobileBrowser.Attempt("a".repeat(43), Long.MAX_VALUE);
        var other = new MobileBrowser.Attempt("b".repeat(43), Long.MAX_VALUE);
        MobileBrowser.restore(request.getSession(), List.of(first, other));
        request.setParameter("mobileRequest", first.id());
        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/oauth2/consent?request=" + first.id());
            assertThat(MobileBrowser.pending(request.getSession(false))).containsExactly(first, other);
        }
    }

    @Test
    void shouldWriteJsonForOAuthConsentAfterSuccessfulMfa() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        request.setParameter("ajaxResponse", "true");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isNull();
            assertThat(response.getRedirectedUrl()).isNull();
            assertThat(response.getContentType()).startsWith("application/json");
            assertThat(new ObjectMapper().readTree(response.getContentAsString()).get("success").asBoolean()).isTrue();
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
        }
    }

    @Test
    @DisplayName("should refuse an MFA code posted to the CSRF-exempt login route")
    void shouldRejectMfaCode_whenPostedToLoginRoute() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        String token = currentPendingMfaToken();
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        request.setRequestURI("/carlos/login");

        try (MockedConstruction<TotpGenerator> totp =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("123456");
                     })) {
            Login2Action action = newAction(null, null, null);
            form.put("code", "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.errorUnableToProcess");
            assertThat(totp.constructed()).isEmpty();
            assertThat(request.getSession(false).getAttribute("user")).isNull();
            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNotNull();
            logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "mfa_code_wrong_route", request.getRemoteAddr()));
        }
    }

    /** A synthetic expired account with a stored BCrypt-length hash and no PIN requirement. */
    private Security expiredAccount() {
        Security account = new Security();
        account.setProviderNo("999998");
        account.setUserName(USERNAME);
        account.setPassword("$2a$10$" + "e".repeat(53));
        account.setBExpireset(1);
        account.setDateExpiredate(new Date(0));
        account.setBLocallockset(0);
        account.setBRemotelockset(0);
        return account;
    }

    /**
     * Submits the ordinary /login form for {@link #USERNAME}. Only the lockout list is mocked: its
     * {@code auth} runs the real {@link LoginCheckLoginBean} against the registered DAOs, so the
     * answer is the one a browser (redirect) or an AJAX login form (JSON) actually receives.
     */
    private String submitLogin(Security account, String password, boolean ajax) throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        if (ajax) {
            request.setParameter("ajaxResponse", "true");
        }
        SecUserRoleDao roles = mock(SecUserRoleDao.class);
        when(roles.getUserRoles("999998")).thenReturn(Collections.emptyList());
        registerMock(SecUserRoleDao.class, roles);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(account));
        try (MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> when(mock.auth(anyString(), anyString(), any(), anyString()))
                        .thenAnswer(call -> {
                            LoginCheckLoginBean bean = new LoginCheckLoginBean();
                            bean.ini(call.getArgument(0), call.getArgument(1), call.getArgument(2),
                                    call.getArgument(3));
                            return bean.authenticate();
                        }))) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            // Either way the attempt counts towards the lockout, as every refused login does.
            verify(login.constructed().getFirst()).updateLoginList(request.getRemoteAddr(), USERNAME);
            return result;
        }
    }

    @Test
    @DisplayName("should send a browser the ordinary failed-login page for an expired account's wrong password")
    void shouldRedirectToInvalidCredentials_whenExpiredAccountGetsWrongPassword() throws Exception {
        String result = submitLogin(expiredAccount(), WRONG_OLD_PASSWORD, false);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/index?login=failed");
        assertThat(decodedRedirect()).doesNotContain(LoginMessages.message(request, "login.errorAccountExpired"));
        assertThat(decodedRedirect()).doesNotContain("login.errorAccountExpired");
        // The credential check wrote this attempt's row itself; the action must not add a second one.
        logActionMock.verify(() -> LogAction.addLogSynchronous("", "failed", LogConst.CON_LOGIN, USERNAME,
                request.getRemoteAddr()));
        logActionMock.verifyNoMoreInteractions();
    }

    @Test
    @DisplayName("should answer an AJAX login with invalid credentials for an expired account's wrong password")
    void shouldAnswerInvalidCredentialsJson_whenExpiredAccountGetsWrongPassword() throws Exception {
        String result = submitLogin(expiredAccount(), WRONG_OLD_PASSWORD, true);

        assertThat(result).isNull();
        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText())
                .isEqualTo(LoginMessages.message(request, "login.errorInvalidCredentials"));
    }

    @Test
    @DisplayName("should tell a browser the account has expired only for its right password")
    void shouldRedirectWithExpiredMessage_whenExpiredAccountGetsRightPassword() throws Exception {
        Security account = expiredAccount();
        // An expired account's password is verified only: the check that re-hashes is not used.
        when(securityManager.matchesPassword(VALID_PASSWORD, account.getPassword())).thenReturn(true);

        String result = submitLogin(account, VALID_PASSWORD, false);

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        assertThat(decodedRedirect()).contains("errorCode=login.errorAccountExpired");
        verify(securityManager, never()).validatePassword(any(), same(account));
        verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
    }

    @Test
    @DisplayName("should tell an AJAX login the account has expired only for its right password")
    void shouldAnswerExpiredJson_whenExpiredAccountGetsRightPassword() throws Exception {
        Security account = expiredAccount();
        when(securityManager.matchesPassword(VALID_PASSWORD, account.getPassword())).thenReturn(true);

        String result = submitLogin(account, VALID_PASSWORD, true);

        assertThat(result).isNull();
        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(json.get("success").asBoolean()).isFalse();
        assertThat(json.get("error").asText()).isEqualTo(LoginMessages.message(request, "login.errorAccountExpired"));
    }

    @Test
    @DisplayName("should refuse a password login posted to the MFA route")
    void shouldRejectPasswordLogin_whenPostedToMfaRoute() throws Exception {
        request.setRequestURI("/carlos/mfa/loginMfa");
        request.removeParameter("forcedpasswordchange");
        try (MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class)) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.errorUnableToProcess");
            assertThat(login.constructed()).hasSize(1);
            verifyNoInteractions(login.constructed().getFirst());
            verify(securityDao, never()).findByUserName(anyString());
            logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "mfa_route_without_code", request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should treat an empty MFA code as no code and refuse a password login on the MFA route")
    void shouldRejectPasswordLogin_whenMfaRouteCodeIsEmpty() throws Exception {
        request.setRequestURI("/carlos/mfa/loginMfa");
        request.removeParameter("forcedpasswordchange");
        try (MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class)) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "2026");
            form.put("code", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(login.constructed()).hasSize(1);
            verifyNoInteractions(login.constructed().getFirst());
            verify(securityDao, never()).findByUserName(anyString());
            logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "mfa_route_without_code", request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should audit the sign-in once when no facility exists at all")
    void shouldWriteOneLogInRow_whenNoFacilityExists() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            action.execute(request, response, Forms.of(LoginForm.class, form));

            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.LOGIN), eq(LogConst.CON_LOGIN),
                    anyString(), anyString()), org.mockito.Mockito.times(1));
            logActionMock.verify(() -> LogAction.addLog("999998", "log in", "login", "",
                    request.getRemoteAddr()));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"doctor", "admin"})
    @DisplayName("should retain one sign-in audit row when the landing redirect fails")
    void shouldRetainOneSignInAudit_whenLandingRedirectFails(String role) throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security, new String[]{"999998", "Test", "Provider", "", role, "0"});
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        response = spy(response);
        doThrow(new java.io.IOException("FAKE landing redirect failure")).when(response).sendRedirect(anyString());

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, Forms.of(LoginForm.class, form)))
                    .isInstanceOf(java.io.IOException.class).hasMessage("FAKE landing redirect failure");
            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq("log in"), eq("login"),
                    anyString(), anyString()), org.mockito.Mockito.times(1));
            assertPendingMfaCleared();
        }
    }

    @Test
    @DisplayName("should still write the fallback sign-in audit row when completing the sign-in fails")
    void shouldAuditTheAcceptedSignIn_whenCompletingItFails() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(providerPreferenceDao.find("999998")).thenThrow(new IllegalStateException("FAKE preference lookup failure"));
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, Forms.of(LoginForm.class, form)))
                    .isInstanceOf(IllegalStateException.class).hasMessage("FAKE preference lookup failure");
            logActionMock.verify(() -> LogAction.addLog("999998", "log in", "login", "",
                    request.getRemoteAddr()), org.mockito.Mockito.times(1));
        }
    }

    @Test
    @DisplayName("should report the original failure when the audit of the accepted sign-in fails too")
    void shouldKeepTheOriginalFailure_whenAuditingTheAcceptedSignInAlsoFails() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(providerPreferenceDao.find("999998")).thenThrow(new IllegalStateException("FAKE preference lookup failure"));
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        IllegalStateException auditFailure = new IllegalStateException("FAKE audit failure");
        logActionMock.when(() -> LogAction.addLog("999998", "log in", "login", "", request.getRemoteAddr()))
                .thenThrow(auditFailure);

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            // The caller must see why the sign-in failed, not why its audit row could not be written.
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> action.execute(request, response, Forms.of(LoginForm.class, form)))
                    .isInstanceOf(IllegalStateException.class).hasMessage("FAKE preference lookup failure")
                    .satisfies(failure -> assertThat(failure.getSuppressed()).containsExactly(auditFailure));
        }
    }

    @Test
    @DisplayName("should start BC alert timer when billing region is BC")
    void shouldStartBcAlertTimer_whenBillingRegionIsBc() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().setProperty("ALERT_POLL_FREQUENCY", "120000");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "A,B");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                alertTimerMock.when(() -> AlertTimer.getInstance(any(String[].class), eq(120000L)))
                        .thenReturn(mock(AlertTimer.class));
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                alertTimerMock.verify(() -> AlertTimer.getInstance(any(String[].class), eq(120000L)));
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should skip BC alert timer when polling frequency is invalid")
    void shouldSkipBcAlertTimer_whenPollingFrequencyIsInvalid() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().setProperty("ALERT_POLL_FREQUENCY", "not-a-number");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "A,B");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 LogCapture capture = LogCapture.forLogger(Login2Action.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
                alertTimerMock.verifyNoInteractions();
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("ALERT_POLL_FREQUENCY is invalid")
                            .contains("not-a-number");
                });
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should skip BC alert timer quietly when polling frequency is blank")
    void shouldSkipBcAlertTimerQuietly_whenPollingFrequencyIsBlank() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().setProperty("ALERT_POLL_FREQUENCY", "   ");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "A,B");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 LogCapture capture = LogCapture.forLogger(Login2Action.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
                alertTimerMock.verifyNoInteractions();
                assertThat(capture.events()).allSatisfy(event ->
                        assertThat(event.getLevel()).isNotEqualTo(Level.WARN));
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should skip BC alert timer quietly when polling frequency is missing")
    void shouldSkipBcAlertTimerQuietly_whenPollingFrequencyIsMissing() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().remove("ALERT_POLL_FREQUENCY");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "A,B");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 LogCapture capture = LogCapture.forLogger(Login2Action.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
                alertTimerMock.verifyNoInteractions();
                assertThat(capture.events()).allSatisfy(event ->
                        assertThat(event.getLevel()).isNotEqualTo(Level.WARN));
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should skip BC alert timer when alert codes are missing")
    void shouldSkipBcAlertTimer_whenAlertCodesAreMissing() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().setProperty("ALERT_POLL_FREQUENCY", "120000");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 LogCapture capture = LogCapture.forLogger(Login2Action.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
                alertTimerMock.verifyNoInteractions();
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("CDM_ALERTS is not configured");
                });
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should skip BC alert timer when startup fails")
    void shouldSkipBcAlertTimer_whenStartupFails() throws Exception {
        String originalBillRegion = CarlosProperties.getInstance().getProperty("billregion");
        String originalAlertFrequency = CarlosProperties.getInstance().getProperty("ALERT_POLL_FREQUENCY");
        String originalAlerts = CarlosProperties.getInstance().getProperty("CDM_ALERTS");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("billregion", "BC");
            CarlosProperties.getInstance().setProperty("ALERT_POLL_FREQUENCY", "120000");
            CarlosProperties.getInstance().setProperty("CDM_ALERTS", "A,B");
            try (MockedStatic<AlertTimer> alertTimerMock = mockStatic(AlertTimer.class);
                 LogCapture capture = LogCapture.forLogger(Login2Action.class);
                 MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                alertTimerMock.when(() -> AlertTimer.getInstance(any(String[].class), eq(120000L)))
                        .thenThrow(new RuntimeException("timer failed"));
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo(PageSupport.NONE);
                assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
                assertThat(capture.events()).anySatisfy(event -> {
                    assertThat(event.getLevel()).isEqualTo(Level.WARN);
                    assertThat(event.getMessage().getFormattedMessage())
                            .contains("AlertTimer startup failed");
                });
            }
        } finally {
            restoreProperty("billregion", originalBillRegion);
            restoreProperty("ALERT_POLL_FREQUENCY", originalAlertFrequency);
            restoreProperty("CDM_ALERTS", originalAlerts);
        }
    }

    @Test
    @DisplayName("should use the supported landing page after MFA for a retained patient intake role")
    void shouldUseSupportedLandingPage_afterMfaForRetainedPatientIntakeRole() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security, new String[]{"999998", "Test", "Provider", "", "Patient Intake", "0"});
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertPendingMfaCleared();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("should use the supported landing page for a retained patient intake role after login or password reset")
    void shouldUseSupportedLandingPage_forRetainedPatientIntakeRole(boolean reset) throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(reset);
        request.setRequestURI(reset ? "/carlos/forcepasswordresetSubmit" : "/carlos/login");
        request.setParameter("forcedpasswordchange", Boolean.toString(reset));
        String password = VALID_PASSWORD;
        String token = null;
        if (reset) {
            token = cacheCredentials();
            when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
            when(securityManager.encodePassword(password)).thenReturn("encoded-new-password");
            stubSavedPasswordReset(security);
        }
        stubSuccessfulProviderLogin();
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        String[] retainedRole = {"999998", "Test", "Provider", "", "Patient Intake", "0"};
        try (MockedStatic<MfaManager> mfa = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class,
                     (mock, context) -> {
                         when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr())).thenReturn(retainedRole);
                         when(mock.getSecurity()).thenReturn(security);
                         when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                     })) {
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(false);
            Login2Action action = newAction(reset ? OLD_PASSWORD : null,
                    reset ? password : null, reset ? password : null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(login.constructed()).hasSize(1);
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
            if (reset) {
                assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
                verify(accountAccessRevocationService).resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password"));
                assertThat(security.isForcePasswordReset()).isFalse();
            } else {
                verify(securityDao, never()).saveEntity(org.mockito.ArgumentMatchers.any());
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"2026,false", "20261,false", "202612,false", "2026,true", "20261,true", "202612,true"})
    @DisplayName("should pass a four to six digit PIN on to the credential check at login and after a forced reset")
    void shouldPassPinToCredentialCheck_whenPinHasFourToSixDigits(String pin, boolean reset) throws Exception {
        // #6993: the administration screens accept a PIN of up to six digits and OSCAR 19 accounts
        // arrive with them, but login blanked every PIN that was not exactly four digits long.
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(reset);
        request.setRequestURI(reset ? "/carlos/forcepasswordresetSubmit" : "/carlos/login");
        request.setParameter("forcedpasswordchange", Boolean.toString(reset));
        String password = VALID_PASSWORD;
        if (reset) {
            // The forced-reset path re-authenticates with the PIN the first login cached.
            cacheCredentials(pin);
            when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
            when(securityManager.encodePassword(password)).thenReturn("encoded-new-password");
            stubSavedPasswordReset(security);
        }
        stubSuccessfulProviderLogin();
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        try (MockedStatic<MfaManager> mfa = mockStatic(MfaManager.class);
             MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class,
                     (mock, context) -> {
                         when(mock.auth(USERNAME, password, pin, request.getRemoteAddr())).thenReturn(STR_AUTH);
                         when(mock.getSecurity()).thenReturn(security);
                         when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                     })) {
            mfa.when(MfaManager::isOscarMfaEnabled).thenReturn(false);
            Login2Action action = newAction(reset ? OLD_PASSWORD : null,
                    reset ? password : null, reset ? password : null);
            form.put("username", USERNAME);
            form.put("password", password);
            if (!reset) {
                form.put("pin", pin);
            }

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);

            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(login.constructed()).hasSize(1);
            verify(login.constructed().getFirst()).auth(USERNAME, password, pin, request.getRemoteAddr());
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2026", "20261", "202612", "0000", "000000"})
    @DisplayName("should keep a PIN of four to six digits")
    void shouldKeepPin_whenItHasFourToSixDigits(String pin) {
        assertThat(Login2Action.loginPinOrBlank(pin)).isEqualTo(pin);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "202", "2026123", "20a6", " 2026", "2026 ", "20 26", "-2026", "２０２６", "2026\n"})
    @DisplayName("should blank a PIN that is not four to six digits")
    void shouldBlankPin_whenItIsNotFourToSixDigits(String pin) {
        // Seven digits stays refused: no administration screen can store one. The full-width
        // digits pin the rule to ASCII digits, which is all the stored PIN can be compared with.
        assertThat(Login2Action.loginPinOrBlank(pin)).isEmpty();
    }

    @Test
    @DisplayName("should pass a blank PIN on to the credential check when the submitted PIN has seven digits")
    void shouldPassBlankPinToCredentialCheck_whenSubmittedPinHasSevenDigits() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));

        try (MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> when(mock.isBlock(request.getRemoteAddr(), USERNAME)).thenReturn(false))) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026123");

            action.execute(request, response, Forms.of(LoginForm.class, form));

            // The credential check never accepts a blank PIN, so the login fails as a wrong PIN does.
            verify(login.constructed().getFirst()).auth(USERNAME, password, "", request.getRemoteAddr());
            verify(login.constructed().getFirst(), never())
                    .auth(anyString(), anyString(), eq("2026123"), anyString());
            assertThat(request.getSession().getAttribute("user")).isNull();
        }
    }

    private static MockedStatic<CarlosProperties> simulateFuturePrograms() {
        CarlosProperties properties = org.mockito.Mockito.spy(CarlosProperties.getInstance());
        org.mockito.Mockito.doReturn(true).when(properties).isProgramsEnabled();
        MockedStatic<CarlosProperties> config = mockStatic(CarlosProperties.class, org.mockito.Mockito.CALLS_REAL_METHODS);
        config.when(CarlosProperties::getInstance).thenReturn(properties);
        return config;
    }

    @Test
    @DisplayName("should leave the OAuth request untouched during ordinary login with Programs off")
    void shouldLeaveOauthTokenUnbound_whenProgramsAreDisabled() throws Exception {
        String originalUseProgramLocation = CarlosProperties.getInstance().getProperty("useProgramLocation");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        request.setParameter("oauth_token", "oauth-123");
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("useProgramLocation", "true");
            try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo("none");
                verifyNoInteractions(serviceRequestTokenDao);
            }
        } finally {
            restoreProperty("useProgramLocation", originalUseProgramLocation);
        }
    }

    @Test
    @DisplayName("should reject malformed oauth token without lookup")
    void shouldRejectMalformedOauthToken_withoutLookup() throws Exception {
        String originalUseProgramLocation = CarlosProperties.getInstance().getProperty("useProgramLocation");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        request.setParameter("oauth_token", "bad token <script>");
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("useProgramLocation", "true");
            try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isEqualTo("provider");
                verify(serviceRequestTokenDao, never()).findByTokenId(anyString());
                verify(serviceRequestTokenDao, never()).merge(any());
                logActionMock.verify(() -> LogAction.addLog("999998", "log in", "login",
                        "invalid_oauth_token", request.getRemoteAddr()));
            }
        } finally {
            restoreProperty("useProgramLocation", originalUseProgramLocation);
        }
    }

    @Test
    @DisplayName("should write AJAX JSON when login completes with ajax response")
    void shouldWriteAjaxJson_whenLoginCompletesWithAjaxResponse() throws Exception {
        String originalUseProgramLocation = CarlosProperties.getInstance().getProperty("useProgramLocation");
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        request.setParameter("ajaxResponse", "true");
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try {
            CarlosProperties.getInstance().setProperty("useProgramLocation", "true");
            try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
                Login2Action action = newAction(null, null, null);
                submitMfaCode(action, form, "123456");

                String result = action.execute(request, response, Forms.of(LoginForm.class, form));

                assertThat(result).isNull();
                assertThat(response.getContentType()).isEqualTo("application/json");
                assertThat(response.getContentAsString())
                        .contains("\"success\":true")
                        .contains("\"providerNo\":\"999998\"");
            }
        } finally {
            restoreProperty("useProgramLocation", originalUseProgramLocation);
        }
    }

    @Test
    @DisplayName("should rotate existing session and preserve only OAuth consent nonce")
    void shouldRotateExistingSession_andPreserveOnlyOauthConsentNonce() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        MockHttpSession pendingSession = (MockHttpSession) request.getSession();
        pendingSession.setAttribute("oauthState", "keep-me");
        pendingSession.setAttribute("oauth.authorize.nonce.oauth-123", "nonce-123");
        request.setParameter("invalidate_session", "false");
        stagePendingMfa(security);
        stubSuccessfulProviderLogin();
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");

        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(pendingSession.isInvalid()).isTrue();
            assertThat(request.getSession(false)).isNotSameAs(pendingSession);
            assertThat(request.getSession(false).getAttribute("oauthState")).isNull();
            assertThat(request.getSession(false).getAttribute("oauth.authorize.nonce.oauth-123"))
                    .isEqualTo("nonce-123");
            assertThat(request.getSession(false).getAttribute("user")).isEqualTo("999998");
            assertPendingMfaCleared();
        }
    }

    @Test
    @DisplayName("should clear pending MFA session when registration save fails")
    void shouldClearPendingMfaSession_whenMfaRegistrationSaveFails() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security, STR_AUTH, "JBSWY3DPEHPK3PXP");
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");
        form.put("mfaRegistrationFlow", true);
        doThrow(new IllegalStateException("save failed"))
                .when(mfaManager).saveMfaSecret(any(), any(), anyString());

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("123456");
                     })) {
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertPendingMfaCleared();
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_failed",
                    "mfa_registration_persist", request.getRemoteAddr()));
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "mfa_success", "mfa",
                    request.getRemoteAddr()), never());
        }
    }

    @Test
    @DisplayName("should save registration secret and complete login when MFA registration code is valid")
    void shouldSaveRegistrationSecretAndCompleteLogin_whenMfaRegistrationCodeIsValid() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security, STR_AUTH, "JBSWY3DPEHPK3PXP");
        String token = currentPendingMfaToken();
        stubSuccessfulProviderLogin();
        Login2Action action = newAction(null, null, null);
        submitMfaCode(action, form, "123456");
        form.put("mfaRegistrationFlow", true);

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("123456");
                     })) {
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            verify(mfaManager).saveMfaSecret(any(), eq(security), eq("JBSWY3DPEHPK3PXP"));
            assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNull();
            assertPendingMfaCleared();
        }
    }

    @Test
    @DisplayName("should fail safely when provider record is missing after MFA")
    void shouldFailSafely_whenProviderRecordIsMissingAfterMfa() throws Exception {
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stagePendingMfa(security);
        MockHttpSession pendingSession = (MockHttpSession) request.getSession(false);
        when(mfaManager.getMfaSecret(security)).thenReturn("JBSWY3DPEHPK3PXP");
        when(providerManager.getProvider("999998")).thenReturn(null);
        when(providerPreferenceDao.find("999998")).thenReturn(new ProviderPreference());

        try (MockedConstruction<TotpGenerator> ignored =
                     mockConstruction(TotpGenerator.class, (mock, context) -> {
                         when(mock.getAlgorithm()).thenReturn("HmacSHA1");
                         when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
                         when(mock.generateOneTimePasswordString(any(), any())).thenReturn("123456");
                     })) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isNotNull();
            assertThat(pendingSession.isInvalid()).isTrue();
            // The accepted credentials stay on the audit trail, once, although no session results.
            logActionMock.verify(() -> LogAction.addLog(eq("999998"), eq(LogConst.LOGIN), eq(LogConst.CON_LOGIN),
                    anyString(), anyString()), org.mockito.Mockito.times(1));
        }
    }

    @Test
    @DisplayName("should stage forced reset when mandatory reset property is missing")
    void shouldStageForcedReset_whenMandatoryResetPropertyIsMissing() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().remove("mandatory_password_reset");
        when(securityManager.encodePassword(password)).thenReturn(ENCODED_OLD_PASSWORD);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR))
                    .isInstanceOf(String.class);
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should stage forced reset when mandatory reset property uses numeric true")
    void shouldStageForcedReset_whenMandatoryResetPropertyUsesNumericTrue() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().setProperty("mandatory_password_reset", "1");
        when(securityManager.encodePassword(password)).thenReturn(ENCODED_OLD_PASSWORD);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR))
                    .isInstanceOf(String.class);
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should stage forced reset when mandatory reset property is unrecognized")
    void shouldStageForcedReset_whenMandatoryResetPropertyIsUnrecognized() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().setProperty("mandatory_password_reset", "ture");
        when(securityManager.encodePassword(password)).thenReturn(ENCODED_OLD_PASSWORD);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);

        try (LogCapture capture = LogCapture.forLogger(NativeLocalAuthBridge.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).isEqualTo("/carlos/forcepasswordreset");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR))
                    .isInstanceOf(String.class);
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("Unrecognized mandatory_password_reset value");
            });
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should skip forced reset when mandatory reset property is disabled")
    void shouldSkipForcedReset_whenMandatoryResetPropertyIsDisabled() throws Exception {
        String originalMandatoryReset = CarlosProperties.getInstance().getProperty("mandatory_password_reset");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        CarlosProperties.getInstance().setProperty("mandatory_password_reset", "false");
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);
        stubSuccessfulProviderLogin();

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(STR_AUTH);
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        } finally {
            if (originalMandatoryReset == null) {
                CarlosProperties.getInstance().remove("mandatory_password_reset");
            } else {
                CarlosProperties.getInstance().setProperty("mandatory_password_reset", originalMandatoryReset);
            }
        }
    }

    @Test
    @DisplayName("should discard invalid next page when staging forced reset credentials")
    void shouldDiscardInvalidNextPage_whenStagingForcedResetCredentials() throws Exception {
        String password = VALID_PASSWORD;
        when(securityManager.encodePassword(password)).thenReturn(ENCODED_OLD_PASSWORD);
        Login2Action action = newAction(null, null, null);

        ReflectionTestUtils.invokeMethod(action, "setUserInfoToSession", request, USERNAME, password, "2026",
                "https://example.invalid/unsafe-redirect", forcedResetSecurity());

        String token = (String) request.getSession(false)
                .getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR);
        assertThat(LoginCredentialCache.getInstance().peek(token).getNextPage()).isNull();
        LoginCredentialCache.getInstance().invalidate(token);
    }

    @Test
    @DisplayName("should invalidate previous credential token when staging forced reset credentials")
    void shouldInvalidatePreviousCredentialToken_whenStagingForcedResetCredentials() {
        MockHttpSession originalSession = (MockHttpSession) request.getSession(false);
        String oldToken = LoginCredentialCache.getInstance().store(
                new LoginCredentialCache.LoginCredentials(USERNAME, "old-hash", "2026", null));
        request.getSession().setAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR, oldToken);
        when(securityManager.encodePassword(VALID_PASSWORD)).thenReturn(ENCODED_OLD_PASSWORD);
        Login2Action action = newAction(null, null, null);

        ReflectionTestUtils.invokeMethod(action, "setUserInfoToSession", request, USERNAME,
                VALID_PASSWORD, "2026", "/provider/providercontrol.jsp", forcedResetSecurity());

        String newToken = (String) request.getSession(false)
                .getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR);
        assertThat(originalSession.isInvalid()).isTrue();
        assertThat(request.getSession(false)).isNotSameAs(originalSession);
        assertThat(request.getSession(false).getMaxInactiveInterval()).isEqualTo(300);
        assertThat(newToken).isNotEqualTo(oldToken);
        assertThat(LoginCredentialCache.getInstance().peek(oldToken)).isNull();
        assertThat(LoginCredentialCache.getInstance().peek(newToken)).isNotNull();
        LoginCredentialCache.getInstance().invalidate(newToken);
    }

    @Test
    @DisplayName("should return generic fallback when message key is missing everywhere")
    void shouldReturnGenericFallback_whenMessageKeyIsMissingEverywhere() {
        try (LogCapture capture = LogCapture.forLogger(LoginMessages.class)) {
            assertThat(LoginMessages.message(request, "login.missing.test.key"))
                    .isEqualTo("Unable to process your request. Please try again.");
            assertThat(capture.events()).filteredOn(event -> event.getLevel().equals(Level.WARN))
                    .extracting(event -> event.getMessage().getFormattedMessage())
                    .contains("Missing localized message: bundle=oscarResources locale=en key=login.missing.test.key");
            assertThat(capture.events()).filteredOn(event -> event.getLevel().equals(Level.ERROR))
                    .extracting(event -> event.getMessage().getFormattedMessage())
                    .contains("Missing default message: bundle=oscarResources locale=en key=login.missing.test.key");
        }
    }

    @Test
    @DisplayName("should write localized invalid credentials JSON when AJAX login fails")
    void shouldWriteLocalizedInvalidCredentialsJson_whenAjaxLoginFails() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        request.setParameter("ajaxResponse", "true");
        String password = VALID_PASSWORD;

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.isBlock(request.getRemoteAddr(), USERNAME)).thenReturn(false);
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"failed"});
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isNull();
            assertThat(response.getContentType()).isEqualTo("application/json");
            assertThat(response.getContentAsString())
                    .contains("\"success\":false")
                    .contains("\"error\":\"Invalid credentials.\"");
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should count and audit a failed login when the authentication provider throws")
    void shouldCountAndAuditFailedLogin_whenAuthenticationProviderThrows() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        String password = VALID_PASSWORD;

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.isBlock(request.getRemoteAddr(), USERNAME)).thenReturn(false);
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr()))
                            .thenThrow(new RuntimeException("auth backend down"));
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            verify(mockedLoginChecks.constructed().get(0)).updateLoginList(request.getRemoteAddr(), USERNAME);
            // The same columns as every other failed sign-in, with a reason that is not a wrong password.
            logActionMock.verify(() -> LogAction.addLog("", "failed", LogConst.CON_LOGIN, USERNAME,
                    request.getRemoteAddr(), null, "auth_provider_error"));
            logActionMock.verifyNoMoreInteractions();
        }
    }


    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    @DisplayName("should ask a sign-in refused while others are checked to try again, and tell a locked one it is locked")
    void shouldReportBusyOrLocked_whenTheAttemptSlotIsRefused(boolean busy) throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.isBlockAndReserve(anyString(), anyString())).thenReturn(true);
                    when(mock.wasRefusedAsBusy()).thenReturn(busy);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            String shown = busy ? "errorCode=login.errorSignInBusy" : "errorCode=login.errorAccountLocked";
            String notShown = busy ? "errorCode=login.errorAccountLocked" : "errorCode=login.errorSignInBusy";
            assertThat(decodedRedirect()).contains(shown).doesNotContain(notShown);
            LoginCheckLogin check = mockedLoginChecks.constructed().get(0);
            verify(check, never()).auth(anyString(), anyString(), anyString(), anyString());
            verify(check, never()).updateLoginList(anyString(), anyString());
        }
    }

    @Test
    @DisplayName("should allow empty next page on login route")
    void shouldAllowEmptyNextPage_onLoginRoute() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        request.addParameter("nextPage", "");
        String password = VALID_PASSWORD;
        Security security = forcedResetSecurity();
        security.setForcePasswordReset(Boolean.FALSE);
        stubSuccessfulProviderLogin();
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.isBlock(request.getRemoteAddr(), USERNAME)).thenReturn(false);
                    when(mock.auth(USERNAME, password, "2026", request.getRemoteAddr())).thenReturn(STR_AUTH);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", password);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
        }
    }

    @Test
    @DisplayName("should persist valid forced reset password when MFA code parameter is also present")
    void shouldPersistValidForcedResetPassword_whenMfaCodeParameterAlsoPresent() throws Exception {
        String token = cacheCredentials();
        String newPassword = VALID_PASSWORD;
        String encodedNewPassword = "encoded-new-password";
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.encodePassword(newPassword)).thenReturn(encodedNewPassword);
        stubSavedPasswordReset(security);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(providerPreferenceDao.find("999998")).thenReturn(new ProviderPreference());
        LoginCredentialCache credentialCacheSpy = spy(LoginCredentialCache.getInstance());

        try (MockedStatic<LoginCredentialCache> credentialCacheMock = mockStatic(LoginCredentialCache.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, newPassword, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            credentialCacheMock.when(LoginCredentialCache::getInstance).thenReturn(credentialCacheSpy);
            Login2Action action = newAction(OLD_PASSWORD, newPassword, newPassword);
            form.put("code", "123456");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/provider/providercontrol");
            assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
            assertThat(request.getSession(false).getAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR)).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            InOrder inOrder = inOrder(credentialCacheSpy, accountAccessRevocationService);
            inOrder.verify(credentialCacheSpy).peek(token);
            inOrder.verify(credentialCacheSpy).consume(token);
            inOrder.verify(accountAccessRevocationService).resetPasswordAndRevoke(eq(12345), anyString(), eq(encodedNewPassword));
        }

        assertThat(security.getPassword()).isEqualTo(encodedNewPassword);
        assertThat(security.isForcePasswordReset()).isFalse();
        assertThat(security.getPasswordUpdateDate()).isNotNull();
    }

    @Test
    @DisplayName("should end login when forced reset cleanup has session state failure")
    void shouldEndLogin_whenForcedResetCleanupHasSessionStateFailure() throws Exception {
        MockHttpSession cleanupFailingSession = new RemoveAttributeFailingSession();
        request.setSession(cleanupFailingSession);
        String token = cacheCredentials();
        String newPassword = VALID_PASSWORD;
        String encodedNewPassword = "encoded-new-password";
        Security security = forcedResetSecurity();
        Provider provider = activeProvider();

        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.encodePassword(newPassword)).thenReturn(encodedNewPassword);
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.singletonList(security));
        stubSavedPasswordReset(security);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(providerPreferenceDao.find("999998")).thenReturn(new ProviderPreference());

        try (LogCapture capture = LogCapture.forLogger(Login2Action.class);
             MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, context) -> {
                    when(mock.auth(USERNAME, newPassword, "2026", request.getRemoteAddr()))
                            .thenReturn(new String[]{"999998", "Test", "Provider", "", "doctor", "0"});
                    when(mock.getSecurity()).thenReturn(security);
                    when(mock.isBlock(anyString(), anyString())).thenReturn(false);
                })) {
            Login2Action action = newAction(OLD_PASSWORD, newPassword, newPassword);

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.passwordUpdatedLoginAgain");
            assertThat(cleanupFailingSession.isInvalid()).isTrue();
            assertThat(LoginCredentialCache.getInstance().peek(token)).isNull();
            assertThat(request.getSession(false)).isNull();
            assertThat(mockedLoginChecks.constructed()).hasSize(1);
            verify(mockedLoginChecks.constructed().get(0), never())
                    .auth(anyString(), anyString(), anyString(), anyString());
            assertThat(capture.events()).anySatisfy(event -> {
                assertThat(event.getLevel()).isEqualTo(Level.WARN);
                assertThat(event.getMessage().getFormattedMessage())
                        .contains("session cleanup failed with java.lang.IllegalStateException")
                        .contains("ending current login flow");
            });
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_completed",
                    USERNAME, request.getRemoteAddr(), null, "cleanup_failure_relogin"));
        }
    }

    @Test
    @DisplayName("should count password character groups using configured character sets")
    void shouldCountPasswordCharacterGroups_withConfiguredCharacterSets() {
        assertThat(Login2Action.countPasswordGroups("lowercase", "abcdefghijklmnopqrstuvwxyz",
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ", "0123456789", "!@#")).isOne();
        assertThat(Login2Action.countPasswordGroups("Lower123", "abcdefghijklmnopqrstuvwxyz",
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ", "0123456789", "!@#")).isEqualTo(3);
        assertThat(Login2Action.countPasswordGroups("Lower123!", "abcdefghijklmnopqrstuvwxyz",
                "ABCDEFGHIJKLMNOPQRSTUVWXYZ", "0123456789", "!@#")).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"Test Provider", "O'Brien \"quoted\"", "日本語 😀", "Back\\slash",
            "</script><img src=x onerror=alert(1)>"})
    @DisplayName("should preserve provider display names through the AJAX JSON response")
    void shouldPreserveProviderName_throughAjaxJsonRoundTrip(String firstName) throws Exception {
        Provider provider = activeProvider();
        provider.setFirstName(firstName);
        // Production's ResponseDefaultsFilter establishes UTF-8 before the action writes.
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        Login2Action action = newAction(null, null, null);

        String result = ReflectionTestUtils.invokeMethod(action, "buildPostAuthenticationResponse",
                response, provider, true, "3rdpartyLogin");

        var json = new ObjectMapper().readTree(response.getContentAsByteArray());
        assertThat(result).isNull();
        assertThat(response.getContentType()).startsWith("application/json");
        assertThat(json.get("success").booleanValue()).isTrue();
        assertThat(json.get("providerNo").textValue()).isEqualTo("999998");
        assertThat(json.get("providerName").textValue()).isEqualTo("Provider, " + firstName);
    }

    @Test
    @DisplayName("should preserve staged OAuth consent nonces across MFA challenge session rotation")
    void shouldPreserveOAuthConsentNonces_whenBeginningPendingMfaChallenge() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        MockHttpSession beforeSession = (MockHttpSession) request.getSession(true);
        String beforeSessionId = beforeSession.getId();
        String stagedNonce = OAuthAuthorizationSessionState.stageNonce(beforeSession, "req-mfa-1");

        Security mfaUser = forcedResetSecurity();
        mfaUser.setForcePasswordReset(Boolean.FALSE);
        mfaUser.setUsingMfa(true);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(mfaUser));
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        when(mfaManager.isMfaRegistrationRequired(mfaUser.getId())).thenReturn(false);

        String originalMfaProp = CarlosProperties.getInstance().getProperty("mfa.enabled");
        CarlosProperties.getInstance().setProperty("mfa.enabled", "true");
        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo("mfaHandler");
            assertThat(beforeSession.isInvalid()).isTrue();
            MockHttpSession afterSession = (MockHttpSession) request.getSession(false);
            assertThat(afterSession).isNotNull();
            assertThat(afterSession.getId()).isNotEqualTo(beforeSessionId);
            assertThat(OAuthAuthorizationSessionState.consumeNonce(
                    afterSession, "req-mfa-1", stagedNonce)).isTrue();
            verify(mockedLogin.constructed().getFirst()).releaseReservedAttempt();
        } finally {
            restoreProperty("mfa.enabled", originalMfaProp);
        }
    }

    @Test
    @DisplayName("should defer password hash upgrade and not mutate DB when provider is inactive")
    void shouldNotUpgradePasswordHash_whenProviderIsInactive() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        Provider inactive = activeProvider();
        inactive.setStatus("0");
        when(providerDao.getProvider("999998")).thenReturn(inactive);

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            verify(securityManager, never()).upgradeSavePasswordHash(any(), any());
            verify(mockedLogin.constructed().getFirst()).releaseReservedAttempt();
            logActionMock.verify(() -> LogAction.addLog("999998", "login", "failed", USERNAME,
                    request.getRemoteAddr(), null, "inactive"));
        }
    }

    @Test
    @DisplayName("should keep a long login name out of the ten-character provider column of the audit log")
    void shouldAuditLoginNameAsContentId_whenFacilityChoiceIsPostedToLogin() throws Exception {
        String longLoginName = "FAKElongloginname0123456789abc";
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        request.addParameter("nextPage", "/provider/providercontrol");
        Login2Action action = newAction(null, null, null);
        form.put("username", longLoginName);
        form.put("password", VALID_PASSWORD);
        form.put("pin", "");

        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).contains("/loginfailed");
        logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN, longLoginName,
                request.getRemoteAddr(), null, "facility_selection_on_login_rejected"));
    }

    @Test
    @DisplayName("should upgrade legacy password hash only after active eligibility checks pass using verified hash")
    void shouldUpgradePasswordHash_afterEligibilityChecksPass() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security user = forcedResetSecurity();
        user.setForcePasswordReset(Boolean.FALSE);
        user.setUsingMfa(false);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(user));
        when(securityManager.upgradeSavePasswordHash(VALID_PASSWORD, user, ENCODED_OLD_PASSWORD)).thenReturn(true);

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                    when(mock.getVerifiedStoredPassword()).thenReturn(ENCODED_OLD_PASSWORD);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            action.execute(request, response, Forms.of(LoginForm.class, form));

            verify(securityManager).upgradeSavePasswordHash(VALID_PASSWORD, user, ENCODED_OLD_PASSWORD);
            verify(mockedLogin.constructed().getFirst()).releaseReservedAttempt();
        }
    }

    @Test
    @DisplayName("should reject primary login without overwriting password when password rotated after auth")
    void shouldRejectPrimaryLogin_whenPasswordRotatedConcurrentlyAfterAuth() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security user = forcedResetSecurity();
        user.setForcePasswordReset(Boolean.FALSE);
        user.setUsingMfa(false);
        user.setPassword("{bcrypt}FAKE-CONCURRENT-ADMIN-HASH");
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(user));

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                    when(mock.getVerifiedStoredPassword()).thenReturn("FAKE-VERIFIED-LEGACY-HASH");
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("loginfailed");
            verify(securityManager, never()).upgradeSavePasswordHash(any(), any(), any());
        }
    }

    @Test
    @DisplayName("should revoke existing sessions and API tokens when forced password reset persists new password")
    void shouldRevokeAccess_whenForcedPasswordResetPersistsNewPassword() throws Exception {
        cacheCredentials();
        Security security = forcedResetSecurity();
        stubSavedPasswordReset(security);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(security));
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.matchesPassword(VALID_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(false);
        when(securityManager.checkPasswordAgainstPrevious(VALID_PASSWORD, "999998")).thenReturn(false);
        when(securityManager.encodePassword(VALID_PASSWORD)).thenReturn("encoded-new-password");
        stubSuccessfulProviderLogin();

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);
            action.execute(request, response, Forms.of(LoginForm.class, form));

            verify(accountAccessRevocationService).resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password"));

        }
    }

    @Test
    @DisplayName("should refuse a forced password reset when revocation prevents its transaction from committing")
    void shouldReportPersistenceFailure_whenRevocationAbortsTheCredentialTransaction() throws Exception {
        cacheCredentials();
        Security security = forcedResetSecurity();
        stubSavedPasswordReset(security);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(security));
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.matchesPassword(VALID_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(false);
        when(securityManager.checkPasswordAgainstPrevious(VALID_PASSWORD, "999998")).thenReturn(false);
        when(securityManager.encodePassword(VALID_PASSWORD)).thenReturn("encoded-new-password");
        when(accountAccessRevocationService.resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password")))
                .thenThrow(new RuntimeException("FAKE-grant-deletion-failure"));
        stubSuccessfulProviderLogin();

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);
            action.execute(request, response, Forms.of(LoginForm.class, form));

            verify(accountAccessRevocationService).resetPasswordAndRevoke(eq(12345), anyString(), eq("encoded-new-password"));
            assertThat(decodedRedirect()).contains("errorCode=login.errorResetPersistence");
        }
    }

    @Test
    @DisplayName("should redirect as account locked when atomic lockout reservation reports blocked")
    void shouldRedirectLocked_whenAtomicReservationBlocks() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.isBlockAndReserve(anyString(), anyString())).thenReturn(true))) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("loginfailed");
            verify(mockedLogin.constructed().getFirst(), never()).auth(any(), any(), any(), any());
        }
    }

    @Test
    @DisplayName("should continue login and log warning when deferred password hash upgrade returns false")
    void shouldLogWarningAndCompleteLogin_whenDeferredPasswordHashUpgradeReturnsFalse() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security user = forcedResetSecurity();
        user.setForcePasswordReset(Boolean.FALSE);
        user.setUsingMfa(false);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(user));
        when(securityManager.upgradeSavePasswordHash(VALID_PASSWORD, user, ENCODED_OLD_PASSWORD)).thenReturn(false);

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                    when(mock.getVerifiedStoredPassword()).thenReturn(ENCODED_OLD_PASSWORD);
                })) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            action.execute(request, response, Forms.of(LoginForm.class, form));

            verify(securityManager).upgradeSavePasswordHash(VALID_PASSWORD, user, ENCODED_OLD_PASSWORD);
            verify(mockedLogin.constructed().getFirst()).releaseReservedAttempt();
        }
    }

    @Test
    @DisplayName("should defer legacy password hash upgrade across MFA challenge and apply conditional UPDATE after valid OTP")
    void shouldApplyDeferredPasswordHashUpgrade_afterValidMfaOtp() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security mfaUser = forcedResetSecurity();
        mfaUser.setForcePasswordReset(Boolean.FALSE);
        mfaUser.setUsingMfa(true);
        mfaUser.setPassword("LEGACY-SHA-HASH");
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(mfaUser));
        when(securityDao.find(Integer.valueOf(12345))).thenReturn(mfaUser);
        when(mfaManager.isMfaRegistrationRequired(12345)).thenReturn(false);
        when(mfaManager.getMfaSecret(mfaUser)).thenReturn("JBSWY3DPEHPK3PXP");
        when(securityManager.encodePassword(VALID_PASSWORD)).thenReturn("{bcrypt}UPGRADED-MFA-HASH");
        when(securityDao.upgradePasswordHashIfUnchanged(
                eq(12345), eq("LEGACY-SHA-HASH"), eq("{bcrypt}UPGRADED-MFA-HASH"), any(Date.class)))
                .thenReturn(1);

        String originalMfaProp = CarlosProperties.getInstance().getProperty("mfa.enabled");
        CarlosProperties.getInstance().setProperty("mfa.enabled", "true");
        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                    when(mock.getVerifiedStoredPassword()).thenReturn("LEGACY-SHA-HASH");
                });
             MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action step1 = newAction(null, null, null);
            Map<String, Object> step1Form = form;
            step1Form.put("username", USERNAME);
            step1Form.put("password", VALID_PASSWORD);
            step1Form.put("pin", "");
            assertThat(step1.execute(request, response, Forms.of(LoginForm.class, step1Form))).isEqualTo("mfaHandler");
            // DB must NOT be mutated before OTP verification succeeds.
            verify(securityDao, never()).upgradePasswordHashIfUnchanged(any(), any(), any(), any());

            Login2Action step2 = newAction(null, null, null);
            Map<String, Object> step2Form = form;
            submitMfaCode(step2, step2Form, "123456");
            step2.execute(request, response, Forms.of(LoginForm.class, step2Form));

            ArgumentCaptor<Date> upgradedAt = ArgumentCaptor.forClass(Date.class);
            verify(securityDao).upgradePasswordHashIfUnchanged(
                    eq(12345), eq("LEGACY-SHA-HASH"), eq("{bcrypt}UPGRADED-MFA-HASH"), upgradedAt.capture());
            assertThat(mfaUser.getPassword()).isEqualTo("{bcrypt}UPGRADED-MFA-HASH");
            // The copy carries every column the upgrade wrote, so a credential version computed
            // from it (the first MFA enrolment) matches the stored row.
            assertThat(upgradedAt.getValue().getTime() % 1000).isZero();
            assertThat(mfaUser.getPasswordUpdateDate()).isEqualTo(upgradedAt.getValue());
            assertThat(mfaUser.getLastUpdateDate()).isEqualTo(upgradedAt.getValue());
        } finally {
            restoreProperty("mfa.enabled", originalMfaProp);
        }
    }

    @Test
    @DisplayName("should abort MFA completion when conditional UPDATE detects concurrent password change")
    void shouldAbortMfaCompletion_whenPostMfaConditionalUpgradeReturnsZero() throws Exception {
        stubSuccessfulProviderLogin();
        Security mfaUser = forcedResetSecurity();
        mfaUser.setForcePasswordReset(Boolean.FALSE);
        mfaUser.setUsingMfa(true);
        mfaUser.setPassword("OLD-LEGACY");
        when(securityDao.find(Integer.valueOf(12345))).thenReturn(mfaUser);
        when(mfaManager.getMfaSecret(mfaUser)).thenReturn("JBSWY3DPEHPK3PXP");
        when(securityDao.upgradePasswordHashIfUnchanged(
                eq(12345), eq("OLD-LEGACY"), eq("{bcrypt}NEW"), any(Date.class)))
                .thenReturn(0);

        String token = PendingMfaChallengeCache.getInstance().store(
                new PendingMfaChallengeCache.PendingMfaChallenge(
                        12345, "999998", STR_AUTH, null, "OLD-LEGACY", "OLD-LEGACY", "{bcrypt}NEW", 0L));
        PendingMfaChallenges.stage(request.getSession(true), "999998", token, 0);
        pendingMfaTokens.add(token);

        try (MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action action = newAction(null, null, null);
            submitMfaCode(action, form, "123456");
            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("loginfailed");
            assertThat(mfaUser.getPassword()).isEqualTo("OLD-LEGACY");
            verify(userSessionManager, never()).registerUserSession(any(), any());
        }
    }

    @Test
    @DisplayName("should reject pending MFA challenge when account expires, deactivates, rebinds, disables MFA, forces reset, or rotates password during challenge")
    void shouldRejectPendingMfaChallenge_whenAccountIneligibleOrPasswordRotated() throws Exception {
        // 1) Provider deactivated during MFA window
        Provider inactive = activeProvider();
        inactive.setStatus("0");
        when(providerDao.getProvider("999998")).thenReturn(inactive);
        Security liveSec = forcedResetSecurity();
        liveSec.setForcePasswordReset(Boolean.FALSE);
        liveSec.setUsingMfa(true);
        when(securityDao.find(Integer.valueOf(12345))).thenReturn(liveSec);

        String t1 = PendingMfaChallengeCache.getInstance().store(
                new PendingMfaChallengeCache.PendingMfaChallenge(
                        12345, "999998", STR_AUTH, "FAKE-REG-SECRET", ENCODED_OLD_PASSWORD, null, null, 0L));
        PendingMfaChallenges.stage(request.getSession(true), "999998", t1, 0);
        pendingMfaTokens.add(t1);
        Login2Action a1 = newAction(null, null, null);
        Map<String, Object> a1Form = form;
        submitMfaCode(a1, a1Form, "123456");
        assertThat(a1.execute(request, response, Forms.of(LoginForm.class, a1Form))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(t1)).isNull();
        verify(mfaManager, never()).saveMfaSecret(any(), any(), any());

        // 2) Provider missing
        response.setCommitted(false);
        response.reset();
        when(providerDao.getProvider("999998")).thenReturn(null);
        String tMissing = stagePendingMfaChallenge(12345, "999998", STR_AUTH, null);
        Login2Action aMissing = newAction(null, null, null);
        Map<String, Object> aMissingForm = form;
        submitMfaCode(aMissing, aMissingForm, "123456");
        assertThat(aMissing.execute(request, response, Forms.of(LoginForm.class, aMissingForm))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(tMissing)).isNull();

        // 3) Forced password reset turned on during MFA window
        response.setCommitted(false);
        response.reset();
        when(providerDao.getProvider("999998")).thenReturn(activeProvider());
        liveSec.setForcePasswordReset(Boolean.TRUE);
        String t2 = stagePendingMfaChallenge(12345, "999998", STR_AUTH, null);
        Login2Action a2 = newAction(null, null, null);
        Map<String, Object> a2Form = form;
        submitMfaCode(a2, a2Form, "123456");
        assertThat(a2.execute(request, response, Forms.of(LoginForm.class, a2Form))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(t2)).isNull();

        // 4) Security rebound to different providerNo
        response.setCommitted(false);
        response.reset();
        liveSec.setForcePasswordReset(Boolean.FALSE);
        liveSec.setProviderNo("888888");
        String t3 = stagePendingMfaChallenge(12345, "999998", STR_AUTH, null);
        Login2Action a3 = newAction(null, null, null);
        Map<String, Object> a3Form = form;
        submitMfaCode(a3, a3Form, "123456");
        assertThat(a3.execute(request, response, Forms.of(LoginForm.class, a3Form))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(t3)).isNull();

        // 5) MFA disabled during challenge window
        response.setCommitted(false);
        response.reset();
        liveSec.setProviderNo("999998");
        liveSec.setUsingMfa(false);
        String t4 = stagePendingMfaChallenge(12345, "999998", STR_AUTH, null);
        Login2Action a4 = newAction(null, null, null);
        Map<String, Object> a4Form = form;
        submitMfaCode(a4, a4Form, "123456");
        assertThat(a4.execute(request, response, Forms.of(LoginForm.class, a4Form))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(t4)).isNull();

        // 6) Password hash changed during challenge window
        response.setCommitted(false);
        response.reset();
        liveSec.setUsingMfa(true);
        liveSec.setPassword("{bcrypt}FAKE-ROTATED-DURING-MFA");
        String t5 = PendingMfaChallengeCache.getInstance().store(
                new PendingMfaChallengeCache.PendingMfaChallenge(
                        12345, "999998", STR_AUTH, null, ENCODED_OLD_PASSWORD, null, null, 0L));
        PendingMfaChallenges.stage(request.getSession(true), "999998", t5, 0);
        pendingMfaTokens.add(t5);
        Login2Action a5 = newAction(null, null, null);
        Map<String, Object> a5Form = form;
        submitMfaCode(a5, a5Form, "123456");
        assertThat(a5.execute(request, response, Forms.of(LoginForm.class, a5Form))).isEqualTo(PageSupport.NONE);
        assertThat(PendingMfaChallengeCache.getInstance().peek(t5)).isNull();
    }

    @Test
    @DisplayName("should redact secrets from PendingMfaChallenge.toString and support evictBySecurityNo")
    void shouldRedactSecretsAndEvictBySecurityNo_inPendingMfaChallengeCache() {
        PendingMfaChallengeCache.PendingMfaChallenge c = new PendingMfaChallengeCache.PendingMfaChallenge(
                777, "999998", STR_AUTH, "FAKE-BASE32-SEED", "FAKE-VERIFIED-PW", "FAKE-OLD-PW", "FAKE-NEW-HASH", 0L);
        assertThat(c.toString())
                .contains("777")
                .contains("999998")
                .doesNotContain("FAKE-BASE32-SEED")
                .doesNotContain("FAKE-VERIFIED-PW")
                .doesNotContain("FAKE-OLD-PW")
                .doesNotContain("FAKE-NEW-HASH");

        String token = PendingMfaChallengeCache.getInstance().store(c);
        PendingMfaChallengeCache.PendingMfaChallenge other = new PendingMfaChallengeCache.PendingMfaChallenge(
                778, "999999", STR_AUTH, null);
        String otherToken = PendingMfaChallengeCache.getInstance().store(other);
        pendingMfaTokens.add(token);
        pendingMfaTokens.add(otherToken);
        assertThat(PendingMfaChallengeCache.getInstance().evictBySecurityNo(null)).isZero();
        assertThat(PendingMfaChallengeCache.getInstance().evictBySecurityNo(777)).isGreaterThanOrEqualTo(1);
        assertThat(PendingMfaChallengeCache.getInstance().peek(token)).isNull();
        assertThat(PendingMfaChallengeCache.getInstance().peek(otherToken)).isNotNull();
    }

    @Test
    @DisplayName("should complete MFA in a fresh action when password verification started after revocation")
    void shouldCompleteMfaAcrossRequests_whenPasswordVerificationStartedAfterRevocation() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security mfaUser = forcedResetSecurity();
        mfaUser.setForcePasswordReset(Boolean.FALSE);
        mfaUser.setUsingMfa(true);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(mfaUser));
        when(securityDao.find(Integer.valueOf(12345))).thenReturn(mfaUser);
        when(mfaManager.getMfaSecret(mfaUser)).thenReturn("JBSWY3DPEHPK3PXP");
        long revokedAt = 5L;
        when(accountAccessRevocationService.currentRevocationEpoch()).thenReturn(revokedAt);
        when(accountAccessRevocationService.wasRevokedSince(eq(12345), eq("999998"), anyLong()))
                .thenAnswer(call -> call.<Long>getArgument(2) < revokedAt);

        String originalMfaProp = CarlosProperties.getInstance().getProperty("mfa.enabled");
        CarlosProperties.getInstance().setProperty("mfa.enabled", "true");
        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH));
             MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action passwordAction = newAction(null, null, null);
            Map<String, Object> passwordActionForm = form;
            passwordActionForm.put("username", USERNAME);
            passwordActionForm.put("password", VALID_PASSWORD);
            passwordActionForm.put("pin", "");
            assertThat(passwordAction.execute(request, response, Forms.of(LoginForm.class, passwordActionForm))).isEqualTo("mfaHandler");

            var mfaRequest = new MockHttpServletRequest("POST", "/carlos/mfa/loginMfa");
            mfaRequest.setContextPath("/carlos");
            mfaRequest.addHeader("user-agent", "Mozilla/5.0");
            mfaRequest.addHeader("Accept", "text/html");
            mfaRequest.setSession(request.getSession(false));
            request = mfaRequest;

            Login2Action mfaAction = newAction(null, null, null);
            Map<String, Object> mfaActionForm = form;
            submitMfaCode(mfaAction, mfaActionForm, "123456");
            mfaAction.execute(mfaRequest, response, Forms.of(LoginForm.class, mfaActionForm));

            assertThat(mfaRequest.getSession(false)).isNotNull();
            assertThat(mfaRequest.getSession(false).getAttribute("user")).isEqualTo("999998");
            verify(accountAccessRevocationService).wasRevokedSince(12345, "999998", revokedAt);
        } finally {
            restoreProperty("mfa.enabled", originalMfaProp);
        }
    }

    @Test
    @DisplayName("should invalidate fresh session if concurrent revocation ran after auth began")
    void shouldInvalidateFreshSession_whenConcurrentRevocationRanDuringLogin() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security user = forcedResetSecurity();
        user.setForcePasswordReset(Boolean.FALSE);
        user.setUsingMfa(false);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(user));
        when(accountAccessRevocationService.currentRevocationEpoch()).thenReturn(5L);
        when(accountAccessRevocationService.wasRevokedSince(12345, "999998", 5L)).thenReturn(true);

        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("loginfailed");
            verify(userSessionManager).unregisterUserSession(eq(12345), any());
        }
    }

    @Test
    @DisplayName("should skip staging and applying post-MFA upgrade when stored or target hash is null")
    void shouldSkipPostMfaUpgrade_whenStoredOrTargetHashIsNull() throws Exception {
        request.setRequestURI("/carlos/login");
        request.removeParameter("forcedpasswordchange");
        stubSuccessfulProviderLogin();
        Security mfaUser = forcedResetSecurity();
        mfaUser.setForcePasswordReset(Boolean.FALSE);
        mfaUser.setUsingMfa(true);
        mfaUser.setPassword("OLD-ONLY");
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(mfaUser));
        when(securityDao.find(Integer.valueOf(12345))).thenReturn(mfaUser);
        when(mfaManager.isMfaRegistrationRequired(12345)).thenReturn(false);
        when(mfaManager.getMfaSecret(mfaUser)).thenReturn("JBSWY3DPEHPK3PXP");

        String originalMfaProp = CarlosProperties.getInstance().getProperty("mfa.enabled");
        CarlosProperties.getInstance().setProperty("mfa.enabled", "true");
        try (MockedConstruction<LoginCheckLogin> mockedLogin = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPasswordHashUpgradeNeeded()).thenReturn(true);
                    when(mock.getVerifiedStoredPassword()).thenReturn(null);
                });
             MockedConstruction<TotpGenerator> totp = mockTotpReturning("123456")) {
            Login2Action step1 = newAction(null, null, null);
            Map<String, Object> step1Form = form;
            step1Form.put("username", USERNAME);
            step1Form.put("password", VALID_PASSWORD);
            step1Form.put("pin", "");
            assertThat(step1.execute(request, response, Forms.of(LoginForm.class, step1Form))).isEqualTo("mfaHandler");
            verify(securityManager, never()).encodePassword(any());

            // Also cover terminal challenge with non-null expected hash but null target hash.
            String token = PendingMfaChallengeCache.getInstance().store(
                    new PendingMfaChallengeCache.PendingMfaChallenge(
                            12345, "999998", STR_AUTH, null, "OLD-ONLY", "OLD-ONLY", null, 0L));
            PendingMfaChallenges.stage(request.getSession(true), "999998", token, 0);
            pendingMfaTokens.add(token);

            Login2Action step2 = newAction(null, null, null);
            Map<String, Object> step2Form = form;
            submitMfaCode(step2, step2Form, "123456");
            step2.execute(request, response, Forms.of(LoginForm.class, step2Form));

            verify(securityDao, never()).upgradePasswordHashIfUnchanged(any(), any(), any(), any());
        } finally {
            restoreProperty("mfa.enabled", originalMfaProp);
        }
    }

    @Test
    @DisplayName("should reject a standard login payload posted to the forced password reset submit route")
    void shouldRejectStandardLoginPayload_whenPostedToForcedResetRoute() throws Exception {
        request.setRequestURI("/carlos/forcepasswordresetSubmit");
        request.removeParameter("forcedpasswordchange");
        try (MockedConstruction<LoginCheckLogin> login = mockConstruction(LoginCheckLogin.class)) {
            Login2Action action = newAction(null, null, null);
            form.put("username", USERNAME);
            form.put("password", VALID_PASSWORD);
            form.put("pin", "2026");

            String result = action.execute(request, response, Forms.of(LoginForm.class, form));

            assertThat(result).isEqualTo(PageSupport.NONE);
            assertThat(response.getRedirectedUrl()).contains("/loginfailed");
            assertThat(decodedRedirect()).contains("errorCode=login.errorUnableToProcess");
            assertThat(login.constructed()).hasSize(1);
            verifyNoInteractions(login.constructed().getFirst());
            logActionMock.verify(() -> LogAction.addLog("", LogConst.LOGIN, LogConst.CON_LOGIN,
                    "reset_route_without_payload", request.getRemoteAddr()));
        }
    }

    @Test
    @DisplayName("should keep credential token and retry when new forced-reset password exceeds 72 UTF-8 bytes")
    void shouldKeepCredentialToken_whenNewPasswordExceeds72Utf8Bytes() throws Exception {
        String token = cacheCredentials();
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        // 3 ASCII bytes + 35 two-byte UTF-8 chars = 73 UTF-8 bytes (38 Java chars).
        String overlongPassword = "A1!" + "\u00e9".repeat(35);

        Login2Action action = newAction(OLD_PASSWORD, overlongPassword, overlongPassword);
        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).endsWith("/forcepasswordreset");
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request, "provider.providerchangepassword.errorPasswordTooLong"));
        verify(accountAccessRevocationService, never()).resetPasswordAndRevoke(any(), any(), any());
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "new_password_too_long"));
    }

    @Test
    @DisplayName("should keep credential token and retry when new forced-reset password was previously used")
    void shouldKeepCredentialToken_whenNewPasswordWasPreviouslyUsed() throws Exception {
        String token = cacheCredentials();
        Security security = forcedResetSecurity();
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(security));
        when(securityManager.matchesPassword(OLD_PASSWORD, ENCODED_OLD_PASSWORD)).thenReturn(true);
        when(securityManager.checkPasswordAgainstPrevious(VALID_PASSWORD, "999998")).thenReturn(true);

        Login2Action action = newAction(OLD_PASSWORD, VALID_PASSWORD, VALID_PASSWORD);
        String result = action.execute(request, response, Forms.of(LoginForm.class, form));

        assertThat(result).isEqualTo(PageSupport.NONE);
        assertThat(response.getRedirectedUrl()).endsWith("/forcepasswordreset");
        assertThat(LoginCredentialCache.getInstance().peek(token)).isNotNull();
        assertThat(request.getSession(false).getAttribute(LoginCredentialCache.FORCE_PASSWORD_RESET_ERROR_ATTR))
                .isEqualTo(LoginMessages.message(request, "provider.providerchangepassword.errorNewPasswordUsedBefore"));
        verify(accountAccessRevocationService, never()).resetPasswordAndRevoke(any(), any(), any());
        logActionMock.verify(() -> LogAction.addLog("999998", "login", "forced_password_reset_failed",
                USERNAME, request.getRemoteAddr(), null, "new_password_used_before"));
    }

    @Test
    @DisplayName("should resolve only allowlisted symbolic loginfailed error codes")
    void shouldResolveAllowlistedErrorCodes_andRejectArbitraryQueryText() {
        assertThat(LoginMessages.loginFailedRedirectUrl(request, null))
                .isEqualTo("/carlos/loginfailed?errorCode=login.errorUnableToProcess");
        assertThat(LoginMessages.loginFailedRedirectUrl(request, "Call 555-PHISH"))
                .isEqualTo("/carlos/loginfailed?errorCode=login.errorUnableToProcess");
        assertThat(LoginMessages.loginFailedRedirectUrl(request, "login.errorAccountLocked"))
                .isEqualTo("/carlos/loginfailed?errorCode=login.errorAccountLocked");

        assertThat(LoginMessages.resolveLoginFailedErrorCode(request, null)).isNull();
        assertThat(LoginMessages.resolveLoginFailedErrorCode(request, "Call 555-PHISH")).isNull();
        assertThat(LoginMessages.resolveLoginFailedErrorCode(request, "login.errorAccountLocked"))
                .isEqualTo(LoginMessages.message(request, "login.errorAccountLocked"));
    }

    @Test
    @DisplayName("should reject non-empty nextPage on CSRF-exempt login route and emit symbolic errorCode")
    void shouldRejectNonEmptyNextPage_onLoginRoute() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        request.setParameter("nextPage", "select_facility");

        Login2Action action = newAction(null, null, null);
        form.put("username", USERNAME);
        form.put("password", VALID_PASSWORD);

        assertThat(action.execute(request, response, Forms.of(LoginForm.class, form))).isEqualTo(PageSupport.NONE);
        assertThat(decodedRedirect()).contains("errorCode=login.errorUnableToProcess");
    }

    @Test
    @DisplayName("should return localized JSON error for AJAX locked and provider-exception login failures")
    void shouldReturnLocalizedJsonError_forAjaxLockedAndAuthException() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        request.setParameter("ajaxResponse", "true");

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.isBlockAndReserve(anyString(), anyString())).thenReturn(true);
                    when(mock.wasRefusedAsBusy()).thenReturn(false);
                })) {
            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm = form;
            actionForm.put("username", USERNAME);
            actionForm.put("password", VALID_PASSWORD);
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm))).isNull();
            assertThat(response.getContentAsString()).contains(LoginMessages.message(request, "login.errorAccountLocked"));
        }

        response = new MockHttpServletResponse();
        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString()))
                        .thenThrow(new IllegalStateException("auth boom")))) {
            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm2 = form;
            actionForm2.put("username", USERNAME);
            actionForm2.put("password", VALID_PASSWORD);
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm2))).isNull();
            assertThat(response.getContentAsString()).contains(LoginMessages.message(request, "login.errorUnableToProcess"));
        }
    }

    @Test
    @DisplayName("should redirect with missing security record errorCode and fail closed on failed PIN upgrade")
    void shouldHandleMissingSecurityRecordAndFailedPinUpgrade_duringLogin() throws Exception {
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        stubSuccessfulProviderLogin();
        when(securityDao.findByUserName(USERNAME)).thenReturn(Collections.emptyList());

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm = form;
            actionForm.put("username", USERNAME);
            actionForm.put("password", VALID_PASSWORD);
            actionForm.put("pin", "2026");

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm))).isEqualTo(PageSupport.NONE);
            assertThat(decodedRedirect()).contains("errorCode=login.errorSecurityRecordMissing");
        }

        response = new MockHttpServletResponse();
        Security sec = forcedResetSecurity();
        sec.setForcePasswordReset(Boolean.FALSE);
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(sec));
        when(securityManager.upgradeVerifiedPin(sec, "2026")).thenReturn(false);

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> {
                    when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH);
                    when(mock.isPinHashUpgradeNeeded()).thenReturn(true);
                })) {
            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm2 = form;
            actionForm2.put("username", USERNAME);
            actionForm2.put("password", VALID_PASSWORD);
            actionForm2.put("pin", "2026");

            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm2))).isEqualTo("error");
            assertThat(request.getAttribute("errormsg")).isEqualTo(LoginMessages.message(request, "login.errorUnableToProcess"));
        }
    }

    @Test
    @DisplayName("should return AJAX JSON on successful provider login and reject empty or consumed MFA challenges")
    void shouldHandleAjaxSuccessAndMfaEdgeRedirects_correctly() throws Exception {
        Security sec = forcedResetSecurity();
        sec.setForcePasswordReset(Boolean.FALSE);
        request.setRequestURI("/carlos/login");
        request.setParameter("forcedpasswordchange", "false");
        request.setParameter("ajaxResponse", "true");
        stubSuccessfulProviderLogin();
        when(securityDao.findByUserName(USERNAME)).thenReturn(List.of(sec));

        try (MockedConstruction<LoginCheckLogin> mockedLoginChecks = mockConstruction(LoginCheckLogin.class,
                (mock, ctx) -> when(mock.auth(anyString(), anyString(), any(), anyString())).thenReturn(STR_AUTH))) {
            Login2Action action = newAction(null, null, null);
            Map<String, Object> actionForm = form;
            actionForm.put("username", USERNAME);
            actionForm.put("password", VALID_PASSWORD);
            actionForm.put("pin", "2026");
            assertThat(action.execute(request, response, Forms.of(LoginForm.class, actionForm))).isNull();
            assertThat(response.getContentAsString()).contains("\"success\":true");
        }

        // Empty registration secret on MFA submit redirects with session expired errorCode.
        request.removeParameter("ajaxResponse");
        response = new MockHttpServletResponse();
        stagePendingMfa(sec, STR_AUTH, "");
        Login2Action emptySecretAction = newAction(null, null, null);
        Map<String, Object> emptySecretActionForm = form;
        submitMfaCode(emptySecretAction, emptySecretActionForm, "123456");
        assertThat(emptySecretAction.execute(request, response, Forms.of(LoginForm.class, emptySecretActionForm))).isEqualTo(PageSupport.NONE);
        assertThat(decodedRedirect()).contains("errorCode=provider.providerchangepassword.errorSessionExpired");

        // Concurrent consume between peek and consume returns null terminalChallenge -> session expired redirect.
        response = new MockHttpServletResponse();
        stagePendingMfa(sec, STR_AUTH, "JBSWY3DPEHPK3PXP");
        String token = currentPendingMfaToken();
        when(securityDao.recordMfaAttempt(eq(sec), any())).thenAnswer(inv -> {
            PendingMfaChallengeCache.getInstance().invalidate(token);
            return SecurityDao.MfaAttempt.ACCEPTED;
        });
        try (MockedConstruction<TotpGenerator> ignored = mockTotpReturning("123456")) {
            Login2Action consumedAction = newAction(null, null, null);
            Map<String, Object> consumedActionForm = form;
            submitMfaCode(consumedAction, consumedActionForm, "123456");
            assertThat(consumedAction.execute(request, response, Forms.of(LoginForm.class, consumedActionForm))).isEqualTo(PageSupport.NONE);
            assertThat(decodedRedirect()).contains("errorCode=provider.providerchangepassword.errorSessionExpired");
        }
    }

    /** Posts the code where the MFA form posts it: the only route that accepts one. */
    private void submitMfaCode(Login2Action action, Map<String, Object> actionForm, String code) {
        request.setRequestURI("/carlos/mfa/loginMfa");
        actionForm.put("code", code);
    }

    private Login2Action newAction(String oldPassword, String newPassword, String confirmPassword) {
        Login2Action action = newController(Login2Action.class);
        form = new HashMap<>();
        form.put("oldPassword", oldPassword);
        form.put("newPassword", newPassword);
        form.put("confirmPassword", confirmPassword);
        return action;
    }

    private String decodedRedirect() {
        return URLDecoder.decode(response.getRedirectedUrl(), StandardCharsets.UTF_8);
    }

    private String currentPendingMfaToken() {
        return (String) request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR);
    }

    private void stagePendingMfa(Security security) {
        stagePendingMfa(security, STR_AUTH, null);
    }

    private void stagePendingMfa(Security security, String[] strAuth) {
        stagePendingMfa(security, strAuth, null);
    }

    private void stagePendingMfa(Security security, String[] strAuth, String registrationSecret) {
        security.setUsingMfa(true);
        when(providerDao.getProvider(security.getProviderNo())).thenReturn(activeProvider());
        stagePendingMfaChallenge(security.getSecurityNo(), security.getProviderNo(),
                strAuth, registrationSecret);
        when(securityDao.find(security.getSecurityNo())).thenReturn(security);
    }

    private String stagePendingMfaChallenge(Integer securityNo, String providerNo, String[] strAuth,
                                            String registrationSecret) {
        String token = PendingMfaChallengeCache.getInstance().store(
                new PendingMfaChallengeCache.PendingMfaChallenge(
                        securityNo, providerNo, strAuth, registrationSecret));
        PendingMfaChallenges.stage(request.getSession(), providerNo, token, 0);
        pendingMfaTokens.add(token);
        return token;
    }

    private void assertPendingMfaCleared() {
        assertThat(request.getSession(false).getAttribute(Login2Action.PENDING_MFA_AUTH_ATTR)).isNull();
        assertThat(request.getSession(false).getAttribute(PENDING_MFA_PROVIDER_NO_ATTR)).isNull();
        assertThat(request.getSession(false).getAttribute(PENDING_MFA_TOKEN_ATTR)).isNull();
        assertThat(request.getSession(false).getAttribute(PENDING_MFA_ATTEMPTS_ATTR)).isNull();
        assertThat(request.getSession(false).getAttribute("mfaSecret")).isNull();
    }

    private void stubSuccessfulProviderLogin() {
        stubSuccessfulProviderLogin(new ProviderPreference());
    }

    private void stubSuccessfulProviderLogin(ProviderPreference providerPreference) {
        Provider provider = activeProvider();
        when(providerManager.getProvider("999998")).thenReturn(provider);
        when(providerDao.getProvider("999998")).thenReturn(provider);
        when(providerPreferenceDao.find("999998")).thenReturn(providerPreference);
    }

    private MockedConstruction<TotpGenerator> mockTotpReturning(String generatedCode) {
        return mockConstruction(TotpGenerator.class, (mock, context) -> {
            when(mock.getAlgorithm()).thenReturn("HmacSHA1");
            when(mock.getTimeStep()).thenReturn(java.time.Duration.ofSeconds(30));
            when(mock.generateOneTimePasswordString(any(), any())).thenReturn(generatedCode);
        });
    }

    private void restoreProperty(String key, String originalValue) {
        if (originalValue == null) {
            CarlosProperties.getInstance().remove(key);
        } else {
            CarlosProperties.getInstance().setProperty(key, originalValue);
        }
    }

    private String cacheCredentials() {
        return cacheCredentials("2026");
    }

    /** Stages a forced reset for an account that logged in with {@code pin}. */
    private String cacheCredentials(String pin) {
        String token = LoginCredentialCache.getInstance().store(
                new LoginCredentialCache.LoginCredentials(USERNAME, ENCODED_OLD_PASSWORD, pin, null, 12345, "999998",
                        io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(forcedResetSecurity())));
        request.getSession().setAttribute(LoginCredentialCache.LOGIN_CREDENTIALS_TOKEN_ATTR, token);
        return token;
    }

    private void stubSavedPasswordReset(Security security) {
        when(accountAccessRevocationService.resetPasswordAndRevoke(eq(security.getId()),
                eq(io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(security)), anyString()))
                .thenAnswer(call -> {
                    security.setPassword(call.getArgument(2));
                    security.setForcePasswordReset(false);
                    security.setPasswordUpdateDate(new java.util.Date());
                    return true;
                });
    }

    private Security forcedResetSecurity() {
        Security security = new Security();
        security.setSecurityNo(12345);
        security.setUserName(USERNAME);
        security.setProviderNo("999998");
        security.setPassword(ENCODED_OLD_PASSWORD);
        security.setForcePasswordReset(Boolean.TRUE);
        return security;
    }

    private static final class RemoveAttributeFailingSession extends MockHttpSession {
        @Override
        public void removeAttribute(String name) {
            throw new IllegalStateException("cleanup failed");
        }
    }

    private Provider activeProvider() {
        Provider provider = new Provider();
        provider.setProviderNo("999998");
        provider.setFirstName("Test");
        provider.setLastName("Provider");
        provider.setStatus("1");
        return provider;
    }
}
