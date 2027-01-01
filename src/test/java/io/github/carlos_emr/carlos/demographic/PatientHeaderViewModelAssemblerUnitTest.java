/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.demographic;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Tag;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.DemographicCust;

/**
 * Unit tests for {@link PatientHeaderViewModelAssembler}.
 *
 * @since 2026-12-31
 */
@Tag("unit")
class PatientHeaderViewModelAssemblerUnitTest {

    @Test
    void shouldResolveParameterPriorityAndBuildEditUrl_whenPatientExists() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        DemographicCustDao demographicCustDao = mock(DemographicCustDao.class);
        Demographic demographic = new Demographic();
        demographic.setDemographicNo(101);
        demographic.setLastName("FAKE-Last");
        demographic.setFirstName("FAKE-First");
        demographic.setTitle("Mx");
        demographic.setYearOfBirth("1990");
        demographic.setMonthOfBirth("05");
        demographic.setDateOfBirth("15");
        demographic.setSex("F");
        demographic.setHin("9999000011");
        DemographicCust cust = new DemographicCust();
        cust.setId(101);
        cust.setAlert("FAKE allergy alert");
        when(demographicDao.getDemographic("101")).thenReturn(demographic);
        when(demographicCustDao.find(Integer.valueOf(101))).thenReturn(cust);

        PatientHeaderViewModelAssembler assembler = new PatientHeaderViewModelAssembler(demographicDao, demographicCustDao);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setParameter("demo", "101");
        request.setParameter("demographic", "202");

        PatientHeaderViewModel vm = assembler.assemble(request);

        assertThat(vm).isNotNull();
        assertThat(vm.demographicEditUrl()).isEqualTo("/demographic/DemographicEdit?demographic_no=101");
        assertThat(vm.lastName()).isEqualTo("FAKE-Last");
        assertThat(vm.firstName()).isEqualTo("FAKE-First");
        assertThat(vm.title()).isEqualTo("Mx");
        assertThat(vm.alert()).isEqualTo("FAKE allergy alert");
        assertThat(vm.hin()).isEqualTo("9999000011");
    }

    @Test
    void shouldReturnNull_whenPatientParameterMissingOrNotFound() {
        DemographicDao demographicDao = mock(DemographicDao.class);
        DemographicCustDao demographicCustDao = mock(DemographicCustDao.class);
        PatientHeaderViewModelAssembler assembler = new PatientHeaderViewModelAssembler(demographicDao, demographicCustDao);

        assertThat(assembler.assemble(new MockHttpServletRequest())).isNull();
        assertThat(assembler.assemble("999")).isNull();
    }
}
