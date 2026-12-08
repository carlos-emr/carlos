/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Context sessions: the session of one grant, the sessions of one user that still have a patient
 * open across grants, and the stale-copy check.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("cms")
@Transactional
class CmsContextSessionDaoIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "900101";
    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired
    private CmsContextSessionDao sessionDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("read")
    @DisplayName("should find the context session of a grant and nothing for a grant without one")
    void shouldFindSession_byGrantId() {
        Long id = persist(770001L, PROVIDER, null, null).getId();
        persist(770002L, PROVIDER, null, null);
        flushAndClear();

        assertThat(sessionDao.findByGrantId(770001L)).get().extracting(CmsContextSession::getId).isEqualTo(id);
        assertThat(sessionDao.findByGrantId(770099L)).isEmpty();
        assertThat(sessionDao.findByGrantId(null)).isEmpty();
    }

    @Test
    @Tag("filter")
    @DisplayName("should find one user's sessions with a patient open, across grants, oldest first")
    void shouldFindOpenPatientSessions_byProviderNo() {
        Long later = persist(770001L, PROVIDER, 90002, T0.plusSeconds(60)).getId();
        Long earlier = persist(770002L, PROVIDER, 90001, T0).getId();
        persist(770003L, PROVIDER, null, null);
        persist(770004L, "900102", 90001, T0);
        flushAndClear();

        assertThat(sessionDao.findWithOpenPatientByProviderNo(PROVIDER))
                .extracting(CmsContextSession::getId)
                .containsExactly(earlier, later);
        assertThat(sessionDao.findWithOpenPatientByProviderNo("900103")).isEmpty();
        assertThat(sessionDao.findWithOpenPatientByProviderNo(" ")).isEmpty();
        assertThat(sessionDao.findWithOpenPatientByProviderNo(null)).isEmpty();
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse to change a session from a copy older than the stored row")
    void shouldRefuseUpdate_whenCopyIsStale() {
        Long id = persist(770001L, PROVIDER, null, null).getId();
        flushAndClear();

        CmsContextSession stale = sessionDao.find(id);
        entityManager.detach(stale);
        CmsContextSession current = sessionDao.find(id);
        current.setOpenDemographicNo(90001);
        current.setPatientOpenedAt(T0);
        flushAndClear();

        stale.setOpenDemographicNo(90002);

        assertThatThrownBy(() -> {
            sessionDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private CmsContextSession persist(Long grantId, String providerNo, Integer openDemographicNo, Instant openedAt) {
        CmsContextSession row = new CmsContextSession();
        row.setGrantId(grantId);
        row.setProviderNo(providerNo);
        row.setHubTopic("synthetic-topic-" + grantId);
        row.setCreatedAt(T0);
        row.setOpenDemographicNo(openDemographicNo);
        row.setPatientOpenedAt(openedAt);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(T0);
        sessionDao.persist(row);
        return row;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
