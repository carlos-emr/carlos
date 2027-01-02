/*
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
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.Drug;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Unit tests for the drug-profile view-model assemblers introduced in Wave W6.
 *
 * @since 2027-01-01
 */
@Tag("unit")
@Tag("prescript")
class DrugProfileViewModelAssemblersUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 42;
    private static final String PROVIDER = "990001";

    private SecurityInfoManager security;
    private DrugDao drugDao;
    private PartialDateDao partialDateDao;
    private ProviderDao providerDao;
    private RxPharmacyService pharmacyService;
    private LoggedInInfo user;

    @BeforeEach
    void setUp() {
        security = createAndRegisterMock(SecurityInfoManager.class);
        drugDao = createAndRegisterMock(DrugDao.class);
        partialDateDao = createAndRegisterMock(PartialDateDao.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(DrugReasonDao.class);
        createAndRegisterMock(CodingSystemManager.class);
        providerDao = createAndRegisterMock(ProviderDao.class);
        pharmacyService = createAndRegisterMock(RxPharmacyService.class);
        DemographicMergeResolver merges = createAndRegisterMock(DemographicMergeResolver.class);
        DemographicManager demographics = createAndRegisterMock(DemographicManager.class);

        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), eq(PATIENT))).thenReturn(true);
        when(security.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        when(merges.findHead(PATIENT)).thenReturn(PATIENT);
        when(merges.getTail(PATIENT)).thenReturn(new java.util.ArrayList<>());

        Demographic demographic = new Demographic();
        demographic.setDemographicNo(PATIENT);
        demographic.setFirstName("FAKE-First");
        demographic.setLastName("FAKE-Last");
        demographic.setProvince("CA-BC");
        when(demographics.getDemographic(any(), eq(PATIENT))).thenReturn(demographic);

        Provider provider = new Provider();
        provider.setProviderNo(PROVIDER);
        user = new LoggedInInfo();
        user.setLoggedInProvider(provider);
    }

    @Test
    void shouldReturn400_whenChartTimelineHasInvalidPatientId() {
        ChartDrugProfileViewModelAssembler assembler = new ChartDrugProfileViewModelAssembler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("demographic_no", "invalid");

        DrugProfileOutcome<ChartDrugProfileViewModel> outcome = assembler.assemble(user, request);

        assertThat(outcome).isEqualTo(new DrugProfileOutcome.Error<>(400));
    }

    @Test
    void shouldKeepEmptySelectionAndDefaultIdentifier_whenTimelineSelectionIsSubmittedBlank() {
        when(drugDao.findByDemographicId(PATIENT)).thenReturn(List.of());
        when(partialDateDao.findMedicationDates(any())).thenReturn(List.of());
        ChartDrugProfileViewModelAssembler assembler = new ChartDrugProfileViewModelAssembler();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("demographic_no", String.valueOf(PATIENT));
        request.addParameter("selectionSubmitted", "true");

        DrugProfileOutcome<ChartDrugProfileViewModel> outcome = assembler.assemble(user, request);

        assertThat(outcome).isInstanceOf(DrugProfileOutcome.Ready.class);
        ChartDrugProfileViewModel model = ((DrugProfileOutcome.Ready<ChartDrugProfileViewModel>) outcome).model();
        assertThat(model.identifier()).isEqualTo("NULL");
        assertThat(model.timelineView().isAnySelected()).isFalse();
    }

    @Test
    void shouldReturnUnavailable_whenMedHistoryHasStaleRevisionInCarlosRx() {
        RxPrescriptionData.Prescription card = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        card.setRandomId(71);
        card.setCustomName("FAKE drug A");
        String originalRevision = card.getDraftRevision();
        String originalSequence = Integer.toString(card.getCalculationSequence());
        card.advanceCalculationSequence();

        RxSessionBean bean = new RxSessionBean() {
            @Override
            public RxPrescriptionData.Prescription getStashItem2(int key) {
                return key == 71 ? card : null;
            }
        };
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);
        request.addParameter("randomId", "71");
        request.addParameter("draftRevision", originalRevision);
        request.addParameter("calculationAck", originalSequence);

        MedHistoryViewModelAssembler assembler = new MedHistoryViewModelAssembler(security);
        MedHistoryViewModel model = assembler.assemble(user, request, true);

        assertThat(model.renderedHistory()).isFalse();
        assertThat(model.serverError()).isFalse();
    }

    @Test
    void shouldPreserveRowIndexAndFilterBlankEntries_whenMedHistoryRendersClassicRx() {
        RxPrescriptionData.Prescription card = new RxPrescriptionData.Prescription(0, PROVIDER, PATIENT);
        card.setRandomId(5);
        card.setCustomName("FAKE drug");

        HashMap<String, String> blank = new HashMap<>();
        blank.put("instruction", "null");
        blank.put("special_instruction", "   ");
        HashMap<String, String> valid = new HashMap<>();
        valid.put("instruction", "Take 1 daily");
        valid.put("special_instruction", "With food");

        RxSessionBean bean = new RxSessionBean() {
            @Override
            public RxPrescriptionData.Prescription getStashItem2(int key) {
                return key == 5 ? card : null;
            }

            @Override
            public ArrayList<HashMap<String, String>> getListMedHistory() {
                return new ArrayList<>(List.of(blank, valid));
            }
        };
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);
        request.addParameter("randomId", "5");

        MedHistoryViewModelAssembler assembler = new MedHistoryViewModelAssembler(security);
        MedHistoryViewModel model = assembler.assemble(user, request, false);

        assertThat(model.renderedHistory()).isTrue();
        assertThat(model.hasVisibleRows()).isTrue();
        assertThat(model.rows()).hasSize(1);
        assertThat(model.rows().getFirst().rowIndex()).isEqualTo(1);
        assertThat(model.rows().getFirst().instruction()).isEqualTo("Take 1 daily");
    }

    @Test
    void shouldReturn400_whenPrintDrugProfileReceivesMalformedIds() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);
        request.addParameter("ids", "12,bad");

        DrugProfilePrintViewModelAssembler assembler =
                new DrugProfilePrintViewModelAssembler(security, drugDao, partialDateDao);

        assertThat(assembler.assemble(user, request, true)).isEqualTo(new DrugProfileOutcome.Error<>(400));
        assertThat(assembler.assemble(user, request, false)).isEqualTo(new DrugProfileOutcome.Error<>(400));
    }

    @Test
    void shouldRedirectToLogout_whenStaticScriptHasNoSessionUser() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("demographicNo", String.valueOf(PATIENT));

        StaticScriptViewModelAssembler assembler = new StaticScriptViewModelAssembler(security, partialDateDao);

        assertThat(assembler.assemble(user, request, false))
                .isEqualTo(new DrugProfileOutcome.Redirect<>("/logoutPage"));
    }

    @Test
    void shouldRedirectToError_whenTopLinks2HasNoOpenRxSessionBean() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("demographicNo", String.valueOf(PATIENT));

        RxTopLinks2ViewModelAssembler assembler = new RxTopLinks2ViewModelAssembler(security, pharmacyService);

        assertThat(assembler.assemble(user, request, false))
                .isEqualTo(new DrugProfileOutcome.Redirect<>("/rx/error.html"));
        assertThat(assembler.assemble(user, request, true))
                .isEqualTo(new DrugProfileOutcome.Redirect<>("/carlosrx/error.html"));
    }

    @Test
    void shouldReturn404_whenPreviousPrintsScriptIsMissing() {
        when(drugDao.findDrugsAndPrescriptions(PATIENT)).thenReturn(List.<Object[]>of());
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);
        request.addParameter("scriptNo", "missing");

        PreviousPrintsViewModelAssembler assembler = new PreviousPrintsViewModelAssembler(security, providerDao);

        assertThat(assembler.assemble(user, request, false)).isEqualTo(new DrugProfileOutcome.Error<>(404));
        assertThat(assembler.assemble(user, request, true)).isEqualTo(new DrugProfileOutcome.Error<>(404));
    }

    @Test
    void shouldReturn403_whenCarlosRxHistoryRequestedWithoutWriteAccess() {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);
        request.addParameter("history", "true");
        when(security.hasPrivilege(any(), eq("_rx"), eq("w"), eq(String.valueOf(PATIENT)))).thenReturn(false);

        MedicationListViewModelAssembler assembler = new MedicationListViewModelAssembler(
                security, drugDao, createAndRegisterMock(DrugReasonDao.class),
                partialDateDao, createAndRegisterMock(CodingSystemManager.class));

        assertThat(assembler.assemble(user, request, true)).isEqualTo(new DrugProfileOutcome.Error<>(403));
    }

    @Test
    void shouldFormatProvinceAsCanadaPostSymbol_whenPrintingClassicProfile() {
        Drug drug = new Drug();
        drug.setId(11);
        drug.setDemographicId(PATIENT);
        drug.setSpecial("FAKE drug dose");
        when(drugDao.findByDemographicIdOrderByPosition(PATIENT, false)).thenReturn(List.of(drug));

        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(PATIENT);
        bean.setProviderNo(PROVIDER);
        MockHttpServletRequest request = openRequest(bean);

        DrugProfilePrintViewModelAssembler assembler =
                new DrugProfilePrintViewModelAssembler(security, drugDao, partialDateDao);
        DrugProfileOutcome<DrugProfilePrintViewModel> outcome = assembler.assemble(user, request, false);

        assertThat(outcome).isInstanceOf(DrugProfileOutcome.Ready.class);
        DrugProfilePrintViewModel model = ((DrugProfileOutcome.Ready<DrugProfilePrintViewModel>) outcome).model();
        assertThat(model.province()).isEqualTo("BC");
        assertThat(model.rows()).hasSize(1);
    }

    private MockHttpServletRequest openRequest(RxSessionBean bean) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("demographicNo", String.valueOf(PATIENT));
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), user);
        RxSessionBeanResolver.register(request.getSession(), bean);
        return request;
    }
}
