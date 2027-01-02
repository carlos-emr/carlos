/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.webserv;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.login.LoginCheckLogin;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.test.logging.LogCapture;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.message.token.UsernameToken;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.junit.jupiter.api.*;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@Tag("unit")
@Tag("security")
class OscarUsernameTokenValidatorUnitTest extends CarlosUnitTestBase {
    private static final String DECOY_HASH = "{bcrypt}$2b$10$YzOXP.2axkRiYS07sVHWkuyvQjcuwR.bGeZd5WHQVJ23py57UES8C";

    @BeforeAll
    static void initializeXmlSecurity() { org.apache.xml.security.Init.init(); }

    private MockedConstruction<LoginCheckLogin> lockouts;
    private ProviderDao providers;
    private io.github.carlos_emr.carlos.security.AccountLivenessResolver liveness;
    private SecurityManager passwords;
    private SoapTokenService tokens;

    private OscarUsernameTokenValidator newValidator(SecurityDao accounts) {
        var validator = new OscarUsernameTokenValidator();
        injectDependency(validator, "securityDao", accounts);
        injectDependency(validator, "providerDao", providers);
        injectDependency(validator, "securityManager", passwords);
        injectDependency(validator, "accountLivenessResolver", liveness);
        injectDependency(validator, "soapTokenService", tokens);
        return validator;
    }

    @BeforeEach
    void isolateLockout() {
        providers = null;
        liveness = null;
        passwords = null;
        tokens = null;
        // The real lockout is application-wide state; these tests only need to see what is recorded.
        lockouts = mockConstruction(LoginCheckLogin.class);
    }

    @AfterEach
    void closeLockout() {
        lockouts.close();
        OscarUsernameTokenValidator.clearPasswordFailures();
    }

