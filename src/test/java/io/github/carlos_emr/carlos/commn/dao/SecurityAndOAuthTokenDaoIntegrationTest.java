/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.commn.model.ServiceAccessToken;
import io.github.carlos_emr.carlos.commn.model.ServiceRequestToken;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import io.github.carlos_emr.carlos.www.admin.SecurityEditVersion;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * H2 JPA integration tests verifying targeted conditional password-hash upgrades in
 * {@link SecurityDao#upgradePasswordHashIfUnchanged} and provider/client bulk deletes in
 * {@link ServiceAccessTokenDao} and {@link ServiceRequestTokenDao}.
 *
 * @since 2026-12-06
 */
@DisplayName("Security and OAuth token DAO revocation/upgrade integration tests")
@Tag("integration")
@Tag("dao")
@Tag("security")
public class SecurityAndOAuthTokenDaoIntegrationTest extends CarlosTestBase {

    @Autowired
    private SecurityDao securityDao;

    @Autowired
    private ServiceAccessTokenDao serviceAccessTokenDao;

    @Autowired
    private ServiceRequestTokenDao serviceRequestTokenDao;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    private TransactionTemplate requiresNewTx() {
        TransactionTemplate tx = new TransactionTemplate(transactionManager);
        tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tx;
    }

    @AfterEach
    void cleanUpFixtures() {
        // Only the password tests commit fixtures. The OAuth token test rolls
        // back its transaction after this callback, while it still holds locks.
        requiresNewTx().executeWithoutResult(status -> {
            entityManager.createQuery(
                    "DELETE FROM Security s WHERE s.providerNo IN ('720001', '720002', '720003')").executeUpdate();
        });
    }

    private static String syntheticDigest(String tag) {
        return "{test-fixture-" + tag + "}";
    }

    @Test
    @DisplayName("should update only password columns when stored hash still matches and preserve concurrent admin edits")
    void shouldPreserveConcurrentAdminEdits_whenUpgradingPasswordHashConditionally() {
        String initialDigest = syntheticDigest("legacy-sha");
        String upgradedDigest = syntheticDigest("upgraded-bcrypt");
        TransactionTemplate tx = requiresNewTx();
        Integer securityId = tx.execute(status -> {
            Security sec = new Security();
            sec.setUserName("condhashuser");
            sec.setProviderNo("720001");
            sec.setPassword(initialDigest);
            sec.setForcePasswordReset(Boolean.FALSE);
            sec.setUsingMfa(false);
            sec.setBExpireset(0);
            sec.setLastUpdateDate(new Date());
            securityDao.persist(sec);
            entityManager.flush();
            return sec.getId();
        });

        // Simulate a concurrent admin update enabling MFA, forced password reset, and expiry.
        tx.executeWithoutResult(status -> entityManager.createQuery(
                        "UPDATE Security s SET s.usingMfa = true, s.forcePasswordReset = true, s.BExpireset = 1 "
                                + "WHERE s.id = :id")
                .setParameter("id", securityId)
                .executeUpdate());

        Date upgradedAt = new Date();
        int updated = securityDao.upgradePasswordHashIfUnchanged(
                securityId, initialDigest, upgradedDigest, upgradedAt);
        assertThat(updated).isEqualTo(1);

        Security reloaded = tx.execute(status -> securityDao.find(securityId));
        assertThat(reloaded.getPassword()).isEqualTo(upgradedDigest);
        assertThat(reloaded.getPasswordUpdateDate()).isNotNull();
        // Concurrent admin changes must survive intact.
        assertThat(reloaded.isUsingMfa()).isTrue();
        assertThat(reloaded.isForcePasswordReset()).isTrue();
        assertThat(reloaded.getBExpireset()).isEqualTo(1);
    }

    @Test
    @DisplayName("should leave a copy that mirrors the hash upgrade with the stored row's credential version")
    void shouldMatchStoredCredentialVersion_whenCopyMirrorsHashUpgrade() {
        String legacyDigest = syntheticDigest("mirror-legacy");
        String upgradedDigest = syntheticDigest("mirror-upgraded");
        TransactionTemplate tx = requiresNewTx();
        Integer securityId = tx.execute(status -> {
            Security sec = new Security();
            sec.setUserName("mirrorfixture");
            sec.setProviderNo("720003");
            sec.setPassword(legacyDigest);
            sec.setLastUpdateDate(Date.from(Instant.parse("2026-01-02T03:04:05Z")));
            securityDao.persist(sec);
            entityManager.flush();
            return sec.getId();
        });
        // The copy the MFA step loads before the code is checked, as Login2Action does.
        Security copy = tx.execute(status -> securityDao.find(securityId));
        Date upgradedAt = Date.from(Instant.now().truncatedTo(ChronoUnit.SECONDS));

        assertThat(securityDao.upgradePasswordHashIfUnchanged(securityId, legacyDigest, upgradedDigest, upgradedAt))
                .isEqualTo(1);
        copy.recordPasswordHashUpgrade(upgradedDigest, upgradedAt);

        Security reloaded = tx.execute(status -> securityDao.find(securityId));
        // Written explicitly, so MariaDB's ON UPDATE CURRENT_TIMESTAMP cannot stamp its own time.
        assertThat(reloaded.getLastUpdateDate().getTime()).isEqualTo(upgradedAt.getTime());
        assertThat(reloaded.getPasswordUpdateDate().getTime()).isEqualTo(upgradedAt.getTime());
        // The first MFA enrolment compares exactly this (SecurityManager#enrollMfaSecretIfUnregistered).
        assertThat(SecurityEditVersion.forPasswordReset(copy))
                .isEqualTo(SecurityEditVersion.forPasswordReset(reloaded));
    }

    @Test
    @DisplayName("should skip conditional upgrade when password was concurrently rotated")
    void shouldReturnZeroAndPreserveNewPassword_whenPasswordChangedConcurrently() {
        String rotatedDigest = syntheticDigest("rotated-value");
        String staleDigest = syntheticDigest("stale-legacy");
        String candidateDigest = syntheticDigest("stale-upgrade");
        String defaultTsDigest = syntheticDigest("default-ts");
        TransactionTemplate tx = requiresNewTx();
        Integer securityId = tx.execute(status -> {
            Security sec = new Security();
            sec.setUserName("rotatedfixture");
            sec.setProviderNo("720002");
            sec.setPassword(rotatedDigest);
            sec.setLastUpdateDate(new Date());
            securityDao.persist(sec);
            entityManager.flush();
            return sec.getId();
        });

        int updated = securityDao.upgradePasswordHashIfUnchanged(
                securityId, staleDigest, candidateDigest, new Date());
        assertThat(updated).isZero();

        Security reloaded = tx.execute(status -> securityDao.find(securityId));
        assertThat(reloaded.getPassword()).isEqualTo(rotatedDigest);

        // Null required parameters must safely return 0 without mutating the row.
        assertThat(securityDao.upgradePasswordHashIfUnchanged(null, rotatedDigest, candidateDigest, new Date())).isZero();
        assertThat(securityDao.upgradePasswordHashIfUnchanged(securityId, null, candidateDigest, new Date())).isZero();
        assertThat(securityDao.upgradePasswordHashIfUnchanged(securityId, rotatedDigest, null, new Date())).isZero();

        // Null updatedAt defaults to current timestamp and succeeds when password matches.
        assertThat(securityDao.upgradePasswordHashIfUnchanged(
                securityId, rotatedDigest, defaultTsDigest, null)).isEqualTo(1);
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    @DisplayName("should bulk-delete OAuth access and request tokens only for target provider or client")
    void shouldDeleteOnlyTargetOAuthTokens_byProviderNoAndClientId() {
        ServiceAccessToken a1 = accessToken("at-1", 10, "720010");
        ServiceAccessToken a2 = accessToken("at-2", 20, "720010");
        ServiceAccessToken a3 = accessToken("at-3", 10, "720011");
        ServiceAccessToken a4 = accessToken("at-4", 20, "720011");
        serviceAccessTokenDao.persist(a1);
        serviceAccessTokenDao.persist(a2);
        serviceAccessTokenDao.persist(a3);
        serviceAccessTokenDao.persist(a4);

        ServiceRequestToken r1 = requestToken("rt-1", 10, "720010");
        ServiceRequestToken r2 = requestToken("rt-2", 20, "720010");
        ServiceRequestToken r3 = requestToken("rt-3", 10, "720011");
        ServiceRequestToken r4 = requestToken("rt-4", 20, "720011");
        serviceRequestTokenDao.persist(r1);
        serviceRequestTokenDao.persist(r2);
        serviceRequestTokenDao.persist(r3);
        serviceRequestTokenDao.persist(r4);
        entityManager.flush();

        assertThat(serviceAccessTokenDao.deleteByProviderNo("720010")).isEqualTo(2);
        assertThat(serviceRequestTokenDao.deleteByProviderNo("720010")).isEqualTo(2);
        assertThat(serviceAccessTokenDao.deleteByProviderNo("   ")).isZero();
        assertThat(serviceRequestTokenDao.deleteByProviderNo(null)).isZero();
        assertThat(serviceAccessTokenDao.deleteByProviderNo(null)).isZero();
        assertThat(serviceRequestTokenDao.deleteByProviderNo("   ")).isZero();

        assertThat(serviceAccessTokenDao.deleteByClientId(10)).isEqualTo(1);
        assertThat(serviceRequestTokenDao.deleteByClientId(10)).isEqualTo(1);
        assertThat(serviceAccessTokenDao.deleteByClientId(null)).isZero();
        assertThat(serviceRequestTokenDao.deleteByClientId(null)).isZero();

        entityManager.clear();
        assertThat(serviceAccessTokenDao.findByTokenId("at-1")).isNull();
        assertThat(serviceAccessTokenDao.findByTokenId("at-2")).isNull();
        assertThat(serviceAccessTokenDao.findByTokenId("at-3")).isNull();
        assertThat(serviceAccessTokenDao.findByTokenId("at-4")).isNotNull();

        assertThat(serviceRequestTokenDao.findByTokenId("rt-1")).isNull();
        assertThat(serviceRequestTokenDao.findByTokenId("rt-2")).isNull();
        assertThat(serviceRequestTokenDao.findByTokenId("rt-3")).isNull();
        assertThat(serviceRequestTokenDao.findByTokenId("rt-4")).isNotNull();
    }

    private static ServiceAccessToken accessToken(String tokenId, int clientId, String providerNo) {
        ServiceAccessToken t = new ServiceAccessToken();
        t.setTokenId(tokenId);
        t.setTokenSecret("secret-" + tokenId);
        t.setClientId(clientId);
        t.setProviderNo(providerNo);
        t.setIssued(System.currentTimeMillis() / 1000);
        t.setLifetime(3600);
        t.setDateCreated(new Date());
        t.setScopes("schedule.read");
        return t;
    }

    private static ServiceRequestToken requestToken(String tokenId, int clientId, String providerNo) {
        ServiceRequestToken t = new ServiceRequestToken();
        t.setTokenId(tokenId);
        t.setTokenSecret("secret-" + tokenId);
        t.setClientId(clientId);
        t.setProviderNo(providerNo);
        t.setCallback("oob");
        t.setDateCreated(new Date());
        t.setScopes("schedule.read");
        return t;
    }
}
