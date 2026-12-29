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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrViewletAttempt;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.PersistenceException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Viewlet attempts: read in the order they were made, the highest attempt number of one
 * override, and the unique key that keeps an attempt number from repeating.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrViewletAttemptDaoIntegrationTest extends CarlosTestBase {

    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");
    private static final Long OVERRIDE = 880001L;
    private static final Long OTHER_OVERRIDE = 880002L;

    @Autowired
    private DhdrViewletAttemptDao attemptDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("create")
    @DisplayName("should store every column of a viewlet attempt and return it unchanged")
    void shouldStoreEveryColumn_whenAttemptPersisted() {
        DhdrViewletAttempt written = MappedColumnRoundTrip.fill(new DhdrViewletAttempt());
        attemptDao.persist(written);
        entityManager.flush();
        entityManager.clear();

        MappedColumnRoundTrip.assertSameColumns(written, attemptDao.find(written.getId()));
    }

    @Test
    @Tag("read")
    @DisplayName("should return the attempts of one override in the order they were made")
    void shouldReturnAttemptsInOrder_byOverrideId() {
        // Stored out of order, so the order returned comes from the query and not from insertion.
        Long third = persist(OVERRIDE, 3, "CLOSED").getId();
        Long first = persist(OVERRIDE, 1, "FAILED").getId();
        Long second = persist(OVERRIDE, 2, "FAILED").getId();
        persist(OTHER_OVERRIDE, 1, "CLOSED");
        entityManager.flush();
        entityManager.clear();

        assertThat(attemptDao.findByOverrideId(OVERRIDE))
                .extracting(DhdrViewletAttempt::getId)
                .containsExactly(first, second, third);
        assertThat(attemptDao.findByOverrideId(null)).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should read and lock one override's attempts in the order they were made")
    void shouldReadAttemptsInOrder_whenLockedForUpdate() {
        Long second = persist(OVERRIDE, 2, "LOADED").getId();
        Long first = persist(OVERRIDE, 1, "FAILED").getId();
        persist(OTHER_OVERRIDE, 1, "LOADED");
        entityManager.flush();
        entityManager.clear();

        assertThat(attemptDao.findByOverrideIdForUpdate(OVERRIDE))
                .extracting(DhdrViewletAttempt::getId)
                .containsExactly(first, second);
        assertThat(attemptDao.findByOverrideIdForUpdate(null)).isEmpty();
    }

    @Test
    @Tag("aggregate")
    @DisplayName("should report the highest attempt number, and zero when there is no attempt")
    void shouldReturnHighestAttemptNo_forOneOverride() {
        persist(OVERRIDE, 1, "FAILED");
        persist(OVERRIDE, 2, "OPEN");
        persist(OTHER_OVERRIDE, 7, "CLOSED");
        entityManager.flush();
        entityManager.clear();

        assertThat(attemptDao.findMaxAttemptNo(OVERRIDE)).isEqualTo(2);
        assertThat(attemptDao.findMaxAttemptNo(880003L)).isZero();
        assertThat(attemptDao.findMaxAttemptNo(null)).isZero();
    }

    @Test
    @Tag("create")
    @DisplayName("should refuse a second row for the same override and attempt number")
    void shouldRefuseRepeatedAttemptNo_forOneOverride() {
        persist(OVERRIDE, 1, "FAILED");
        persist(OTHER_OVERRIDE, 1, "FAILED");
        entityManager.flush();
        entityManager.clear();

        assertThatThrownBy(() -> {
            persist(OVERRIDE, 1, "OPEN");
            entityManager.flush();
        }).isInstanceOfAny(PersistenceException.class, DataIntegrityViolationException.class);
    }

    private DhdrViewletAttempt persist(Long overrideId, int attemptNo, String status) {
        DhdrViewletAttempt row = new DhdrViewletAttempt();
        row.setOverrideId(overrideId);
        row.setAttemptNo(attemptNo);
        row.setStartedAt(T0.plusSeconds(attemptNo));
        row.setViewletEndpoint("https://viewlet.example.invalid/pcoi");
        row.setProviderNo("900101");
        row.setStatus(status);
        row.setLastUpdateUser("900101");
        row.setLastUpdateDate(T0.plusSeconds(attemptNo));
        attemptDao.persist(row);
        return row;
    }
}
