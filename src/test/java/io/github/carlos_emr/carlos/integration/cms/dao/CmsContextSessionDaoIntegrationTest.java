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
package io.github.carlos_emr.carlos.integration.cms.dao;

import io.github.carlos_emr.carlos.integration.cms.model.CmsContextSession;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.integration.oneid.model.OneIdBrowserGrant;
import io.github.carlos_emr.carlos.integration.oneid.dao.OneIdBrowserGrantFixture;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Context sessions: the session of one grant, the unique key that gives a grant one topic, and
 * the stale-copy check.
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
    @Tag("create")
    @DisplayName("should store every column of a context session and return it unchanged")
    void shouldStoreEveryColumn_whenSessionPersisted() {
        CmsContextSession written = MappedColumnRoundTrip.fill(new CmsContextSession(), "grantId");
        written.setGrantId(grant(1));
        sessionDao.persist(written);
        flushAndClear();

        MappedColumnRoundTrip.assertSameColumns(written, sessionDao.find(written.getId()));
    }

    @Test
    @Tag("read")
    @DisplayName("should find the context session of a grant and nothing for a grant without one")
    void shouldFindSession_byGrantId() {
        Long first = grant(1);
        Long id = persist(first, PROVIDER).getId();
        persist(grant(2), PROVIDER);
        Long without = grant(3);
        flushAndClear();

        assertThat(sessionDao.findByGrantId(first)).get().extracting(CmsContextSession::getId).isEqualTo(id);
        assertThat(sessionDao.findByGrantId(without)).isEmpty();
        assertThat(sessionDao.findByGrantId(null)).isEmpty();
    }

    @Test
    @Tag("create")
    @DisplayName("should refuse a second context session for the same grant")
    void shouldRefuseSecondSession_forSameGrant() {
        Long grantId = grant(1);
        persist(grantId, PROVIDER);
        flushAndClear();

        assertThatThrownBy(() -> {
            persist(grantId, PROVIDER);
            entityManager.flush();
        }).isInstanceOfAny(PersistenceException.class, DataIntegrityViolationException.class);
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse to change a session from a copy older than the stored row")
    void shouldRefuseUpdate_whenCopyIsStale() {
        Long id = persist(grant(1), PROVIDER).getId();
        flushAndClear();

        CmsContextSession stale = sessionDao.find(id);
        entityManager.detach(stale);
        CmsContextSession current = sessionDao.find(id);
        current.setUserLoginAt(T0);
        current.setSentUaoUpi("synthetic-uao-1");
        flushAndClear();

        stale.setUserLoginAt(T0.plusSeconds(5));
        stale.setSentUaoUpi("synthetic-uao-2");

        assertThatThrownBy(() -> {
            sessionDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private CmsContextSession persist(Long grantId, String providerNo) {
        CmsContextSession row = new CmsContextSession();
        row.setGrantId(grantId);
        row.setProviderNo(providerNo);
        row.setHubTopic("synthetic-topic-" + grantId);
        row.setCreatedAt(T0);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(T0);
        sessionDao.persist(row);
        return row;
    }

    /**
     * Stores a grant and returns its id. The session's foreign key needs a real grant row on
     * the migrated schema, so an invented id would only pass where the schema has no such key.
     */
    private Long grant(int serial) {
        OneIdBrowserGrant grant = OneIdBrowserGrantFixture.newGrant("ACTIVE", serial, T0);
        entityManager.persist(grant);
        entityManager.flush();
        return grant.getId();
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
