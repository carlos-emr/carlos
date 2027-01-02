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
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DrugDao;
import io.github.carlos_emr.carlos.commn.dao.DrugReasonDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.demographic.data.DemographicMergeResolver;
import io.github.carlos_emr.carlos.managers.CodingSystemManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.MedicationReconciliationService;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** The right to the patient is tested for all pages together, in {@code RxRequestedPatientAccessUnitTest}. */
@Tag("unit")
@Tag("prescript")
class DrugProfileControllerUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager rights;
    private MedicationReconciliationService reconciliations;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        reconciliations = createAndRegisterMock(MedicationReconciliationService.class);
        DrugDao drugs = createAndRegisterMock(DrugDao.class);
        PartialDateDao partialDates = createAndRegisterMock(PartialDateDao.class);
        createAndRegisterMock(DrugReasonDao.class);
        createAndRegisterMock(CodingSystemManager.class);
        createAndRegisterMock(ProviderDao.class);
        createAndRegisterMock(RxPharmacyService.class);
        DemographicMergeResolver merges = createAndRegisterMock(DemographicMergeResolver.class);
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), eq(42))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(true);
        when(merges.findHead(42)).thenReturn(42);
        when(merges.getTail(42)).thenReturn(new java.util.ArrayList<>());
        when(drugs.findByDemographicId(42)).thenReturn(List.of());
        when(partialDates.findMedicationDates(any())).thenReturn(List.of());
    }

    /** The form of the time line sends the chosen drugs in a POST. */
    @ParameterizedTest
    @CsvSource({"/rx/ViewChartDrugProfile, 200", "/carlosrx/ViewChartDrugProfile, 200", "/rx/ViewListDrugs, 405",
            "/carlosrx/ViewStaticScript2, 405"})
    void shouldAnswerAPost_onlyOnTheTimeLine(String address, int status) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(42))).thenReturn(true);

        assertThat(send("POST", address, "42").getStatus()).isEqualTo(status);
    }

    /** The right to the name of the doctor is enough, whatever the patient is; the shipped administrator has it without {@code _rx}. */
    @ParameterizedTest
    @CsvSource({"rx, true, true, 200", "carlosrx, true, true, 200", "rx, false, true, 200", "carlosrx, false, true, 200",
            "rx, true, false, 403", "carlosrx, true, false, 403"})
    void shouldAskForTheRightToTheDoctorsName_forTheBarAboveThePrescriptions(String directory, boolean prescriptions,
            boolean doctorName, int status) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(prescriptions);
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.doctorName"), eq("r"), isNull())).thenReturn(doctorName);

        MockHttpServletResponse response = send("GET", "/" + directory + "/ViewTopLinks", "42");

        assertThat(response.getStatus()).isEqualTo(status);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + (status == 200 ? directory + "/TopLinks.jsp" : "error/securityError.jsp"));
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"false, false", "false, true", "true, false", "true, true"})
    void shouldAllowSignedInUsers_forTopLinksFragment(boolean prescriptions, boolean doctorName) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(prescriptions);
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.doctorName"), eq("r"), isNull())).thenReturn(doctorName);

        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugProfileController.class)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/rx/TopLinksFragment");
            request.addParameter("demographicNo", "42");
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/TopLinks.jsp");
            RxTopLinksViewModel model = (RxTopLinksViewModel) request.getAttribute("rxTopLinks");
            assertThat(model).isNotNull();
            assertThat(model.getDemographicNo()).isEqualTo("42");
            assertThat(model.getChartContext()).isEmpty();
            assertThat(model.isCanViewMrp()).isEqualTo(doctorName);
        }
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"false, false", "true, true"})
    void shouldAllowSignedInUsers_forCarlosRxTopLinksFragment(boolean prescriptions, boolean doctorName) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(prescriptions);
        when(rights.hasPrivilege(any(), eq("_newCasemgmt.doctorName"), eq("r"), isNull())).thenReturn(doctorName);

        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugProfileController.class)) {
            MockHttpServletRequest request = pages.signedIn("GET", "/carlosrx/TopLinksFragment");
            request.addParameter("demographicNo", "42");
            MockHttpServletResponse response = pages.send(request);

            assertThat(response.getStatus()).isEqualTo(200);
            assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/carlosrx/TopLinks.jsp");
            RxTopLinksViewModel model = (RxTopLinksViewModel) request.getAttribute("rxTopLinks");
            assertThat(model).isNotNull();
            assertThat(model.getDemographicNo()).isEqualTo("42");
            assertThat(model.isCanViewMrp()).isEqualTo(doctorName);
        }
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @CsvSource({"/rx/TopLinks2Fragment, /rx/error.html", "/carlosrx/TopLinks2Fragment, /carlosrx/error.html"})
    void shouldRedirectToError_forTopLinks2FragmentWithoutOpenRxBean(String address, String expectedRedirect) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(42))).thenReturn(true);

        MockHttpServletResponse response = send("GET", address, "42");

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).endsWith(expectedRedirect);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/ViewCompleteMedRec", "/carlosrx/ViewCompleteMedRec"})
    void shouldRecordTheReconciliation_forTheNamedPatient(String address) throws Exception {
        MockHttpServletResponse response = send("POST", address, "42");

        assertThat(response.getStatus()).isEqualTo(204);
        verify(reconciliations).recordCompletion(any(), eq(42));
    }

    @ParameterizedTest
    @CsvSource({"GET, true, true, true, 405", "POST, false, true, true, 403", "POST, true, false, true, 403",
            "POST, true, true, false, 403"})
    void shouldRecordNothing_whenTheRequestIsRefused(String method, boolean role, boolean patient, boolean record, int status)
            throws Exception {
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), isNull())).thenReturn(role);
        when(rights.hasPrivilege(any(), eq("_measurement"), eq("w"), eq(42))).thenReturn(patient);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(42))).thenReturn(record);

        assertThat(send(method, "/rx/ViewCompleteMedRec", "42").getStatus()).isEqualTo(status);
        verifyNoInteractions(reconciliations);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "abc", "2147483648", " 42 "})
    void shouldRecordNothing_withoutAPlainNumberInDemographicNo(String demographicNo) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugProfileController.class)) {
            MockHttpServletRequest request = pages.signedIn("POST", "/rx/ViewCompleteMedRec");
            if (demographicNo != null) {
                request.addParameter("demographicNo", demographicNo);
            }
            request.addParameter("demographic_no", "42");

            assertThat(pages.send(request).getStatus()).isEqualTo(400);
        }
        verifyNoInteractions(reconciliations);
    }

    private static MockHttpServletResponse send(String method, String address, String demographicNo) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(DrugProfileController.class)) {
            MockHttpServletRequest request = pages.signedIn(method, address);
            request.addParameter("demographicNo", demographicNo);
            return pages.send(request);
        }
    }
}
