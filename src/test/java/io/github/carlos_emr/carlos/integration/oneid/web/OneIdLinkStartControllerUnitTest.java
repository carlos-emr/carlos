/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.PageRequests;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.login.LoginList;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The local proof a signed-in user gives before a ONE ID is linked: how many passwords are checked,
 * what is recorded about a refused one, and what the user is told. FAKE data only.
 */
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID link start: the local proof before a ONE ID is linked")
class OneIdLinkStartControllerUnitTest extends CarlosUnitTestBase {

    private static final String REMOTE_IP = "203.0.113.52";
    private static final String DEPLOYMENT = "synthetic-deployment";
    private static final int SECURITY_NO = 4252;
    private static final String PASSWORD = String.join("-", "FAKE", "Link", "Value", "2026!");
    private static final String REFERENCE = "ONEID-0123456789ABCDEF";
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-05T15:00:00Z"), ZoneOffset.UTC);

    private final SecurityInfoManager privileges = mock(SecurityInfoManager.class);
    private final SecurityDao securityDao = mock(SecurityDao.class);
    private final MfaManager mfaManager = mock(MfaManager.class);
    private final OneIdAuthorizationFlowService flow = mock(OneIdAuthorizationFlowService.class);
    private final OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
    private final OneIdProfileRuntimeLoader profileLoader = mock(OneIdProfileRuntimeLoader.class);
    private final OneIdRateLimiter rateLimiter = new OneIdRateLimiter();
    private final AtomicInteger checkedPasswords = new AtomicInteger();
    private final Map<String, Object> previousProperties = new HashMap<>();
    private volatile CountDownLatch together = new CountDownLatch(0);
    private final SecurityManager securityManager = new SecurityManager() {
        @Override
        public boolean matchesPassword(CharSequence rawPassword, String encodedPassword) {
            checkedPasswords.incrementAndGet();
            together.countDown();
            try {
                together.await(300, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return encodedPassword.contentEquals(rawPassword);
        }
    };
    private final Security login = new Security();

    @BeforeEach
    void signIn() {
        setProperty(MfaManager.MFA_ENABLE_PROPERTY, "false");
        setProperty("login_lock", "false");
        setProperty("login_local_ip", "");
        setProperty("login_max_failed_times", "3");
        setProperty("login_max_duration", "10");
        login.setSecurityNo(SECURITY_NO);
        login.setUserName("fakelinker");
        login.setProviderNo("900152");
        login.setPassword(PASSWORD);
        login.setBExpireset(0);
        login.setBLocallockset(0);
        login.setBRemotelockset(0);
        login.setForcePasswordReset(Boolean.FALSE);
        when(securityDao.find((Object) SECURITY_NO)).thenReturn(login);
        when(privileges.hasPrivilege(any(), eq("_oneid.use"), eq("w"), isNull())).thenReturn(true);
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(profileLoader.getTrustRoots()).thenReturn(roots);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(REFERENCE);
        when(flow.launchAuthorization(any(), any(), anyString(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(
                        true, "https://issuer.example.invalid/authorize", null, null));
        registerMock(OneIdSecurityAuditService.class, auditService);
        registerMock(OneIdProfileRuntimeLoader.class, profileLoader);
    }

    @AfterEach
    void signOut() {
        previousProperties.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().put(name, value);
            }
        });
        LoginList.getLoginListInstance().remove(REMOTE_IP);
    }

    @Test
    @DisplayName("should go on to ONE ID when the password is right")
    void shouldGoOnToOneId_whenThePasswordIsRight() throws Exception {
        MockHttpServletResponse answer = post(PASSWORD);

        assertThat(answer.getContentAsString()).contains("https://issuer.example.invalid/authorize");
        verifyNoInteractions(auditService);
    }

    @Test
    @DisplayName("should leave an audit row naming the account when the password is wrong")
    void shouldLeaveAnAuditRow_whenThePasswordIsWrong() throws Exception {
        MockHttpServletResponse answer = post("FAKE-guess");

        assertThat(answer.getHeader("Location")).contains("=REAUTH_REQUIRED").contains("ref=" + REFERENCE);
        verify(auditService).record(eq(DEPLOYMENT), eq("ONEID_LINK_PROOF_FAILED"), eq("DENIED"), eq("REAUTH_REQUIRED"),
                eq(SECURITY_NO), eq(SECURITY_NO), isNull(), eq(REMOTE_IP), isNull(), anyString());
    }

    @Test
    @DisplayName("should send the user to the administrator when the stored authenticator cannot be read")
    void shouldSendTheUserToTheAdministrator_whenTheStoredAuthenticatorCannotBeRead() throws Exception {
        setProperty(MfaManager.MFA_ENABLE_PROPERTY, "true");
        login.setUsingMfa(Boolean.TRUE);
        login.setMfaSecret("FAKE-sealed-with-another-key");
        when(mfaManager.getMfaSecret(login)).thenThrow(new javax.crypto.AEADBadTagException("Tag mismatch"));

        assertThat(post(PASSWORD).getHeader("Location")).contains("=MFA_SECRET_UNREADABLE");
        verifyNoInteractions(flow);
    }

    @ParameterizedTest(name = "with local addresses \"{0}\": {1} of 12 passwords are checked")
    @CsvSource({"'', 3", "'203.0.113.', 5"})
    @DisplayName("should check no more passwords than one after another when many arrive together")
    void shouldCheckNoMorePasswords_whenManyArriveTogether(String localAddresses, int allowed) throws Exception {
        setProperty("login_local_ip", localAddresses);
        int guesses = 12;
        together = new CountDownLatch(guesses);

        List<Future<MockHttpServletResponse>> answers = new ArrayList<>();
        List<String> addresses = new ArrayList<>();
        ExecutorService browsers = Executors.newFixedThreadPool(guesses);
        try {
            for (int guess = 0; guess < guesses; guess++) {
                String password = "FAKE-guess-" + guess;
                answers.add(browsers.submit(() -> {
                    // The mocked beans of the test belong to its own thread only.
                    try (MockedStatic<SpringUtils> beans = mockStatic(SpringUtils.class)) {
                        beans.when(() -> SpringUtils.getBean(OneIdProfileRuntimeLoader.class)).thenReturn(profileLoader);
                        beans.when(() -> SpringUtils.getBean(OneIdSecurityAuditService.class)).thenReturn(auditService);
                        return post(password);
                    }
                }));
            }
            for (Future<MockHttpServletResponse> answer : answers) {
                addresses.add(answer.get(60, TimeUnit.SECONDS).getHeader("Location"));
            }
        } finally {
            browsers.shutdownNow();
        }

        assertThat(checkedPasswords).hasValue(allowed);
        assertThat(addresses).filteredOn(address -> address.contains("=REAUTH_REQUIRED")).hasSize(allowed - 1);
        assertThat(addresses).filteredOn(address -> address.contains("=ACCOUNT_OR_IP_LOCKED"))
                .hasSize(guesses - (allowed - 1));
    }

    private MockHttpServletResponse post(String password) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/linkStart");
        request.setContextPath("/carlos");
        request.setRemoteAddr(REMOTE_IP);
        Provider provider = new Provider();
        provider.setProviderNo(login.getProviderNo());
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        user.setLoggedInSecurity(login);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        MockHttpServletResponse response = new MockHttpServletResponse();
        OneIdLinkStartController action = newController(OneIdLinkStartController.class,
                privileges, securityManager, securityDao, mfaManager, OneIdActionScenario.ontario(), flow, rateLimiter, CLOCK);
        action.setLocalPassword(password);
        PageRequests.open(request, response);
        try {
            action.execute();
        } finally {
            PageRequests.clear();
        }
        return response;
    }

    private void setProperty(String name, String value) {
        if (!previousProperties.containsKey(name)) {
            previousProperties.put(name, CarlosProperties.getInstance().get(name));
        }
        CarlosProperties.getInstance().setProperty(name, value);
    }
}
