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
package io.github.carlos_emr.carlos.integration.oneid.dao;

import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdTokenCleanupQueue;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deactivating one provider's organisation sends for revocation at ONE ID only the tokens of the
 * grants that were revoked. The tokens of other providers, and of the same provider's grants for
 * other organisations, stay held, or their connections would end at the next gateway call.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("oneid")
@Transactional
class OneIdTokenCleanupQueueDaoRevokedGrantIntegrationTest extends CarlosTestBase {

    private static final byte[] DEPLOYMENT = OneIdBrowserGrantFixture.DEPLOYMENT;
    private static final String PROVIDER_NO = OneIdBrowserGrantFixture.PROVIDER_NO;
    private static final String UAO = OneIdBrowserGrantFixture.UAO;
    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");
    private static final String HELD = "HELD_BY_ACTIVE_GRANT";
    private static final String PENDING = "PENDING_REVOKE";

    @Autowired
    private OneIdBrowserGrantDao grantDao;

    @Autowired
    private OneIdTokenCleanupQueueDao queueDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("update")
    @DisplayName("should queue only the revoked grants' tokens when one provider's organisation is deactivated")
    void shouldQueueOnlyRevokedGrantsTokens_whenProviderOrganisationIsDeactivated() {
        OneIdBrowserGrant own = OneIdBrowserGrantFixture.newGrant("ACTIVE", 11, NOW);
        OneIdBrowserGrant colleagues = OneIdBrowserGrantFixture.newGrant("ACTIVE", 12, NOW);
        colleagues.setExpectedProviderNo("900102");
        OneIdBrowserGrant otherOrganisation = OneIdBrowserGrantFixture.newGrant("ACTIVE", 13, NOW);
        otherOrganisation.setSelectedUaoUpi("synthetic-uao-2");
        otherOrganisation.setTokenUaoUpi("synthetic-uao-2");
        grantDao.persist(own);
        grantDao.persist(colleagues);
        grantDao.persist(otherOrganisation);
        OneIdTokenCleanupQueue ownToken = heldToken(own.getId());
        OneIdTokenCleanupQueue colleaguesToken = heldToken(colleagues.getId());
        OneIdTokenCleanupQueue otherOrganisationToken = heldToken(otherOrganisation.getId());
        queueDao.persist(ownToken);
        queueDao.persist(colleaguesToken);
        queueDao.persist(otherOrganisationToken);
        entityManager.flush();
        entityManager.clear();

        Instant later = NOW.plusSeconds(60);
        grantDao.revokeByDeploymentProviderAndUao(DEPLOYMENT, PROVIDER_NO, UAO, later);
        int queued = queueDao.transitionHeldToPendingByRevokedProviderAndUao(DEPLOYMENT, PROVIDER_NO, UAO, later);
        entityManager.clear();

        assertThat(queued).isEqualTo(1);
        OneIdTokenCleanupQueue reloaded = queueDao.find(ownToken.getId());
        assertThat(reloaded.getAccessTokenStatus()).isEqualTo(PENDING);
        assertThat(reloaded.getNextRetryAt()).isEqualTo(later);
        assertThat(queueDao.find(colleaguesToken.getId()).getAccessTokenStatus()).isEqualTo(HELD);
        assertThat(queueDao.find(otherOrganisationToken.getId()).getAccessTokenStatus()).isEqualTo(HELD);
    }

    @Test
    @Tag("update")
    @DisplayName("should queue nothing while the provider's grant for the organisation is not revoked")
    void shouldQueueNothing_whenGrantIsNotRevoked() {
        OneIdBrowserGrant own = OneIdBrowserGrantFixture.newGrant("ACTIVE", 21, NOW);
        grantDao.persist(own);
        OneIdTokenCleanupQueue ownToken = heldToken(own.getId());
        queueDao.persist(ownToken);
        entityManager.flush();
        entityManager.clear();

        int queued = queueDao.transitionHeldToPendingByRevokedProviderAndUao(DEPLOYMENT, PROVIDER_NO, UAO, NOW);
        entityManager.clear();

        assertThat(queued).isZero();
        assertThat(queueDao.find(ownToken.getId()).getAccessTokenStatus()).isEqualTo(HELD);
    }

    @Test
    @Tag("update")
    @DisplayName("should queue nothing when a value that selects the grants is missing")
    void shouldQueueNothing_whenSelectingValueIsMissing() {
        assertThat(queueDao.transitionHeldToPendingByRevokedProviderAndUao(null, PROVIDER_NO, UAO, NOW)).isZero();
        assertThat(queueDao.transitionHeldToPendingByRevokedProviderAndUao(DEPLOYMENT, " ", UAO, NOW)).isZero();
        assertThat(queueDao.transitionHeldToPendingByRevokedProviderAndUao(DEPLOYMENT, PROVIDER_NO, null, NOW))
                .isZero();
        assertThat(queueDao.transitionHeldToPendingByRevokedProviderAndUao(DEPLOYMENT, PROVIDER_NO, UAO, null))
                .isZero();
    }

    /** An unsaved queue row that holds the token of an active grant. */
    private static OneIdTokenCleanupQueue heldToken(Long grantId) {
        OneIdTokenCleanupQueue row = new OneIdTokenCleanupQueue();
        row.setDeploymentId(DEPLOYMENT);
        row.setGrantId(grantId);
        row.setSecurityNo(OneIdBrowserGrantFixture.SECURITY_NO);
        row.setProfileGeneration(1L);
        row.setRevocationUrl("https://issuer.example.invalid/revoke");
        row.setClientId("synthetic-client");
        row.setRevocationAssertionAudience("https://issuer.example.invalid");
        row.setSigningKeyAlias("synthetic-alias");
        row.setAccessTokenStatus(HELD);
        row.setEncryptedAccessToken(OneIdBrowserGrantFixture.SEALED_TOKEN);
        row.setAttemptCount(0);
        row.setRetainUntil(NOW.plusSeconds(86_400));
        row.setCreatedAt(NOW);
        row.setUpdatedAt(NOW);
        return row;
    }
}
