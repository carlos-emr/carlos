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
package io.github.carlos_emr.carlos.encounter.pageUtil;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.carlosrx.RxPageResolver;
import io.github.carlos_emr.carlos.casemgmt.common.ChartProgramContext;
import io.github.carlos_emr.carlos.commn.dao.AllergyDao;
import io.github.carlos_emr.carlos.commn.model.Allergy;
import io.github.carlos_emr.carlos.prescript.data.RxPatientData;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import io.github.carlos_emr.carlos.commn.dao.PartialDateDao;
import io.github.carlos_emr.carlos.commn.model.PartialDate;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.demographic.cdsimport.service.CdsTemporalReadService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.data.RxPrescriptionData;
import io.github.carlos_emr.carlos.provider.web.CppPreferencesUIBean;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import org.springframework.mock.web.MockHttpServletRequest;
import java.sql.Date;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

import static io.github.carlos_emr.carlos.test.support.ControllerFactory.newController;

/**
 * The E-Chart Medications panel prints each title as built, so the stored drug text inside the
 * colour span is encoded once there; the drug name is stored raw (#3952).
 *
 * @since 2026-10-08
 */
@DisplayName("EctDisplayRxController navbar title")
@Tag("unit")
@Tag("encounter")
@Tag("security")
class EctDisplayRxControllerTitleUnitTest extends CarlosUnitTestBase {
    @Test void shouldRenderYearPrecisionInTheActualCppPreferencePath_withoutInventingAnEndDate() {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        var dates = mock(PartialDateDao.class);
        when(dates.getFormat(PartialDate.DRUGS,7,PartialDate.DRUGS_STARTDATE)).thenReturn(PartialDate.YEARONLY);
        var medication = mock(RxPrescriptionData.Prescription.class);
        when(medication.getDrugId()).thenReturn(7);when(medication.getCdsCurrentness()).thenReturn("CURRENT");
        when(medication.getStartDateUnknown()).thenReturn(true);when(medication.getRxDate()).thenReturn(Date.valueOf("2024-01-01"));
        when(medication.getCustomName()).thenReturn("Imported medication");when(medication.isCurrent()).thenReturn(true);
        when(medication.getFullOutLine()).thenReturn("Imported medication half a tablet nightly");
        var request = new MockHttpServletRequest();request.setContextPath("/carlos");
        var actor = new LoggedInInfo();var provider = new Provider();provider.setProviderNo("999998");actor.setLoggedInProvider(provider);
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(),actor);
        var bean = new EctSessionBean();bean.setDemographicNo("11");bean.providerNo="999998";
        try(var servlet=mockStatic(CurrentRequest.class);
                var prescriptions=mockConstruction(RxPrescriptionData.class,(mock,context) ->
                when(mock.getUniquePrescriptionsByPatient(11)).thenReturn(new RxPrescriptionData.Prescription[]{medication}));
                var preferences=mockConstruction(CppPreferencesUIBean.class,(mock,context) -> {
                    when(mock.getEnable()).thenReturn("on");when(mock.getMedicationStartDate()).thenReturn("on");when(mock.getMedicationEndDate()).thenReturn("on");
                })) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            var action=spy(newController(EctDisplayRxController.class, new CdsTemporalReadService(dates)));
            doReturn("Medications").when(action).getText(anyString());
            var display=new NavBarDisplayDAO();assertThat(action.getInfo(bean,request,display)).isTrue();
            assertThat(display.getItem(0).getTitle()).contains("Start Date:2024","End Date:Unknown")
                    .doesNotContain("2024-01-01");
        }
    }

    @ParameterizedTest
    @CsvSource({"true,/carlosrx/prescribe,/carlosrx/allergies", "false,/rx/choosePatient,/rx/showAllergy"})
    void shouldOpenEmptyRxAndAllergyLists_usingSignedInProvider(String enabled, String path, String allergyPath) {
        var security = createAndRegisterMock(SecurityInfoManager.class);
        when(security.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(security.hasPrivilege(any(), eq("_allergy"), eq("r"), isNull())).thenReturn(true);
        createAndRegisterMock(AllergyDao.class);
        var dao = createAndRegisterMock(UserPropertyDAO.class);
        var choice = new UserProperty();
        choice.setValue(enabled);
        when(dao.getProp("999998", RxPageResolver.PROPERTY)).thenReturn(choice);
        var request = new MockHttpServletRequest();
        request.setContextPath("/clinic");
        var actor = mock(LoggedInInfo.class);
        when(actor.getLoggedInProviderNo()).thenReturn("999998");
        LoggedInInfo.setLoggedInInfoIntoSession(request.getSession(), actor);
        var bean = new EctSessionBean();
        bean.setDemographicNo("11");
        bean.providerNo = "999997";

        try (var servlet = mockStatic(CurrentRequest.class);
             var patients = mockStatic(RxPatientData.class);
             var entries = mockConstruction(RxPrescriptionData.class, (source, context) ->
                     when(source.getUniquePrescriptionsByPatient(11)).thenReturn(new RxPrescriptionData.Prescription[0]));
             var preferences = mockConstruction(CppPreferencesUIBean.class)) {
            servlet.when(CurrentRequest::getRequest).thenReturn(request);
            var action = spy(newController(EctDisplayRxController.class, mock(CdsTemporalReadService.class)));
            doReturn("Medications").when(action).getText(anyString());
            var display = new NavBarDisplayDAO();
            assertThat(action.getInfo(bean, request, display)).isTrue();
            assertThat(entries.constructed()).hasSize(1);
            assertThat(preferences.constructed()).hasSize(1);
            assertThat(display.getLeftPopup().url()).isEqualTo("/clinic" + path + "?providerNo=999997&demographicNo=11");
            assertThat(display.getRightPopup()).isEqualTo(display.getLeftPopup());

            var patient = mock(RxPatientData.Patient.class);
            patients.when(() -> RxPatientData.getPatient(actor, 11)).thenReturn(patient);
            when(patient.getActiveAllergies()).thenReturn(new Allergy[0]);
            var allergyAction = spy(newController(EctDisplayAllergyController.class));
            doReturn("Allergies").when(allergyAction).getText(anyString());
            var allergies = new NavBarDisplayDAO();
            assertThat(allergyAction.getInfo(bean, request, allergies)).isTrue();
            assertThat(allergies.getLeftPopup().url()).isEqualTo("/clinic" + allergyPath + "?demographicNo=11");
            assertThat(allergies.getRightPopup()).isEqualTo(allergies.getLeftPopup());

            request.setParameter("demographicNo", "11");
            ChartProgramContext.remember(request, "0");
            var chartAllergies = new NavBarDisplayDAO();
            assertThat(allergyAction.getInfo(bean, request, chartAllergies)).isTrue();
            assertThat(chartAllergies.getLeftPopup().url()).isEqualTo("/clinic" + allergyPath
                    + "?demographicNo=11&chartContext=" + ChartProgramContext.token(request));
            assertThat(chartAllergies.getRightPopup()).isEqualTo(chartAllergies.getLeftPopup());
        }
    }

    @Test
    @DisplayName("should keep the colour span and show a quoted drug name as stored")
    void shouldWrapStoredName_inColourSpan() {
        assertThat(EctDisplayRxController.titleSpan("class=\"currentDrug\"", "CHILDREN'S \"JUNIOR\" SYRUP"))
                .isEqualTo("<span class=\"currentDrug\">CHILDREN'S \"JUNIOR\" SYRUP</span>");
    }

    @Test
    @DisplayName("should render markup in a stored drug name as text")
    void shouldEncodeMarkup_inStoredName() {
        assertThat(EctDisplayRxController.titleSpan("class=\"currentDrug\"", "<img src=x onerror=alert(1)> & co"))
                .isEqualTo("<span class=\"currentDrug\">&lt;img src=x onerror=alert(1)&gt; &amp; co</span>");
    }

    @Test
    @DisplayName("should render an absent drug name as an empty span")
    void shouldRenderEmptySpan_forNullName() {
        assertThat(EctDisplayRxController.titleSpan("class=\"currentDrug\"", null))
                .isEqualTo("<span class=\"currentDrug\"></span>");
    }

    @Test
    @DisplayName("should strip Qty, Refill, localized, and bare Repeats footers from the summary line")
    void shouldStripQtyAndBareRepeats_fromSummaryLine() {
        assertThat(EctDisplayRxController.stripQtyRepeats(null)).isEmpty();
        assertThat(EctDisplayRxController.stripQtyRepeats("FAKE CREAM Apply BID Qty:30 Repeats:0"))
                .isEqualTo("FAKE CREAM Apply BID");
        assertThat(EctDisplayRxController.stripQtyRepeats("FAKE CREAM Apply BID Repeats:0"))
                .isEqualTo("FAKE CREAM Apply BID");
        assertThat(EctDisplayRxController.stripQtyRepeats("FAKE AMOXICILLIN 1 TID Refill: Qty:2 Duration:30 Days"))
                .isEqualTo("FAKE AMOXICILLIN 1 TID");
        assertThat(EctDisplayRxController.stripQtyRepeats("FAKE CREME Appliquer Qt\u00e9/Mitte : 30 R\u00e9p\u00e9titions:0"))
                .isEqualTo("FAKE CREME Appliquer");
        assertThat(EctDisplayRxController.stripQtyRepeats("FAKE MED Take 1 daily\nIlo\u015b\u0107/Mitte:30 ponownie:1"))
                .isEqualTo("FAKE MED Take 1 daily");
        assertThat(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.isDispensingLine(null))
                .isFalse();
        assertThat(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.isDispensingLine("Refill: Qty:2"))
                .isTrue();
        assertThat(io.github.carlos_emr.carlos.prescript.util.PrescriptionDispensingFooter.isDispensingLine("Take 1 daily"))
                .isFalse();
    }
}
