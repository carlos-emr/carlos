/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.admin.service.CheckedProviderRecord;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordPersister;
import io.github.carlos_emr.carlos.admin.service.ProviderRecordValidator;
import io.github.carlos_emr.carlos.admin.service.UserAdminTargetValidator;
import io.github.carlos_emr.carlos.admin.web.ProviderRecordForm;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityArchiveDao;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceAccessTokenDao;
import io.github.carlos_emr.carlos.commn.dao.ServiceRequestTokenDao;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.mobile.MobileAdministrationService;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.TransactionalServices;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.webserv.SoapTokenService;
import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Commits and rolls back real transactions to show that an administrator's MFA reset and login
 * deletion are atomic with the deletion of the login's persisted grants: when grant deletion
 * fails, the login row, its MFA secret and its OAuth tokens all survive, and a retry finds them
 * and completes. Without that, a retry after a half-applied delete finds no row and the
 * provider's OAuth grants outlive the login.
 *
 * <p>The grant DAOs and {@link SecurityDao} are the real JPA DAOs; only the request-token
 * deletion is wrapped so a test can make it fail once, and the in-memory collaborators (sessions,
 * SOAP tokens, liveness cache) are mocks because they act only after commit.</p>
 *
 * <p>The provider status tests use a real {@link AccountLivenessResolver} instead: they read the
 * provider from a second connection while the edit is still uncommitted, as a concurrent request
 * would, and show that the answer cached then does not outlive the commit.</p>
 *
 * @since 2026-12-07
 */
