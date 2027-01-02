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
package io.github.carlos_emr.carlos.integration.oneid.service;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdUaoAuthority;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdUaoAuthorityDao;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdAuthorityMode;
import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.service.ProviderManager;
import io.github.carlos_emr.carlos.commn.dao.ProviderPreferenceDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfileValidator;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdSchemaReadinessVerifier;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdEnvelopeCipher;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdConsumedTokenJtiDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdNotificationOutboxDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityAuditDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdVerifiedTokens;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityAudit;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdJwksCacheService;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileConfigService.ConfigActionOutcome;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader.ProfileSecrets;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.file.Path;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.RSAPublicKey;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * The ONE ID security audit says that something was done only when it was: a change that the database
 * takes back takes its audit entry with it. Real tables and real transactions, because a mocked DAO
 * cannot show what a rollback leaves behind. Runs on H2, and on MariaDB when the opt-in variables of
 * {@code MariaDbDaoTestContextInitializer} are set. FAKE data only.
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@DisplayName("ONE ID security audit and the transaction of the change it records")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OneIdAuditTransactionIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-audit-deployment";
    private static final byte[] DEPLOYMENT_BYTES = OneIdExactBytes.toUtf8Bytes(DEPLOYMENT);
    private static final String PROVIDER_NO = "900161";
    private static final String LOGOUT_JTI = "synthetic-audit-logout-jti";
    private static final String HANDLE = "synthetic-facility-handle";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Autowired private SecurityDao securityDao;
    @Autowired private OneIdSecurityEpochDao epochDao;
    @Autowired private OneIdAccountLinkDao linkDao;
    @Autowired private OneIdAccountLinkHistoryDao historyDao;
    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao cleanupDao;
    @Autowired private OneIdConsumedTokenJtiDao receiptDao;
    @Autowired private OneIdSecurityAuditDao auditDao;
    @Autowired private OneIdNotificationOutboxDao outboxDao;
    @Autowired private OneIdProfileConfigDao configDao;
    @Autowired private OneIdUaoAuthorityDao authorityDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final OneIdEnvelopeCipher cipher = new OneIdEnvelopeCipher(OneIdKeyring.generate(1, new SecureRandom()));
    private OneIdSecurityAuditService auditService;
    private Integer securityNo;

    @BeforeEach
    void createALogin() {
        auditService = transactional(new OneIdSecurityAuditService(auditDao, clock));
        securityNo = inTransaction(this::persistLogin);
    }

    @AfterEach
    void removeEverything() {
        inTransaction(() -> {
            for (String entity : List.of("OneIdNotificationOutbox", "OneIdAccountLinkHistory", "OneIdSecurityAudit",
                    "OneIdBrowserGrant", "OneIdAccountLink", "OneIdProfileConfig")) {
                entityManager.createQuery("DELETE FROM " + entity + " e WHERE e.deploymentId = :deployment")
                        .setParameter("deployment", DEPLOYMENT_BYTES).executeUpdate();
            }
            entityManager.createQuery("DELETE FROM OneIdConsumedTokenJti e WHERE e.tokenUse = 'LOGOUT' AND e.jtiExact = :jti")
                    .setParameter("jti", OneIdExactBytes.toUtf8Bytes(LOGOUT_JTI)).executeUpdate();
            entityManager.createQuery("DELETE FROM OneIdUaoAuthority a WHERE a.providerNo = :providerNo")
                    .setParameter("providerNo", PROVIDER_NO).executeUpdate();
            entityManager.createQuery("DELETE FROM OneIdSecurityEpoch e WHERE e.securityNo = :securityNo")
                    .setParameter("securityNo", securityNo).executeUpdate();
            entityManager.createQuery("DELETE FROM Security s WHERE s.id = :securityNo")
                    .setParameter("securityNo", securityNo).executeUpdate();
            entityManager.remove(entityManager.find(Provider.class, PROVIDER_NO));
            return null;
        });
    }

    @Test
    @DisplayName("should record no link when the notice about it cannot be stored and the link is taken back")
    void shouldRecordNoLink_whenTheLinkIsTakenBack() {
        OneIdNotificationOutboxService brokenOutbox = mock(OneIdNotificationOutboxService.class);
        when(brokenOutbox.enqueueInTransaction(any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic notice failure"));

        var service = linkService(historyDao, brokenOutbox);
        var link = supervisedLink();
        assertThatThrownBy(() -> service.confirmAndCreateLink(link))
                .hasMessage("synthetic notice failure");

        assertThat(storedLink()).isEmpty();
        assertThat(auditedEvents()).isEmpty();
    }

    @Test
    @DisplayName("should not record that a lost credential was removed while its link still works")
    void shouldRecordNoUnlink_whenTheLinkStaysBecauseOfAFailure() {
        inTransaction(this::persistLink);
        OneIdAccountLinkHistoryDao brokenHistory = mock(OneIdAccountLinkHistoryDao.class);
        doThrow(new IllegalStateException("synthetic history failure")).when(brokenHistory).persist(any());

        var service = linkService(brokenHistory, outboxService());
        var unlink = emergencyUnlink();
        assertThatThrownBy(() -> service.unlinkAccount(unlink))
                .hasMessage("synthetic history failure");

        assertThat(storedLink()).isPresent();
        assertThat(auditedEvents()).isEmpty();
    }

    @Test
    @DisplayName("should record a link and its removal once each when they are stored")
    void shouldRecordTheLinkAndItsRemoval_whenTheyAreStored() {
        OneIdAccountLinkService service = linkService(historyDao, outboxService());

        service.confirmAndCreateLink(supervisedLink());
        assertThat(auditedEvents()).containsExactly("ACCOUNT_LINKED SUCCESS");
        service.unlinkAccount(emergencyUnlink());

        assertThat(storedLink()).isEmpty();
        assertThat(auditedEvents()).containsExactly("ACCOUNT_LINKED SUCCESS", "EMERGENCY_UNLINKED SUCCESS");
    }

    @Test
    @DisplayName("should record no change of the ONE ID settings that the database takes back")
    void shouldRecordNoSettingsChange_whenItIsTakenBack() {
        OneIdProfileConfigService settings = settingsService();
        List<Supplier<ConfigActionOutcome>> changes = List.of(
                () -> settings.saveDraft(0L, completeDraft(), ProfileSecrets.EMPTY, 1, PROVIDER_NO, "192.0.2.7"),
                () -> settings.validateDraft(false, 1, "192.0.2.7"),
                () -> settings.activateDraft(false, 1, PROVIDER_NO, "192.0.2.7"),
                () -> settings.updateModeSwitches(true, true, false, 1, PROVIDER_NO, "192.0.2.7"));
        List<String> recorded = List.of("ONEID_CONFIG_DRAFT_SAVED SUCCESS", "ONEID_CONFIG_VALIDATED SUCCESS",
                "ONEID_CONFIG_ACTIVATED SUCCESS", "ONEID_MODES_UPDATED SUCCESS");

        for (int i = 0; i < changes.size(); i++) {
            assertSucceeds(takenBack(changes.get(i)));
            assertThat(auditedEvents()).as("after a change that was taken back")
                    .containsExactlyElementsOf(recorded.subList(0, i));

            assertSucceeds(changes.get(i).get());
            assertThat(auditedEvents()).as("after the same change was stored")
                    .containsExactlyElementsOf(recorded.subList(0, i + 1));
        }
    }

    @Test
    @DisplayName("should keep the record of refused settings when the caller's transaction is taken back")
    void shouldKeepTheRefusal_whenTheCallersWorkIsTakenBack() {
        OneIdProfileConfigService settings = settingsService();
        OneIdRegistrationProfile incomplete = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        settings.saveDraft(0L, incomplete, ProfileSecrets.EMPTY, 1, PROVIDER_NO, "192.0.2.7");

        assertThat(takenBack(() -> settings.validateDraft(false, 1, "192.0.2.7")).success()).isFalse();

        assertThat(auditedEvents()).containsExactly(
                "ONEID_CONFIG_DRAFT_SAVED SUCCESS", "ONEID_CONFIG_VALIDATE_FAILED DENIED");
    }

    @Test
    @DisplayName("should record no sign-in at a facility that the database takes back")
    void shouldRecordNoFacility_whenTheSelectionIsTakenBack() {
        inTransaction(() -> {
            persistLink();
            return persistGrantWaitingForTheFacility();
        });
        PrimarySessionCompletionService sessions = transactional(new PrimarySessionCompletionService(
                mock(ProviderManager.class), mock(ProviderPreferenceDao.class), mock(ProviderDao.class),
                mock(UserPropertyDAO.class), mock(UserSessionManager.class), grantDao, cleanupDao, auditService,
                linkDao, epochDao, clock));

        assertThat(takenBack(() -> sessions.promotePendingFacilityGrant(HANDLE, PROVIDER_NO, 1, "192.0.2.7")))
                .isTrue();
        assertThat(auditedEvents()).isEmpty();

        assertThat(sessions.promotePendingFacilityGrant(HANDLE, PROVIDER_NO, 1, "192.0.2.7")).isTrue();
        assertThat(auditedEvents()).containsExactly("ONEID_FACILITY_SELECTED SUCCESS");
    }

    @Test
    @DisplayName("should put a connection into use together with the organisation and its record, or not at all")
    void shouldKeepTheConnectionWaiting_whenTheChoiceCannotBeRecorded() {
        String organisation = "2.16.840.1.113883.3.239.9:100000000001";
        Long grantId = inTransaction(() -> {
            OneIdUaoAuthority authority = new OneIdUaoAuthority();
            authority.setProviderNo(PROVIDER_NO);
            authority.setUaoUpiExact(OneIdExactBytes.toUtf8Bytes(organisation));
            authority.setFriendlyName("FAKE Clinic");
            authority.setUpdatedAt(NOW);
            entityManager.persist(authority);
            OneIdBrowserGrant grant = persistGrantWaitingForTheFacility();
            grant.setStatus(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
            return grant;
        }).getId();
        OneIdSecurityAuditService brokenAudit = mock(OneIdSecurityAuditService.class);
        when(brokenAudit.recordInTransaction(any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("synthetic audit failure"));

        assertThatThrownBy(() -> choose(brokenAudit, grantId, organisation)).hasMessage("synthetic audit failure");
        assertThat(storedGrant(grantId)).satisfies(waiting -> {
            assertThat(waiting.getStatus()).isEqualTo(OneIdStepUpService.GRANT_STATUS_PENDING_UAO);
            assertThat(waiting.getSelectedUaoUpi()).isNull();
        });

        choose(auditService, grantId, organisation);
        assertThat(storedGrant(grantId)).satisfies(active -> {
            assertThat(active.getStatus()).isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
            assertThat(active.getSelectedUaoUpi()).isEqualTo(organisation);
        });
        assertThat(auditedEvents()).containsExactly("ONEID_UAO_SELECTED SUCCESS");

        assertThatThrownBy(() -> choose(auditService, grantId, organisation))
                .as("the same choice from a second window").isInstanceOf(IllegalStateException.class);
        assertThat(auditedEvents()).hasSize(1);
    }

    private void choose(OneIdSecurityAuditService audit, Long grantId, String organisation) {
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentId(DEPLOYMENT_BYTES);
        OneIdRegistrationProfile profile = completeDraft();
        profile.setAuthorityMode(OneIdAuthorityMode.LOCAL_AUTHORIZATION);
        transactional(new OneIdUaoService(authorityDao, grantDao, cipher, audit, clock)).bindAndActivate(
                storedGrant(grantId), profile, config, organisation, PROVIDER_NO, "192.0.2.7");
    }

    private OneIdBrowserGrant storedGrant(Long grantId) {
        return inTransaction(() -> grantDao.find(grantId));
    }

    @Test
    @DisplayName("should retry a rolled-back logout and commit its receipt, grant revocation and audit together")
    void shouldCommitBackchannelLogoutAuditWithRevocation() throws Exception {
        OneIdBrowserGrant grant = inTransaction(this::persistGrantWaitingForTheFacility);
        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentId(DEPLOYMENT_BYTES);
        config.setProfileGeneration(1L);
        OneIdRegistrationProfile profile = completeDraft();
        profile.setInboundBackchannelLogoutEnabled(true);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.loadActiveProfile()).thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        profile.setIssuer(OneIdExactBytes.fromUtf8Bytes(grant.getIssuerExact()));

        // Only the broker key lookup is simulated. Exercise the actual validator and receipt DAO.
        KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
        generator.initialize(2048);
        KeyPair broker = generator.generateKeyPair();
        OneIdJwksCacheService jwks = mock(OneIdJwksCacheService.class);
        when(jwks.resolveSigningKey(any(), eq("k1"), any())).thenReturn(Optional.of((RSAPublicKey) broker.getPublic()));
        OneIdTokenValidator validator = new OneIdTokenValidator(jwks, receiptDao, clock);
        SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256).keyID("k1").type(new JOSEObjectType("logout+jwt")).build(),
                new JWTClaimsSet.Builder()
                        .issuer(profile.getIssuer()).audience(profile.getClientId())
                        .subject(OneIdExactBytes.fromUtf8Bytes(grant.getSubjectExact()))
                        .claim("events", Map.of(OneIdTokenValidator.BACKCHANNEL_LOGOUT_EVENT_URI, Map.of()))
                        .jwtID(LOGOUT_JTI).issueTime(Date.from(NOW)).expirationTime(Date.from(NOW.plusSeconds(300)))
                        .build());
        jwt.sign(new RSASSASigner(broker.getPrivate()));
        String notice = jwt.serialize();
        var latch = new OneIdFederatedDenyLatch();
        OneIdLogoutService logout = new OneIdLogoutService(loader, grantDao, cleanupDao,
                mock(OneIdTokenCleanupService.class), mock(OneIdAccountLinkService.class), validator,
                mock(OneIdKeystoreAccess.class), latch, auditService, securityDao,
                mock(SecurityManager.class), null, null, new OneIdRateLimiter(), transactionManager, clock);

        assertThat(takenBack(() -> logout.handleBackchannelLogout(notice, "192.0.2.7")).httpStatus()).isEqualTo(200);
        assertThat(inTransaction(() -> grantDao.find(grant.getId()).getStatus()))
                .isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY);
        assertThat(auditedEvents()).isEmpty();
        assertThat(logoutReceiptCount()).isZero();
        assertThat(latch.isGrantHandleDenied(grant.getGrantHandleSha256())).isTrue();
        assertThat(latch.snapshotPendingGrantReconciliations()).containsExactly(grant.getGrantHandleSha256());

        assertThat(logout.handleBackchannelLogout(notice, "192.0.2.7").httpStatus()).isEqualTo(200);
        assertThat(inTransaction(() -> grantDao.find(grant.getId()).getStatus()))
                .isEqualTo(PrimarySessionCompletionService.GRANT_STATUS_REVOKED);
        assertThat(auditedEvents()).containsExactly("ONEID_BACKCHANNEL_LOGOUT SUCCESS");
        assertThat(logoutReceiptCount()).isOne();

        assertThat(latch.isGrantHandleDenied(grant.getGrantHandleSha256())).isTrue();
        assertThat(latch.snapshotPendingGrantReconciliations()).isEmpty();

        // A retry after commit is a duplicate and cannot produce another successful logout.
        assertThat(logout.handleBackchannelLogout(notice, "192.0.2.7").httpStatus()).isEqualTo(400);
        assertThat(logoutReceiptCount()).isOne();
        assertThat(auditedEvents()).containsExactly(
                "ONEID_BACKCHANNEL_LOGOUT SUCCESS", "ONEID_BACKCHANNEL_LOGOUT_REJECTED DENIED");
    }

    private long logoutReceiptCount() {
        return inTransaction(() -> entityManager.createQuery(
                        "SELECT count(e) FROM OneIdConsumedTokenJti e WHERE e.tokenUse = 'LOGOUT' AND e.jtiExact = :jti",
                        Long.class)
                .setParameter("jti", OneIdExactBytes.toUtf8Bytes(LOGOUT_JTI)).getSingleResult());
    }

    private static void assertSucceeds(ConfigActionOutcome outcome) {
        assertThat(outcome.errors()).isEmpty();
        assertThat(outcome.success()).isTrue();
        assertThat(outcome.supportRef()).startsWith("ONEID-");
    }

    /** What {@code change} answers in a transaction that is not committed. */
    private <T> T takenBack(Supplier<T> change) {
        return new TransactionTemplate(transactionManager).execute(status -> {
            T outcome = change.get();
            entityManager.flush();
            status.setRollbackOnly();
            return outcome;
        });
    }

    private List<String> auditedEvents() {
        return inTransaction(() -> entityManager.createQuery(
                        "SELECT a FROM OneIdSecurityAudit a WHERE a.deploymentId = :deployment ORDER BY a.id",
                        OneIdSecurityAudit.class)
                .setParameter("deployment", DEPLOYMENT_BYTES).getResultList().stream()
                .map(row -> row.getEventType() + " " + row.getOutcome()).toList());
    }

    private Optional<OneIdAccountLink> storedLink() {
        return inTransaction(() -> linkDao.findByDeploymentAndSecurityNo(DEPLOYMENT_BYTES, securityNo));
    }

    private OneIdNotificationOutboxService outboxService() {
        return transactional(new OneIdNotificationOutboxService(outboxDao, cipher, clock));
    }

    private OneIdAccountLinkService linkService(
            OneIdAccountLinkHistoryDao history, OneIdNotificationOutboxService outbox) {
        return transactional(new OneIdAccountLinkService(securityDao, epochDao, linkDao, history, grantDao, cleanupDao,
                auditService, outbox, mock(OneIdAccountLinkService.StrictLogWriter.class), clock));
    }

    private OneIdProfileConfigService settingsService() {
        OneIdDeploymentTrustRoots roots = new OneIdDeploymentTrustRoots(
                DEPLOYMENT, OneIdDeploymentTrustRoots.DEFAULT_OIDC_ORIGINS,
                OneIdDeploymentTrustRoots.DEFAULT_GATEWAY_ORIGINS, Path.of("/FAKE-keys"), null, null,
                "https://emr.example.test/carlos", true);
        OneIdSchemaReadinessVerifier schema = mock(OneIdSchemaReadinessVerifier.class);
        when(schema.verify()).thenReturn(new OneIdSchemaReadinessVerifier.ReadinessReport(true, List.of()));
        OneIdProfileConfigService service = new OneIdProfileConfigService(configDao, grantDao, cleanupDao, linkDao,
                new OneIdProfileRuntimeLoader(configDao, roots, mock(OneIdFeatureAvailability.class), cipher, null),
                new OneIdRegistrationProfileValidator(), schema, mock(OneIdKeystoreAccess.class), auditService,
                (_, _, _, _, _, _) -> { }, clock);
        service.setTransactionManager(transactionManager);
        return transactional(service);
    }

    private static OneIdRegistrationProfile completeDraft() {
        OneIdRegistrationProfile draft = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        draft.setClientId("synthetic-client");
        draft.setCallbackUri("https://emr.example.test/carlos/oneId/callback");
        draft.setPostLogoutRedirectUri("https://emr.example.test/carlos/oneId/logoutReturn");
        draft.setSigningKeystorePath("signing.p12");
        draft.setActiveSigningKeyAlias("synthetic-alias");
        draft.setProvisionalFields(Set.of());
        return draft;
    }

    private OneIdAccountLinkService.LinkConfirmationRequest supervisedLink() {
        return new OneIdAccountLinkService.LinkConfirmationRequest(DEPLOYMENT, securityNo, securityNo,
                NOW.minusSeconds(30), true, securityNo + 1, null,
                new OneIdVerifiedTokens(
                        OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"),
                        OneIdExactBytes.toUtf8Bytes("synthetic-audit-subject"), "a1b2c3d4" + "0".repeat(56),
                        null, "ONEID", null, List.of(), NOW, null, NOW.plusSeconds(3600), NOW.plusSeconds(600),
                        NOW.plusSeconds(600), "synthetic-jti", null, null, "synthetic", "synthetic", null,
                        Set.of("openid")),
                "192.0.2.10");
    }

    private OneIdAccountLinkService.UnlinkRequest emergencyUnlink() {
        return new OneIdAccountLinkService.UnlinkRequest(DEPLOYMENT, securityNo, securityNo + 1, "900162", true, null,
                "CREDENTIAL_LOST", null, "192.0.2.10");
    }

    private Integer persistLogin() {
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        provider.setLastName("FAKE-Clinician");
        provider.setFirstName("FAKE");
        provider.setProviderType("doctor");
        provider.setSex("");
        provider.setSpecialty("");
        provider.setStatus("1");
        entityManager.persist(provider);
        Security login = new Security();
        login.setUserName("fakeauditlogin");
        login.setPassword(UUID.randomUUID().toString());
        login.setProviderNo(PROVIDER_NO);
        login.setBExpireset(0);
        login.setBLocallockset(0);
        login.setBRemotelockset(0);
        entityManager.persist(login);
        entityManager.flush();
        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(login.getSecurityNo());
        epoch.setAccountGeneration(1L);
        epoch.setVerifiedNotificationEmail("fake.clinician@example.invalid");
        epoch.setUpdatedAt(NOW);
        entityManager.persist(epoch);
        return login.getSecurityNo();
    }

    private OneIdAccountLink persistLink() {
        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(DEPLOYMENT_BYTES);
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-audit-subject"));
        link.setSubjectFingerprint("a1b2c3d4" + "0".repeat(56));
        link.setSecurityNo(securityNo);
        link.setExpectedProviderNo(PROVIDER_NO);
        link.setLinkGeneration(1L);
        link.setEnrollmentVerificationMode(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
        link.setLinkedAt(NOW);
        entityManager.persist(link);
        return link;
    }

    private OneIdBrowserGrant persistGrantWaitingForTheFacility() {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setDeploymentId(DEPLOYMENT_BYTES);
        grant.setGrantHandleSha256(OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(HANDLE)));
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_PENDING_FACILITY);
        grant.setSecurityNo(securityNo);
        grant.setExpectedProviderNo(PROVIDER_NO);
        grant.setLinkGeneration(1L);
        grant.setAccountGeneration(1L);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(1L);
        grant.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        grant.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-audit-subject"));
        grant.setBrokerIat(NOW);
        grant.setIdleExpiresAt(NOW.plusSeconds(600));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(3600));
        grant.setBrokerExpiresAt(NOW.plusSeconds(1800));
        grant.setCreatedAt(NOW);
        grant.setUpdatedAt(NOW);
        entityManager.persist(grant);
        return grant;
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(_ -> work.get());
    }

    /** Runs the annotated transactions of {@code target} as its Spring bean does. */
    @SuppressWarnings("unchecked")
    private <T> T transactional(T target) {
        ProxyFactory proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        proxy.addAdvice(new TransactionInterceptor(transactionManager, new AnnotationTransactionAttributeSource()));
        return (T) proxy.getProxy();
    }
}
