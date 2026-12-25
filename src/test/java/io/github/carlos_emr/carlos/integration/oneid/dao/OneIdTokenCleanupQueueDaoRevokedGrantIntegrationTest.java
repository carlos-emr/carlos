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
import java.util.List;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Deactivating one provider's organisation sends for revocation at ONE ID only the tokens of the
 * grants that were revoked. The tokens of other providers, and of the same provider's grants for
 * other organisations, stay held, or their connections would end at the next gateway call.
 * The clean-up job sends the held tokens of grants that ended on their own, and no others, and
 * erases tokens that can no longer be valid.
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

    @Test
    @Tag("update")
    @DisplayName("should queue the held tokens of grants that have ended, and leave those still in use")
    void shouldQueueHeldTokens_whenTheirGrantHasEnded() {
        Instant later = NOW.plusSeconds(60);
        OneIdTokenCleanupQueue inUse = tokenOf(31, "ACTIVE", grant -> { });
        OneIdTokenCleanupQueue atThePicker = tokenOf(32, "PENDING_UAO", grant -> { });
        List<OneIdTokenCleanupQueue> ended = List.of(
                tokenOf(33, "ACTIVE", grant -> grant.setIdleExpiresAt(later)),
                tokenOf(34, "ACTIVE", grant -> grant.setAbsoluteExpiresAt(later)),
                tokenOf(35, "ACTIVE", grant -> grant.setBrokerExpiresAt(later)),
                tokenOf(36, "REVOKED", grant -> { }),
                tokenOf(37, "DISCONNECTED", grant -> { }),
                // The sweep deletes a grant a day after its end; the row of an earlier release stays.
                persisted(heldToken(987_654_321L)),
                persisted(heldToken(null)));
        OneIdTokenCleanupQueue done = heldToken(987_654_321L);
        done.setAccessTokenStatus("ACKNOWLEDGED");
        persisted(done);
        entityManager.flush();
        entityManager.clear();

        assertThat(queueDao.transitionHeldToPendingByEndedGrant(later, 50)).isEqualTo(ended.size());
        entityManager.clear();

        assertThat(ended).allSatisfy(token -> {
            OneIdTokenCleanupQueue reloaded = queueDao.find(token.getId());
            assertThat(reloaded.getAccessTokenStatus()).isEqualTo(PENDING);
            assertThat(reloaded.getNextRetryAt()).isEqualTo(later);
        });
        assertThat(List.of(inUse, atThePicker)).allSatisfy(token ->
                assertThat(queueDao.find(token.getId()).getAccessTokenStatus()).isEqualTo(HELD));
        assertThat(queueDao.find(done.getId()).getAccessTokenStatus()).isEqualTo("ACKNOWLEDGED");
        assertThat(queueDao.transitionHeldToPendingByEndedGrant(later, 50)).isZero();
    }

    @Test
    @Tag("update")
    @DisplayName("should queue at most the given number of ended grants' tokens, the oldest first")
    void shouldQueueTheOldestTokens_whenMoreGrantsEndedThanTheLimit() {
        OneIdTokenCleanupQueue first = persisted(heldToken(null));
        OneIdTokenCleanupQueue second = persisted(heldToken(null));
        entityManager.flush();
        entityManager.clear();

        assertThat(queueDao.transitionHeldToPendingByEndedGrant(NOW, 1)).isEqualTo(1);
        entityManager.clear();

        assertThat(queueDao.find(first.getId()).getAccessTokenStatus()).isEqualTo(PENDING);
        assertThat(queueDao.find(second.getId()).getAccessTokenStatus()).isEqualTo(HELD);
        assertThat(queueDao.transitionHeldToPendingByEndedGrant(NOW, 0)).isZero();
        assertThat(queueDao.transitionHeldToPendingByEndedGrant(null, 1)).isZero();
    }

    @Test
    @Tag("update")
    @DisplayName("should erase the tokens of old rows that need no more revocation, and keep the rows")
    void shouldEraseTheTokens_whenTheirRowIsOldAndNeedsNoMoreRevocation() {
        List<OneIdTokenCleanupQueue> old = List.of(
                sealedRow("EXHAUSTED", "NONE", NOW.minusSeconds(1)),
                sealedRow("ACKNOWLEDGED", "EXHAUSTED", NOW.minusSeconds(1)),
                sealedRow("NONE", "ACKNOWLEDGED", NOW.minusSeconds(1)));
        List<OneIdTokenCleanupQueue> kept = List.of(
                sealedRow("EXHAUSTED", "EXHAUSTED", NOW),
                sealedRow(PENDING, "NONE", NOW.minusSeconds(1)),
                sealedRow("EXHAUSTED", PENDING, NOW.minusSeconds(1)),
                sealedRow(HELD, "EXHAUSTED", NOW.minusSeconds(1)));
        entityManager.flush();
        entityManager.clear();

        Instant later = NOW.plusSeconds(60);
        assertThat(queueDao.eraseTokensRetainedBefore(NOW, later, 50)).isEqualTo(old.size());
        entityManager.clear();

        assertThat(old).allSatisfy(row -> {
            OneIdTokenCleanupQueue reloaded = queueDao.find(row.getId());
            assertThat(reloaded.getEncryptedAccessToken()).isNull();
            assertThat(reloaded.getEncryptedRefreshToken()).isNull();
            assertThat(reloaded.getEncryptedIdTokenHint()).isNull();
            assertThat(reloaded.getAccessTokenStatus()).isEqualTo(row.getAccessTokenStatus());
            assertThat(reloaded.getRefreshTokenStatus()).isEqualTo(row.getRefreshTokenStatus());
            assertThat(reloaded.getUpdatedAt()).isEqualTo(later);
        });
        assertThat(kept).isNotEmpty().allSatisfy(row -> {
            OneIdTokenCleanupQueue reloaded = queueDao.find(row.getId());
            assertThat(reloaded.getEncryptedAccessToken()).isNotNull();
            assertThat(reloaded.getEncryptedRefreshToken()).isNotNull();
            assertThat(reloaded.getEncryptedIdTokenHint()).isNotNull();
        });
        assertThat(queueDao.eraseTokensRetainedBefore(NOW, later, 50)).as("nothing is left to erase").isZero();
    }

    @Test
    @Tag("update")
    @DisplayName("should erase the tokens of at most the given number of rows, the oldest first")
    void shouldEraseTheOldestTokens_whenMoreRowsAreOldThanTheLimit() {
        OneIdTokenCleanupQueue first = sealedRow("EXHAUSTED", "NONE", NOW.minusSeconds(1));
        OneIdTokenCleanupQueue second = sealedRow("EXHAUSTED", "NONE", NOW.minusSeconds(1));
        entityManager.flush();
        entityManager.clear();

        assertThat(queueDao.eraseTokensRetainedBefore(NOW, NOW, 1)).isEqualTo(1);
        entityManager.clear();

        assertThat(queueDao.find(first.getId()).getEncryptedAccessToken()).isNull();
        assertThat(queueDao.find(second.getId()).getEncryptedAccessToken()).isNotNull();
        assertThat(queueDao.eraseTokensRetainedBefore(NOW, NOW, 0)).isZero();
        assertThat(queueDao.eraseTokensRetainedBefore(null, NOW, 1)).isZero();
        assertThat(queueDao.eraseTokensRetainedBefore(NOW, null, 1)).isZero();
    }

    private OneIdTokenCleanupQueue sealedRow(String accessStatus, String refreshStatus, Instant retainUntil) {
        OneIdTokenCleanupQueue row = heldToken(null);
        row.setAccessTokenStatus(accessStatus);
        row.setRefreshTokenStatus(refreshStatus);
        row.setEncryptedRefreshToken(OneIdBrowserGrantFixture.SEALED_TOKEN);
        row.setEncryptedIdTokenHint(OneIdBrowserGrantFixture.SEALED_TOKEN);
        row.setRetainUntil(retainUntil);
        return persisted(row);
    }

    private OneIdTokenCleanupQueue tokenOf(int serial, String grantStatus, Consumer<OneIdBrowserGrant> change) {
        OneIdBrowserGrant grant = OneIdBrowserGrantFixture.newGrant(grantStatus, serial, NOW);
        change.accept(grant);
        grantDao.persist(grant);
        return persisted(heldToken(grant.getId()));
    }

    private OneIdTokenCleanupQueue persisted(OneIdTokenCleanupQueue row) {
        queueDao.persist(row);
        return row;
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
