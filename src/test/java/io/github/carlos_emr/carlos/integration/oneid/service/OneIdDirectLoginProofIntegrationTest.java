/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.dao.SecUserRoleDao;
import io.github.carlos_emr.carlos.PMmodule.model.SecUserRole;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedLogoutToken;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.integration.oneid.web.OneIdDirectChallengeController;
import io.github.carlos_emr.carlos.login.LoginList;
import io.github.carlos_emr.carlos.managers.MfaManager;
import io.github.carlos_emr.carlos.managers.MfaManagerImpl;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.security.AccountAccessRevocationService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.EncryptionUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.apache.commons.codec.binary.Base32;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.DefaultTransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * The local proof of a direct ONE ID sign-in against the real login row, with real transactions:
 * the attempt counter commits on its own while the sign-in's own transaction is open, so a mocked
 * {@code SecurityDao} cannot show how the two meet.
 *
 * <p>The sign-in's transaction runs at REPEATABLE READ unless it asks for another isolation level,
 * which is what the packaged MariaDB gives it. Runs on H2, and on MariaDB when the opt-in variables
 * of {@code MariaDbDaoTestContextInitializer} are set. FAKE data only.</p>
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@DisplayName("Local proof of a direct ONE ID sign-in on the real login row")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OneIdDirectLoginProofIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-deployment";
    private static final String HANDLE = "synthetic-direct-handle";
    private static final String PROVIDER_NO = "900151";
    private static final String REMOTE_IP = "203.0.113.51";
    private static final String CURRENT_PASSWORD = String.join("-", "FAKE", "Current", "Value", "2026!");
    private static final String NEW_PASSWORD = String.join("-", "FAKE", "Reset", "Value", "2026!");
    private static final String TOTP_SECRET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Autowired private SecurityDao securityDao;
    @Autowired private ProviderDao providerDao;
    @Autowired private OneIdSecurityEpochDao epochDao;
    @Autowired private OneIdAccountLinkDao linkDao;
    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao cleanupDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final OneIdSecurityAuditService auditService = mock(OneIdSecurityAuditService.class);
    private final Map<String, Object> previousProperties = new HashMap<>();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/oneId/directChallenge");
    private final SecUserRoleDao roles = mock(SecUserRoleDao.class);
    private final OneIdRateLimiter rateLimiter = new OneIdRateLimiter();
    private OneIdProfileConfig config;
    private OneIdRegistrationProfile profile;
    private CountingSecurityManager securityManager;
    private OneIdDirectLoginService service;
    private Integer securityNo;
    private Runnable beforeSavingTheAuthenticator = () -> { };

    @BeforeEach
    void stageADirectSignIn() throws Exception {
        setProperty(MfaManager.MFA_ENABLE_PROPERTY, "true");
        setProperty("mandatory_password_reset", "true");
        setProperty("login_lock", "false");
        setProperty("login_local_ip", "");
        setProperty("login_max_failed_times", "3");
        setProperty("login_max_duration", "10");
        setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();

        config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOYMENT);
        config.setProfileGeneration(1L);
        config.setDirectLoginEnabled(true);
        profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);

        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        when(auditService.record(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("ONEID-FEDCBA9876543210");
        securityManager = transactionalBean(CountingSecurityManager.class);
        MfaManager mfaManager = new MfaManagerImpl(securityDao, securityManager) {
            @Override
            public void saveMfaSecret(LoggedInInfo user, Security login, String secret) throws Exception {
                beforeSavingTheAuthenticator.run();
                super.saveMfaSecret(user, login, secret);
            }
        };
        when(roles.getUserRoles(PROVIDER_NO)).thenReturn(List.of(new SecUserRole("doctor", PROVIDER_NO)));
        SecurityInfoManager privileges = mock(SecurityInfoManager.class);
        when(privileges.hasPrivilegeReadOnly(any(), anyString(), anyString(), any())).thenReturn(true);
        // The revocation of the login's other sessions is not part of the proof; its write to the
        // login row is, and joins the sign-in's transaction as the real service does.
        AccountAccessRevocationService revocation = mock(AccountAccessRevocationService.class);
        when(revocation.resetPasswordAndRevoke(any(), any(), any())).thenAnswer(call ->
                securityDao.resetPasswordIfCurrent(call.getArgument(0), call.getArgument(1), call.getArgument(2)) != null);
        service = transactional(new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupDao, mock(OneIdTokenCleanupService.class),
                mock(OneIdUaoService.class), rateLimiter, auditService, securityDao, providerDao, roles,
                securityManager, privileges, mfaManager, mock(PrimarySessionCompletionService.class), revocation,
                (provider, action, content, contentId, ip, data) -> { }, () -> false, clock));

        securityNo = inTransaction(this::persistLinkedLogin);
        request.getSession(true).setAttribute(OneIdDirectLoginService.SESSION_PENDING_DIRECT_HANDLE, HANDLE);
    }

    @AfterEach
    void removeTheDirectSignIn() {
        inTransaction(() -> {
            for (String statement : List.of(
                    "DELETE FROM OneIdBrowserGrant g WHERE g.securityNo = :securityNo",
                    "DELETE FROM OneIdAccountLink l WHERE l.securityNo = :securityNo",
                    "DELETE FROM SecurityArchive a WHERE a.securityNo = :securityNo",
                    "DELETE FROM Security s WHERE s.id = :securityNo")) {
                entityManager.createQuery(statement).setParameter("securityNo", securityNo).executeUpdate();
            }
            Provider provider = entityManager.find(Provider.class, PROVIDER_NO);
            if (provider != null) {
                entityManager.remove(provider);
            }
            return null;
        });
        previousProperties.forEach((name, value) -> {
            if (value == null) {
                CarlosProperties.getInstance().remove(name);
            } else {
                CarlosProperties.getInstance().put(name, value);
            }
        });
        EncryptionUtils.prepareSecretKeySpec();
        LoginList.getLoginListInstance().remove(REMOTE_IP);
    }

    @Test
    @DisplayName("should save the authenticator set up during the sign-in and go on to the organisation picker")
    void shouldSaveTheNewAuthenticator_whenItsFirstCodeIsRight() throws Exception {
        request.getSession().setAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET, TOTP_SECRET);

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, null, code()));

        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.UAO_PICKER_REQUIRED);
        assertThat(EncryptionUtils.decrypt(storedLogin().getMfaSecret())).isEqualTo(TOTP_SECRET);
        assertThat(lastUsedStep()).as("the code cannot be used again").isEqualTo(NOW.getEpochSecond() / 30);
        assertThat(request.getSession().getAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET))
                .isNull();
    }

    @Test
    @DisplayName("should save the new password when the same login also answers its MFA code")
    void shouldSaveTheNewPassword_whenTheLoginAlsoAnswersItsMfaCode() throws Exception {
        changeLogin(login -> {
            login.setForcePasswordReset(Boolean.TRUE);
            login.setMfaSecret(encrypted(TOTP_SECRET));
        });

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, NEW_PASSWORD, code()));

        assertThat(outcome.reasonCode()).isEqualTo("PASSWORD_UPDATED");
        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.PASSWORD_UPDATED);
        Security saved = storedLogin();
        assertThat(saved.isForcePasswordReset()).isFalse();
        assertThat(securityManager.matchesPassword(NEW_PASSWORD, saved.getPassword())).isTrue();
        assertThat(lastUsedStep()).as("the code cannot be used again").isEqualTo(NOW.getEpochSecond() / 30);
    }

    @Test
    @DisplayName("should allow retry with the same MFA code after a forced reset exceeds 72 UTF-8 bytes")
    void shouldKeepMfaCodeForRetry_whenNewPasswordExceedsBcryptLimit() throws Exception {
        changeLogin(login -> {
            login.setForcePasswordReset(Boolean.TRUE);
            login.setMfaSecret(encrypted(TOTP_SECRET));
        });
        String originalHash = storedLogin().getPassword();
        String mfaCode = code();
        String atLimit = "FAKE-a1!" + "\u00e9".repeat(32); // 8 ASCII bytes plus 32 two-byte characters

        OneIdDirectLoginService.DirectLoginOutcome refused = submit(proof(CURRENT_PASSWORD, atLimit + "x", mfaCode));

        assertThat(refused.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
        assertThat(refused.reasonCode()).isEqualTo("NEW_PASSWORD_TOO_LONG");
        Security unchanged = storedLogin();
        assertThat(unchanged.isForcePasswordReset()).isTrue();
        assertThat(unchanged.getPassword()).isEqualTo(originalHash);

        OneIdDirectLoginService.DirectLoginOutcome retry = submit(proof(CURRENT_PASSWORD, atLimit, mfaCode));

        assertThat(retry.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.PASSWORD_UPDATED);
        assertThat(securityManager.matchesPassword(atLimit, storedLogin().getPassword())).isTrue();
    }

    @Test
    @DisplayName("should set up MFA and save the new password in one step when the login needs both")
    void shouldSetUpMfaAndSaveTheNewPassword_whenTheLoginNeedsBoth() throws Exception {
        changeLogin(login -> login.setForcePasswordReset(Boolean.TRUE));
        request.getSession().setAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET, TOTP_SECRET);

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, NEW_PASSWORD, code()));

        assertThat(outcome.reasonCode()).isEqualTo("PASSWORD_UPDATED");
        Security saved = storedLogin();
        assertThat(saved.isForcePasswordReset()).isFalse();
        assertThat(EncryptionUtils.decrypt(saved.getMfaSecret())).isEqualTo(TOTP_SECRET);
        assertThat(securityManager.matchesPassword(NEW_PASSWORD, saved.getPassword())).isTrue();
    }

    @Test
    @DisplayName("should keep the password and count the attempt when the MFA code is wrong")
    void shouldKeepThePassword_whenTheMfaCodeIsWrong() {
        changeLogin(login -> {
            login.setForcePasswordReset(Boolean.TRUE);
            login.setMfaSecret(encrypted(TOTP_SECRET));
        });

        OneIdDirectLoginService.DirectLoginOutcome outcome =
                submit(proof(CURRENT_PASSWORD, NEW_PASSWORD, "not-a-code"));

        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.RETRYABLE_PROOF_ERROR);
        assertThat(outcome.reasonCode()).isEqualTo("INVALID_MFA_CODE");
        Security saved = storedLogin();
        assertThat(saved.isForcePasswordReset()).isTrue();
        assertThat(securityManager.matchesPassword(CURRENT_PASSWORD, saved.getPassword())).isTrue();
        assertThat(saved.recentMfaFailures(System.currentTimeMillis())).isEqualTo(1);
    }

    @Test
    @DisplayName("should send the user to the administrator, and offer no new set-up, when the stored authenticator cannot be read")
    void shouldSendTheUserToTheAdministrator_whenTheStoredAuthenticatorCannotBeRead() throws Exception {
        changeLogin(login -> login.setMfaSecret(encrypted(TOTP_SECRET)));
        String stored = storedLogin().getMfaSecret();
        // The server's encryption key was replaced after the authenticator was set up.
        setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();

        OneIdDirectLoginService.ChallengeViewState page =
                service.inspectPendingChallenge(request, config, profile, REMOTE_IP);
        assertThat(page.requiresMfaEnrollment()).as("a new authenticator is offered").isFalse();
        assertThat(page.valid()).isFalse();
        assertThat(page.reasonCode()).isEqualTo("MFA_SECRET_UNREADABLE");

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, null, code()));
        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(outcome.reasonCode()).isEqualTo("MFA_SECRET_UNREADABLE");
        assertThat(outcome.supportRef()).isNotBlank();
        assertThat(storedLogin().getMfaSecret()).isEqualTo(stored);
    }

    @Test
    @DisplayName("should end the return from ONE ID with a reference and an audit row when the stored authenticator cannot be read")
    void shouldRefuseTheReturnFromOneId_whenTheStoredAuthenticatorCannotBeRead() throws Exception {
        OneIdTokenCleanupService tokenCleanup = mock(OneIdTokenCleanupService.class);
        assertThat(returnFromOneId(tokenCleanup).status()).as("a login that has no authenticator yet")
                .isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
        changeLogin(login -> login.setMfaSecret(encrypted(TOTP_SECRET)));
        assertThat(returnFromOneId(tokenCleanup).status()).as("a login whose authenticator can be read")
                .isEqualTo(OneIdDirectLoginService.OutcomeStatus.CHALLENGE_REQUIRED);
        long waiting = waitingSignIns();
        // The server's encryption key was replaced after the authenticator was set up.
        setProperty(EncryptionUtils.SECRET_KEY_ENV_VAR, EncryptionUtils.generateSecretKey());
        EncryptionUtils.prepareSecretKeySpec();

        OneIdDirectLoginService.DirectLoginOutcome outcome = returnFromOneId(tokenCleanup);

        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(outcome.reasonCode()).isEqualTo("MFA_SECRET_UNREADABLE");
        assertThat(outcome.supportRef()).isEqualTo("ONEID-FEDCBA9876543210");
        verify(auditService).record(eq(DEPLOYMENT), eq("ONEID_DIRECT_MFA_UNREADABLE"), eq("DENIED"),
                eq("MFA_SECRET_UNREADABLE"), eq(securityNo), isNull(), isNull(), eq(REMOTE_IP), isNull(), any());
        assertThat(waitingSignIns()).as("no sign-in is left waiting for the local proof").isEqualTo(waiting);
        verify(tokenCleanup).quarantineTokens(eq(DEPLOYMENT), isNull(), eq(securityNo), eq(1L), eq(profile), any(),
                eq(false), any());
    }

    @Test
    @DisplayName("should refuse the local proof once ONE ID has reported that the user logged out")
    void shouldRefuseTheLocalProof_afterALogoutNoticeOfOneId() {
        changeLogin(login -> login.setUsingMfa(Boolean.FALSE));
        profile.setInboundBackchannelLogoutEnabled(true);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        when(loader.decryptSecrets(config)).thenReturn(OneIdProfileRuntimeLoader.ProfileSecrets.EMPTY);
        OneIdTokenValidator noticeValidator = mock(OneIdTokenValidator.class);
        when(noticeValidator.verifyLogoutTokenClaims(any(), anyLong(), any(), any(), any())).thenReturn(
                new OneIdVerifiedLogoutToken(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"),
                        OneIdExactBytes.toUtf8Bytes("synthetic-direct-subject"), null, "synthetic-jti",
                        NOW, NOW.plusSeconds(300)));
        OneIdLogoutService logout = transactional(new OneIdLogoutService(loader, grantDao, cleanupDao,
                mock(OneIdTokenCleanupService.class), mock(OneIdAccountLinkService.class), noticeValidator,
                mock(OneIdKeystoreAccess.class), new OneIdFederatedDenyLatch(), auditService, securityDao,
                securityManager, null, Clock.fixed(NOW, ZoneOffset.UTC)));

        String syntheticLogoutJwt = java.util.Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"RS256\",\"kid\":\"k1\",\"typ\":\"logout+jwt\"}"
                        .getBytes(java.nio.charset.StandardCharsets.UTF_8))
                + ".e30.c2ln";
        assertThat(logout.handleBackchannelLogout(syntheticLogoutJwt, REMOTE_IP).httpStatus()).isEqualTo(200);

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, null, null));
        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(outcome.reasonCode()).isEqualTo("NO_PENDING_CHALLENGE");
    }

    /** The user comes back from ONE ID, in a browser session of its own, with one organisation. */
    private OneIdDirectLoginService.DirectLoginOutcome returnFromOneId(OneIdTokenCleanupService tokenCleanup) {
        OneIdUaoService organisations = mock(OneIdUaoService.class);
        when(organisations.resolveInitialUao(any(), any(), any(), any())).thenReturn(new OneIdUaoService.ResolutionResult(
                OneIdUaoService.ResolutionStatus.RESOLVED,
                new OneIdUaoService.UaoOption("2.16.840.1:FAKE-CLINIC", "FAKE Clinic", "LOCAL", true), List.of(), null));
        SecurityInfoManager privileges = mock(SecurityInfoManager.class);
        when(privileges.hasPrivilegeReadOnly(any(), anyString(), anyString(), any())).thenReturn(true);
        OneIdDirectLoginService callback = transactional(new OneIdDirectLoginService(
                linkDao, epochDao, grantDao, cleanupDao, tokenCleanup, organisations, new OneIdRateLimiter(),
                auditService, securityDao, providerDao, roles, securityManager, privileges,
                new MfaManagerImpl(securityDao, securityManager), mock(PrimarySessionCompletionService.class),
                mock(AccountAccessRevocationService.class), (provider, action, content, contentId, ip, data) -> { },
                () -> false, Clock.fixed(NOW, ZoneOffset.UTC)));
        return callback.stageDirectLoginChallenge(
                new MockHttpServletRequest("GET", "/carlos/oneId/callback"), config, profile,
                new OneIdVerifiedTokens(
                        OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"),
                        OneIdExactBytes.toUtf8Bytes("synthetic-direct-subject"),
                        "a1b2c3d4", OneIdExactBytes.toUtf8Bytes("synthetic-sid"), "oneid", null, List.of(),
                        NOW, NOW, NOW.plusSeconds(600), NOW.plusSeconds(600), NOW.plusSeconds(600),
                        "synthetic-jti", null, null, "synthetic-id-token", "synthetic-access-token", null,
                        Set.of("openid")),
                REMOTE_IP);
    }

    private long waitingSignIns() {
        return inTransaction(() -> entityManager.createQuery(
                        "SELECT COUNT(g) FROM OneIdBrowserGrant g WHERE g.securityNo = :securityNo", Long.class)
                .setParameter("securityNo", securityNo).getSingleResult());
    }

    @Test
    @DisplayName("should say that the set-up failed when another window finished it first")
    void shouldRefuseTheSetUp_whenAnotherWindowFinishedItFirst() {
        request.getSession().setAttribute(OneIdDirectLoginService.SESSION_PENDING_MFA_ENROLL_SECRET, TOTP_SECRET);
        String otherWindow = encrypted("234567ABCDEFGHIJKLMNOPQRSTUVWXYZ");
        beforeSavingTheAuthenticator = () -> inOtherTransaction(() -> entityManager
                .createQuery("UPDATE Security s SET s.mfaSecret = :secret WHERE s.id = :securityNo")
                .setParameter("secret", otherWindow).setParameter("securityNo", securityNo).executeUpdate());

        OneIdDirectLoginService.DirectLoginOutcome outcome = submit(proof(CURRENT_PASSWORD, null, currentCode()));

        assertThat(outcome.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(outcome.reasonCode()).isEqualTo("MFA_ENROLLMENT_FAILED");
        assertThat(storedLogin().getMfaSecret()).as("the finished set-up stays").isEqualTo(otherWindow);
    }

    @ParameterizedTest(name = "with local addresses \"{0}\": {1} of 12 passwords are checked")
    @CsvSource({"'', 3", "'203.0.113.', 5"})
    @DisplayName("should check no more passwords than one after another when many arrive together, and answer every request")
    void shouldCheckNoMorePasswords_whenManyArriveTogether(String localAddresses, int allowed) throws Exception {
        setProperty("login_local_ip", localAddresses);
        changeLogin(login -> login.setUsingMfa(Boolean.FALSE));
        int guesses = 12;
        securityManager.holdUntilTogether(guesses);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));

        List<Future<String>> answers = new ArrayList<>();
        List<Throwable> unanswered = new ArrayList<>();
        ExecutorService browsers = Executors.newFixedThreadPool(guesses);
        try {
            for (int guess = 0; guess < guesses; guess++) {
                String password = "FAKE-guess-" + guess;
                answers.add(browsers.submit(() -> postPassword(loader, password)));
            }
            for (Future<String> answer : answers) {
                try {
                    answer.get(60, TimeUnit.SECONDS);
                } catch (ExecutionException e) {
                    unanswered.add(e.getCause());
                }
            }
        } finally {
            browsers.shutdownNow();
        }

        assertThat(securityManager.checkedPasswords()).isEqualTo(allowed);
        assertThat(unanswered).isEmpty();
        // Every request but the ones that may still be corrected on the page leaves a row.
        verify(auditService, times(guesses - (allowed - 1)))
                .record(any(), any(), eq("DENIED"), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    @DisplayName("should leave the sign-in as it is when the check could not wait its turn any longer")
    void shouldKeepTheSignIn_whenTheCheckCouldNotWaitItsTurn() {
        changeLogin(login -> login.setUsingMfa(Boolean.FALSE));
        OneIdDirectLoginService.DirectLoginOutcome late;
        try (OneIdLocalProofReservation inCheck =
                        OneIdLocalProofReservation.reserve(rateLimiter, storedLogin(), REMOTE_IP);
                OneIdLocalProofReservation waited =
                        OneIdLocalProofReservation.reserve(rateLimiter, storedLogin(), REMOTE_IP, 1L)) {
            late = service.submitLocalProof(request, new MockHttpServletResponse(), config, profile,
                    proof(CURRENT_PASSWORD, null, null), REMOTE_IP, waited);
        }

        assertThat(late.status()).isEqualTo(OneIdDirectLoginService.OutcomeStatus.DENIED);
        assertThat(late.reasonCode()).isEqualTo("SIGN_IN_BUSY");
        assertThat(securityManager.checkedPasswords()).isZero();
        assertThat(submit(proof(CURRENT_PASSWORD, null, null)).status())
                .isEqualTo(OneIdDirectLoginService.OutcomeStatus.UAO_PICKER_REQUIRED);
    }

    @Test
    @DisplayName("should accept the right password at the last try allowed")
    void shouldAcceptTheRightPassword_atTheLastTryAllowed() {
        changeLogin(login -> login.setUsingMfa(Boolean.FALSE));

        assertThat(submit(proof("FAKE-guess-1", null, null)).reasonCode()).isEqualTo("INVALID_LOCAL_PASSWORD");
        assertThat(submit(proof("FAKE-guess-2", null, null)).reasonCode()).isEqualTo("INVALID_LOCAL_PASSWORD");
        assertThat(submit(proof(CURRENT_PASSWORD, null, null)).status())
                .isEqualTo(OneIdDirectLoginService.OutcomeStatus.UAO_PICKER_REQUIRED);
    }

    /** Posts the challenge form as a browser does, in the session of the pending sign-in. */
    private String postPassword(OneIdProfileRuntimeLoader loader, String password) throws Exception {
        MockHttpServletRequest post = new MockHttpServletRequest("POST", "/carlos/oneId/directChallenge");
        post.setContextPath("/carlos");
        post.setServletPath("/oneId/directChallenge");
        post.setRemoteAddr(REMOTE_IP);
        post.setSession(request.getSession());
        post.setParameter("localPassword", password);
        try (PageServletFixture pages = PageServletFixture.with(mock(SecurityInfoManager.class),
                OneIdDirectChallengeController.class, () -> new OneIdDirectChallengeController(
                        new OneIdFeatureAvailability(() -> "ON"), providerOf(loader), providerOf(service),
                        providerOf(mock(PrimarySessionCompletionService.class))))) {
            MockHttpServletResponse answer = pages.send(post);
            assertThat(answer.getStatus()).isLessThan(400);
            return answer.getForwardedUrl();
        }
    }

    private OneIdDirectLoginService.DirectLoginOutcome submit(OneIdDirectLoginService.ChallengeSubmission proof) {
        try (OneIdLocalProofReservation reservation = service.reserveLocalProof(request, config, REMOTE_IP)) {
            return service.submitLocalProof(
                    request, new MockHttpServletResponse(), config, profile, proof, REMOTE_IP, reservation);
        }
    }

    private static OneIdDirectLoginService.ChallengeSubmission proof(
            String password, String newPassword, String mfaCode) {
        return new OneIdDirectLoginService.ChallengeSubmission(
                password, newPassword, newPassword, null, mfaCode, true, false, null);
    }

    private static String code() throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(new Base32().decode(TOTP_SECRET), "HmacSHA1"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(NOW.getEpochSecond() / 30).array());
        int truncated = ByteBuffer.wrap(hash, hash[hash.length - 1] & 0x0F, Integer.BYTES).getInt() & 0x7FFFFFFF;
        return String.format(Locale.ROOT, "%06d", truncated % 1_000_000);
    }

    private static String currentCode() {
        try {
            return code();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Integer persistLinkedLogin() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        provider.setLastName("FAKE-Clinician");
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        provider.setSex("F");
        provider.setSpecialty("");
        provider.setStatus("1");
        entityManager.persist(provider);

        Security login = new Security();
        login.setUserName("fakedirect");
        login.setProviderNo(PROVIDER_NO);
        login.setPassword(securityManager.encodePassword(CURRENT_PASSWORD));
        login.setBExpireset(0);
        login.setBLocallockset(0);
        login.setBRemotelockset(0);
        login.setForcePasswordReset(Boolean.FALSE);
        login.setUsingMfa(Boolean.TRUE);
        entityManager.persist(login);
        entityManager.flush();

        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(config.getDeploymentId());
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-direct-subject"));
        link.setSecurityNo(login.getSecurityNo());
        link.setExpectedProviderNo(PROVIDER_NO);
        link.setLinkGeneration(1L);
        link.setSubjectFingerprint("a1b2c3d4" + "0".repeat(56));
        link.setEnrollmentVerificationMode(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
        link.setLinkedAt(NOW.minusSeconds(3600));
        entityManager.persist(link);

        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setDeploymentId(config.getDeploymentId());
        grant.setGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(HANDLE)));
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setStatus(OneIdDirectLoginService.GRANT_STATUS_PENDING_LOCAL_PROOF);
        grant.setSecurityNo(login.getSecurityNo());
        grant.setExpectedProviderNo(PROVIDER_NO);
        grant.setLinkGeneration(1L);
        grant.setAccountGeneration(1L);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(config.getDirectModeGeneration());
        grant.setIssuerExact(link.getIssuerExact());
        grant.setSubjectExact(link.getSubjectExact());
        grant.setBrokerIat(NOW);
        grant.setIdleExpiresAt(NOW.plusSeconds(600));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        grant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        grant.setCreatedAt(NOW);
        grant.setUpdatedAt(NOW);
        entityManager.persist(grant);
        return login.getSecurityNo();
    }

    private void changeLogin(LoginChange change) {
        inTransaction(() -> {
            change.applyTo(entityManager.find(Security.class, securityNo));
            return null;
        });
    }

    private Security storedLogin() {
        return inTransaction(() -> {
            Security login = entityManager.find(Security.class, securityNo);
            entityManager.refresh(login);
            return login;
        });
    }

    private Long lastUsedStep() {
        return inTransaction(() -> ((Number) entityManager.createNativeQuery(
                        "SELECT last_used_totp_step FROM security WHERE security_no = ?1")
                .setParameter(1, securityNo).getSingleResult()).longValue());
    }

    private static String encrypted(String secret) {
        try {
            return EncryptionUtils.encrypt(secret);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void setProperty(String name, String value) {
        if (!previousProperties.containsKey(name)) {
            previousProperties.put(name, CarlosProperties.getInstance().get(name));
        }
        CarlosProperties.getInstance().setProperty(name, value);
    }

    private <T> T inTransaction(java.util.function.Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(status -> work.get());
    }

    private <T> T inOtherTransaction(java.util.function.Supplier<T> work) {
        TransactionTemplate other = new TransactionTemplate(transactionManager);
        other.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return other.execute(status -> work.get());
    }

    /** Creates a bean the test context does not define, with its dependencies and its transactions. */
    @SuppressWarnings("unchecked")
    private <T> T transactionalBean(Class<T> type) {
        var beans = applicationContext.getAutowireCapableBeanFactory();
        return (T) beans.applyBeanPostProcessorsAfterInitialization(beans.createBean(type), type.getName());
    }

    /** Runs the annotated transactions of {@code target} with MariaDB's default isolation level. */
    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(
                new RepeatableReadByDefault(transactionManager), new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }

    /** Counts the password checks and holds them back for a moment, until as many as expected run together. */
    public static class CountingSecurityManager extends SecurityManager {
        private final AtomicInteger checked = new AtomicInteger();
        private volatile CountDownLatch together = new CountDownLatch(0);

        public void holdUntilTogether(int checks) {
            checked.set(0);
            together = new CountDownLatch(checks);
        }

        public int checkedPasswords() {
            return checked.get();
        }

        @Override
        public boolean matchesPassword(CharSequence rawPassword, String encodedPassword) {
            checked.incrementAndGet();
            together.countDown();
            try {
                together.await(300, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            return super.matchesPassword(rawPassword, encodedPassword);
        }
    }

    @FunctionalInterface
    private interface LoginChange {
        void applyTo(Security login);
    }

    private record RepeatableReadByDefault(PlatformTransactionManager target) implements PlatformTransactionManager {
        @Override
        public TransactionStatus getTransaction(TransactionDefinition requested) {
            DefaultTransactionDefinition definition = new DefaultTransactionDefinition(requested);
            if (requested.getIsolationLevel() == TransactionDefinition.ISOLATION_DEFAULT) {
                definition.setIsolationLevel(TransactionDefinition.ISOLATION_REPEATABLE_READ);
            }
            return target.getTransaction(definition);
        }

        @Override
        public void commit(TransactionStatus status) {
            target.commit(status);
        }

        @Override
        public void rollback(TransactionStatus status) {
            target.rollback(status);
        }
    }
}
