/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.commn.dao;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.DemographicCust;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;

/**
 * Integration tests of {@link DemographicCustDao#findByDemographicNos}, the schedule workspace's
 * batch read of patient alerts and notes (issue #7452). Every value is FAKE.
 *
 * @since 2026-12-21
 */
@DisplayName("DemographicCustDao batch read by patient numbers")
@Tag("integration")
@Tag("dao")
@Tag("demographic")
@Tag("read")
@Transactional
class DemographicCustDaoBatchIntegrationTest extends CarlosTestBase {

    @Autowired
    private DemographicCustDao demographicCustDao;

    @Test
    @DisplayName("should key the rows found by patient number and leave missing patients out")
    void shouldReturnRowsKeyedByPatient_whenSomeHaveRows() {
        persist(81001, "FAKE alert one");
        persist(81002, "FAKE alert two");

        Map<Integer, DemographicCust> found = demographicCustDao.findByDemographicNos(List.of(81001, 81002, 81003));

        assertThat(found).containsOnlyKeys(81001, 81002);
        assertThat(found.get(81001).getAlert()).isEqualTo("FAKE alert one");
        assertThat(found.get(81002).getAlert()).isEqualTo("FAKE alert two");
    }

    @Test
    @DisplayName("should ignore null, zero and negative numbers and duplicates")
    void shouldIgnoreInvalidAndDuplicateNumbers_forMixedInput() {
        persist(81011, "FAKE alert");

        Map<Integer, DemographicCust> found = demographicCustDao.findByDemographicNos(
                Arrays.asList(null, 0, -4, 81011, 81011));

        assertThat(found).containsOnlyKeys(81011);
    }

    @Test
    @DisplayName("should read every chunk when the list exceeds one batch")
    void shouldReadEveryChunk_whenListExceedsOneBatch() {
        // The numbers are sorted before they are split: 69999 opens the first chunk and 81022
        // closes the last, so a skipped chunk at either end loses a row.
        persist(69999, "FAKE first");
        persist(81022, "FAKE last");
        List<Integer> ids = new ArrayList<>();
        ids.add(81022);
        for (int i = 0; i < DemographicCustDaoImpl.DEMOGRAPHIC_BATCH_SIZE + 3; i++) {
            ids.add(70000 + i);
        }
        ids.add(69999);

        Map<Integer, DemographicCust> found = demographicCustDao.findByDemographicNos(ids);

        assertThat(found).containsOnlyKeys(69999, 81022);
        assertThat(found.get(69999).getAlert()).isEqualTo("FAKE first");
        assertThat(found.get(81022).getAlert()).isEqualTo("FAKE last");
    }

    @Test
    @DisplayName("should return an empty map for no patients")
    void shouldReturnEmptyMap_forNoPatients() {
        assertThat(demographicCustDao.findByDemographicNos(List.of())).isEmpty();
        assertThat(demographicCustDao.findByDemographicNos(null)).isEmpty();
    }

    @Test
    @DisplayName("should list one patient's row, or nothing for a patient without one")
    void shouldReturnOnlyThatPatientsRow_byDemographicNumber() {
        persist(81031, "FAKE alert");
        persist(81032, "FAKE other alert");

        assertThat(demographicCustDao.findAllByDemographicNumber(81031)).singleElement()
                .extracting(DemographicCust::getAlert).isEqualTo("FAKE alert");
        assertThat(demographicCustDao.findAllByDemographicNumber(81033)).isEmpty();
    }

    private void persist(int demographicNo, String alert) {
        DemographicCust cust = new DemographicCust();
        cust.setId(demographicNo);
        cust.setAlert(alert);
        demographicCustDao.persist(cust);
    }
}
