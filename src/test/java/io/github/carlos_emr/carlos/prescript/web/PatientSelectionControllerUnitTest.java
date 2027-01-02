/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSearchDrugViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/**
 * The search for a patient and the way into the prescribing page. The right to a patient whom the search names is
 * tested in {@code RxRequestedPatientAccessUnitTest}, repeated patient numbers in
 * {@code RxRepeatedPatientBindingIntegrationTest}.
 */
@Tag("unit")
@Tag("prescript")
@DisplayName("Finding a patient and opening Rx")
class PatientSelectionControllerUnitTest extends CarlosUnitTestBase {

    private static final String PROVIDER = "999998";
    private static final int PATIENT = 1001;
    private static final List<String> LINKS = List.of("show_current", "show_all", "active", "inactive",
            "longterm_acute", "longterm_acute_inactive_external");

    private SecurityInfoManager rights;
    private DemographicManager demographics;
    private UserPropertyDAO properties;
    private PageServletFixture pages;

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        demographics = createAndRegisterMock(DemographicManager.class);
        properties = createAndRegisterMock(UserPropertyDAO.class);
        createAndRegisterMock(AllergyDao.class);
        createAndRegisterMock(PartialDateDao.class);
        RxSearchDrugViewModelAssembler searchDrugViewAssembler =
                createAndRegisterMock(RxSearchDrugViewModelAssembler.class);
        when(searchDrugViewAssembler.prepareView(any(), any(), anyBoolean()))
                .thenAnswer(invocation -> Boolean.TRUE.equals(invocation.getArgument(2))
                        ? "carlosrx/SearchDrug" : "rx/SearchDrug3");
        when(rights.hasPrivilege(any(), anyString(), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(PATIENT))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(PATIENT))).thenReturn(true);
        when(demographics.getDemographic(any(), eq(PATIENT))).thenReturn(chart(PATIENT, "Alice", "FAKE-Smith"));
        pages = PageServletFixture.withRegisteredMocks(PatientSelectionController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldListThePatients_whenTheSurnameMatches(String directory) throws Exception {
        when(demographics.searchDemographic(any(), eq("FAKE-Smith,"))).thenReturn(
                List.of(chart(101, "Alice", "FAKE-Smith"), chart(202, "Bob", "FAKE-Smith")));

        MockHttpServletRequest request = search(directory, " FAKE-Smith ");
        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/Print.jsp");
        assertThat(request.getAttribute("searchPerformed")).isEqualTo(true);
        assertThat(request.getAttribute("searchSurname")).isEqualTo("FAKE-Smith");
        assertThat(found(request)).extracting(RxPatientData.Patient::getDemographicNo, RxPatientData.Patient::getFirstName)
                .containsExactly(tuple(101, "Alice"), tuple(202, "Bob"));
    }

    @Test
    void shouldShowAnEmptyList_whenNobodyMatches() throws Exception {
        MockHttpServletRequest request = search("rx", "FAKE-Nobody");

        assertThat(pages.send(request).getStatus()).isEqualTo(200);

        verify(demographics).searchDemographic(any(), eq("FAKE-Nobody,"));
        assertThat(found(request)).isEmpty();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = "   ")
    void shouldSearchForNobody_withoutASurname(String surname) throws Exception {
        MockHttpServletRequest request = search("rx", surname);

        assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/Print.jsp");

        assertThat(request.getAttribute("searchPerformed")).isEqualTo(true);
        assertThat(request.getAttribute("searchSurname")).isEqualTo("");
        assertThat(found(request)).isEmpty();
        verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/searchPatient", "/carlosrx/searchPatient"})
    void shouldTakeTheSurname_onlyFromAPost(String address) throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        request.setParameter("surname", "FAKE-Smith");

        assertThat(pages.send(request).getStatus()).isEqualTo(405);
        verifyNoInteractions(demographics);
    }

    @ParameterizedTest
    @CsvSource({"POST, /rx/searchPatient", "POST, /carlosrx/searchPatient", "GET, /rx/choosePatient", "GET, /carlosrx/prescribe"})
    void shouldRefuse_withoutTheRightToPatients(String method, String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_demographic"), eq("r"), isNull())).thenReturn(false);
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.setParameter("surname", "FAKE-Smith");
        request.setParameter("demographicNo", String.valueOf(PATIENT));

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verifyNoInteractions(demographics);
        assertThat(RxSessionBeanResolver.find(request.getSession(), PATIENT)).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/choosePatient", "/carlosrx/prescribe"})
    void shouldOpenNothing_withoutTheRightToPrescriptions(String address) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        MockHttpServletRequest request = open(address, "1001");

        assertThat(pages.send(request).getStatus()).isEqualTo(403);
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        assertThat(RxSessionBeanResolver.find(request.getSession(), PATIENT)).isNull();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"0", "-1", "1001abc", "2147483648"})
    void shouldRefuseTheRequest_whenItNamesNoPatient(String demographicNo) throws Exception {
        assertThat(pages.send(open("/rx/choosePatient", demographicNo)).getStatus()).isEqualTo(400);
        assertThat(pages.send(open("/carlosrx/prescribe", demographicNo)).getStatus()).isEqualTo(400);
        verifyNoInteractions(demographics);
    }

    /** A second window with the same patient goes on with the unsaved prescriptions. */
    @Test
    void shouldKeepTheWorkspace_whenThePatientIsOpenedAgain() throws Exception {
        MockHttpServletRequest first = open("/rx/choosePatient", "1001");
        assertThat(pages.send(first).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/SearchDrug3.jsp");
        RxSessionBean workspace = RxSessionBeanResolver.find(first.getSession(), PATIENT);

        MockHttpServletRequest second = open("/rx/choosePatient", "1001");
        second.setSession(first.getSession());
        pages.send(second);

        assertThat(workspace).isNotNull();
        assertThat(workspace.getProviderNo()).isEqualTo(PROVIDER);
        assertThat(RxSessionBeanResolver.find(first.getSession(), PATIENT)).isSameAs(workspace);
    }

    @ParameterizedTest
    @CsvSource({
            "' active  longterm_acute ', active;longterm_acute",
            "' inactive ', inactive",
            "' longterm_acute_inactive_external ', longterm_acute_inactive_external",
            "' show_all ', show_all",
            "' show_current  show_all  active  inactive  longterm_acute  longterm_acute_inactive_external ',"
                    + " show_current;show_all;active;inactive;longterm_acute;longterm_acute_inactive_external"})
    void shouldShowOnlyStoredLinks_whenViewsAreStored(String stored, String expected) throws Exception {
        store(stored);

        assertThat(shownLinks(open("/rx/choosePatient", "1001"))).containsExactly(expected.split(";"));
    }

    /** Such a value is what the preference page used to store for every choice. */
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"  ", " all "})
    void shouldShowEveryLink_whenNoLinkIsStored(String stored) throws Exception {
        store(stored);

        assertThat(shownLinks(open("/carlosrx/prescribe", "1001"))).containsExactlyElementsOf(LINKS);
    }

    @Test
    void shouldForgetEarlierLinks_whenPreferenceIsEmptied() throws Exception {
        store(" active ");
        MockHttpServletRequest first = open("/rx/choosePatient", "1001");
        assertThat(shownLinks(first)).containsExactly("active");

        store("");
        MockHttpServletRequest second = open("/rx/choosePatient", "1001");
        second.setSession(first.getSession());

        assertThat(shownLinks(second)).containsExactlyElementsOf(LINKS);
    }

    @ParameterizedTest
    @CsvSource({"/rx/prescribing, /WEB-INF/jsp/rx/SearchDrug3.jsp", "/carlosrx/prescribing, /WEB-INF/jsp/carlosrx/SearchDrug.jsp"})
    void shouldShowThePageAsItWasLeft_whenThePatientIsOpenInThisSession(String address, String page) throws Exception {
        MockHttpServletRequest first = open("/rx/choosePatient", "1001");
        pages.send(first);
        RxSessionBean workspace = RxSessionBeanResolver.find(first.getSession(), PATIENT);

        MockHttpServletRequest again = open(address, "1001");
        assertThat(pages.send(again).getStatus()).isEqualTo(409);
        assertThat(RxSessionBeanResolver.find(again.getSession(), PATIENT)).isNull();
        again = open(address, "1001");
        again.setSession(first.getSession());
        assertThat(pages.send(again).getForwardedUrl()).isEqualTo(page);
        assertThat(RxSessionBeanResolver.find(first.getSession(), PATIENT)).isSameAs(workspace);
    }

    private void store(String value) {
        UserProperty property = new UserProperty();
        property.setValue(value);
        when(properties.getProp(PROVIDER, UserProperty.RX_PROFILE_VIEW)).thenReturn(property);
    }

    /** Opens Rx and reads the session as SearchDrug3.jsp does, which hides a link whose entry is missing or false. */
    private List<String> shownLinks(MockHttpServletRequest request) throws Exception {
        assertThat(pages.send(request).getStatus()).isEqualTo(200);
        Map<?, ?> links = (Map<?, ?>) request.getSession().getAttribute("profileViewSpec");
        return LINKS.stream().filter(link -> Boolean.TRUE.equals(links.get(link))).toList();
    }

    private MockHttpServletRequest open(String address, String demographicNo) {
        MockHttpServletRequest request = pages.signedIn("GET", address);
        if (demographicNo != null) {
            request.setParameter("demographicNo", demographicNo);
        }
        return request;
    }

    private MockHttpServletRequest search(String directory, String surname) {
        MockHttpServletRequest request = pages.signedIn("POST", "/" + directory + "/searchPatient");
        if (surname != null) {
            request.setParameter("surname", surname);
        }
        return request;
    }

    @SuppressWarnings("unchecked")
    private static List<RxPatientData.Patient> found(MockHttpServletRequest request) {
        return (List<RxPatientData.Patient>) request.getAttribute("searchResults");
    }

    private static Demographic chart(int demographicNo, String firstName, String lastName) {
        Demographic chart = new Demographic();
        chart.setDemographicNo(demographicNo);
        chart.setFirstName(firstName);
        chart.setLastName(lastName);
        return chart;
    }
}
