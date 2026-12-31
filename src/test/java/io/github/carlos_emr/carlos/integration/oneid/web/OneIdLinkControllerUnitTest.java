/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.web;

import org.springframework.mock.web.MockHttpSession;
import org.junit.jupiter.params.provider.ValueSource;
import java.util.Optional;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLinkProofService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.CarlosProperties;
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
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.mockito.Mockito.never;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;


/**
 * The local proof a signed-in user gives before a ONE ID is linked: how many passwords are checked,
 * what is recorded about a refused one, and what the user is told. FAKE data only.
 */
@Tag("unit")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID link start: the local proof before a ONE ID is linked")
class OneIdLinkControllerUnitTest extends CarlosUnitTestBase {

    private static final String REMOTE_IP = "203.0.113.52";
    private static final Long STAGED_ATTEMPT = 77L;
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
            } catch (InterruptedException _) {
                Thread.currentThread().interrupt();
            }
            return encodedPassword.contentEquals(rawPassword);
        }
    };
    private final OneIdAccountLinkService links = mock(OneIdAccountLinkService.class);
    private final Security login = new Security();
    private PageServletFixture pages;

    @BeforeEach
    void signIn() throws Exception {
        setProperty("billregion", "ON");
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
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOYMENT);
        when(profileLoader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(
                config, OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST))));
        OneIdAuthorizationFlowService.StagedLinkIdentity staged =
                mock(OneIdAuthorizationFlowService.StagedLinkIdentity.class);
        when(staged.attemptId()).thenReturn(STAGED_ATTEMPT);
        when(flow.loadStagedLinkIdentity(STAGED_ATTEMPT, SECURITY_NO, config)).thenReturn(Optional.of(staged));
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(REFERENCE);
        when(flow.launchAuthorization(any(), any(), anyString(), any(), any(), any(), any(), any()))
                .thenReturn(new OneIdAuthorizationFlowService.LaunchOutcome(
                        true, "https://issuer.example.invalid/authorize", null, null));
        pages = PageServletFixture.with(privileges, OneIdLinkController.class, () -> new OneIdLinkController(
                OneIdActionScenario.ontario(), securityDao,
                new OneIdLinkProofService(securityManager, securityDao, mfaManager, providerOf(rateLimiter)), CLOCK,
                providerOf(profileLoader), providerOf(flow), providerOf(links), providerOf(auditService)));
    }

    @AfterEach
    void signOut() throws Exception {
        pages.close();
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
                answers.add(browsers.submit(() -> post(password)));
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

    @Test
    @DisplayName("should erase the waiting ONE ID and link nothing when the user cancels")
    void shouldEraseTheWaitingOneId_whenTheUserCancels() throws Exception {
        MockHttpSession session = sessionWithStagedLink();

        MockHttpServletResponse answer = send("POST", "/oneId/linkCancel", Map.of(), session);

        assertThat(answer.getStatus()).isEqualTo(303);
        assertThat(answer.getHeader("Location")).isEqualTo("/carlos/provider/oneIdAccount");
        assertThat(answer.getHeader("Cache-Control")).contains("no-store");
        verify(flow).eraseStagedLinkAttempt(STAGED_ATTEMPT, false);
        verifyNoInteractions(links);
        assertThat(session.getAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID)).isNull();
        assertThat(session.getAttribute(OneIdLinkController.SESSION_LOCAL_REAUTH_AT)).isNull();
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/oneId/linkConfirm", "/oneId/linkCancel"})
    @DisplayName("should say that the time is over when no ONE ID waits any more, and forget the attempt")
    void shouldSayThatTheTimeIsOver_whenNoOneIdWaits(String address) throws Exception {
        MockHttpSession session = sessionWithStagedLink();
        when(flow.loadStagedLinkIdentity(any(), any(), any())).thenReturn(Optional.empty());

        MockHttpServletResponse answer = send("POST", address, Map.of(), session);

        assertThat(answer.getHeader("Location")).isEqualTo("/carlos/oneId/status?reason=LINK_STAGE_EXPIRED");
        assertThat(session.getAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID)).isNull();
        verify(flow, never()).eraseStagedLinkAttempt(any(), anyBoolean());
        verifyNoInteractions(links);
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @CsvSource({"GET,/oneId/linkStart,405", "GET,/oneId/linkCancel,405", "GET,/oneId/linkConfirm?decision=confirm,400",
            "POST,/oneId/linkConfirm?decision=cancel,400"})
    @DisplayName("should change nothing for a link or an address that names the decision")
    void shouldChangeNothing_forAnAddressOutsideTheContract(String method, String address, int status) throws Exception {
        MockHttpSession session = sessionWithStagedLink();
        String[] parts = address.split("\\?");
        Map<String, String> form = parts.length == 1
                ? Map.of() : Map.of("decision", parts[1].substring("decision=".length()));

        assertThat(send(method, parts[0], form, session).getStatus()).isEqualTo(status);

        verifyNoInteractions(flow, links);
        assertThat(session.getAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID))
                .isEqualTo(STAGED_ATTEMPT);
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"/oneId/linkStart", "/oneId/linkConfirm", "/oneId/linkCancel"})
    @DisplayName("should refuse a user who may only read, and check no password")
    void shouldRefuse_whenTheUserMayOnlyRead(String address) throws Exception {
        when(privileges.hasPrivilege(any(), eq("_oneid.use"), eq("w"), isNull())).thenReturn(false);
        when(privileges.hasPrivilege(any(), eq("_oneid.use"), eq("r"), isNull())).thenReturn(true);

        assertThat(send("POST", address, Map.of("localPassword", PASSWORD), sessionWithStagedLink()).getStatus())
                .isEqualTo(403);

        verifyNoInteractions(flow, links);
        assertThat(checkedPasswords).hasValue(0);
    }

    private MockHttpSession sessionWithStagedLink() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID, STAGED_ATTEMPT);
        session.setAttribute(OneIdLinkController.SESSION_LOCAL_REAUTH_AT, CLOCK.instant());
        return session;
    }

    private MockHttpServletResponse post(String password) throws Exception {
        return send("POST", "/oneId/linkStart", Map.of("localPassword", password), new MockHttpSession());
    }

    private MockHttpServletResponse send(String method, String address, Map<String, String> form,
            MockHttpSession session) throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest(method, "/carlos" + address);
        request.setContextPath("/carlos");
        request.setServletPath(address);
        request.setRemoteAddr(REMOTE_IP);
        request.setParameters(form);
        request.setSession(session);
        Provider provider = new Provider();
        provider.setProviderNo(login.getProviderNo());
        LoggedInInfo user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
        user.setLoggedInSecurity(login);
        LoggedInInfo.setLoggedInInfoIntoSession(session, user);
        return pages.send(request);
    }

    private void setProperty(String name, String value) {
        if (!previousProperties.containsKey(name)) {
            previousProperties.put(name, CarlosProperties.getInstance().get(name));
        }
        CarlosProperties.getInstance().setProperty(name, value);
    }
}