    /** Runs the validator for {@code securityId} and {@code credential} against {@code accounts}. */
    private MockHttpServletRequest validate(SecurityDao accounts, String securityId, String credential) {
        var token = mock(UsernameToken.class);
        when(token.getName()).thenReturn(securityId);
        when(token.getPassword()).thenReturn(credential);
        var request = new MockHttpServletRequest();
        var data = new RequestData();
        data.setMsgContext(new SoapRequestContext(request, new MockHttpServletResponse()));
        var validator = newValidator(accounts);
        assertThatThrownBy(() -> validator.verifyPlaintextPassword(token, data))
                .isInstanceOf(WSSecurityException.class);
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request)).isNull();
        return request;
    }

    @Test
    void shouldCountAWrongPassword_underTheAccountUserName() {
        registerActiveProvider();
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);
        var accounts = mock(SecurityDao.class);
        var account = new Security();
        account.setId(41);
        account.setUserName("FAKE-soap-user");
        account.setProviderNo("41");
        // No stored hash is needed: SecurityManager is a mock that rejects every password.
        // The entity defaults to a pending forced reset; a settled account has it cleared.
        account.setForcePasswordReset(Boolean.FALSE);
        when(accounts.find(Integer.valueOf(41))).thenReturn(account);

        var request = validate(accounts, "41", "FAKE-wrong-password");

        // The password was checked against this account, not the decoy, and refused.
        verify(passwords).validatePassword("FAKE-wrong-password", account);
        // Shares the web login's counter for this account, whatever identifier the caller used.
        verify(lockouts.constructed().get(0)).updateLoginList(request.getRemoteAddr(), "FAKE-soap-user");
    }

    @Test
    void shouldSpendTheDecoyCheck_whenTheSecurityIdIsUnknown() {
        registerActiveProvider();
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);

        var request = validate(mock(SecurityDao.class), "99", "FAKE-wrong-password");

        verify(passwords).validatePassword(eq("FAKE-wrong-password"),
                argThat(candidate -> candidate != null && DECOY_HASH.equals(candidate.getPassword())));
        verifyNoInteractions(tokens);
        verify(lockouts.constructed().get(0)).updateLoginList(request.getRemoteAddr(), WsUtils.UNUSABLE_NAME_LOCK);
    }

    private ProviderDao registerActiveProvider() {
        providers = mock(ProviderDao.class);
        var provider = new Provider();
        provider.setProviderNo("41");
        provider.setStatus("1");
        when(providers.getProvider("41")).thenReturn(provider);
        registerMock(ProviderDao.class, providers);
        liveness = mock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class);
        when(liveness.isLoginLive(41)).thenReturn(true);
        registerMock(io.github.carlos_emr.carlos.security.AccountLivenessResolver.class, liveness);
        return providers;
    }

    @Test
    void shouldReleaseTheAddressReservationAfterEachSuccessfulPassword() throws Exception {
        registerActiveProvider();
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);
        var accounts = mock(SecurityDao.class);
        var account = new Security();
        account.setId(41);
        account.setProviderNo("41");
        account.setUserName("FAKE-soap-user");
        account.setForcePasswordReset(Boolean.FALSE);
        when(accounts.find(Integer.valueOf(41))).thenReturn(account);
        when(passwords.validatePassword("FAKE-accepted", account)).thenReturn(true);
        var token = mock(UsernameToken.class);
        when(token.getName()).thenReturn("41");
        when(token.getPassword()).thenReturn("FAKE-accepted");
        var validator = newValidator(accounts);
        for (int i = 0; i < 31; i++) {
            var data = new RequestData();
            var request = new MockHttpServletRequest();
            data.setMsgContext(new SoapRequestContext(request, new MockHttpServletResponse()));
            validator.verifyPlaintextPassword(token, data);
            assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request).getLoggedInSecurity()).isSameAs(account);
        }
    }

    @Test
    void shouldAuthenticatePersistedTokens_throughTheWsSecurityValidatorBoundary() throws Exception {
        registerActiveProvider();
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);
        var accounts = mock(SecurityDao.class);
        var account = new Security();
        account.setId(41);
        account.setProviderNo("41");
        account.setPassword("FAKE-hash");
        // The entity defaults to a pending forced reset; a settled account has it cleared.
        account.setForcePasswordReset(Boolean.FALSE);
        when(accounts.find(Integer.valueOf(41))).thenReturn(account);
        for (int i = 0; i < 31; i++) {
            validate(accounts, "99", "FAKE-wrong-password");
        }
        verify(accounts, org.mockito.Mockito.times(30)).find(Integer.valueOf(99));
        org.mockito.Mockito.clearInvocations(passwords);
        String value = "ct1." + "A".repeat(43);
        when(tokens.validate(account, value)).thenReturn(true);
        var token = mock(UsernameToken.class);
        when(token.getName()).thenReturn("41");
        when(token.getPassword()).thenReturn(value);
        var request = new MockHttpServletRequest();
        var data = new RequestData();
        data.setMsgContext(new SoapRequestContext(request, new MockHttpServletResponse()));
        var validator = newValidator(accounts);
        validator.verifyPlaintextPassword(token, data);
        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request).getLoggedInSecurity()).isSameAs(account);
        verifyNoInteractions(passwords);
        verify(tokens, never()).issue(any());
    }

    @Test
    void shouldRejectValidIdWithoutRequestContext() {
        var token = mock(UsernameToken.class);
        when(token.getName()).thenReturn("41");
        assertThatThrownBy(() -> new OscarUsernameTokenValidator().verifyPlaintextPassword(token, new RequestData()))
                .isInstanceOf(WSSecurityException.class);
    }

    @Test
    void shouldRejectMalformedAccountIdentifiers_withoutLoggingTheirRawText() {
        var accounts = mock(SecurityDao.class);
        var validator = new OscarUsernameTokenValidator();
        injectDependency(validator, "securityDao", accounts);
        var token = mock(UsernameToken.class);
        when(token.getName()).thenReturn("FAKE-PRIVATE-CREDENTIAL");
        try (LogCapture logs = LogCapture.forLogger(OscarUsernameTokenValidator.class)) {
            assertThatThrownBy(() -> validator.verifyPlaintextPassword(token, new RequestData()))
                    .isInstanceOf(WSSecurityException.class);
            assertThat(logs.messages()).contains("SOAP username-token account identifier is invalid")
                    .allSatisfy(message -> assertThat(message).doesNotContain("FAKE-PRIVATE-CREDENTIAL"));
        }
        verifyNoInteractions(accounts);
    }

    @Test
    void shouldRejectOversizedNonce_withInvalidSecurityTokenBeforeLookup() {
        var accounts = mock(SecurityDao.class);
        var validator = new OscarUsernameTokenValidator();
        injectDependency(validator, "securityDao", accounts);
        var token = mock(UsernameToken.class);
        when(token.getNonce()).thenReturn("A".repeat(OscarUsernameTokenValidator.MAX_NONCE_LENGTH + 1));

        assertThatThrownBy(() -> validator.verifyPlaintextPassword(token, new RequestData()))
                .isInstanceOfSatisfying(WSSecurityException.class,
                        ex -> assertThat(ex.getErrorCode()).isEqualTo(WSSecurityException.ErrorCode.INVALID_SECURITY_TOKEN));
        verifyNoInteractions(accounts);
    }

    @Test
    void shouldAllowNonceAtMaximumLength_whenAuthenticating() throws Exception {
        registerActiveProvider();
        passwords = mock(SecurityManager.class);
        registerMock(SecurityManager.class, passwords);
        tokens = mock(SoapTokenService.class);
        registerMock(SoapTokenService.class, tokens);
        var accounts = mock(SecurityDao.class);
        var account = new Security();
        account.setId(41);
        account.setProviderNo("41");
        account.setForcePasswordReset(Boolean.FALSE);
        when(accounts.find(Integer.valueOf(41))).thenReturn(account);
        String tokenValue = "ct1." + "A".repeat(43);
        when(tokens.validate(account, tokenValue)).thenReturn(true);
        var token = mock(UsernameToken.class);
        when(token.getNonce()).thenReturn("B".repeat(OscarUsernameTokenValidator.MAX_NONCE_LENGTH));
        when(token.getName()).thenReturn("41");
        when(token.getPassword()).thenReturn(tokenValue);
        var request = new MockHttpServletRequest();
        var data = new RequestData();
        data.setMsgContext(new SoapRequestContext(request, new MockHttpServletResponse()));
        var validator = newValidator(accounts);

        validator.verifyPlaintextPassword(token, data);

        assertThat(LoggedInInfo.getLoggedInInfoFromRequest(request).getLoggedInSecurity()).isSameAs(account);
    }
}
