/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.integration.oneid.audit.OneIdSecurityAuditService;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdEnvironment;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdRegistrationProfile;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdAccountLinkHistoryDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantFixture;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdProfileConfigDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdSecurityEpochDao;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdTokenCleanupQueueDao;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdAccountLink;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdExactBytes;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdProfileConfig;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdSecurityEpoch;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdTokenValidator;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAccountLinkService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdDirectLoginService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdFederatedDenyLatch;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdGrantEnforcementService.EnforcementAction;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLifecycleInvalidationService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.session.PrimarySessionCompletionService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.managers.SecurityManager;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.endsWith;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * What a change of a login's credentials does to the sessions that were opened with ONE ID: the
 * session in which users change their own password or PIN goes on, every other one ends.
 *
 * <p>The revocation, the ONE ID lifecycle service, the check every request passes, their DAOs and
 * the transactions are the real ones, because it is their combination that decides. The session
 * registry is a mock, so that a session ends here only through its ONE ID grant, as it does on
 * another node. FAKE data only.</p>
 */
@Tag("integration")
@Tag("oneid")
@Tag("security")
@DisplayName("Credential changes and the sessions opened with ONE ID")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class OneIdSessionCredentialChangeIntegrationTest extends CarlosTestBase {

    private static final String DEPLOYMENT = "synthetic-deployment";
    private static final String PROVIDER_NO = "900168";
    private static final String OWN = "synthetic-own-handle";
    private static final String SIBLING = "synthetic-sibling-handle";
    private static final String CONNECTED = "synthetic-step-up-handle";
    private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Autowired private SecurityDao securityDao;
    @Autowired private SecurityArchiveDao securityArchiveDao;
    @Autowired private ProviderDao providerDao;
    @Autowired private ServiceAccessTokenDao accessTokenDao;
    @Autowired private ServiceRequestTokenDao requestTokenDao;
    @Autowired private OneIdAccountLinkDao linkDao;
    @Autowired private OneIdSecurityEpochDao epochDao;
    @Autowired private OneIdBrowserGrantDao grantDao;
    @Autowired private OneIdTokenCleanupQueueDao cleanupDao;
    @Autowired private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/carlos/provider/save");
    private Object previousRegion;
    private AccountAccessRevocationService revocation;
    private OneIdGrantEnforcementService enforcement;
    private final OneIdSecurityAuditService audit = mock(OneIdSecurityAuditService.class);
    private Integer securityNo;
    private Long connectedGrantId;

    @BeforeEach
    void openTwoSessionsWithOneId() {
        previousRegion = CarlosProperties.getInstance().get("billregion");
        CarlosProperties.getInstance().setProperty("billregion", "ON");

        OneIdProfileConfig config = new OneIdProfileConfig();
        config.setDeploymentIdFromString(DEPLOYMENT);
        config.setProfileGeneration(1L);
        config.setDirectLoginEnabled(true);
        OneIdRegistrationProfile profile = OneIdRegistrationProfile.defaultDraft(DEPLOYMENT, OneIdEnvironment.PST);
        OneIdDeploymentTrustRoots roots = mock(OneIdDeploymentTrustRoots.class);
        when(roots.getDeploymentId()).thenReturn(DEPLOYMENT);
        OneIdProfileRuntimeLoader loader = mock(OneIdProfileRuntimeLoader.class);
        when(loader.getTrustRoots()).thenReturn(roots);
        when(loader.loadActiveProfile())
                .thenReturn(Optional.of(new OneIdProfileRuntimeLoader.LoadedProfile(config, profile)));
        SecurityInfoManager privileges = mock(SecurityInfoManager.class);
        when(privileges.hasPrivilegeReadOnly(any(), anyString(), anyString(), any())).thenReturn(true);

        OneIdFederatedDenyLatch latch = new OneIdFederatedDenyLatch();
        enforcement = new OneIdGrantEnforcementService(loader, grantDao, linkDao, epochDao, latch, securityDao,
                providerDao, privileges, null, null, CLOCK, transactionManager);
        OneIdLifecycleInvalidationService lifecycle = new OneIdLifecycleInvalidationService(
                new OneIdFeatureAvailability(), loader, mock(OneIdProfileConfigDao.class), linkDao,
                mock(OneIdAccountLinkHistoryDao.class), epochDao, grantDao, cleanupDao, latch,
                audit, securityDao, providerDao, CLOCK);
        revocation = new AccountAccessRevocationService(mock(UserSessionManager.class), mock(SoapTokenService.class),
                accessTokenDao, requestTokenDao, securityDao, mock(AccountLivenessResolver.class),
                securityArchiveDao, mock(CasemgmtNoteLockDao.class));
        revocation.setOneIdLifecycle(providerOf(lifecycle));

        securityNo = inTransaction(this::persistLinkedLoginWithTwoSessions);
        request.getSession(true).setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, OWN);
        assertThat(nextRequest(request.getSession())).isEqualTo(EnforcementAction.ALLOW);
        assertThat(nextRequest(siblingSession())).isEqualTo(EnforcementAction.ALLOW);
    }

    @AfterEach
    void removeTheLogin() {
        inTransaction(() -> {
            for (String statement : List.of(
                    "DELETE FROM OneIdTokenCleanupQueue q WHERE q.securityNo = :securityNo",
                    "DELETE FROM OneIdBrowserGrant g WHERE g.securityNo = :securityNo",
                    "DELETE FROM OneIdAccountLink l WHERE l.securityNo = :securityNo",
                    "DELETE FROM OneIdSecurityEpoch e WHERE e.securityNo = :securityNo",
                    "DELETE FROM SecurityArchive a WHERE a.securityNo = :securityNo",
                    "DELETE FROM Security s WHERE s.id = :securityNo")) {
                entityManager.createQuery(statement).setParameter("securityNo", securityNo).executeUpdate();
            }
            entityManager.remove(entityManager.find(Provider.class, PROVIDER_NO));
            return null;
        });
        if (previousRegion == null) {
            CarlosProperties.getInstance().remove("billregion");
        } else {
            CarlosProperties.getInstance().put("billregion", previousRegion);
        }
    }

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"password", "PIN"})
    @DisplayName("should let the session in which users change their own credentials go on, and end the other one")
    void shouldKeepOnlyTheCurrentSession_whenUsersChangeTheirOwnCredentials(String credential) {
        String sessionId = request.getSession().getId();

        assertThat(changeOwn(credential, "1")).isTrue();

        assertThat(nextRequest(request.getSession(false))).isEqualTo(EnforcementAction.ALLOW);
        assertThat(request.getSession(false).getId()).isNotEqualTo(sessionId);
        assertThat(nextRequest(siblingSession())).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
        assertThat(grantDao.findByGrantHandleSha256(sha(CONNECTED)).orElseThrow().getStatus())
                .as("a connection made with Connect ONE ID").isEqualTo("REVOKED");
        assertThat(cleanupDao.findByGrantId(connectedGrantId).orElseThrow().getAccessTokenStatus())
                .isEqualTo("PENDING_REVOKE");
        verify(audit).record(eq(DEPLOYMENT), eq("ONEID_LIFECYCLE_INVALIDATION"), eq("SUCCESS"), eq("PASSWORD_CHANGED"),
                eq(securityNo), eq(securityNo), isNull(), isNull(), isNull(), endsWith(" currentSession=kept"));

        assertThat(changeOwn(credential, "2")).as("a second change in the same session").isTrue();

        assertThat(nextRequest(request.getSession(false))).isEqualTo(EnforcementAction.ALLOW);
    }

    @Test
    @DisplayName("should not bring a ONE ID session back that was ended before its user's change was saved")
    void shouldLeaveTheSessionEnded_whenItsGrantWasRevokedMeanwhile() {
        inTransaction(() -> grantDao.transitionStatusConditionally(
                grantDao.findByGrantHandleSha256(sha(OWN)).orElseThrow().getId(), "ACTIVE", "REVOKED", NOW));

        assertThat(changeOwn("password", "1")).isTrue();

        assertThat(nextRequest(request.getSession(false))).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
        assertThat(nextRequest(siblingSession())).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
    }

    /** Changes that are not the user's own keep no ONE ID session, whatever session asks for them. */
    private enum ChangeByAnother {
        MFA_RESET, ADMIN_EDIT
    }

    @ParameterizedTest(name = "{0}")
    @EnumSource(ChangeByAnother.class)
    @DisplayName("should end every ONE ID session of a login that an administrator changes")
    void shouldEndEveryOneIdSession_whenAnAdministratorChangesTheLogin(ChangeByAnother change) {
        inTransaction(() -> {
            if (change == ChangeByAnother.MFA_RESET) {
                assertThat(revocation.resetMfaAndRevoke(actor(), securityDao.find(securityNo), request.getSession()))
                        .isTrue();
            } else {
                revocation.revokeAfterAdminEdit(actor(), securityNo, PROVIDER_NO, PROVIDER_NO);
            }
            return null;
        });

        assertThat(nextRequest(request.getSession())).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
        assertThat(nextRequest(siblingSession())).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
    }

    @Test
    @DisplayName("should end every ONE ID session when the password is changed in a session opened with the password")
    void shouldEndEveryOneIdSession_whenTheChangeComesFromAPasswordSession() {
        request.getSession().removeAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE);

        assertThat(changeOwn("password", "1")).isTrue();

        assertThat(nextRequest(request.getSession(false))).as("no ONE ID grant to check")
                .isEqualTo(EnforcementAction.ALLOW);
        assertThat(nextRequest(sessionWith(OWN))).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
        assertThat(nextRequest(siblingSession())).isEqualTo(EnforcementAction.REJECT_UNAUTHENTICATED);
    }

    private boolean changeOwn(String credential, String value) {
        boolean pin = "PIN".equals(credential);
        String hashedPin = pin ? PinCredentials.encode(new SecurityManager(), "73914" + value) : null;
        return inTransaction(() -> revocation.updateOwnCredentials(actor(), securityDao.find(securityNo),
                pin ? null : "{test-fixture-new-" + value + "}", hashedPin, request));
    }

    /** What the filter in front of every page decides about the next click in {@code session}. */
    private EnforcementAction nextRequest(HttpSession session) {
        MockHttpServletRequest next = new MockHttpServletRequest("GET", "/carlos/provider/providercontrol");
        next.setContextPath("/carlos");
        next.setSession(session);
        return enforcement.enforceDirectPrimarySession(next, new MockHttpServletResponse());
    }

    private static HttpSession siblingSession() {
        return sessionWith(SIBLING);
    }

    private static HttpSession sessionWith(String handle) {
        HttpSession session = new MockHttpServletRequest().getSession(true);
        session.setAttribute(SessionConstants.ONEID_PRIMARY_GRANT_HANDLE, handle);
        return session;
    }

    private LoggedInInfo actor() {
        LoggedInInfo actor = new LoggedInInfo();
        actor.setLoggedInSecurity(securityDao.find(securityNo));
        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER_NO);
        actor.setLoggedInProvider(provider);
        return actor;
    }

    private Integer persistLinkedLoginWithTwoSessions() {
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
        login.setUserName("fakeoneidchange");
        login.setProviderNo(PROVIDER_NO);
        login.setPassword("{test-fixture}");
        login.setBExpireset(0);
        login.setBLocallockset(0);
        login.setBRemotelockset(0);
        login.setForcePasswordReset(Boolean.FALSE);
        login.setUsingMfa(Boolean.TRUE);
        login.setMfaSecret("FAKE-enc-secret");
        entityManager.persist(login);
        entityManager.flush();

        OneIdAccountLink link = new OneIdAccountLink();
        link.setDeploymentId(OneIdExactBytes.toUtf8Bytes(DEPLOYMENT));
        link.setIssuerExact(OneIdExactBytes.toUtf8Bytes("https://issuer.example.invalid"));
        link.setSubjectExact(OneIdExactBytes.toUtf8Bytes("synthetic-change-subject"));
        link.setSecurityNo(login.getSecurityNo());
        link.setExpectedProviderNo(PROVIDER_NO);
        link.setLinkGeneration(3L);
        link.setSubjectFingerprint("a1b2c3d4" + "0".repeat(56));
        link.setEnrollmentVerificationMode(OneIdAccountLinkService.VERIFICATION_SUPERVISED_RECOVERY);
        link.setLinkedAt(NOW.minusSeconds(3600));
        entityManager.persist(link);

        OneIdSecurityEpoch epoch = new OneIdSecurityEpoch();
        epoch.setSecurityNo(login.getSecurityNo());
        epoch.setAccountGeneration(3L);
        epoch.setUpdatedAt(NOW.minusSeconds(3600));
        entityManager.persist(epoch);

        for (String handle : List.of(OWN, SIBLING)) {
            entityManager.persist(directGrant(link, handle));
        }
        OneIdBrowserGrant connected = OneIdBrowserGrantFixture.newGrant("ACTIVE", 1, NOW);
        connected.setGrantHandleSha256(sha(CONNECTED));
        connected.setSecurityNo(login.getSecurityNo());
        connected.setExpectedProviderNo(PROVIDER_NO);
        connected.setAccountGeneration(3L);
        entityManager.persist(connected);
        connectedGrantId = connected.getId();
        entityManager.persist(heldToken(connected));
        return login.getSecurityNo();
    }

    private static OneIdTokenCleanupQueue heldToken(OneIdBrowserGrant grant) {
        OneIdTokenCleanupQueue row = new OneIdTokenCleanupQueue();
        row.setDeploymentId(grant.getDeploymentId());
        row.setGrantId(grant.getId());
        row.setSecurityNo(grant.getSecurityNo());
        row.setProfileGeneration(1L);
        row.setRevocationUrl("https://issuer.example.invalid/revoke");
        row.setClientId("synthetic-client");
        row.setRevocationAssertionAudience("https://issuer.example.invalid");
        row.setSigningKeyAlias("synthetic-alias");
        row.setAccessTokenStatus("HELD_BY_ACTIVE_GRANT");
        row.setEncryptedAccessToken(OneIdBrowserGrantFixture.SEALED_TOKEN);
        row.setRetainUntil(NOW.plusSeconds(86_400));
        row.setCreatedAt(NOW);
        row.setUpdatedAt(NOW);
        return row;
    }

    private static String sha(String handle) {
        return OneIdTokenValidator.sha256Hex(OneIdExactBytes.toUtf8Bytes(handle));
    }

    private static OneIdBrowserGrant directGrant(OneIdAccountLink link, String handle) {
        OneIdBrowserGrant grant = new OneIdBrowserGrant();
        grant.setDeploymentId(link.getDeploymentId());
        grant.setGrantHandleSha256(sha(handle));
        grant.setFlowMode(OneIdDirectLoginService.FLOW_MODE_DIRECT);
        grant.setStatus(PrimarySessionCompletionService.GRANT_STATUS_ACTIVE);
        grant.setSecurityNo(link.getSecurityNo());
        grant.setExpectedProviderNo(PROVIDER_NO);
        grant.setLinkGeneration(3L);
        grant.setAccountGeneration(3L);
        grant.setProfileGeneration(1L);
        grant.setModeGeneration(1L);
        grant.setIssuerExact(link.getIssuerExact());
        grant.setSubjectExact(link.getSubjectExact());
        grant.setBrokerIat(NOW);
        grant.setIdleExpiresAt(NOW.plusSeconds(1800));
        grant.setAbsoluteExpiresAt(NOW.plusSeconds(28_800));
        grant.setBrokerExpiresAt(NOW.plusSeconds(28_800));
        grant.setCreatedAt(NOW);
        grant.setUpdatedAt(NOW);
        return grant;
    }

    private <T> T inTransaction(Supplier<T> work) {
        return new TransactionTemplate(transactionManager).execute(status -> work.get());
    }

    @SuppressWarnings("unchecked")
    private static ObjectProvider<OneIdLifecycleInvalidationService> providerOf(
            OneIdLifecycleInvalidationService lifecycle) {
        ObjectProvider<OneIdLifecycleInvalidationService> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(lifecycle);
        return provider;
    }
}
