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

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConfig;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import jakarta.persistence.EntityManager;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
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
 * The single DHDR settings row: read by its fixed identifier, and protected against an edit made
 * from a stale copy.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrConfigDaoIntegrationTest extends CarlosTestBase {

    private static final Instant SAVED_AT = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired
    private DhdrConfigDao configDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    /**
     * Starts every test without a settings row. The migration seeds the row, so on a migrated
     * schema it is there and on a schema built from the entities it is not; removing it makes
     * the tests mean the same on both. The removal is rolled back with the test.
     */
    @BeforeEach
    void removeSettingsRow() {
        entityManager.createQuery("DELETE FROM DhdrConfig").executeUpdate();
        entityManager.flush();
        entityManager.clear();
    }

    @Test
    @Tag("read")
    @DisplayName("should return nothing when there is no settings row")
    void shouldReturnEmpty_whenNoSettingsRow() {
        assertThat(configDao.findSingleton()).isEmpty();
    }

    @Test
    @Tag("create")
    @DisplayName("should store every column of the settings row and return it unchanged")
    void shouldStoreEveryColumn_whenSettingsPersisted() {
        DhdrConfig written = MappedColumnRoundTrip.fill(new DhdrConfig());
        configDao.persist(written);
        flushAndClear();

        DhdrConfig found = configDao.findSingleton().orElseThrow();

        assertThat(found.getId()).isEqualTo(DhdrConfig.SINGLETON_ID);
        MappedColumnRoundTrip.assertSameColumns(written, found);
    }

    @Test
    @Tag("create")
    @DisplayName("should store the seeded defaults when a new settings row is saved as it is")
    void shouldStoreSeededDefaults_whenNewSettingsSavedUnchanged() {
        DhdrConfig written = new DhdrConfig();
        written.setLastUpdateDate(SAVED_AT);
        configDao.persist(written);
        flushAndClear();

        DhdrConfig found = configDao.findSingleton().orElseThrow();

        assertThat(found.isEnabled()).isFalse();
        assertThat(found.getEndpointValue()).isNull();
        assertThat(found.getServiceLabel()).isEqualTo(DhdrConfig.DEFAULT_SERVICE_LABEL);
        assertThat(found.getQueryProfile()).isEqualTo(DhdrConfig.DEFAULT_QUERY_PROFILE);
        assertThat(found.getDefaultSearchDays()).isEqualTo(DhdrConfig.DEFAULT_SEARCH_DAYS);
        assertThat(found.getDefaultRangeFromDaysAgo()).isNull();
        assertThat(found.getDefaultRangeToDaysAgo()).isNull();
        assertThat(found.getAllEventsFromDate()).isEqualTo(DhdrConfig.DEFAULT_ALL_EVENTS_FROM_DATE);
        assertThat(found.getPageSize()).isEqualTo(DhdrConfig.DEFAULT_PAGE_SIZE);
        assertThat(found.getMaxEvents()).isEqualTo(DhdrConfig.DEFAULT_MAX_EVENTS);
        assertThat(found.getSearchDeadlineSeconds()).isEqualTo(DhdrConfig.DEFAULT_SEARCH_DEADLINE_SECONDS);
        assertThat(found.getMinTokenSecondsForOverride())
                .isEqualTo(DhdrConfig.DEFAULT_MIN_TOKEN_SECONDS_FOR_OVERRIDE);
        // No user has saved the row yet.
        assertThat(found.getLastUpdateUser()).isNull();
        assertThat(found.getLastUpdateDate()).isEqualTo(SAVED_AT);
        assertThat(found.getVersion()).isZero();
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse an update made from a copy older than the stored row")
    void shouldRefuseUpdate_whenCopyIsStale() {
        DhdrConfig written = new DhdrConfig();
        written.setLastUpdateDate(SAVED_AT);
        configDao.persist(written);
        flushAndClear();

        DhdrConfig stale = configDao.findSingleton().orElseThrow();
        entityManager.detach(stale);
        DhdrConfig current = configDao.findSingleton().orElseThrow();
        current.setEnabled(true);
        flushAndClear();
        assertThat(configDao.findSingleton().orElseThrow().getVersion()).isEqualTo(1L);
        entityManager.clear();

        stale.setServiceLabel("Stale edit");

        assertThatThrownBy(() -> {
            configDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }
}