@Tag("integration")
@Tag("security")
@DisplayName("AccountAccessRevocationService transactions")
class AccountAccessRevocationTransactionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "720040";

    @Autowired
    private SecurityDao securityDao;

    @Autowired
    private ServiceAccessTokenDao accessTokenDao;

    @Autowired
    private ServiceRequestTokenDao requestTokenDao;

    @Autowired
    private SecurityArchiveDao securityArchiveDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private ProviderDao providerDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private final AtomicBoolean failRequestTokenDeletion = new AtomicBoolean();
    private AccountAccessRevocationService service;
    private LoggedInInfo admin;

    @BeforeEach
    void setUpService() {
        ServiceRequestTokenDao failingOnce = mock(ServiceRequestTokenDao.class);
        when(failingOnce.deleteByProviderNo(anyString())).thenAnswer(invocation -> {
            if (failRequestTokenDeletion.getAndSet(false)) {
                throw new IllegalStateException("Synthetic grant deletion failure");
            }
            return requestTokenDao.deleteByProviderNo(invocation.getArgument(0));
        });
        service = new AccountAccessRevocationService(mock(UserSessionManager.class), mock(SoapTokenService.class),
                accessTokenDao, failingOnce, securityDao, mock(AccountLivenessResolver.class),
                securityArchiveDao, mock(CasemgmtNoteLockDao.class));

        admin = new LoggedInInfo();
        Security adminLogin = new Security();
        adminLogin.setId(-1);
        adminLogin.setProviderNo("999998");
        admin.setLoggedInSecurity(adminLogin);
        Provider adminProvider = new Provider();
        adminProvider.setProviderNo("999998");
        admin.setLoggedInProvider(adminProvider);
    }

    @AfterEach
    void removeFixtures() {
        requiresNew().executeWithoutResult(status -> {
            entityManager.createQuery("DELETE FROM ServiceAccessToken t WHERE t.providerNo = :p")
                    .setParameter("p", PROVIDER).executeUpdate();
            entityManager.createQuery("DELETE FROM ServiceRequestToken t WHERE t.providerNo = :p")
                    .setParameter("p", PROVIDER).executeUpdate();
            entityManager.createQuery("DELETE FROM Security s WHERE s.providerNo = :p")
                    .setParameter("p", PROVIDER).executeUpdate();
            entityManager.createQuery("DELETE FROM SecurityArchive a WHERE a.providerNo = :p")
                    .setParameter("p", PROVIDER).executeUpdate();
        });
    }

    @Test
    @DisplayName("should keep the MFA secret and grants when grant deletion fails, then reset on retry")
    void shouldRollBackMfaReset_whenGrantDeletionFails() {
        Integer loginId = persistLogin("txmfauser", "FAKE-enc-secret");
        persistGrants();
        Security verified = requiresNew().execute(status -> securityDao.find(loginId));
        failRequestTokenDeletion.set(true);

        assertThatThrownBy(() -> requiresNew().execute(status -> service.resetMfaAndRevoke(admin, verified, null)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(storedLogin(loginId).getMfaSecret()).isEqualTo("FAKE-enc-secret");
        assertThat(grantsRemain()).isTrue();

        Boolean reset = requiresNew().execute(status -> service.resetMfaAndRevoke(admin, verified, null));

        assertThat(reset).isTrue();
        assertThat(storedLogin(loginId).getMfaSecret()).isNull();
        assertThat(grantsRemain()).isFalse();
    }

    @Test
    @DisplayName("should keep the login and grants when grant deletion fails, then delete only that login on retry")
    void shouldRollBackLoginDeletion_whenGrantDeletionFails() {
        Integer deletedLogin = persistLogin("txdeleteuser", "FAKE-enc-secret");
        Integer otherLogin = persistLogin("txotheruser", "FAKE-enc-other");
        persistGrants();
        failRequestTokenDeletion.set(true);

        assertThatThrownBy(() -> requiresNew().execute(status -> service.deleteLoginAndRevoke(admin, deletedLogin, null)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(storedLogin(deletedLogin)).isNotNull();
        assertThat(grantsRemain()).isTrue();

        Security deleted = requiresNew().execute(status -> service.deleteLoginAndRevoke(admin, deletedLogin, null));

        assertThat(deleted).isNotNull();
        assertThat(deleted.getUserName()).isEqualTo("txdeleteuser");
        assertThat(storedLogin(deletedLogin)).isNull();
        assertThat(storedLogin(otherLogin)).isNotNull();
        assertThat(grantsRemain()).isFalse();
    }

    @Test
    @DisplayName("should add the replaced password to the history only when the forced reset commits")
    void shouldArchiveTheReplacedPassword_whenAForcedResetCommits() {
        Integer id = persistLogin("txresetuser", null);
        requiresNew().executeWithoutResult(status -> securityDao.findForUpdate(id).setForcePasswordReset(Boolean.TRUE));
        persistGrants();
        Security before = storedLogin(id);
        String version = SecurityEditVersion.forPasswordReset(before);

        assertThat(resetPassword(id, "stale-version")).isFalse();
        assertThat(archivedPasswords(id)).isEmpty();

        failRequestTokenDeletion.set(true);
        assertThatThrownBy(() -> resetPassword(id, version)).isInstanceOf(IllegalStateException.class);
        assertThat(archivedPasswords(id)).isEmpty();
        assertThat(storedLogin(id).getPassword()).isEqualTo(before.getPassword());

        assertThat(resetPassword(id, version)).isTrue();

        assertThat(storedLogin(id).getPassword()).isEqualTo("{test-fixture-new}");
        assertThat(archivedPasswords(id)).containsExactly(before.getPassword());
        // The next change then finds the password that was just replaced.
        assertThat(requiresNew().<List<String>>execute(status ->
                securityArchiveDao.findPreviousPasswordsByProviderNo(PROVIDER, 5)))
                .containsExactly(before.getPassword());
    }

    private boolean resetPassword(Integer id, String version) {
        return Boolean.TRUE.equals(requiresNew().<Boolean>execute(status ->
                service.resetPasswordAndRevoke(id, version, "{test-fixture-new}")));
    }

    private List<String> archivedPasswords(Integer securityNo) {
        return requiresNew().execute(status -> entityManager.createQuery(
                "SELECT a.password FROM SecurityArchive a WHERE a.securityNo = :s ORDER BY a.id", String.class)
                .setParameter("s", securityNo).getResultList());
    }

    @Test
    void shouldRollBackPinAndGrants_whenSelfServiceRevocationFails() {
        Integer id = persistLogin("tx-pin", null);
        requiresNew().executeWithoutResult(status -> securityDao.findForUpdate(id).setPin("525043"));
        persistGrants();
        admin.setLoggedInSecurity(storedLogin(id));
        Provider owner = new Provider();
        owner.setProviderNo(PROVIDER);
        admin.setLoggedInProvider(owner);
        var updates = new SelfServiceCredentialService(securityDao,
                new io.github.carlos_emr.carlos.managers.SecurityManager(), service);
        var request = new org.springframework.mock.web.MockHttpServletRequest();
        request.setParameter("pin", "525043");
        request.setParameter("newpin", "752817");
        request.setParameter("confirmpin", "752817");
        failRequestTokenDeletion.set(true);
        org.assertj.core.api.Assertions.assertThatThrownBy(() ->
                requiresNew().execute(status -> updates.change(admin, request)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(storedLogin(id).getPin()).isEqualTo("525043");
        assertThat(grantsRemain()).isTrue();
    }

    @Test
    @DisplayName("should roll back the exact login and preserve OAuth grants when mobile withdrawal fails")
    void shouldAbortMfaResetAndDeletion_whenMobileWithdrawalFails() {
        Integer loginId = persistLogin("txmobileuser", "FAKE-mobile-secret");
        Integer other = persistLogin("txseconduser", "FAKE-second-secret");
        persistGrants();
        MobileAdministrationService mobile = mock(MobileAdministrationService.class);
        service.setMobileAdministration(mobile);
        org.mockito.Mockito.doThrow(new IllegalStateException("synthetic mobile storage failure"))
                .when(mobile).withdrawLogin(loginId);
        Security verified = requiresNew().execute(status -> securityDao.find(loginId));
        assertThatThrownBy(() -> requiresNew().execute(status -> service.resetMfaAndRevoke(admin, verified, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(storedLogin(loginId).getMfaSecret()).isEqualTo("FAKE-mobile-secret");
        assertThatThrownBy(() -> requiresNew().execute(status -> service.deleteLoginAndRevoke(admin, loginId, null)))
                .isInstanceOf(IllegalStateException.class);
        assertThat(storedLogin(loginId)).isNotNull();
        assertThat(storedLogin(other)).isNotNull();
        assertThat(grantsRemain()).isTrue();
        org.mockito.Mockito.verify(mobile, org.mockito.Mockito.times(2)).withdrawLogin(loginId);
        org.mockito.Mockito.verify(mobile, org.mockito.Mockito.never()).withdrawLogin(other);
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should roll back the provider edit and archive when withdrawal fails, then commit both on retry")
    void shouldRollBackProviderEditAndAllowRetry_whenMobileWithdrawalFails() {
        // No enclosing test transaction. The editor must start and finish its own transaction.
        requiresNew().executeWithoutResult(status -> {
            Provider provider = new Provider();
            provider.setProviderNo(PROVIDER);
            provider.setFirstName("Synthetic");
            provider.setLastName("Clinician");
            provider.setProviderType("doctor");
            provider.setSex("M");
            provider.setSpecialty("");
            provider.setStatus("1");
            entityManager.persist(provider);
        });
        try {
            persistGrants();
            MobileAdministrationService mobile = mock(MobileAdministrationService.class);
            service.setMobileAdministration(mobile);
            org.mockito.Mockito.doThrow(new IllegalStateException("synthetic withdrawal failure"))
                    .doNothing().when(mobile).withdrawProvider(PROVIDER);

            assertThatThrownBy(this::deactivateProvider).hasMessage("synthetic withdrawal failure");
            assertProviderEdit("1", 0);
            assertThat(grantsRemain()).isTrue();

            deactivateProvider();
            assertProviderEdit("0", 1);
            assertThat(grantsRemain()).isFalse();
            org.mockito.Mockito.verify(mobile, org.mockito.Mockito.times(2)).withdrawProvider(PROVIDER);
        } finally {
            requiresNew().executeWithoutResult(status -> {
                entityManager.createQuery("DELETE FROM ProviderArchive a WHERE a.providerNo = :p")
                        .setParameter("p", PROVIDER).executeUpdate();
                entityManager.remove(entityManager.find(Provider.class, PROVIDER));
            });
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should expire access cached or started while the deactivation was uncommitted, once it commits")
    void shouldExpireAccessFromTheEditWindow_afterDeactivationCommits() {
        persistProvider("1");
        try {
            Integer loginId = persistLogin("txwindowuser", "FAKE-window-secret");
            UserSessionManager sessions = mock(UserSessionManager.class);
            AccountLivenessResolver liveness = new AccountLivenessResolver(securityDao, providerDao);
            AccountAccessRevocationService windowed = serviceWith(sessions, liveness);
            long[] signInStartedInWindow = new long[1];

            editProviderStatus("0", previous -> {
                windowed.revokeIfDeactivated(admin, PROVIDER, previous, "0", null);
                // Another request, on its own connection, still reads the committed active provider
                // and caches that answer. A sign-in can also start after the in-transaction epoch bump.
                assertThat(requiresNew().<Boolean>execute(status -> liveness.isProviderLive(PROVIDER))).isTrue();
                signInStartedInWindow[0] = windowed.currentRevocationEpoch();
            });

            assertThat(liveness.isProviderLive(PROVIDER)).isFalse();
            assertThat(windowed.wasRevokedSince(loginId, PROVIDER, signInStartedInWindow[0])).isTrue();
            verify(sessions, times(2)).invalidateUserSessions(loginId, null);
        } finally {
            removeProvider();
        }
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("should drop a stale inactive answer after a reactivation commits without ending new sessions")
    void shouldDropStaleInactiveAnswer_afterReactivationCommits() {
        persistProvider("0");
        try {
            Integer loginId = persistLogin("txreactivateuser", "FAKE-reactivate-secret");
            UserSessionManager sessions = mock(UserSessionManager.class);
            AccountLivenessResolver liveness = new AccountLivenessResolver(securityDao, providerDao);
            AccountAccessRevocationService reactivating = serviceWith(sessions, liveness);
            long[] signInStartedInWindow = new long[1];

            editProviderStatus("1", previous -> {
                reactivating.revokeIfDeactivated(admin, PROVIDER, previous, "1", null);
                assertThat(requiresNew().<Boolean>execute(status -> liveness.isProviderLive(PROVIDER))).isFalse();
                signInStartedInWindow[0] = reactivating.currentRevocationEpoch();
            });

            assertThat(liveness.isProviderLive(PROVIDER)).isTrue();
            assertThat(reactivating.wasRevokedSince(loginId, PROVIDER, signInStartedInWindow[0])).isFalse();
            verify(sessions, times(1)).invalidateUserSessions(loginId, null);
        } finally {
            removeProvider();
        }
    }

    private AccountAccessRevocationService serviceWith(UserSessionManager sessions, AccountLivenessResolver liveness) {
        return new AccountAccessRevocationService(sessions, mock(SoapTokenService.class), accessTokenDao,
                requestTokenDao, securityDao, liveness, mock(SecurityArchiveDao.class),
                mock(CasemgmtNoteLockDao.class));
    }

    private void persistProvider(String status) {
        requiresNew().executeWithoutResult(tx -> {
            Provider provider = new Provider();
            provider.setProviderNo(PROVIDER);
            provider.setFirstName("Synthetic");
            provider.setLastName("Clinician");
            provider.setProviderType("doctor");
            provider.setSex("M");
            provider.setSpecialty("");
            provider.setStatus(status);
            entityManager.persist(provider);
        });
    }

    private void removeProvider() {
        requiresNew().executeWithoutResult(tx -> {
            entityManager.createQuery("DELETE FROM ProviderArchive a WHERE a.providerNo = :p")
                    .setParameter("p", PROVIDER).executeUpdate();
            entityManager.remove(entityManager.find(Provider.class, PROVIDER));
        });
    }

    /** Saves a status edit through the provider editor, running {@code inTransaction} before it commits. */
    private void editProviderStatus(String status, java.util.function.Consumer<String> inTransaction) {
        AccountAccessRevocationService revocation = mock(AccountAccessRevocationService.class);
        doAnswer(call -> {
            inTransaction.accept(call.getArgument(2));
            return null;
        }).when(revocation).revokeIfDeactivated(admin, PROVIDER, status.equals("0") ? "1" : "0", status, null);
        editProviderStatus(status, revocation);
        verify(revocation).revokeIfDeactivated(any(), any(), any(), any(), any());
    }

    private void deactivateProvider() {
        editProviderStatus("0", service);
    }

    private void editProviderStatus(String status, AccountAccessRevocationService revocation) {
        UserAdminTargetValidator targets = mock(UserAdminTargetValidator.class);
        when(targets.mayAdministerProvider(admin, PROVIDER)).thenReturn(true);
        when(targets.mayAssignSites(admin, List.of())).thenReturn(true);
        ProviderRecordForm form = new ObjectMapper().convertValue(Map.of("provider_no", PROVIDER, "last_name", "Clinician",
                "first_name", "Synthetic", "provider_type", "doctor", "sex", "M", "specialty", "", "status", status),
                ProviderRecordForm.class);
        CheckedProviderRecord checked = newController(ProviderRecordValidator.class, targets).checkChange(admin, form);
        TransactionalServices.around(newController(ProviderRecordPersister.class, revocation), transactionManager)
                .update(admin, checked, form, null);
    }

    private void assertProviderEdit(String expectedStatus, long expectedArchives) {
        requiresNew().executeWithoutResult(status -> {
            assertThat(entityManager.find(Provider.class, PROVIDER).getStatus()).isEqualTo(expectedStatus);
            assertThat(entityManager.createQuery("SELECT count(a) FROM ProviderArchive a WHERE a.providerNo = :p",
                    Long.class).setParameter("p", PROVIDER).getSingleResult()).isEqualTo(expectedArchives);
        });
    }

    private TransactionTemplate requiresNew() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx;
    }

    private Integer persistLogin(String userName, String encryptedSecret) {
        return requiresNew().execute(status -> {
            Security login = new Security();
            login.setUserName(userName);
            login.setProviderNo(PROVIDER);
            login.setPassword("{test-fixture-" + userName + "}");
            login.setForcePasswordReset(Boolean.FALSE);
            login.setUsingMfa(true);
            login.setMfaSecret(encryptedSecret);
            login.setBExpireset(0);
            login.setLastUpdateDate(new Date(1_700_000_000_000L));
            securityDao.persist(login);
            entityManager.flush();
            return login.getId();
        });
    }

    private void persistGrants() {
        requiresNew().executeWithoutResult(status -> {
            ServiceAccessToken access = new ServiceAccessToken();
            access.setTokenId("tx-at-" + PROVIDER);
            access.setTokenSecret("FAKE-secret");
            access.setClientId(10);
            access.setProviderNo(PROVIDER);
            access.setIssued(System.currentTimeMillis() / 1000);
            access.setLifetime(3600);
            access.setDateCreated(new Date());
            access.setScopes("schedule.read");
            accessTokenDao.persist(access);
            ServiceRequestToken request = new ServiceRequestToken();
            request.setTokenId("tx-rt-" + PROVIDER);
            request.setTokenSecret("FAKE-secret");
            request.setClientId(10);
            request.setProviderNo(PROVIDER);
            request.setCallback("oob");
            request.setDateCreated(new Date());
            request.setScopes("schedule.read");
            requestTokenDao.persist(request);
            entityManager.flush();
        });
    }

    private Security storedLogin(Integer id) {
        return requiresNew().execute(status -> {
            entityManager.clear();
            return securityDao.find(id);
        });
    }

    private boolean grantsRemain() {
        return Boolean.TRUE.equals(requiresNew().execute(status -> {
            entityManager.clear();
            return accessTokenDao.findByTokenId("tx-at-" + PROVIDER) != null
                    && requestTokenDao.findByTokenId("tx-rt-" + PROVIDER) != null;
        }));
    }
}
