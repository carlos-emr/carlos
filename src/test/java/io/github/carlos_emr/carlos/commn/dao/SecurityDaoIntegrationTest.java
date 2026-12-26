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
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.ProviderData;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.util.Date;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.support.TransactionTemplate;
import io.github.carlos_emr.carlos.commn.dao.SecurityDao.MfaAttempt;

import static org.assertj.core.api.Assertions.*;

/**
 * Integration tests for {@link SecurityDao} covering provider-based lookups,
 * username queries, SSO key operations, and ordered result sets.
 *
 * <p>Migrated from legacy {@code SecurityDaoTest} (JUnit 4 / DaoTestFixtures)
 * with expanded coverage for LIKE queries and edge cases.</p>
 *
 * @since 2026-03-07
 * @see SecurityDao
 */
@DisplayName("SecurityDao Integration Tests")
@Tag("integration")
@Tag("dao")
@Tag("security")
@Transactional
public class SecurityDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private SecurityDao securityDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @Tag("create")
    @Tag("update")
    @Tag("delete")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldSerializeFirstUseAndBackoff_acrossIndependentMfaSessions() throws Exception {
        var transaction = new TransactionTemplate(transactionManager);
        var accounts = transaction.execute(status -> {
            Security first = createSecurity("955101", "mfa-step-one", "first");
            Security second = createSecurity("955102", "mfa-step-two", "second");
            first.setForcePasswordReset(false);
            second.setForcePasswordReset(false);
            first.setUsingMfa(true);
            second.setUsingMfa(true);
            return List.of(first, second);
        });
        Security first = accounts.getFirst();
        Security other = accounts.getLast();
        try (var executor = Executors.newFixedThreadPool(2)) {
            var start = new CyclicBarrier(2);
            java.util.concurrent.Callable<MfaAttempt> verify = () -> {
                start.await(10, TimeUnit.SECONDS);
                return securityDao.recordMfaAttempt(first, 42L);
            };
            var left = executor.submit(verify);
            var right = executor.submit(verify);
            assertThat(List.of(left.get(15, TimeUnit.SECONDS), right.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(MfaAttempt.ACCEPTED, MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttempt(first, 41L)).isEqualTo(MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttempt(first, null)).isEqualTo(MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttempt(first, null)).isEqualTo(MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttempt(first, null)).isEqualTo(MfaAttempt.BLOCKED);
            assertThat(securityDao.recordMfaAttempt(first, 43L)).isEqualTo(MfaAttempt.BLOCKED);
            assertThat(securityDao.recordMfaAttempt(other, 42L)).isEqualTo(MfaAttempt.ACCEPTED);
            transaction.executeWithoutResult(status ->
                    entityManager.createNativeQuery("UPDATE security SET mfa_last_failure_ms = 1 WHERE security_no = ?1")
                            .setParameter(1, first.getId()).executeUpdate());
            assertThat(securityDao.recordMfaAttempt(first, 42L)).isEqualTo(MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttempt(first, 43L)).isEqualTo(MfaAttempt.ACCEPTED);
            assertThat(securityDao.find(first.getId()).recentMfaFailures(System.currentTimeMillis())).isZero();
            first.setProviderNo("955103");
            assertThat(securityDao.recordMfaAttempt(first, 44L)).isEqualTo(MfaAttempt.BLOCKED);
            first.setProviderNo("955101");
            first.setMfaSecret("changed");
            assertThat(securityDao.recordMfaAttempt(first, 44L)).isEqualTo(MfaAttempt.BLOCKED);
            first.setMfaSecret(null);
            transaction.executeWithoutResult(status ->
                    entityManager.find(Security.class, other.getId()).setUsingMfa(false));
            assertThat(securityDao.recordMfaAttempt(other, 43L)).isEqualTo(MfaAttempt.BLOCKED);
            transaction.executeWithoutResult(status ->
                    entityManager.find(Security.class, other.getId()).setForcePasswordReset(true));
            assertThat(securityDao.recordMfaAttempt(other, 43L)).isEqualTo(MfaAttempt.BLOCKED);
            transaction.executeWithoutResult(status -> {
                Security locked = securityDao.findForUpdate(first.getId());
                securityDao.clearTotpStepForReset(locked.getId());
            });
            assertThat(securityDao.recordMfaAttempt(first, 43L)).isEqualTo(MfaAttempt.ACCEPTED);
            assertThat(securityDao.recordMfaAttempt(first, 43L)).isEqualTo(MfaAttempt.INVALID);
            first.setPassword("stale");
            assertThat(securityDao.recordMfaAttempt(first, 44L)).isEqualTo(MfaAttempt.BLOCKED);
        } finally {
            transaction.executeWithoutResult(status -> accounts.forEach(
                    account -> entityManager.remove(entityManager.find(Security.class, account.getId()))));
        }
    }

    @Test
    @Tag("update")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldBlockTheAttempt_whenTheLoginWasDeletedMeanwhile() {
        var transaction = new TransactionTemplate(transactionManager);
        Security login = transaction.execute(status -> createSecurity("955105", "mfa-deleted", "current"));
        transaction.executeWithoutResult(status ->
                entityManager.remove(entityManager.find(Security.class, login.getId())));

        assertThat(securityDao.recordMfaAttempt(login, 42L)).isEqualTo(MfaAttempt.BLOCKED);
        assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, 42L)).isEqualTo(MfaAttempt.BLOCKED);
    }

    @Test
    @Tag("update")
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void shouldTakeTheCodeOfALoginWithAPendingReset_onlyWhenTheResetIsSavedInTheSameStep() {
        var transaction = new TransactionTemplate(transactionManager);
        Security login = transaction.execute(status -> {
            Security created = createSecurity("955104", "mfa-pending-reset", "current");
            created.setForcePasswordReset(true);
            created.setUsingMfa(true);
            return created;
        });
        try {
            assertThat(securityDao.recordMfaAttempt(login, 42L)).isEqualTo(MfaAttempt.BLOCKED);
            assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, null)).isEqualTo(MfaAttempt.INVALID);
            assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, 42L)).isEqualTo(MfaAttempt.ACCEPTED);
            assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, 42L)).isEqualTo(MfaAttempt.INVALID);
            login.setPassword("changed-meanwhile");
            assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, 43L)).isEqualTo(MfaAttempt.BLOCKED);
            login.setPassword("current");
            transaction.executeWithoutResult(status -> {
                Security expired = entityManager.find(Security.class, login.getId());
                expired.setBExpireset(1);
                expired.setDateExpiredate(new Date(1_700_000_000_000L));
            });
            assertThat(securityDao.recordMfaAttemptBeforeForcedReset(login, 43L)).isEqualTo(MfaAttempt.BLOCKED);
        } finally {
            transaction.executeWithoutResult(status ->
                    entityManager.remove(entityManager.find(Security.class, login.getId())));
        }
    }

    private Security createSecurity(String providerNo, String userName, String password) {
        Security sec = new Security();
        sec.setProviderNo(providerNo);
        sec.setUserName(userName);
        sec.setPassword(password);
        sec.setLastUpdateDate(new Date());
        securityDao.persist(sec);
        return sec;
    }

    @Test
    void shouldPreserveNewerAdminPassword_whenForcedResetUsesAnOlderCredentialVersion() {
        Security login = createSecurity("100001", "forced-reset-version", "staged-hash");
        login.setForcePasswordReset(true);
        var passwordDate = new Date(1_700_000_000_000L);
        login.setPasswordUpdateDate(passwordDate);
        String stagedVersion = io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(login);
        login.setPassword("new-admin-hash");
        entityManager.flush();
        entityManager.clear();

        assertThat(securityDao.resetPasswordIfCurrent(login.getId(), stagedVersion, "stale-challenge-hash")).isNull();
        Security latest = securityDao.find(login.getId());
        assertThat(latest.getPassword()).isEqualTo("new-admin-hash");
        assertThat(latest.isForcePasswordReset()).isTrue();
        assertThat(latest.getPasswordUpdateDate().getTime()).isEqualTo(passwordDate.getTime());

        String latestVersion = io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(latest);
        assertThat(securityDao.resetPasswordIfCurrent(login.getId(), latestVersion, "legitimate-reset-hash")).isNotNull();
        entityManager.flush();
        entityManager.clear();
        Security reset = securityDao.find(login.getId());
        assertThat(reset.getPassword()).isEqualTo("legitimate-reset-hash");
        assertThat(reset.isForcePasswordReset()).isFalse();
        assertThat(reset.getPasswordUpdateDate()).isAfter(passwordDate);
        assertThat(securityDao.resetPasswordIfCurrent(reset.getId(),
                io.github.carlos_emr.carlos.www.admin.SecurityEditVersion.forPasswordReset(reset), "duplicate-reset-hash")).isNull();
        assertThat(securityDao.resetPasswordIfCurrent(reset.getId(), latestVersion, null)).isNull();
        assertThat(securityDao.resetPasswordIfCurrent(Integer.MAX_VALUE, latestVersion, "missing-login-hash")).isNull();
    }

    @Nested
    @DisplayName("findByProviderSite")
    class FindByProviderSite {
        @BeforeEach
        void setUpSites() {
            for (String number : List.of("710001", "710002", "710003", "710004")) {
                ProviderData provider = new ProviderData();
                provider.set(number);
                provider.setLastName("Owned security site");
                provider.setFirstName("Test");
                provider.setProviderType("doctor");
                provider.setSex("M");
                provider.setSpecialty("GP");
                provider.setStatus("1");
                provider.setLastUpdateDate(new Date());
                entityManager.persist(provider);
            }
            createSecurity("710001", "site-admin", "test-hash");
            createSecurity("710002", "site-peer", "test-hash");
            createSecurity("710002", "site-peer-alt", "test-hash");
            createSecurity("710003", "other-site", "test-hash");
            createSecurity("710004", "unassigned", "test-hash");
            entityManager.flush();
            for (int site : new int[]{710001, 710002, 710003}) {
                entityManager.createNativeQuery("INSERT INTO site (site_id, name, short_name, bg_color, status) "
                                + "VALUES (?1, ?2, ?3, '#FFFFFF', 1)")
                        .setParameter(1, site)
                        .setParameter(2, "Owned security site " + site)
                        .setParameter(3, "OSS" + site)
                        .executeUpdate();
            }
            for (String provider : List.of("710001", "710002")) {
                for (int site : new int[]{710001, 710002}) {
                    entityManager.createNativeQuery("INSERT INTO providersite (provider_no, site_id) VALUES (?1, ?2)")
                            .setParameter(1, provider).setParameter(2, site).executeUpdate();
                }
            }
            entityManager.createNativeQuery("INSERT INTO providersite (provider_no, site_id) VALUES ('710003', 710003)")
                    .executeUpdate();
            entityManager.flush();
            entityManager.clear();
        }

        @Test
        void shouldReturnEachSharedSiteAccountOnce_whenProvidersShareMultipleSites() {
            assertThat(securityDao.findByProviderSite("710001"))
                    .extracting(Security::getUserName)
                    .containsExactlyInAnyOrder("site-admin", "site-peer", "site-peer-alt");
        }

        @Test
        void shouldExcludeUnsharedAndUnassignedAccounts_whenLookingUpAnotherSite() {
            assertThat(securityDao.findByProviderSite("710003"))
                    .extracting(Security::getUserName).containsExactly("other-site");
        }

        @Test
        void shouldReturnNoAccounts_whenTheAdministratorHasNoSites() {
            assertThat(securityDao.findByProviderSite("710004")).isEmpty();
        }

        @Test
        void shouldBindTheProviderParameter_whenTheInputContainsSqlSyntax() {
            assertThat(securityDao.findByProviderSite("710001' OR '1'='1")).isEmpty();
        }
    }

    @Nested
    @DisplayName("CRUD operations")
    class CrudOperations {

        @Test
        @Tag("create")
        @DisplayName("should persist security record with generated ID")
        void shouldPersistSecurityRecord_whenValidDataProvided() {
            Security sec = createSecurity("100001", "testuser1", "hashed_pw");
            assertThat(sec.getSecurityNo()).isPositive();
            assertThat(sec.getUserName()).isEqualTo("testuser1");
            assertThat(sec.getProviderNo()).isEqualTo("100001");
        }

        @Test
        @Tag("read")
        @DisplayName("should find security record by ID")
        void shouldFindSecurityRecord_whenValidIdProvided() {
            Security saved = createSecurity("100002", "testuser2", "hashed_pw");
            Security found = securityDao.find(saved.getSecurityNo());
            assertThat(found).isNotNull();
            assertThat(found.getUserName()).isEqualTo("testuser2");
        }
    }

    @Nested
    @DisplayName("findForUpdate")
    class FindForUpdate {

        @Test
        @Tag("read")
        @DisplayName("should return the committed row when another writer changed it after this context loaded it")
        void shouldReturnTheCurrentRow_whenAnotherWriterChangedItAfterItWasLoaded() {
            Security saved = createSecurity("300001", "lockeduser", "hashed_pw");
            saved.setForcePasswordReset(Boolean.FALSE);
            entityManager.flush();
            // Another administrator's save lands after this persistence context loaded the row.
            entityManager.createNativeQuery("UPDATE security SET forcePasswordReset = ?1 WHERE security_no = ?2")
                    .setParameter(1, Boolean.TRUE).setParameter(2, saved.getSecurityNo()).executeUpdate();
            assertThat(saved.isForcePasswordReset()).isFalse();

            Security locked = securityDao.findForUpdate(saved.getSecurityNo());

            assertThat(locked).isSameAs(saved);
            assertThat(locked.isForcePasswordReset()).isTrue();
        }

        @Test
        @Tag("read")
        @DisplayName("should return null for a missing or null security number")
        void shouldReturnNull_whenNoLoginHasTheNumber() {
            assertThat(securityDao.findForUpdate(Integer.MAX_VALUE)).isNull();
            assertThat(securityDao.findForUpdate(null)).isNull();
        }
    }

    @Nested
    @DisplayName("findByProviderNo")
    class FindByProviderNo {

        @BeforeEach
        void setUp() {
            createSecurity("200001", "doc1", "pw1");
            createSecurity("200001", "doc1alt", "pw2");
            createSecurity("200002", "doc2", "pw3");
        }

        @Test
        @Tag("query")
        @DisplayName("should find security records by exact provider number")
        void shouldFindRecords_byExactProviderNo() {
            List<Security> results = securityDao.findByProviderNo("200001");
            assertThat(results).hasSize(2);
            assertThat(results).allMatch(s -> "200001".equals(s.getProviderNo()));
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty for non-existent provider")
        void shouldReturnEmpty_forNonExistentProvider() {
            List<Security> results = securityDao.findByProviderNo("NONEXISTENT");
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByUserName")
    class FindByUserName {

        @BeforeEach
        void setUp() {
            createSecurity("300001", "uniqueuser", "pw1");
            createSecurity("300002", "anotheruser", "pw2");
        }

        @Test
        @Tag("query")
        @DisplayName("should find security record by exact username")
        void shouldFindRecord_byExactUsername() {
            List<Security> results = securityDao.findByUserName("uniqueuser");
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getProviderNo()).isEqualTo("300001");
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty for non-existent username")
        void shouldReturnEmpty_forNonExistentUsername() {
            List<Security> results = securityDao.findByUserName("nobody");
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByLikeProviderNo (LIKE query)")
    class FindByLikeProviderNo {

        @BeforeEach
        void setUp() {
            createSecurity("400001", "user1", "pw1");
            createSecurity("400002", "user2", "pw2");
            createSecurity("500001", "user3", "pw3");
        }

        @Test
        @Tag("search")
        @DisplayName("should find records matching provider number pattern")
        void shouldFindRecords_matchingProviderPattern() {
            List<Security> results = securityDao.findByLikeProviderNo("4000%");
            assertThat(results).hasSize(2);
        }

        @Test
        @Tag("search")
        @DisplayName("should return empty for non-matching pattern")
        void shouldReturnEmpty_forNonMatchingPattern() {
            List<Security> results = securityDao.findByLikeProviderNo("4888%");
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findByLikeUserName (LIKE query)")
    class FindByLikeUserName {

        @BeforeEach
        void setUp() {
            createSecurity("600001", "admin_main", "pw1");
            createSecurity("600002", "admin_backup", "pw2");
            createSecurity("600003", "doctor_smith", "pw3");
        }

        @Test
        @Tag("search")
        @DisplayName("should find records matching username pattern")
        void shouldFindRecords_matchingUsernamePattern() {
            List<Security> results = securityDao.findByLikeUserName("admin%");
            assertThat(results).hasSize(2);
        }
    }

    @Nested
    @DisplayName("findByOneIdKey (SSO key)")
    class FindByOneIdKey {

        @Test
        @Tag("query")
        @DisplayName("should find record by SSO key")
        void shouldFindRecord_bySsoKey() {
            Security sec = createSecurity("700001", "ssouser", "pw1");
            sec.setOneIdKey("SSO-KEY-12345");
            securityDao.merge(sec);
            hibernateTemplate.flush();

            List<Security> results = securityDao.findByOneIdKey("SSO-KEY-12345");
            assertThat(results).hasSize(1);
            assertThat(results.get(0).getUserName()).isEqualTo("ssouser");
            assertThat(results.get(0).getProviderNo()).isEqualTo("700001");
        }

        @Test
        @Tag("query")
        @DisplayName("should return empty for non-existent SSO key")
        void shouldReturnEmpty_forNonExistentSsoKey() {
            List<Security> results = securityDao.findByOneIdKey("NONEXISTENT-KEY");
            assertThat(results).isEmpty();
        }
    }

    @Nested
    @DisplayName("findAllOrderBy")
    class FindAllOrderBy {

        @Test
        @Tag("query")
        @DisplayName("should return all records ordered by specified column")
        void shouldReturnAllRecords_orderedByColumn() {
            int initialCount = securityDao.findAllOrderBy("userName").size();
            createSecurity("800001", "zuser", "pw1");
            createSecurity("800002", "auser", "pw2");

            List<Security> results = securityDao.findAllOrderBy("userName");
            assertThat(results).hasSize(initialCount + 2);
            assertThat(results).extracting(Security::getUserName).containsSubsequence("auser", "zuser");
        }
    }
    @Test
    void shouldOrderByProviderNumber_whenAllowlistedPropertyRequested() {
        createSecurity("977002", "coverageOrderA", "synthetic");
        createSecurity("977001", "coverageOrderZ", "synthetic");
        List<String> providers = securityDao.findAllOrderBy("providerNo").stream()
                .map(Security::getProviderNo).filter(p -> p.startsWith("977")).toList();
        assertThat(providers).containsExactly("977001", "977002");
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.NullAndEmptySource
    @org.junit.jupiter.params.provider.ValueSource(strings = {"password", "userName desc", "providerNo; delete from security", "unknown"})
    void shouldRejectSortExpression_whenNotAnAllowlistedProperty(String property) {
        assertThatThrownBy(() -> securityDao.findAllOrderBy(property))
                .isInstanceOf(IllegalArgumentException.class);
    }

}
