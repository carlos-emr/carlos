/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.billings.ca.bc.pageUtil;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingPreferencesDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.data.SupServiceCodeAssocDAO;
import io.github.carlos_emr.carlos.billings.ca.bc.service.ServiceCodeAssociationService;
import io.github.carlos_emr.carlos.commn.dao.BillingBCDao;
import io.github.carlos_emr.carlos.commn.dao.BillingPaymentTypeDao;
import io.github.carlos_emr.carlos.commn.dao.BillingreferralDao;
import io.github.carlos_emr.carlos.commn.dao.BillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlBillingServiceDao;
import io.github.carlos_emr.carlos.commn.dao.CtlDiagCodeDao;
import io.github.carlos_emr.carlos.commn.dao.DiagnosticCodeDao;
import io.github.carlos_emr.carlos.commn.dao.PropertyDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.test.support.ClinicSettings;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Unit tests for {@link BillingBcFormViewModelAssembler} (including DEF-052 and DEF-222 safeguards). */
@Tag("unit")
@Tag("billing")
@DisplayName("BillingBcFormViewModelAssembler")
class BillingBcFormViewModelAssemblerUnitTest extends CarlosUnitTestBase {

    @Test
    void shouldExcludeNonSearchableCodingSystems_andFallbackBlankClarificationLabel() {
        try (ClinicSettings ignored = new ClinicSettings()
                .set("dxResearch_coding_sys", "icd9,icd10,SnomedCore")
                .set("DISABLE_MSP_DX_SYSTEM", "false")
                .set("BILLING_DX_REFERENCE", "yes")
                .set("visittype", "A")) {
            CtlBillingServiceDao forms = createAndRegisterMock(CtlBillingServiceDao.class);
            when(forms.getAllServiceTypes()).thenReturn(List.<Object[]>of(new Object[]{"FAKE GP", "GP"}));
            BillingBCDao bcDao = createAndRegisterMock(BillingBCDao.class);
            when(bcDao.findBillingServices(any(), anyString(), anyString(), anyString())).thenReturn(List.of());
            when(bcDao.findBillingVisits(any())).thenReturn(List.of());
            when(bcDao.findBillingLocations(any())).thenReturn(List.<Object[]>of(new Object[]{"LOC1", "  "}));
            createAndRegisterMock(CtlDiagCodeDao.class);
            createAndRegisterMock(DiagnosticCodeDao.class);
            createAndRegisterMock(BillingServiceDao.class);
            createAndRegisterMock(BillingmasterDAO.class);
            createAndRegisterMock(BillingPaymentTypeDao.class);
            createAndRegisterMock(ProviderDao.class);

            PropertyDao propertyDao = createAndRegisterMock(PropertyDao.class);
            DemographicManager demographics = createAndRegisterMock(DemographicManager.class);
            BillingreferralDao referrals = createAndRegisterMock(BillingreferralDao.class);
            SupServiceCodeAssocDAO supDao = createAndRegisterMock(SupServiceCodeAssocDAO.class);
            when(supDao.getAssociationKeyValues()).thenReturn(Map.of("00100", "T0010"));
            ServiceCodeAssociationService associations = createAndRegisterMock(ServiceCodeAssociationService.class);
            BillingPreferencesDAO billingPrefs = createAndRegisterMock(BillingPreferencesDAO.class);
            SecurityInfoManager security = createAndRegisterMock(SecurityInfoManager.class);

            Demographic patient = new Demographic();
            patient.setDemographicNo(7);
            patient.setFirstName("FAKE-First");
            patient.setLastName("FAKE-Last");
            when(demographics.getDemographic(any(), eq("7"))).thenReturn(patient);

            BillingSessionBean bean = new BillingSessionBean();
            bean.setPatientNo("7");
            bean.setApptNo("0");
            bean.setBillRegion("BC");
            bean.setApptDate("2026-10-16");

            MockHttpServletRequest request = new MockHttpServletRequest("GET", "/carlos/billing/CA/BC/billingSetup");
            request.setContextPath("/carlos");
            request.setAttribute(BcBillStaging.BEAN_ATTRIBUTE, bean);
            request.setAttribute(BcBillStaging.KEY_PARAMETER, "FAKE-KEY");
            LoggedInInfo user = mock(LoggedInInfo.class);
            when(user.getLoggedInProviderNo()).thenReturn("999998");

            BillingBcFormViewModelAssembler assembler = new BillingBcFormViewModelAssembler(
                    propertyDao, demographics, referrals, supDao, associations, billingPrefs, security);
            BillingBcFormViewModel model = assembler.assemble(request, user);

            assertThat(model.codingSystems()).containsExactly("icd9", "icd10");
            assertThat(model.icd10Available()).isTrue();
            assertThat(model.showMspDxSystem()).isTrue();
            assertThat(model.showDxReference()).isTrue();
            assertThat(model.locations()).hasSize(1);
            assertThat(model.locations().getFirst().description()).isEqualTo("LOC1");
            assertThat(model.trayAssocCodesJson()).isEqualTo("[[\"00100\",\"T0010\"]]");
        }
    }
}
