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

import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrTransactionLog;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.test.support.MappedColumnRoundTrip;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The DHDR transaction log: stable newest-first paging, each filter, the reference search, and
 * that a row comes back with what was stored. All patients and identifiers are synthetic.
 *
 * @since 2026-12-08
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrTransactionLogDaoIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER = "900101";
    private static final String OTHER_PROVIDER = "900102";
    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");

    @Autowired
    private DhdrTransactionLogDao logDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("read")
    @DisplayName("should page newest first without overlap when rows share a start time")
    void shouldPageWithoutOverlap_whenRowsShareStartTime() {
        List<Long> ids = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ids.add(persist(PROVIDER, 90001, "SUCCESS", T0, "emr-" + i).getId());
        }
        flushAndClear();

        List<Long> paged = new ArrayList<>();
        for (int offset = 0; offset < 6; offset += 2) {
            logDao.findFiltered(PROVIDER, null, null, null, null, null, offset, 2)
                    .forEach(row -> paged.add(row.getId()));
        }

        ids.sort(Comparator.reverseOrder());
        assertThat(paged).containsExactlyElementsOf(ids);
    }

    @Test
    @Tag("read")
    @DisplayName("should put the most recently started interaction first")
    void shouldOrderNewestFirst_whenStartTimesDiffer() {
        Long oldest = persist(PROVIDER, 90001, "SUCCESS", T0, "emr-a").getId();
        Long newest = persist(PROVIDER, 90001, "SUCCESS", T0.plusSeconds(120), "emr-b").getId();
        Long middle = persist(PROVIDER, 90001, "SUCCESS", T0.plusSeconds(60), "emr-c").getId();
        flushAndClear();

        assertThat(logDao.findFiltered(PROVIDER, null, null, null, null, null, 0, 10))
                .extracting(DhdrTransactionLog::getId)
                .containsExactly(newest, middle, oldest);
    }

    @Test
    @Tag("filter")
    @DisplayName("should apply each filter on its own, with an inclusive start and an exclusive end")
    void shouldApplyEachFilter_whenGiven() {
        Long mine = persist(PROVIDER, 90001, "SUCCESS", T0, "emr-a").getId();
        Long otherPatient = persist(PROVIDER, 90002, "CONSENT_BLOCKED", T0.plusSeconds(60), "emr-b").getId();
        Long otherUser = persist(OTHER_PROVIDER, 90001, "SUCCESS", T0.plusSeconds(120), "emr-c").getId();
        flushAndClear();

        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, null, null, null, 0, 10)))
                .containsExactly(otherPatient, mine);
        assertThat(ids(logDao.findFiltered(null, 90001, null, null, T0, T0.plusSeconds(121), 0, 10)))
                .containsExactly(otherUser, mine);
        assertThat(ids(logDao.findFiltered(PROVIDER, null, "CONSENT_BLOCKED", null, null, null, 0, 10)))
                .containsExactly(otherPatient);
        // The lower bound includes T0; the upper bound stops just short of the row at T0 + 60 s.
        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, null, T0, T0.plusSeconds(60), 0, 10)))
                .containsExactly(mine);
        // Blank text filters are not applied.
        assertThat(ids(logDao.findFiltered(" ", 90002, "", "  ", null, null, 0, 10)))
                .containsExactly(otherPatient);
    }

    @Test
    @Tag("search")
    @DisplayName("should find a row by any of its three recorded references, exactly")
    void shouldMatchReference_byAnyRecordedIdentifier() {
        DhdrTransactionLog row = persist(PROVIDER, 90001, "SUCCESS", T0, "emr-ref-1");
        row.setGatewayTransactionId("gw-ref-1");
        persist(PROVIDER, 90001, "SUCCESS", T0.plusSeconds(1), "emr-ref-2");
        flushAndClear();

        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, "emr-ref-1", null, null, 0, 10)))
                .containsExactly(row.getId());
        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, " gw-ref-1 ", null, null, 0, 10)))
                .containsExactly(row.getId());
        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, row.getSupportRef(), null, null, 0, 10)))
                .containsExactly(row.getId());
        // No partial matching: a reference is an identifier, not a search phrase.
        assertThat(logDao.findFiltered(PROVIDER, null, null, "emr-ref", null, null, 0, 10)).isEmpty();
    }

    @Test
    @Tag("aggregate")
    @DisplayName("should count the rows the same filters page through")
    void shouldCountMatchingRows_forSameFilters() {
        persist(PROVIDER, 90001, "SUCCESS", T0, "emr-a");
        persist(PROVIDER, 90001, "FAILED", T0.plusSeconds(60), "emr-b");
        persist(PROVIDER, 90002, "SUCCESS", T0.plusSeconds(120), "emr-c");
        flushAndClear();

        assertThat(logDao.countFiltered(PROVIDER, null, null, null, null, null)).isEqualTo(3);
        assertThat(logDao.countFiltered(PROVIDER, 90001, null, null, null, null)).isEqualTo(2);
        assertThat(logDao.countFiltered(PROVIDER, 90001, "FAILED", null, null, null)).isEqualTo(1);
        assertThat(logDao.countFiltered(PROVIDER, null, null, "emr-c", null, null)).isEqualTo(1);
        assertThat(logDao.countFiltered(PROVIDER, null, null, null, T0.plusSeconds(60), T0.plusSeconds(120)))
                .isEqualTo(1);
        assertThat(logDao.countFiltered(PROVIDER, 90003, null, null, null, null)).isZero();
    }

    @Test
    @Tag("read")
    @DisplayName("should return nothing for a page size below one and clamp a negative offset")
    void shouldReturnNothing_whenLimitBelowOne() {
        Long only = persist(PROVIDER, 90001, "SUCCESS", T0, "emr-a").getId();
        flushAndClear();

        assertThat(logDao.findFiltered(PROVIDER, null, null, null, null, null, 0, 0)).isEmpty();
        assertThat(logDao.findFiltered(PROVIDER, null, null, null, null, null, 0, -5)).isEmpty();
        assertThat(ids(logDao.findFiltered(PROVIDER, null, null, null, null, null, -3, 10))).containsExactly(only);
    }

    @Test
    @Tag("read")
    @DisplayName("should read the rows with the given identifiers in identifier order")
    void shouldReturnRows_byIds() {
        Long first = persist(PROVIDER, 90001, "CONSENT_BLOCKED", T0, "emr-a").getId();
        persist(PROVIDER, 90001, "SUCCESS", T0.plusSeconds(1), "emr-b");
        Long third = persist(PROVIDER, 90002, "CONSENT_BLOCKED", T0.plusSeconds(2), "emr-c").getId();
        flushAndClear();

        // Asked for out of order, with one identifier that names no row.
        assertThat(ids(logDao.findByIds(List.of(third, first, Long.MAX_VALUE)))).containsExactly(first, third);
        assertThat(logDao.findByIds(List.of())).isEmpty();
        assertThat(logDao.findByIds(null)).isEmpty();
    }

    @Test
    @Tag("create")
    @DisplayName("should store every column of an interaction and return it unchanged")
    void shouldStoreEveryColumn_whenRowPersisted() {
        DhdrTransactionLog written = MappedColumnRoundTrip.fill(new DhdrTransactionLog());
        logDao.persist(written);
        flushAndClear();

        MappedColumnRoundTrip.assertSameColumns(written, logDao.find(written.getId()));
    }

    @Test
    @Tag("create")
    @DisplayName("should keep an identifier list longer than a TEXT column holds")
    void shouldKeepLongIdentifierLists_whenRowReloaded() {
        // Longer than a TEXT column holds (65,535 bytes), so this needs the MEDIUMTEXT mapping.
        String manyDocumentIds = "MedicationDispense/synthetic-0001,".repeat(2500);
        String manyDispenseRefs = "synthetic-dispense-0001,".repeat(3000);
        DhdrTransactionLog row = persist(PROVIDER, 90001, "SUCCESS", T0, "emr-full");
        row.setDocumentIds(manyDocumentIds);
        row.setDispenseRefs(manyDispenseRefs);
        flushAndClear();

        DhdrTransactionLog found = logDao.find(row.getId());

        assertThat(found.getDocumentIds()).isEqualTo(manyDocumentIds);
        assertThat(found.getDispenseRefs()).isEqualTo(manyDispenseRefs);
    }

    private DhdrTransactionLog persist(
            String providerNo, int demographicNo, String outcome, Instant startedAt, String emrTransactionId) {
        DhdrTransactionLog row = new DhdrTransactionLog();
        row.setStartedAt(startedAt);
        row.setEhrService("DHDR");
        row.setTransactionType("SEARCH");
        row.setEmrTransactionId(emrTransactionId);
        row.setProviderNo(providerNo);
        row.setDemographicNo(demographicNo);
        row.setStatus("COMPLETE");
        row.setOutcome(outcome);
        row.setSupportRef("support-" + emrTransactionId);
        row.setLastUpdateUser(providerNo);
        row.setLastUpdateDate(startedAt);
        logDao.persist(row);
        return row;
    }

    private void flushAndClear() {
        entityManager.flush();
        entityManager.clear();
    }

    private static List<Long> ids(List<DhdrTransactionLog> rows) {
        return rows.stream().map(DhdrTransactionLog::getId).toList();
    }
}
