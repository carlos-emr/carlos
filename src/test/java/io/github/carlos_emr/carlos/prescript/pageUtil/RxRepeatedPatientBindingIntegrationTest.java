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
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.util.Map;

import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedConstruction;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.context.WebApplicationContext;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.RxManager;
import io.github.carlos_emr.carlos.managers.RxSubmissionReceiptService;
import io.github.carlos_emr.carlos.prescript.data.RxDrugData;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.prescript.web.PatientSelectionController;
import io.github.carlos_emr.carlos.test.base.CarlosWebTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Sends the requests of the Rx staging page through the page servlet. The unit and integration tests
 * call the controllers' methods directly and so never bind parameters; the packaged install showed why
 * that matters.
 *
 * <p>SearchDrug3's Save posts the drug form, which carries a hidden {@code demographicNo}, and
 * {@code rx-patient-context.js} used to add {@code demographicNo} to the URL as well, so two values
 * arrived. When the save took them for an {@code int demographicNo}, every
 * prescription save was refused. The patient is resolved from the request by
 * {@link RxSessionBeanResolver}, which accepts repeated equal values, so the controller must not take
 * {@code demographicNo} itself. The same holds for {@link PatientSelectionController} and
 * {@link RxSearchDrugController}, whose String property turned the repeat into "1001, 1001".</p>
 *
 * @since 2026-09-24
 */
@DisplayName("Rx pages with a repeated demographicNo")
@Tag("integration")
@Tag("prescript")
class RxRepeatedPatientBindingIntegrationTest extends CarlosWebTestBase {

    private PageServletFixture pages;

    @BeforeEach
    void openPages() {
        // Opening Rx also authorises the named patient (#3908); the base class grants only the
        // global checks.
        when(mockSecurityInfoManager.hasPrivilege(any(), anyString(), anyString(), anyInt())).thenReturn(true);
        when(mockSecurityInfoManager.isAllowedAccessToPatientRecord(any(), any())).thenReturn(true);
        // Collaborators that the controllers resolve; none is used by these requests.
        replaceSpringUtilsBean(RxManager.class, mock(RxManager.class));
        replaceSpringUtilsBean(RxSubmissionReceiptService.class, mock(RxSubmissionReceiptService.class));
        replaceSpringUtilsBean(RxPrescribeViewModelAssembler.class, mock(RxPrescribeViewModelAssembler.class));
        RxSearchDrugViewModelAssembler searchDrugViewAssembler = mock(RxSearchDrugViewModelAssembler.class);
        when(searchDrugViewAssembler.prepareView(any(), any(), anyBoolean()))
                .thenAnswer(invocation -> Boolean.TRUE.equals(invocation.getArgument(2))
                        ? "carlosrx/SearchDrug" : "rx/SearchDrug3");
        replaceSpringUtilsBean(RxSearchDrugViewModelAssembler.class, searchDrugViewAssembler);
        pages = PageServletFixture.withRegisteredMocks(RxStashController.class, RxSavePrescriptionController.class,
                RxRetiredEditorController.class, PatientSelectionController.class,
                RxSearchDrugController.class);
    }

    @AfterEach
    void closePages() {
        pages.close();
    }

    /** What the staging page posts. */
    private MockHttpServletRequest post(String address, Map<String, String[]> form) {
        return send("POST", address, form);
    }

    private MockHttpServletRequest get(String address, String... demographicNo) {
        return send("GET", address, Map.of("demographicNo", demographicNo));
    }

    private MockHttpServletRequest send(String method, String address, Map<String, String[]> form) {
        MockHttpServletRequest request = pages.signedIn(method, address);
        request.getServletContext().setAttribute(
                WebApplicationContext.ROOT_WEB_APPLICATION_CONTEXT_ATTRIBUTE, applicationContext);
        request.setParameters(form);
        return request;
    }

    @Test
    void shouldRefuseRetiredEditorPost_withoutSavingOrChangingTheMainDraft() throws Exception {
        MockHttpServletRequest request = post("/rx/writeScript", Map.of());
        RxSessionBean bean = RxSessionBeanResolver.activate(request, 1001, "999998");
        var selected = new RxPrescriptionData.Prescription(0, "999998", 1001);
        selected.setRandomId(1);
        selected.setBrandName("SYNTHETIC PRODUCT");
        var other = new RxPrescriptionData.Prescription(0, "999998", 1001);
        other.setRandomId(2);
        other.setBrandName("OTHER PRODUCT");
        other.setSpecial("Take one capsule daily");
        bean.getStashList().add(selected);
        bean.getStashList().add(other);
        request.setParameters(Map.of(
                "action", "updateAndPrint",
                "demographicNo", "1001",
                "randomId", "1",
                "draftRevision", selected.getDraftRevision(),
                "draftRevision_1", selected.getDraftRevision(),
                "draftRevision_2", other.getDraftRevision(),
                "special", "Changed directions"));

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(response.getContentAsString()).contains("NOT saved", "/rx/choosePatient?demographicNo=1001");
        assertThat(bean.getStashList()).containsExactly(selected, other);
        assertThat(selected.getSpecial()).isNotEqualTo("Changed directions");
        assertThat(other.getSpecial()).isEqualTo("Take one capsule daily");
    }

