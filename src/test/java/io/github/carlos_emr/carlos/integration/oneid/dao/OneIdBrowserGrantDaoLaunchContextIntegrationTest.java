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
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.function.ToIntFunction;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Every bulk statement of the grant DAO that clears the access token also clears the launch
 * context, so the context cannot be left behind by a path that never loads the entity.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("oneid")
@Transactional
class OneIdBrowserGrantDaoLaunchContextIntegrationTest extends CarlosTestBase {

    private static final byte[] DEPLOYMENT = OneIdBrowserGrantFixture.DEPLOYMENT;
    private static final Integer SECURITY_NO = OneIdBrowserGrantFixture.SECURITY_NO;
    private static final String UAO = OneIdBrowserGrantFixture.UAO;
    private static final Instant NOW = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired
    private OneIdBrowserGrantDao grantDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("create")
    @DisplayName("should store and return the sealed launch context beside the access token")
    void shouldStoreLaunchContext_whenGrantHoldsToken() {
        Long id = persistGrant("ACTIVE");

        OneIdBrowserGrant found = grantDao.find(id);

        assertThat(found.getEncryptedAccessToken()).isEqualTo("{ONEID1}sealed-token");
        assertThat(found.getEncryptedLaunchContext()).isEqualTo("{ONEID1}sealed-context");
        assertThat(found.getTokenUaoUpi()).isEqualTo(UAO);
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when the user's grants are revoked")
    void shouldClearLaunchContext_whenRevokedBySecurityNo() {
        assertCleared("ACTIVE", id -> grantDao.revokeActiveBySecurityNo(SECURITY_NO, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when the user's grants of one deployment are revoked")
    void shouldClearLaunchContext_whenRevokedByDeploymentAndSecurityNo() {
        assertCleared("ACTIVE", id -> grantDao.revokeByDeploymentAndSecurityNo(DEPLOYMENT, SECURITY_NO, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when every grant of a deployment is revoked")
    void shouldClearLaunchContext_whenRevokedByDeployment() {
        assertCleared("ACTIVE", id -> grantDao.revokeAllNonRevokedByDeployment(DEPLOYMENT, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when one provider's grants of one authority are revoked")
    void shouldClearLaunchContext_whenRevokedByProviderAndUao() {
        assertCleared("ACTIVE", id -> grantDao.revokeByDeploymentProviderAndUao(
                DEPLOYMENT, OneIdBrowserGrantFixture.PROVIDER_NO, UAO, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should leave another provider's grant for the same authority alone")
    void shouldKeepOtherProvidersGrant_whenRevokedByProviderAndUao() {
        OneIdBrowserGrant own = OneIdBrowserGrantFixture.newGrant("ACTIVE", 1, NOW);
        OneIdBrowserGrant colleagues = OneIdBrowserGrantFixture.newGrant("ACTIVE", 2, NOW);
        colleagues.setExpectedProviderNo("900102");
        OneIdBrowserGrant otherAuthority = OneIdBrowserGrantFixture.newGrant("ACTIVE", 3, NOW);
        otherAuthority.setSelectedUaoUpi("synthetic-uao-2");
        otherAuthority.setTokenUaoUpi("synthetic-uao-2");
        grantDao.persist(own);
        grantDao.persist(colleagues);
        grantDao.persist(otherAuthority);
        entityManager.flush();
        entityManager.clear();

        int changed = grantDao.revokeByDeploymentProviderAndUao(
                DEPLOYMENT, OneIdBrowserGrantFixture.PROVIDER_NO, UAO, NOW);
        entityManager.clear();

        assertThat(changed).isEqualTo(1);
        assertThat(grantDao.find(own.getId()).getStatus()).isEqualTo("REVOKED");
        assertThat(grantDao.find(colleagues.getId()).getStatus()).isEqualTo("ACTIVE");
        assertThat(grantDao.find(colleagues.getId()).getEncryptedAccessToken())
                .isEqualTo(OneIdBrowserGrantFixture.SEALED_TOKEN);
        assertThat(grantDao.find(otherAuthority.getId()).getStatus()).isEqualTo("ACTIVE");
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when a grant waiting for a facility is revoked")
    void shouldClearLaunchContext_whenPendingFacilityGrantRevoked() {
        assertCleared("PENDING_FACILITY", id -> grantDao.revokePendingFacilityGrant(id, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when the gateway answers 401")
    void shouldClearLaunchContext_whenTokenClearedOn401() {
        assertCleared("ACTIVE", id -> grantDao.clearGatewayAccessTokenOn401(id, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should clear the launch context when the access tokens of a deployment are cleared")
    void shouldClearLaunchContext_whenTokensClearedByDeployment() {
        assertCleared("ACTIVE", id -> grantDao.clearAccessTokensByDeployment(DEPLOYMENT, NOW));
    }

    @Test
    @Tag("update")
    @DisplayName("should activate a grant waiting for a facility and keep its token and launch context")
    void shouldActivateGrant_whenPendingFacilityIsPromoted() {
        Long id = persistGrant("PENDING_FACILITY");

        int changed = grantDao.promotePendingFacilityIfValid(id, 11, NOW);
        entityManager.clear();

        assertThat(changed).isEqualTo(1);
        OneIdBrowserGrant found = grantDao.find(id);
        assertThat(found.getStatus()).isEqualTo("ACTIVE");
        assertThat(found.getEncryptedAccessToken()).isEqualTo("{ONEID1}sealed-token");
        assertThat(found.getEncryptedLaunchContext()).isEqualTo("{ONEID1}sealed-context");
    }

    @Test
    @Tag("update")
    @DisplayName("should leave a grant alone when it is not waiting for a facility")
    void shouldLeaveGrantAlone_whenPromotedGrantIsNotPendingFacility() {
        Long id = persistGrant("REVOKED");

        int changed = grantDao.promotePendingFacilityIfValid(id, 11, NOW);
        entityManager.clear();

        assertThat(changed).isZero();
        assertThat(grantDao.find(id).getStatus()).isEqualTo("REVOKED");
    }

    private void assertCleared(String status, ToIntFunction<Long> statement) {
        Long id = persistGrant(status);

        int changed = statement.applyAsInt(id);
        entityManager.clear();

        assertThat(changed).isEqualTo(1);
        OneIdBrowserGrant found = grantDao.find(id);
        assertThat(found.getEncryptedAccessToken()).isNull();
        assertThat(found.getEncryptedLaunchContext()).isNull();
        assertThat(found.getAccessTokenExpiresAt()).isNull();
    }

    private Long persistGrant(String status) {
        OneIdBrowserGrant grant = OneIdBrowserGrantFixture.newGrant(status, 1, NOW);
        grantDao.persist(grant);
        entityManager.flush();
        entityManager.clear();
        return grant.getId();
    }
}
