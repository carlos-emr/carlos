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

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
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
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Consent override decisions: the report's patient and date filters and its paging, the look-up
 * by blocked search, the open consent session of a user, the earlier session on a grant, the two
 * unique keys (one decision for a blocked search, one open session for a user), and the
 * stale-copy check that keeps two requests from both advancing one decision. All patients are
 * synthetic.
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
    private static final String PROVIDER = "900101";
    private static final String COLLEAGUE = "900102";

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
    @Tag("query")
    @DisplayName("should page the report without overlap when decisions share a time")
    void shouldPageWithoutOverlap_whenDecisionsShareTime() {
        Long first = persist(90001, 4711L, T0).getId();
        Long second = persist(90001, 4712L, T0).getId();
        Long third = persist(90001, 4713L, T0).getId();
        flushAndClear();

        // The time is the same for all three, so only the identifier can order them.
        assertThat(ids(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, null, 0, 2))).containsExactly(third, second);
        assertThat(ids(overrideDao.findReport(WINDOW_FROM, WINDOW_TO, null, 2, 2))).containsExactly(first);
    }

    @Test
    @Tag("read")
    @DisplayName("should find the one decision recorded against a blocked search")
    void shouldFindDecision_bySearchTransactionId() {
        Long id = persist(90001, 4711L, T0).getId();
        persist(90001, 4712L, T0.plusSeconds(10));
        flushAndClear();

        assertThat(overrideDao.findBySearchTransactionId(4711L)).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(id);
        assertThat(overrideDao.findBySearchTransactionId(9999L)).isEmpty();
        assertThat(overrideDao.findBySearchTransactionId(null)).isEmpty();
    }

    @Test
    @Tag("create")
    @DisplayName("should refuse a second decision for the same blocked search")
    void shouldRefuseSecondDecision_forSameBlockedSearch() {
        persist(90001, 4711L, T0);
        flushAndClear();

        assertThatThrownBy(() -> {
            persist(90001, 4711L, T0.plusSeconds(5));
            entityManager.flush();
        }).isInstanceOfAny(PersistenceException.class, DataIntegrityViolationException.class);
    }

    @Test
    @Tag("read")
    @DisplayName("should find the consent session a user has open, whatever grant it ran under")
    void shouldFindOpenSession_byProviderNo() {
        persist(90001, 4711L, T0);
        DhdrConsentOverride closed = persist(90001, 4712L, T0.plusSeconds(10));
        closed.setGrantId(770001L);
        closed.setPatientOpenedAt(T0.plusSeconds(11));
        DhdrConsentOverride open = persist(90002, 4713L, T0.plusSeconds(20));
        open.setGrantId(770002L);
        open.setPatientOpenedAt(T0.plusSeconds(21));
        open.setOpenProviderNo(PROVIDER);
        DhdrConsentOverride colleague = persist(90003, 4714L, T0.plusSeconds(30));
        colleague.setProviderNo(COLLEAGUE);
        colleague.setOpenProviderNo(COLLEAGUE);
        flushAndClear();

        assertThat(overrideDao.findOpenByProviderNo(PROVIDER)).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(open.getId());
        assertThat(overrideDao.findOpenByProviderNo(" " + PROVIDER + " ")).isPresent();
        assertThat(overrideDao.findOpenByProviderNo("900103")).isEmpty();
        assertThat(overrideDao.findOpenByProviderNo(" ")).isEmpty();
        assertThat(overrideDao.findOpenByProviderNo(null)).isEmpty();
    }

    @Test
    @Tag("update")
    @DisplayName("should refuse a second open consent session for one user")
    void shouldRefuseSecondOpenSession_forOneUser() {
        DhdrConsentOverride first = persist(90001, 4711L, T0);
        first.setOpenProviderNo(PROVIDER);
        DhdrConsentOverride second = persist(90002, 4712L, T0.plusSeconds(10));
        flushAndClear();

        DhdrConsentOverride reloaded = overrideDao.find(second.getId());
        reloaded.setOpenProviderNo(PROVIDER);

        assertThatThrownBy(() -> entityManager.flush())
                .isInstanceOfAny(PersistenceException.class, DataIntegrityViolationException.class);
    }

    @Test
    @Tag("update")
    @DisplayName("should allow any number of finished sessions and a new open one after a close")
    void shouldAllowNewOpenSession_whenEarlierOneClosed() {
        DhdrConsentOverride first = persist(90001, 4711L, T0);
        first.setOpenProviderNo(PROVIDER);
        persist(90002, 4712L, T0.plusSeconds(10));
        persist(90003, 4713L, T0.plusSeconds(20));
        flushAndClear();

        // Closing empties the column; the two rows that never opened hold no value either.
        overrideDao.find(first.getId()).setOpenProviderNo(null);
        flushAndClear();
        DhdrConsentOverride next = overrideDao.findBySearchTransactionId(4712L).orElseThrow();
        next.setOpenProviderNo(PROVIDER);
        flushAndClear();

        assertThat(overrideDao.findOpenByProviderNo(PROVIDER)).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(next.getId());
    }

    @Test
    @Tag("read")
    @DisplayName("should find the user's latest session opened under a grant, leaving one decision out")
    void shouldFindLatestOpenedSession_byGrantAndProvider() {
        DhdrConsentOverride never = persist(90001, 4711L, T0);
        never.setGrantId(770001L);
        DhdrConsentOverride earlier = persist(90001, 4712L, T0.plusSeconds(10));
        earlier.setGrantId(770001L);
        earlier.setPatientOpenedAt(T0.plusSeconds(11));
        DhdrConsentOverride later = persist(90002, 4713L, T0.plusSeconds(20));
        later.setGrantId(770001L);
        later.setPatientOpenedAt(T0.plusSeconds(21));
        DhdrConsentOverride otherGrant = persist(90003, 4714L, T0.plusSeconds(30));
        otherGrant.setGrantId(770002L);
        otherGrant.setPatientOpenedAt(T0.plusSeconds(31));
        // A colleague's session under the same grant number, later than every one above. It can
        // exist only if a grant number were issued twice; the look-up must not return it.
        DhdrConsentOverride colleague = persist(90004, 4715L, T0.plusSeconds(40));
        colleague.setProviderNo(COLLEAGUE);
        colleague.setGrantId(770001L);
        colleague.setPatientOpenedAt(T0.plusSeconds(41));
        flushAndClear();

        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, PROVIDER, null)).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(later.getId());
        // The decision being opened is left out, so its predecessor on the grant is found.
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, PROVIDER, later.getId())).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(earlier.getId());
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, PROVIDER, earlier.getId())).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(later.getId());
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, COLLEAGUE, null)).get()
                .extracting(DhdrConsentOverride::getId).isEqualTo(colleague.getId());
        // A session that never sent a patient context has no close outstanding.
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770003L, PROVIDER, null)).isEmpty();
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(null, PROVIDER, null)).isEmpty();
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, null, null)).isEmpty();
        assertThat(overrideDao.findLatestOpenedByGrantAndProvider(770001L, " ", null)).isEmpty();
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

        stale.setState("CLOSED");

        assertThatThrownBy(() -> {
            overrideDao.merge(stale);
            entityManager.flush();
        }).isInstanceOfAny(OptimisticLockException.class, OptimisticLockingFailureException.class);
    }

    private DhdrConsentOverride persist(int demographicNo, Long searchTransactionId, Instant createdAt) {
        DhdrConsentOverride row = new DhdrConsentOverride();
        row.setCreatedAt(createdAt);
        row.setProviderNo(PROVIDER);
        row.setDemographicNo(demographicNo);
        row.setDecision("CONTINUE");
        row.setReason("Synthetic reason for a test.");
        row.setSearchTransactionId(searchTransactionId);
        row.setSearchMode("DAYS_BACK");
        row.setState("RECORDED");
        row.setLastUpdateUser(PROVIDER);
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