    @ParameterizedTest
    @ValueSource(strings = {"1001", "1001 1001"})
    @DisplayName("should show the cards of the patient that the address and the form name")
    void shouldShowCards_whenDemographicNoIsRepeated(String patients) throws Exception {
        MockHttpServletRequest request = post("/rx/writeScriptShowStash", Map.of("demographicNo", patients.split(" ")));
        var card = new RxPrescriptionData.Prescription(0, "999998", 1001);
        RxSessionBeanResolver.activate(request, 1001, "999998").getStashList().add(card);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/prescribe.jsp");
        assertThat(request.getAttribute("listRxDrugs")).asInstanceOf(InstanceOfAssertFactories.LIST).containsExactly(card);
    }

    /** Without an open chart the save answers 409 itself. A number that cannot be bound would be a 400. */
    @ParameterizedTest
    @ValueSource(strings = {"1001", "1001 1001"})
    void shouldReachTheSave_whenDemographicNoIsRepeated(String patients) throws Exception {
        MockHttpServletRequest request = post("/rx/writeScriptSaveAllDrugs", Map.of("demographicNo", patients.split(" ")));

        assertThat(pages.send(request).getStatus()).isEqualTo(409);
    }

    private void installCharts(MockHttpServletRequest request, int... patientNumbers) {
        DemographicManager manager = mock(DemographicManager.class);
        LoggedInInfo user = LoggedInInfo.getLoggedInInfoFromSession(request);
        for (int patientNumber : patientNumbers) {
            Demographic chart = new Demographic();
            chart.setDemographicNo(patientNumber);
            when(manager.getDemographic(user, patientNumber)).thenReturn(chart);
        }
        replaceSpringUtilsBean(DemographicManager.class, manager);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/choosePatient", "/carlosrx/prescribe"})
    void shouldOfferPatientSearch_whenNoChartsExist(String address) throws Exception {
        MockHttpServletRequest request = get(address, "1");
        installCharts(request);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/PatientUnavailable.jsp");
        assertThat(RxSessionBeanResolver.find(request.getSession(false), 1)).isNull();
        assertThat(request.getSession(false).getAttribute("profileViewSpec")).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/rx/choosePatient", "/carlosrx/prescribe"})
    void shouldLeaveOpenChartAlone_whenRequestedChartIsAbsent(String address) throws Exception {
        MockHttpServletRequest request = get(address, "1002");
        installCharts(request, 1001);
        RxSessionBean existing = RxSessionBeanResolver.activate(request, 1001, "999998");

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/PatientUnavailable.jsp");
        assertThat(RxSessionBeanResolver.find(request.getSession(false), 1002)).isNull();
        assertThat(RxSessionBeanResolver.find(request.getSession(false), 1001)).isSameAs(existing);
    }

    @ParameterizedTest
    @CsvSource({
            "/rx/choosePatient, /WEB-INF/jsp/rx/SearchDrug3.jsp",
            "/carlosrx/prescribe, /WEB-INF/jsp/carlosrx/SearchDrug.jsp"})
    @DisplayName("should open Rx for the patient when choosePatient receives demographicNo twice")
    void shouldOpenRxForPatient_whenChoosePatientReceivesRepeatedDemographicNo(String address, String picker)
            throws Exception {
        MockHttpServletRequest request = get(address, "1001", "1001");
        installCharts(request, 1001);

        MockHttpServletResponse response = pages.send(request);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(picker);
        RxSessionBean bean = RxSessionBeanResolver.find(request.getSession(false), 1001);
        assertThat(bean).isNotNull();
        assertThat(bean.getDemographicNo()).isEqualTo(1001);
    }

    @Test
    @DisplayName("should refuse to open Rx when choosePatient receives two different patients")
    void shouldNotOpenRx_whenChoosePatientReceivesConflictingDemographicNo() throws Exception {
        MockHttpServletRequest request = get("/rx/choosePatient", "1001", "1002");

        assertThat(pages.send(request).getStatus()).isEqualTo(400);

        assertThat(RxSessionBeanResolver.find(request.getSession(false), 1001)).isNull();
        assertThat(RxSessionBeanResolver.find(request.getSession(false), 1002)).isNull();
    }

    @Test
    void shouldKeepThePatientAndSkipDrugLookup_whenReturningFromFavorites() throws Exception {
        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            MockHttpServletRequest request = post("/rx/searchDrug", Map.of("demographicNo", new String[]{"1001"}));
            RxSessionBeanResolver.activate(request, 1001, "999998");

            assertThat(pages.send(request).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/rx/ChooseDrug.jsp");

            assertThat(request.getAttribute("demoNo")).isEqualTo("1001");
            drugData.constructed().forEach(data -> verifyNoInteractions(data));
        }
    }

    @Test
    @DisplayName("should pass one patient number on when searchDrug receives demographicNo twice")
    void shouldExposeSinglePatient_whenSearchDrugReceivesRepeatedDemographicNo() throws Exception {
        try (MockedConstruction<RxDrugData> drugData = mockConstruction(RxDrugData.class)) {
            MockHttpServletRequest request = post("/rx/searchDrug", Map.of(
                    "searchString", new String[]{"zz"},
                    "demographicNo", new String[]{"1001", "1001"}));
            RxSessionBeanResolver.activate(request, 1001, "999998");

            assertThat(pages.send(request).getStatus()).isEqualTo(200);

            assertThat(request.getAttribute("demoNo")).isEqualTo("1001");
            assertThat(drugData.constructed()).hasSize(1);
            verify(drugData.constructed().getFirst()).listDrug("zz");
        }
    }
}
