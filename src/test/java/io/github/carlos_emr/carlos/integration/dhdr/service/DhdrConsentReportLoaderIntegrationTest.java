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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicMerged;
import io.github.carlos_emr.carlos.integration.dhdr.command.DhdrConsentReportCommand;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrConsentOverrideDao;
import io.github.carlos_emr.carlos.integration.dhdr.dao.DhdrTransactionLogDao;
import io.github.carlos_emr.carlos.integration.dhdr.model.DhdrConsentOverride;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The consent unblock report's last-name filter against stored patients: a decision recorded on a
 * chart that was merged into another afterwards is still listed. All patients are synthetic.
 *
 * @since 2026-12-24
 */
@Tag("integration")
@Tag("dao")
@Tag("dhdr")
@Transactional
class DhdrConsentReportLoaderIntegrationTest extends CarlosTestBase {

    private static final Instant T0 = Instant.parse("2026-12-01T15:00:00Z");
    private static final String PROVIDER = "900101";

    @Autowired
    private DhdrConsentOverrideDao overrideDao;

    @Autowired
    private DhdrTransactionLogDao logDao;

    @Autowired
    private DemographicDao demographicDao;

    @Autowired
    private DemographicMergedDao demographicMergedDao;

    @Autowired
    private ProviderDao providerDao;

    @PersistenceContext(unitName = "entityManagerFactory")
    private EntityManager entityManager;

    @Test
    @Tag("filter")
    @DisplayName("should list the decisions of a merged chart when filtered by last name alone")
    void shouldListMergedChart_whenFilteredByLastName() {
        String lastName = "FAKE-Merged" + System.nanoTime();
        Integer kept = patient(lastName);
        Integer merged = patient(lastName);
        Integer other = patient("FAKE-Unmerged" + System.nanoTime());
        DemographicMerged merge = new DemographicMerged();
        merge.setDemographicNo(merged);
        merge.setMergedTo(kept);
        merge.setDeleted(0);
        demographicMergedDao.persist(merge);
        decision(kept, 4711L, T0);
        decision(merged, 4712L, T0.plusSeconds(60));
        decision(other, 4713L, T0.plusSeconds(120));
        hibernateTemplate.flush();
        entityManager.flush();
        DhdrConsentReportLoader loader =
                new DhdrConsentReportLoader(overrideDao, logDao, demographicDao, providerDao);

        assertThat(loader.load(new DhdrConsentReportCommand(null, null, null, lastName, 0)).page().rows())
                .extracting(entry -> entry.decision().getDemographicNo())
                .containsExactly(merged, kept);
    }

    private Integer patient(String lastName) {
        Demographic patient = new Demographic();
        patient.setFirstName("Test");
        patient.setLastName(lastName);
        patient.setPrefName(""); // The published MariaDB schema requires a non-null preferred name.
        patient.setPatientStatus("AC");
        patient.setProviderNo(PROVIDER);
        patient.setYearOfBirth("1980");
        patient.setMonthOfBirth("01");
        patient.setDateOfBirth("15");
        patient.setSex("F");
        demographicDao.save(patient);
        hibernateTemplate.flush();
        return patient.getDemographicNo();
    }

    private void decision(Integer demographicNo, Long searchTransactionId, Instant createdAt) {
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
    }
}
