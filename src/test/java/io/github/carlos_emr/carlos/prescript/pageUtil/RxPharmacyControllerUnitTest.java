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
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicPharmacyDao;
import io.github.carlos_emr.carlos.commn.dao.PharmacyInfoDao;
import io.github.carlos_emr.carlos.commn.model.DemographicPharmacy;
import io.github.carlos_emr.carlos.commn.model.PharmacyInfo;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.service.RxPharmacyService;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("The pharmacies of the clinic and of a patient")
@Tag("unit")
@Tag("rx")
class RxPharmacyControllerUnitTest extends CarlosUnitTestBase {

    private static final int PATIENT = 42;

    /** The operations that change something, without their directory. */
    private static final List<String> CHANGES =
            List.of("addPharmacy", "savePharmacy", "deletePharmacy", "setPreferredPharmacy", "unlinkPharmacy");

    private final SecurityInfoManager rights = mock(SecurityInfoManager.class);
    private final PharmacyInfoDao pharmacies = mock(PharmacyInfoDao.class);
    private final DemographicPharmacyDao links = mock(DemographicPharmacyDao.class);
    private final DemographicDao patients = mock(DemographicDao.class);
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        for (String level : List.of("r", "w")) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), any())).thenReturn(true);
            when(rights.hasPrivilege(any(), eq("_rx"), eq(level), eq(PATIENT))).thenReturn(true);
        }
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        when(patients.lockForMerge(PATIENT)).thenReturn(true);
        pages = PageServletFixture.with(rights, RxPharmacyController.class,
                () -> new RxPharmacyController(rights, new RxPharmacyService(pharmacies, links, patients,
                        mock(io.github.carlos_emr.carlos.phone.archive.PhoneOriginalDao.class),
                        mock(PlatformTransactionManager.class))));
    }

    @AfterEach
    void tearDown() {
        pages.close();
    }

    @ParameterizedTest
    @CsvSource({"6045550100,+16045550100", "(604) 555-0100,+16045550100", "1-604-555-0100 x22,+16045550100;ext=22"})
    void shouldStoreOneFormOfTheNumber_forEachUsualStyle(String typed, String stored) throws Exception {
        doAnswer(call -> {
            call.<PharmacyInfo>getArgument(0).setId(7);
            return null;
        }).when(pharmacies).persist(any());
        MockHttpServletRequest request = post("/rx/addPharmacy");
        request.setParameter("pharmacyName", "FAKE Pharmacy");
        request.setParameter("pharmacyPhone1", typed);
        request.setParameter("pharmacyFax", "");

        JsonNode answer = json(pages.send(request));

        ArgumentCaptor<PharmacyInfo> added = ArgumentCaptor.forClass(PharmacyInfo.class);
        verify(pharmacies).persist(added.capture());
        assertThat(added.getValue().phone1AsNumber().stored()).isEqualTo(stored);
        assertThat(answer.required("id").intValue()).isEqualTo(7);
        assertThat(answer.required("name").textValue()).isEqualTo("FAKE Pharmacy");
    }

    @Test
    void shouldStoreNothing_whenOneNumberIsRefused() throws Exception {
        MockHttpServletRequest request = post("/rx/addPharmacy");
        request.setParameter("pharmacyName", "FAKE Pharmacy");
        request.setParameter("pharmacyPhone1", "604-555-0100");
        request.setParameter("pharmacyFax", "604-555-0101 (mom)");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(request.getAttribute("phoneFormErrors").toString()).contains("phone.error.noteBesideNumber");
        JsonNode errors = json(response).required("errors");
        assertThat(errors.size()).isEqualTo(1);
        assertThat(errors.required("pharmacyFax").textValue()).contains("Fax", "Notes");
        verifyNoInteractions(pharmacies, links);
    }

    @Test
    void shouldLeaveOldPhoneText_whenOnlyAnotherFieldWasChanged() throws Exception {
        PharmacyInfo stored = spy(pharmacy(7));
        ReflectionTestUtils.setField(stored, "phone1", "stored legacy");
        when(pharmacies.getPharmacy(7)).thenReturn(stored);
        MockHttpServletRequest request = post("/rx/savePharmacy");
        request.setParameter("pharmacyId", "7");
        request.setParameter("pharmacyCity", "FAKE City");
        request.setParameter("pharmacyPhone1", "stored legacy");
        request.setParameter("pharmacyFax", "");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        assertThat(stored.getCity()).isEqualTo("FAKE City");
        verify(stored, never()).setPhone1(any());
        verify(stored, never()).setPhone2(any());
        verify(stored, never()).setFax(any());
        verify(pharmacies).merge(stored);
    }

    @Test
    void shouldUnlinkThePharmacy_whenThePrescriptionsOfThePatientAreNoLongerOpen() throws Exception {
        MockHttpServletRequest request = post("/rx/unlinkPharmacy");
        request.setParameter("pharmacyId", "7");
        request.setParameter("demographicNo", String.valueOf(PATIENT));

        JsonNode answer = json(pages.send(request));

        assertThat(answer.required("id").intValue()).isEqualTo(7);
        verify(links).unlinkPharmacy(7, PATIENT);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.UNLINK, LogConst.CON_PHARMACY, "7"));
    }

    @Test
    void shouldUnlinkEveryPatient_whenAPharmacyIsDeleted() throws Exception {
        when(links.findDemographicNosByPharmacyId(7)).thenReturn(List.of(42, 43), List.of());
        MockHttpServletRequest request = post("/rx/deletePharmacy");
        request.setParameter("pharmacyId", "7");

        assertThat(json(pages.send(request)).required("success").booleanValue()).isTrue();

        verify(links).unlinkPharmacy(7, 42);
        verify(links).unlinkPharmacy(7, 43);
        verify(pharmacies).deletePharmacy(7);
        logActionMock.verify(() -> LogAction.addLog("999998", LogConst.DELETE, LogConst.CON_PHARMACY, "7"));
    }

    @ParameterizedTest
    @CsvSource({"unlinkPharmacy,right", "unlinkPharmacy,record", "setPreferredPharmacy,right", "setPreferredPharmacy,record"})
    void shouldChangeNothing_whenThisPatientIsDenied(String change, String denied) throws Exception {
        if ("right".equals(denied)) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), eq(PATIENT))).thenReturn(false);
        } else {
            when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);
        }

        assertThat(pages.send(change("POST", "/rx/" + change)).getStatus()).isEqualTo(403);

        verifyNoInteractions(pharmacies, links);
    }

    @ParameterizedTest
    @CsvSource({"unlinkPharmacy,", "unlinkPharmacy,43", "setPreferredPharmacy,", "setPreferredPharmacy,43"})
    void shouldChangeNothing_whenNoPatientOrTwoAreNamed(String change, String second) throws Exception {
        MockHttpServletRequest request = change("POST", "/rx/" + change);
        if (second == null) {
            request.removeParameter("demographicNo");
        } else {
            request.setParameter("demographic_no", second);
        }

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(pharmacies, links);
    }

    @Test
    void shouldChangeTheNamedPatient_whileAnotherChartIsOpen() throws Exception {
        when(pharmacies.findForShare(7)).thenReturn(pharmacy(7));
        MockHttpServletRequest unlink = change("POST", "/rx/unlinkPharmacy");
        MockHttpServletRequest setPreferred = change("POST", "/rx/setPreferredPharmacy");
        for (MockHttpServletRequest request : List.of(unlink, setPreferred)) {
            RxSessionBean another = new RxSessionBean();
            another.setDemographicNo(43);
            another.setProviderNo("999998");
            RxSessionBeanResolver.register(request.getSession(), another);

            assertThat(pages.send(request).getStatus()).isEqualTo(200);

            assertThat(RxSessionBeanResolver.find(request.getSession(), 43)).isSameAs(another);
        }
        verify(links).unlinkPharmacy(7, PATIENT);
        verify(links).addPharmacyToDemographic(7, PATIENT, 1);
        verify(links, never()).unlinkPharmacy(anyInt(), eq(43));
        verify(links, never()).addPharmacyToDemographic(anyInt(), eq(43), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"99999999999", "abc", "0", "-4"})
    void shouldListNothing_forAPatientNumberThatCannotBe(String patient) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/rx/patientPharmacies");
        request.setParameter("demographicNo", patient);

        assertThat(pages.send(request).getStatus()).isEqualTo(403);

        verifyNoInteractions(pharmacies, links);
    }

    @ParameterizedTest
    @ValueSource(strings = {"right", "record"})
    void shouldListNothing_whenThisPatientIsDenied(String denied) throws Exception {
        if ("right".equals(denied)) {
            when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(PATIENT))).thenReturn(false);
        } else {
            when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(false);
        }

        assertThat(pages.send(lookup("patientPharmacies")).getStatus()).isEqualTo(403);

        verifyNoInteractions(pharmacies, links);
    }

    @Test
    void shouldAnswerLookups_whenOnlyReadingIsAllowed() throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), any())).thenReturn(false);
        when(pharmacies.getPharmacy(7)).thenReturn(pharmacy(7));
        when(pharmacies.getPharmacies(List.of(7))).thenReturn(new ArrayList<>(List.of(pharmacy(7))));
        DemographicPharmacy link = link(PATIENT);
        link.setPreferredOrder(1);
        when(links.findByDemographicId(PATIENT)).thenReturn(List.of(link));
        when(links.getTotalDemographicsPreferedToPharmacyByPharmacyId(7)).thenReturn(3L);

        assertThat(json(pages.send(lookup("pharmacyDetails"))).required("name").textValue()).isEqualTo("FAKE Pharmacy 7");
        assertThat(json(pages.send(lookup("patientPharmacies"))).findValuesAsText("id")).containsExactly("7");
        assertThat(json(pages.send(lookup("countPharmacyPatients"))).required("totalDemographics").intValue()).isEqualTo(3);
    }

    @ParameterizedTest
    @FieldSource("CHANGES")
    void shouldChangeNothing_whenOnlyReadingIsAllowed(String change) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), any())).thenReturn(false);

        assertThat(pages.send(change("POST", "/rx/" + change)).getStatus()).isEqualTo(403);

        verifyNoInteractions(pharmacies, links);
    }

    @ParameterizedTest
    @FieldSource("CHANGES")
    void shouldNotReportSuccess_whenTheDatabaseFails(String change) throws Exception {
        DataAccessResourceFailureException failure = new DataAccessResourceFailureException("Unavailable");
        when(pharmacies.getPharmacy(7)).thenReturn(pharmacy(7));
        when(pharmacies.findForShare(7)).thenReturn(pharmacy(7));
        doThrow(failure).when(pharmacies).persist(any());
        doThrow(failure).when(pharmacies).merge(any());
        doThrow(failure).when(pharmacies).deletePharmacy(7);
        doThrow(failure).when(links).addPharmacyToDemographic(7, PATIENT, 1);
        doThrow(failure).when(links).unlinkPharmacy(7, PATIENT);

        assertThat(pages.send(change("POST", "/rx/" + change)).getStatus()).isEqualTo(500);

        logActionMock.verifyNoInteractions();
    }

    @Test
    void shouldChangeNoOrder_whenThePharmacyCannotBeRead() throws Exception {
        when(pharmacies.findForShare(7)).thenThrow(new IllegalStateException("Lookup unavailable"));

        assertThat(pages.send(change("POST", "/rx/setPreferredPharmacy")).getStatus()).isEqualTo(500);

        verifyNoInteractions(links);
    }

    @ParameterizedTest
    @CsvSource({"GET,pharmacyDetails", "POST,savePharmacy", "POST,setPreferredPharmacy"})
    void shouldAnswerNotFound_forAnUnknownPharmacy(String method, String operation) throws Exception {
        assertThat(pages.send(change(method, "/rx/" + operation)).getStatus()).isEqualTo(404);

        verify(pharmacies, never()).merge(any());
        verifyNoInteractions(links);
    }

    /** Another user has deleted the pharmacy since the page with the list was opened. */
    @Test
    void shouldAnswerNotFound_whenTheChosenPharmacyIsDeleted() throws Exception {
        PharmacyInfo deleted = pharmacy(7);
        deleted.setStatus(PharmacyInfo.DELETED);
        when(pharmacies.findForShare(7)).thenReturn(deleted);

        assertThat(pages.send(change("POST", "/rx/setPreferredPharmacy")).getStatus()).isEqualTo(404);

        verify(links, never()).addPharmacyToDemographic(anyInt(), anyInt(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "abc"})
    void shouldAnswerBadRequest_forAnUnreadablePharmacyNumber(String pharmacy) throws Exception {
        MockHttpServletRequest request = lookup("pharmacyDetails");
        request.setParameter("pharmacyId", pharmacy);

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @CsvSource({
            "/rx/managePharmacy, /WEB-INF/jsp/rx/SelectPharmacy2.jsp",
            "/carlosrx/managePharmacy, /WEB-INF/jsp/carlosrx/SelectPharmacy2.jsp",
            "/rx/ViewManagePharmacy2, /WEB-INF/jsp/rx/ManagePharmacy2.jsp",
            "/carlosrx/ViewManagePharmacy2, /WEB-INF/jsp/carlosrx/ManagePharmacy2.jsp"})
    void shouldShowThePagesThatChangePharmacies_onlyWithTheRightToWrite(String address, String page) throws Exception {
        assertThat(pages.send(open(address)).getForwardedUrl()).isEqualTo(page);

        when(rights.hasPrivilege(any(), eq("_rx"), eq("w"), any())).thenReturn(false);

        assertThat(pages.send(open(address)).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/managePharmacy", "/carlosrx/managePharmacy"})
    void shouldGiveThePageThePharmacies_ofTheClinic(String address) throws Exception {
        List<PharmacyInfo> all = List.of(pharmacy(7), pharmacy(8));
        when(pharmacies.getAllPharmacies()).thenReturn(all);
        MockHttpServletRequest request = open(address);

        pages.send(request);

        assertThat(request.getAttribute("pharmacies")).isEqualTo(all);
    }

    @ParameterizedTest
    @CsvSource({"/rx/ViewManagePharmacy2,w", "/carlosrx/ViewManagePharmacy2,w", "/rx/ViewViewPharmacy,r", "/carlosrx/ViewViewPharmacy,r"})
    void shouldShowNoPageOfThePatient_whenThisPatientIsDenied(String address, String level) throws Exception {
        assertThat(pages.send(open(address)).getStatus()).isEqualTo(200);

        when(rights.hasPrivilege(any(), eq("_rx"), eq(level), eq(PATIENT))).thenReturn(false);

        assertThat(pages.send(open(address)).getStatus()).isEqualTo(403);
    }

    @Test
    void shouldRefuseTheRetiredParameter_ratherThanShowThePage() throws Exception {
        MockHttpServletRequest request = open("/rx/managePharmacy");
        request.setParameter("method", "getPharmacyInfo");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);
    }

    static Stream<Arguments> changesByLink() {
        return Stream.of("/rx/", "/carlosrx/").flatMap(directory -> CHANGES.stream().map(directory::concat))
                .flatMap(address -> Stream.of(Arguments.of("GET", address), Arguments.of("HEAD", address)));
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource("changesByLink")
    void shouldChangeNothing_whenALinkIsFollowed(String method, String address) throws Exception {
        MockHttpServletResponse response = pages.send(change(method, address));

        assertThat(response.getStatus()).isEqualTo(405);
        assertThat(response.getHeader("Allow")).isEqualTo("POST");
        verifyNoInteractions(pharmacies, links);
    }

    /** A request with everything that any of the changes needs. */
    private MockHttpServletRequest change(String method, String address) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("pharmacyId", "7");
        request.setParameter("pharmId", "7");
        request.setParameter("preferredOrder", "1");
        request.setParameter("pharmacyName", "FAKE Pharmacy");
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        return request;
    }

    private MockHttpServletRequest lookup(String operation) {
        return change("GET", "/rx/" + operation);
    }

    private MockHttpServletRequest post(String address) {
        return pages.signedIn("POST", address);
    }

    private MockHttpServletRequest open(String address) {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        request.setParameter("demographicNo", String.valueOf(PATIENT));
        return request;
    }

    private static JsonNode json(MockHttpServletResponse response) throws Exception {
        assertThat(response.getContentType()).startsWith("application/json");
        return new ObjectMapper().readTree(response.getContentAsString());
    }

    private static PharmacyInfo pharmacy(int id) {
        PharmacyInfo pharmacy = new PharmacyInfo();
        pharmacy.setId(id);
        pharmacy.setName("FAKE Pharmacy " + id);
        return pharmacy;
    }

    private static DemographicPharmacy link(int patient) {
        DemographicPharmacy link = new DemographicPharmacy();
        link.setPharmacyId(7);
        link.setDemographicNo(patient);
        return link;
    }
}
