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
package io.github.carlos_emr.carlos.integration.oneid.web;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdCryptoContext;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAuthAttemptDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLinkHistory;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAuthAttempt;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenExchangeClient;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountNameResolver;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdNotificationOutboxService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdStepUpService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdSupervisedLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdTokenCleanupService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.FormSubmissionGuard;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpSession;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static io.github.carlos_emr.carlos.test.support.ControllerFactory.providerOf;

/**
 * Linking a ONE ID through the two real pages and the real tables, from an empty
 * {@code oneid_security_epoch}: the clinician's confirmation page and the recovery page of the
 * person who confirms them. With the profile as it is delivered, CARLOS cannot tell when the user
 * last signed in to ONE ID, so the clinician alone may not finish the link.
 *
 * <p>Runs on H2, and on a migrated MariaDB when the opt-in variables of
 * {@code MariaDbDaoTestContextInitializer} are set. FAKE data only.</p>
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@DisplayName("Linking a ONE ID with another person's confirmation")
class OneIdSupervisedLinkIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-deployment";
    private static final String FINGERPRINT = "a1b2c3d4" + "0".repeat(56);
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Autowired private SecurityDao securityDao;
    @Autowired private ProviderDao providerDao;
    @Autowired private OneIdSecurityEpochDao epochDao;
    @Autowired private OneIdAccountLinkDao linkDao;
    @Autowired private OneIdAccountLinkHistoryDao historyDao;
    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao cleanupDao;
    @Autowired private OneIdSecurityAuditDao auditDao;
    @Autowired private OneIdNotificationOutboxDao outboxDao;
    @Autowired private OneIdAuthAttemptDao attemptDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final MockHttpSession cliniciansSession = new MockHttpSession();
    private final OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
    private OneIdEnvelopeCipher cipher;
    private OneIdAccountLinkService linkService;
    private OneIdAuthorizationFlowService flowService;
    private OneIdSupervisedLinkService supervisedLinkService;
    private OneIdSecurityAuditService auditService;
    private Security clinician;
    private Security operator;
    private Long attemptId;

    @BeforeEach
    void signInToOneIdAsTheClinician() {
        clinician = persistUser("900101", "FAKE-Clinician", "fakeclinician");
        operator = persistUser("900102", "FAKE-Operator", "fakeoperator");

        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        when(loader.getTrustRoots()).thenReturn(roots);

        Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
        cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, new SecureRandom()));
        auditService = new OneIdSecurityAuditService(auditDao, clock);
        OneIdAccountLinkService.StrictLogWriter log = mock(OneIdAccountLinkService.StrictLogWriter.class);
        linkService = new OneIdAccountLinkService(securityDao, epochDao, linkDao, historyDao, grantDao, cleanupDao,
                auditService, new OneIdNotificationOutboxService(outboxDao, cipher, clock), log, clock);
        flowService = new OneIdAuthorizationFlowService(loader, attemptDao, mock(OneIdRateLimiter.class), cipher,
                mock(OneIdKeystoreAccess.class), mock(OneIdTokenExchangeClient.class), mock(OneIdTokenValidator.class),
                mock(OneIdTokenCleanupService.class), mock(OneIdDirectLoginService.class),
                mock(OneIdStepUpService.class), auditService, clock);
        supervisedLinkService = new OneIdSupervisedLinkService(
                flowService, linkService, epochDao, securityDao, providerDao, auditService, log);

        attemptId = persistStagedSignIn(clinician);
        cliniciansSession.setAttribute(OneIdAuthorizationFlowService.SESSION_STAGED_LINK_ATTEMPT_ID, attemptId);
        cliniciansSession.setAttribute(OneIdLinkStartController.SESSION_LOCAL_REAUTH_AT, NOW.minusSeconds(60));
    }

    @Test
    @DisplayName("should link an ordinary clinician after a person with the recovery right confirmed them")
    void shouldLinkAnOrdinaryClinician_afterAnotherPersonConfirmedThem() throws Exception {
        try (OneIdActionScenario page = openConfirmPage()) {
            assertThat(page.request.getAttribute("oneIdLinkNeedsOperator")).isEqualTo(Boolean.TRUE);
            assertThat(page.request.getAttribute("oneIdLinkCheckCode")).isEqualTo("A1B2-C3D4");
        }

        try (OneIdActionScenario page = recoveryPage(operator, "GET")) {
            assertThat(waitingLinks(page)).singleElement().satisfies(waiting -> {
                assertThat(waiting.attemptId()).isEqualTo(attemptId);
                assertThat(waiting.userName()).isEqualTo("fakeclinician");
                assertThat(waiting.providerName()).isEqualTo("FAKE-Clinician, FAKE");
                assertThat(waiting.notificationEmail()).isNull();
                assertThat(waiting.confirmed()).isFalse();
            });
        }
        try (OneIdActionScenario page = confirmAs(operator, "a1b2 c3d4", "fake.clinician@example.invalid")) {
            assertThat(page.request.getAttribute("oneIdLinkRequestConfirmed")).isEqualTo(Boolean.TRUE);
            assertThat(waitingLinks(page)).singleElement()
                    .satisfies(waiting -> assertThat(waiting.confirmed()).isTrue());
        }

        String token;
        try (OneIdActionScenario page = openConfirmPage()) {
            assertThat(page.request.getAttribute("oneIdLinkNeedsOperator")).isEqualTo(Boolean.FALSE);
            token = (String) page.request.getAttribute("oneIdFormSubmissionToken");
        }
        assertThat(pressConfirm(token)).isEqualTo("/carlos/provider/oneIdAccount");

        entityManager.flush();
        entityManager.clear();
        OneIdAccountLink link = linkDao
                .findByDeploymentAndSecurityNo(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT), clinician.getSecurityNo())
                .orElseThrow();
        assertThat(link.getExpectedProviderNo()).isEqualTo("900101");
        assertThat(link.getEnrollmentVerificationMode())
                .isEqualTo(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
        assertThat(link.getVerifiedBySecurityNo()).isEqualTo(operator.getSecurityNo());
        assertThat(epochDao.findBySecurityNo(clinician.getSecurityNo()).orElseThrow().getVerifiedNotificationEmail())
                .isEqualTo("fake.clinician@example.invalid");
        assertThat(attemptDao.find(attemptId).getEncryptedStagedPayload()).isNull();
        assertThat(entityManager.createQuery("SELECT o.securityNo FROM OneIdNotificationOutbox o", Integer.class)
                .getResultList()).containsExactly(clinician.getSecurityNo());
    }

    @Test
    @DisplayName("should keep the account unlinked while nobody has confirmed the clinician")
    void shouldKeepTheAccountUnlinked_whenNobodyConfirmed() throws Exception {
        String token;
        try (OneIdActionScenario page = openConfirmPage()) {
            token = (String) page.request.getAttribute("oneIdFormSubmissionToken");
        }

        String supportRef = refusedWith("AMBIENT_SSO_VERIFICATION_REQUIRED", pressConfirm(token));

        assertNotLinked();
        assertThat(auditDao.findFiltered(
                OneIdExactBytes.toUtf8Bytes(DEPLOYMENT), clinician.getSecurityNo(), null, supportRef, 0, 10))
                .singleElement().satisfies(refusal -> {
                    assertThat(refusal.getEventType()).isEqualTo("ACCOUNT_LINK_REFUSED");
                    assertThat(refusal.getOutcome()).isEqualTo("DENIED");
                    assertThat(refusal.getReasonCode()).isEqualTo("AMBIENT_SSO_VERIFICATION_REQUIRED");
                    assertThat(refusal.getActorSecurityNo()).isEqualTo(clinician.getSecurityNo());
                });
    }

    @Test
    @DisplayName("should still say why the link was refused when the refusal cannot be recorded")
    void shouldStillNameTheReason_whenTheRefusalCannotBeRecorded() throws Exception {
        String token;
        try (OneIdActionScenario page = openConfirmPage()) {
            token = (String) page.request.getAttribute("oneIdFormSubmissionToken");
        }
        auditService = new OneIdSecurityAuditService(auditDao, Clock.systemUTC()) {
            @Override
            public String record(String deploymentId, String eventType, String outcome, String reasonCode,
                    Integer securityNo, Integer actorSecurityNo, Long grantId, String clientIp, String supportRef,
                    String detailSummary) {
                throw new IllegalStateException("synthetic audit failure");
            }
        };

        assertThat(pressConfirm(token)).isEqualTo("/carlos/oneId/status?reason=AMBIENT_SSO_VERIFICATION_REQUIRED");
    }

    @Test
    @DisplayName("should not let a person with the recovery right confirm the link of their own account")
    void shouldRefuseTheConfirmation_forTheOperatorsOwnAccount() throws Exception {
        try (OneIdActionScenario page = recoveryPage(clinician, "GET")) {
            assertThat(waitingLinks(page)).isEmpty();
        }
        try (OneIdActionScenario page = confirmAs(clinician, "A1B2-C3D4", "fake.clinician@example.invalid")) {
            assertThat(page.request.getAttribute("oneIdRecoveryErrorKey"))
                    .isEqualTo("oneid.admin.recovery.linkRequest.ownRequest");
        }
        assertNotLinked();
        assertThat(epochDao.findBySecurityNo(clinician.getSecurityNo())).isEmpty();
    }

    @Test
    @DisplayName("should refuse a check code that is not the one on the clinician's screen, and record nothing")
    void shouldRefuseTheConfirmation_whenTheCheckCodeIsAnother() throws Exception {
        for (String code : new String[] {null, "", "A1B2", "A1B2-C3D5"}) {
            try (OneIdActionScenario page = confirmAs(operator, code, "fake.clinician@example.invalid")) {
                assertThat(page.request.getAttribute("oneIdRecoveryErrorKey"))
                        .isEqualTo("oneid.admin.recovery.linkRequest.wrongCode");
                assertThat(waitingLinks(page)).singleElement()
                        .satisfies(waiting -> assertThat(waiting.confirmed()).isFalse());
            }
        }
        assertThat(epochDao.findBySecurityNo(clinician.getSecurityNo())).isEmpty();
    }

    @Test
    @DisplayName("should ask for the notification address when the account has none, and keep a recorded one")
    void shouldAskForTheAddress_onlyWhenTheAccountHasNone() throws Exception {
        for (String address : new String[] {null, " ", "not-an-address", "a".repeat(64) + "@"
                + "b".repeat(186) + ".invalid"}) {
            try (OneIdActionScenario page = confirmAs(operator, "A1B2-C3D4", address)) {
                assertThat(page.request.getAttribute("oneIdRecoveryErrorKey"))
                        .isEqualTo("oneid.admin.recovery.linkRequest.addressRequired");
            }
        }
        linkService.recordVerifiedNotificationContact(
                clinician.getSecurityNo(), "fake.recorded@example.invalid", null, "ONEID-TEST");

        try (OneIdActionScenario page = confirmAs(operator, "A1B2-C3D4", " ")) {
            assertThat(page.request.getAttribute("oneIdLinkRequestConfirmed")).isEqualTo(Boolean.TRUE);
        }

        assertThat(epochDao.findBySecurityNo(clinician.getSecurityNo()).orElseThrow().getVerifiedNotificationEmail())
                .isEqualTo("fake.recorded@example.invalid");
    }

    @Test
    @DisplayName("should say that the request has ended when the clinician cancelled it or its time is over")
    void shouldSayTheRequestHasEnded_whenItIsNoLongerWaiting() throws Exception {
        flowService.eraseStagedLinkAttempt(attemptId, false);
        entityManager.flush();
        entityManager.clear();

        try (OneIdActionScenario page = confirmAs(operator, "A1B2-C3D4", "fake.clinician@example.invalid")) {
            assertThat(page.request.getAttribute("oneIdRecoveryErrorKey"))
                    .isEqualTo("oneid.admin.recovery.linkRequest.ended");
            assertThat(waitingLinks(page)).isEmpty();
        }
        OneIdAuthAttempt late = attemptDao.find(persistStagedSignIn(clinician, "6", NOW.minusSeconds(300)));
        try (OneIdActionScenario page = recoveryPage(operator, "GET")) {
            assertThat(late.getExpiresAt()).isAfter(NOW);
            assertThat(waitingLinks(page)).as("the password was entered five minutes ago").isEmpty();
        }
    }

    @ParameterizedTest(name = "reason {0}")
    @ValueSource(strings = {"CREDENTIAL_LOST", "ACCOUNT_COMPROMISE", "STAFF_DEPARTURE", "ADMIN_RECOVERY"})
    @DisplayName("should cut the link of a colleague's account for every reason the recovery page offers")
    void shouldCutTheLink_forEveryReasonThePageOffers(String reason) throws Exception {
        persistLink(clinician);

        try (OneIdActionScenario page = unlinkAs(operator, reason)) {
            assertThat(page.request.getAttribute("oneIdRecoverySuccess")).isEqualTo(Boolean.TRUE);
            assertThat((String) page.request.getAttribute("oneIdSupportRef")).startsWith("ONEID-");
            assertThat(page.request.getAttribute("oneIdRecoveryErrorKey")).isNull();
        }

        assertNotLinked();
        assertThat(entityManager.createQuery("SELECT h FROM OneIdAccountLinkHistory h", OneIdAccountLinkHistory.class)
                .getResultList()).singleElement().satisfies(entry -> {
                    assertThat(entry.getEventType()).isEqualTo("EMERGENCY_UNLINKED");
                    assertThat(entry.getReasonCode()).isEqualTo(reason);
                    assertThat(entry.getActorSecurityNo()).isEqualTo(operator.getSecurityNo());
                });
    }

    @Test
    @DisplayName("should name the linked accounts, so that nobody has to know a security number")
    void shouldNameTheLinkedAccounts_forTheRecoveryPage() throws Exception {
        persistLink(clinician);

        try (OneIdActionScenario page = recoveryPage(operator, "GET")) {
            assertThat(page.request.getAttribute("oneIdAccountNames"))
                    .isEqualTo(Map.of(clinician.getSecurityNo(), "FAKE-Clinician, FAKE (fakeclinician)"));
        }
    }

    @Test
    @DisplayName("should say on the page that the account has no link when there is none to cut")
    void shouldSayThatThereIsNoLink_whenTheAccountHasNone() throws Exception {
        try (OneIdActionScenario page = unlinkAs(operator, "CREDENTIAL_LOST")) {
            assertThat(page.request.getAttribute("oneIdRecoveryErrorKey"))
                    .isEqualTo("oneid.admin.recovery.unlink.noLink");
            assertThat(page.request.getAttribute("oneIdRecoverySuccess")).isNull();
            assertThat(waitingLinks(page)).hasSize(1);
        }
    }

    private void persistLink(Security account) {
        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-subject"));
        link.setSubjectFingerprint(FINGERPRINT);
        link.setSecurityNo(account.getSecurityNo());
        link.setExpectedProviderNo(account.getProviderNo());
        link.setEnrollmentVerificationMode(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
        link.setLinkedAt(NOW);
        entityManager.persist(link);
    }

    /** The support reference the refused user was sent to the status page with. */
    private static String refusedWith(String reason, String location) {
        assertThat(location).startsWith("/carlos/oneId/status?reason=" + reason + "&ref=ONEID-");
        return location.substring(location.indexOf("&ref=") + "&ref=".length());
    }

    private void assertNotLinked() {
        entityManager.flush();
        entityManager.clear();
        assertThat(linkDao.findByDeploymentAndSecurityNo(
                OneIdExactBytes.toUtf8Bytes(DEPLOYMENT), clinician.getSecurityNo())).isEmpty();
    }

    @SuppressWarnings("unchecked")
    private static List<OneIdSupervisedLinkService.WaitingLink> waitingLinks(OneIdActionScenario page) {
        return (List<OneIdSupervisedLinkService.WaitingLink>) page.request.getAttribute("oneIdWaitingLinks");
    }

    private OneIdActionScenario openConfirmPage() throws Exception {
        OneIdActionScenario page = new OneIdActionScenario("GET");
        try {
            page.signInAs(clinician);
            page.grantOnly("_oneid.use", "w");
            page.request.setSession(cliniciansSession);
            assertThat(confirmAction(page).execute(page.request, page.response, new OneIdLinkConfirmForm())).isEqualTo(PageSupport.SUCCESS);
            return page;
        } catch (Exception | AssertionError failure) {
            page.close();
            throw failure;
        }
    }

    private String pressConfirm(String token) throws Exception {
        try (OneIdActionScenario page = new OneIdActionScenario("POST")) {
            page.signInAs(clinician);
            page.grantOnly("_oneid.use", "w");
            page.request.setSession(cliniciansSession);
            page.request.setParameter(FormSubmissionGuard.PARAMETER, token);
            OneIdLinkConfirmController action = confirmAction(page);
            OneIdLinkConfirmForm form = new OneIdLinkConfirmForm();
            form.setDecision("confirm");
            assertThat(action.execute(page.request, page.response, form)).isEqualTo(PageSupport.NONE);
            assertThat(page.response.getStatus()).isEqualTo(303);
            return page.response.getHeader("Location");
        }
    }

    private OneIdLinkConfirmController confirmAction(OneIdActionScenario page) {
        return new OneIdLinkConfirmController(
                page.securityInfoManager, OneIdActionScenario.ontario(), providerOf(loader), providerOf(flowService), providerOf(linkService),
                providerOf(auditService));
    }

    private OneIdActionScenario confirmAs(Security user, String checkCode, String address) throws Exception {
        OneIdActionScenario page = new OneIdActionScenario("POST");
        page.request.setParameter("operation", "confirmLink");
        page.request.setParameter("attemptId", String.valueOf(attemptId));
        page.request.setParameter("ownOneIdSeen", "true");
        if (checkCode != null) {
            page.request.setParameter("checkCode", checkCode);
        }
        if (address != null) {
            page.request.setParameter("notificationEmail", address);
        }
        return run(page, user);
    }

    private OneIdActionScenario unlinkAs(Security user, String reason) throws Exception {
        OneIdActionScenario page = new OneIdActionScenario("POST");
        page.request.setParameter("operation", "emergencyUnlink");
        page.request.setParameter("reason", reason);
        page.request.setParameter("targetSecurityNo", String.valueOf(clinician.getSecurityNo()));
        return run(page, user);
    }

    private OneIdActionScenario recoveryPage(Security user, String method) throws Exception {
        return run(new OneIdActionScenario(method), user);
    }

    private OneIdActionScenario run(OneIdActionScenario page, Security user) throws Exception {
        try {
            page.signInAs(user);
            page.grantOnly("_admin.oneid.recovery", "w");
            assertThat(newController(OneIdAdminRecoveryController.class, OneIdActionScenario.ontario(), page.securityInfoManager, loader,
                    linkDao, linkService, mock(OneIdLifecycleInvalidationService.class), supervisedLinkService,
                    new OneIdAccountNameResolver(securityDao, providerDao))
                    .execute(page.request, page.response)).isEqualTo(PageSupport.SUCCESS);
            return page;
        } catch (Exception | AssertionError failure) {
            // The static mocks left open would fail every later test of the thread.
            page.close();
            throw failure;
        }
    }

    private Security persistUser(String providerNo, String lastName, String userName) {
        Provider provider = new Provider();
        provider.setProviderNo(providerNo);
        provider.setLastName(lastName);
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        provider.setSex("");
        provider.setSpecialty("");
        provider.setStatus("1");
        entityManager.persist(provider);
        Security security = new Security();
        security.setUserName(userName);
        security.setPassword("FAKE-not-a-hash");
        security.setProviderNo(providerNo);
        security.setBExpireset(0);
        security.setBLocallockset(0);
        security.setBRemotelockset(0);
        entityManager.persist(security);
        entityManager.flush();
        return security;
    }

    private Long persistStagedSignIn(Security user) {
        return persistStagedSignIn(user, "5", NOW.minusSeconds(60));
    }

    private Long persistStagedSignIn(Security user, String digit, Instant launchedAt) {
        String stateSha = digit.repeat(64);
        OneIdAuthAttempt attempt = new OneIdAuthAttempt();
        attempt.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
        attempt.setAttemptHex8(digit.repeat(8));
        attempt.setFlowType(OneIdAuthorizationFlowService.FLOW_LINK);
        attempt.setStatus(OneIdAuthorizationFlowService.STATUS_PENDING_LINK_CONFIRM);
        attempt.setCorrelationCookieSha256("1".repeat(64));
        attempt.setStateSha256(stateSha);
        attempt.setClientIpSha256("2".repeat(64));
        attempt.setIntendedSecurityNo(user.getSecurityNo());
        attempt.setIntendedProviderNo(user.getProviderNo());
        attempt.setProfileGeneration(1L);
        attempt.setExpectedIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        attempt.setExpectedClientId("synthetic-client");
        attempt.setReturnDestination("ONEID_LINK_CONFIRM");
        attempt.setRequestedScopes("openid");
        attempt.setEncryptedPkceVerifier("sealed");
        attempt.setEncryptedNonce("sealed");
        attempt.setCreatedAt(launchedAt);
        attempt.setExpiresAt(NOW.plusSeconds(280));
        attempt.setEncryptedStagedPayload(cipher.seal(
                new OneIdCryptoContext(DEPLOYMENT, "oneid_auth_attempt", "encrypted_staged_payload", stateSha,
                        "staged_link"),
                "{\"issuerB64\":\"" + base64("https://issuer.example.invalid") + "\",\"subjectB64\":\""
                        + base64("synthetic-subject") + "\",\"subjectFingerprint\":\"" + FINGERPRINT
                        + "\",\"upstreamIdp\":\"ONEID\",\"amr\":[],\"brokerIat\":" + NOW.getEpochSecond() + "}"));
        entityManager.persist(attempt);
        entityManager.flush();
        return attempt.getId();
    }

    private static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
