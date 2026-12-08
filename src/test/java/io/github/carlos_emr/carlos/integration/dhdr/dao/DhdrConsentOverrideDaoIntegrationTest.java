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
package io.github.carlos_emr.carlos.integration.dhdr.dao;

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Consent override decisions: the report's patient and date filters, the look-up by blocked
 * search, and the stale-copy check that keeps two requests from both advancing one decision.
 * All patients are synthetic.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrConsentOverrideDaoIntegrationTest extends CarlosTestBase {

    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");
    /** Bounds that keep this class's rows apart from anything another test left behind. */
    private static final Instant WINDOW_FROM = T0.minusSeconds(1);
    private static final Instant WINDOW_TO = T0.plusSeconds(3600);

    @Autowired
    private DhdrConsentOverrideDao overrideDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("create")
    @DisplayName("should store every column of a consent decision and return it unchanged")
    void shouldStoreEveryColumn_whenDecisionPersisted() {
        DhdrConsentOverride written = MappedColumnRoundTrip.fill(new DhdrConsentOverride());
        overrideDao.persist(written);
        flushAndClear();

        MappedColumnRoundTrip.assertSameColumns(written, overrideDao.find(written.getId()));
    }

    @Test
    @Tag("filter")
    @DisplayName("should apply no patient filter for a null list and match nothing for an empty one")
    void shouldTreatNullAndEmptyPatientLists_asDifferentFilters() {
        Long first = persist(90001, 4711L, T0).getId();
        Long second = persist(90002, 4712L, T0.plusSeconds(60)).getId();
        flushAndClear();

        assertThat(ids(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, null, 0, 10))).containsExactly(second, first);
        assertThat(overrideDao.countReport(WINDOW_FROM, WINDOW_TO, null)).isEqualTo(2);
        // An empty list is "the name search matched no patient", which must not show every row.
        assertThat(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, List.of(), 0, 10)).isEmpty();
        assertThat(overrideDao.countReport(WINDOW_FROM, WINDOW_TO, List.of())).isZero();
    }

    @Test
    @Tag("filter")
    @DisplayName("should keep only the named patients inside the date window, newest first")
    void shouldFilterByPatientsAndDates_whenGiven() {
        Long early = persist(90001, 4711L, T0).getId();
        Long late = persist(90001, 4712L, T0.plusSeconds(120)).getId();
        persist(90002, 4713L, T0.plusSeconds(60));
        Long third = persist(90003, 4714L, T0.plusSeconds(180)).getId();
        flushAndClear();

        assertThat(ids(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, List.of(90001, 90003), 0, 10)))
                .containsExactly(third, late, early);
        assertThat(overrideDao.countReport(WINDOW_FROM, WINDOW_TO, List.of(90001, 90003))).isEqualTo(3);
        // Inclusive start, exclusive end.
        assertThat(ids(overrideDao.findReport(T0, T0.plusSeconds(120), List.of(90001, 90003), 0, 10)))
                .containsExactly(early);
        assertThat(ids(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, List.of(90001, 90003), 1, 1)))
                .containsExactly(late);
        assertThat(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, List.of(90001), 0, 0)).isEmpty();
    }

    @Test
    @Tag("read")
    @DisplayName("should find the decisions recorded against one blocked search, oldest first")
    void shouldFindDecisions_bySearchTransactionId() {
        Long first = persist(90001, 4711L, T0).getId();
        Long second = persist(90001, 4711L, T0.plusSeconds(5)).getId();
        persist(90001, 4712L, T0.plusSeconds(10));
        flushAndClear();

        assertThat(ids(overrideDao.findBySearchTransactionId(4711L))).containsExactly(first, second);
        assertThat(overrideDao.findBySearchTransactionId(9999L)).isEmpty();
        assertThat(overrideDao.findBySearchTransactionId(null)).isEmpty();
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse to advance a decision from a copy older than the stored row")
    void shouldRefuseUpdate_whenCopyIsStale() {
        Long id = persist(90001, 4711L, T0).getId();
        flushAndClear();

        DhdrConsentOverride stale = overrideDao.find(id);
        entityManager.detach(stale);
        DhdrConsentOverride current = overrideDao.find(id);
        current.setState("VIEWLET_OPEN");
        flushAndClear();

        stale.setState("CANCELLED");

        assertThatThrownBy(() -> {
            overrideDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private DhdrConsentOverride persist(int demographicNo, Long searchTransactionId, Instant createdAt) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setCreatedAt(createdAt);
        row.setProviderNo("900101");
        row.setDemographicNo(demographicNo);
        row.setDecision("CONTINUE");
        row.setReason("Synthetic reason for a test.");
        row.setSearchTransactionId(searchTransactionId);
        row.setSearchMode("DAYS_BACK");
        row.setState("DECIDED");
        row.setLastUpdateUser("900101");
        row.setLastUpdateDate(createdAt);
        overrideDao.persist(row);
        return row;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Long> ids(List<DhdrConsentOverride> rows) {
        return rows.stream().map(DhdrConsentOverride::getId).toList();
    }
}
