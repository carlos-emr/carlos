/**
 * Copyright (c) 2013-2015. Department of Computer Science, University of Victoria. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Computer Science
 * LeadLab
 * University of Victoria
 * Victoria, Canada
 *
 * <p>
 * Migrated from legacy JUnit 4 test to JUnit 5 for the CARLOS EMR project (2026).
 */
package io.github.carlos_emr.carlos.dxresearch.service;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.dao.CodeSystemDaoResolver;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DxresearchDAO;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Dxresearch;
import io.github.carlos_emr.carlos.test.base.CarlosTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * A dashboard adds a diagnosis only to the patients who do not have it as an active one.
 *
 * @since 2026-03-07
 */
@Tag("integration")
@Tag("dxresearch")
@Tag("create")
@DisplayName("Diagnoses that are added unless they are active")
@Transactional
class DxRegistryAdditionIntegrationTest extends CarlosTestBase {

    private static final String PROVIDER_NO = "999998";

    @Autowired
    private DxresearchDAO diagnoses;
    @Autowired
    private DemographicDao demographicDao;

    private final LoggedInInfo user = mock(LoggedInInfo.class);
    private final List<Integer> demoNos = new ArrayList<>();
    private DxRegistryService registry;

    @BeforeEach
    void storeTwelvePatients() {
        when(user.getLoggedInProviderNo()).thenReturn(PROVIDER_NO);
        registry = new DxRegistryService(diagnoses, mock(CodeSystemDaoResolver.class), mock(PartialDateDao.class));
        for (int i = 0; i < 12; i++) {
            Demographic demographic = new Demographic();
            demographic.setFirstName("FAKE" + i);
            demographic.setLastName("FAKE-Registry");
            demographic.setSex("M");
            demographic.setYearOfBirth("1990");
            demographic.setMonthOfBirth("01");
            demographic.setDateOfBirth("15");
            demographic.setPatientStatus("AC");
            demographicDao.save(demographic);
            demoNos.add(demographic.getDemographicNo());
        }
        hibernateTemplate.flush();
    }

    private List<Dxresearch> stored(int patient, String code) {
        return diagnoses.findByDemographicNoResearchCodeAndCodingSystem(patient, code, "icd9");
    }

    @Test
    void shouldAddTheDiagnosis_toAllPatients() {
        assertThat(demoNos).allSatisfy(patient -> assertThat(registry.addUnlessActive(user, patient, "icd9", "338.2")).isTrue());

        assertThat(demoNos).allSatisfy(patient -> assertThat(stored(patient, "338.2")).singleElement()
                .extracting(Dxresearch::getDxresearchCode, Dxresearch::getCodingSystem, Dxresearch::getStatus,
                        Dxresearch::getProviderNo).containsExactly("338.2", "icd9", 'A', PROVIDER_NO));
    }

    @Test
    void shouldInsertOnlyOnce_whenTheSameActiveDiagnosisIsSubmittedAgain() {
        int patient = demoNos.get(0);

        assertThat(registry.addUnlessActive(user, patient, "icd9", "250")).isTrue();
        assertThat(registry.addUnlessActive(user, patient, "icd9", "250")).isFalse();

        assertThat(stored(patient, "250")).hasSize(1);
        assertThat(registry.addUnlessActive(user, demoNos.get(1), "icd9", "250")).isTrue();
    }

    @Test
    void shouldAllowNewActiveDiagnosis_whenTheEarlierDiagnosisWasResolved() {
        int patient = demoNos.get(0);
        registry.addUnlessActive(user, patient, "icd9", "250");
        Dxresearch previous = stored(patient, "250").getFirst();
        previous.setStatus('C');
        diagnoses.merge(previous);

        assertThat(registry.addUnlessActive(user, patient, "icd9", "250")).isTrue();

        assertThat(stored(patient, "250")).extracting(Dxresearch::getStatus).containsExactlyInAnyOrder('C', 'A');
    }

    @Test
    void shouldSkipMissingPatient_withoutPreventingTheNextValidAddition() {
        assertThat(registry.addUnlessActive(user, Integer.MAX_VALUE, "icd9", "250")).isFalse();
        assertThat(registry.addUnlessActive(user, demoNos.get(0), "icd9", "250")).isTrue();
    }
}
