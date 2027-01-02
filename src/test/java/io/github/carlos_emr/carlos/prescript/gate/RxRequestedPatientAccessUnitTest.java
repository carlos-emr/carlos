/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.prescript.gate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.managers.DemographicManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSideMenuController;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBeanResolver;
import io.github.carlos_emr.carlos.prescript.web.ChartDrugProfileViewModel;
import io.github.carlos_emr.carlos.prescript.web.ChartDrugProfileViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.DrugInformationController;
import io.github.carlos_emr.carlos.prescript.web.DrugProfileController;
import io.github.carlos_emr.carlos.prescript.web.DrugProfileOutcome;
import io.github.carlos_emr.carlos.prescript.web.DrugProfilePrintViewModel;
import io.github.carlos_emr.carlos.prescript.web.DrugProfilePrintViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.MedicationListViewModel;
import io.github.carlos_emr.carlos.prescript.web.MedicationListViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.PatientSelectionController;
import io.github.carlos_emr.carlos.prescript.web.PreviousPrintsViewModel;
import io.github.carlos_emr.carlos.prescript.web.PreviousPrintsViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.PrintedPrescriptionController;
import io.github.carlos_emr.carlos.prescript.web.RenalDosingViewModel;
import io.github.carlos_emr.carlos.prescript.web.RenalDosingViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.RxPreviewViewModel;
import io.github.carlos_emr.carlos.prescript.web.RxPreviewViewModelAssembler;
import io.github.carlos_emr.carlos.prescript.web.StaticScriptViewModel;
import io.github.carlos_emr.carlos.prescript.web.StaticScriptViewModelAssembler;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Every page that shows the prescriptions of the patient whom the request names: it asks for the right to that
 * patient and for access to the record, and shows nothing for a request that names nobody, also while a patient is
 * open (#3875, #3908).
 *
 * @since 2026-09-24
 */
@DisplayName("Rx pages authorise the requested patient")
@Tag("unit")
@Tag("prescript")
@Tag("security")
class RxRequestedPatientAccessUnitTest extends CarlosUnitTestBase {

    private static final int DEMOGRAPHIC_NO = 42;

    private SecurityInfoManager rights;

    /** Controller, address and page, in both directories. */
    static Stream<Arguments> patientPages() {
        return Stream.of(
                Arguments.of(DrugProfileController.class, "ViewListDrugs", "ListDrugs"),
                Arguments.of(DrugProfileController.class, "ViewChartDrugProfile", "chartDrugProfile"),
                Arguments.of(DrugProfileController.class, "ViewDisplayMedHistory", "displayMedHistory"),
                Arguments.of(DrugProfileController.class, "ViewPrintDrugProfile2", "PrintDrugProfile2"),
                Arguments.of(DrugProfileController.class, "ViewShowPreviousPrints", "ShowPreviousPrints"),
                Arguments.of(DrugProfileController.class, "ViewStaticScript2", "StaticScript2"),
                Arguments.of(DrugInformationController.class, "ViewRenalDosing", "RenalDosing"),
                Arguments.of(DrugInformationController.class, "ViewInteractionDisplay", "InteractionDisplay"),
                Arguments.of(PrintedPrescriptionController.class, "ViewPreview2", "Preview2"),
                Arguments.of(RxSideMenuController.class, "ViewSideLinksEditFavorites2", "SideLinksEditFavorites2"),
                Arguments.of(RxSideMenuController.class, "ViewSideLinksNoEditFavorites2", "SideLinksNoEditFavorites2"),
                Arguments.of(RxSideMenuController.class, "ViewSideLinksNoEditFavorites", "SideLinksNoEditFavorites"))
                .map(Arguments::get)
                .flatMap(page -> Stream.of("rx", "carlosrx").map(directory -> Arguments.of(page[0],
                        "/" + directory + "/" + page[1], "/WEB-INF/jsp/" + directory + "/" + page[2] + ".jsp")));
    }

    @BeforeEach
    void setUp() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(DemographicManager.class);
        createAndRegisterMock(UserPropertyDAO.class);
        MedicationListViewModelAssembler medicationLists =
                createAndRegisterMock(MedicationListViewModelAssembler.class);
        when(medicationLists.assemble(any(), any(), anyBoolean()))
                .thenReturn(new DrugProfileOutcome.Ready<>(mock(MedicationListViewModel.class)));
        ChartDrugProfileViewModelAssembler chartProfiles =
                createAndRegisterMock(ChartDrugProfileViewModelAssembler.class);
        when(chartProfiles.assemble(any(), any()))
                .thenReturn(new DrugProfileOutcome.Ready<>(mock(ChartDrugProfileViewModel.class)));
        DrugProfilePrintViewModelAssembler printProfiles =
                createAndRegisterMock(DrugProfilePrintViewModelAssembler.class);
        when(printProfiles.assemble(any(), any(), anyBoolean()))
                .thenReturn(new DrugProfileOutcome.Ready<>(mock(DrugProfilePrintViewModel.class)));
        PreviousPrintsViewModelAssembler previousPrints =
                createAndRegisterMock(PreviousPrintsViewModelAssembler.class);
        when(previousPrints.assemble(any(), any(), anyBoolean()))
                .thenReturn(new DrugProfileOutcome.Ready<>(mock(PreviousPrintsViewModel.class)));
        StaticScriptViewModelAssembler staticScripts =
                createAndRegisterMock(StaticScriptViewModelAssembler.class);
        when(staticScripts.assemble(any(), any(), anyBoolean()))
                .thenReturn(new DrugProfileOutcome.Ready<>(mock(StaticScriptViewModel.class)));
        RenalDosingViewModelAssembler renalDosing =
                createAndRegisterMock(RenalDosingViewModelAssembler.class);
        when(renalDosing.assemble(any(), any(), any(), any()))
                .thenReturn(new RenalDosingViewModelAssembler.AssemblyResult(
                        RenalDosingViewModelAssembler.ResultState.AVAILABLE, false, mock(RenalDosingViewModel.class)));
        RxPreviewViewModelAssembler previewAssembler =
                createAndRegisterMock(RxPreviewViewModelAssembler.class);
        when(previewAssembler.assemble(any(), any(), any(), any(), anyBoolean()))
                .thenReturn(new RxPreviewViewModelAssembler.AssemblyResult(mock(RxPreviewViewModel.class), null, null));
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(true);
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMOGRAPHIC_NO))).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(true);
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("patientPages")
    void shouldShowThePage_whenTheUserMayReadThePatient(Class<?> controller, String address, String page) throws Exception {
        boolean needsOpenWorkspace = controller == PrintedPrescriptionController.class;
        MockHttpServletResponse response = get(controller, address, Map.of("demographicNo", "42"), needsOpenWorkspace);

        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getForwardedUrl()).isEqualTo(page);
        verify(rights).isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("patientPages")
    void shouldRefuseThePatient_whenThePatientsPrescriptionsAreDenied(Class<?> controller, String address, String page)
            throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMOGRAPHIC_NO))).thenReturn(false);

        assertRefused(get(controller, address, Map.of("demographicNo", "42"), false));
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("patientPages")
    void shouldRefuseThePatient_whenTheRecordIsDenied(Class<?> controller, String address, String page) throws Exception {
        when(rights.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);

        for (String parameter : List.of("demographicNo", "demographic_no")) {
            assertRefused(get(controller, address, Map.of(parameter, "42"), false));
        }
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("patientPages")
    void shouldRefuseTheRequest_whenItNamesNoSinglePatient(Class<?> controller, String address, String page) throws Exception {
        assertRefused(get(controller, address, Map.of(), false));
        assertRefused(get(controller, address, Map.of(), true));
        assertRefused(get(controller, address, Map.of("demographicNo", "42abc"), false));
        assertRefused(get(controller, address, Map.of("demographicNo", "42", "demographic_no", "43"), false));
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest(name = "{1}")
    @MethodSource("patientPages")
    void shouldAskForNoPatient_withoutTheRightToPrescriptions(Class<?> controller, String address, String page) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);

        assertRefused(get(controller, address, Map.of("demographicNo", "42"), false));
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    /** The page that searches for a patient shows nothing of the patient who is open. */
    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldShowTheSearch_whenNoPatientIsNamed(String directory) throws Exception {
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), eq(DEMOGRAPHIC_NO))).thenReturn(false);

        MockHttpServletResponse response = get(PatientSelectionController.class, "/" + directory + "/ViewPrint", Map.of(), true);

        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + "/Print.jsp");
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
        when(rights.hasPrivilege(any(), eq("_rx"), eq("r"), isNull())).thenReturn(false);
        assertRefused(get(PatientSelectionController.class, "/" + directory + "/ViewPrint", Map.of(), true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"42abc", "0", "-1", "2147483648"})
    void shouldRefuseTheSearch_whenTheNamedPatientIsMalformed(String demographicNo) throws Exception {
        assertRefused(get(PatientSelectionController.class, "/rx/ViewPrint", Map.of("demographicNo", demographicNo), false));
        verify(rights, never()).isAllowedAccessToPatientRecord(any(), anyInt());
    }

    @ParameterizedTest
    @ValueSource(strings = {"rx", "carlosrx"})
    void shouldAskForTheNamedPatient_onTheSearchToo(String directory) throws Exception {
        String address = "/" + directory + "/ViewPrint";
        assertThat(get(PatientSelectionController.class, address, Map.of("demographicNo", "42"), false).getStatus()).isEqualTo(200);
        when(rights.isAllowedAccessToPatientRecord(any(), eq(DEMOGRAPHIC_NO))).thenReturn(false);
        assertRefused(get(PatientSelectionController.class, address, Map.of("demographicNo", "42"), false));
    }

    @Test
    void shouldAskAgainForTheNamedPatient_whenAnotherWindowOpensRx() {
        LoggedInInfo user = mock(LoggedInInfo.class);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/rx/view");
        request.addParameter("demographicNo", "42");
        open(request, DEMOGRAPHIC_NO);
        RxRequestedPatientAccess.require(rights, user, request, "_rx", "r");
        open(request, 99);
        when(rights.hasPrivilege(user, "_rx", "r", 99)).thenReturn(true);
        when(rights.isAllowedAccessToPatientRecord(user, 99)).thenReturn(true);
        when(rights.hasPrivilege(user, "_rx", "r", DEMOGRAPHIC_NO)).thenReturn(false);

        assertThatThrownBy(() -> RxRequestedPatientAccess.require(rights, user, request, "_rx", "r"))
                .isInstanceOf(SecurityException.class).hasMessage("missing required sec object (_rx)");
        verify(rights, never()).hasPrivilege(user, "_rx", "r", 99);
    }

    private static MockHttpServletResponse get(Class<?> controller, String address, Map<String, String> parameters,
            boolean patientOpen) throws Exception {
        try (PageServletFixture pages = PageServletFixture.withRegisteredMocks(controller)) {
            MockHttpServletRequest request = pages.signedIn("GET", address);
            parameters.forEach(request::addParameter);
            if (patientOpen) {
                open(request, DEMOGRAPHIC_NO);
            }
            return pages.send(request);
        }
    }

    private static void open(MockHttpServletRequest request, int demographicNo) {
        RxSessionBean bean = new RxSessionBean();
        bean.setDemographicNo(demographicNo);
        bean.setProviderNo("999998");
        RxSessionBeanResolver.register(request.getSession(), bean);
    }

    private static void assertRefused(MockHttpServletResponse response) {
        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getForwardedUrl()).isEqualTo("/WEB-INF/jsp/error/securityError.jsp");
    }
}
