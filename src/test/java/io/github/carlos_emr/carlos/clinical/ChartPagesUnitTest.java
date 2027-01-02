/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.clinical;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.List;

import io.github.carlos_emr.carlos.app.mvc.PageServletFixture;
import io.github.carlos_emr.carlos.casemgmt.web.ChartWindowController;
import io.github.carlos_emr.carlos.common.OntarioMdController;
import io.github.carlos_emr.carlos.commn.dao.DemographicCustDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.FlowSheetCustomizationDao;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.dao.SystemPreferencesDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;
import io.github.carlos_emr.carlos.demographic.NamedPatientAccess;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferenceResolver;
import io.github.carlos_emr.carlos.encounter.display.EchartDisplayPreferences;
import io.github.carlos_emr.carlos.encounter.immunization.pageUtil.ImmunizationWindowController;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.ConsultationDirectoryController;
import io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.ConsultationWindowController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.MeasurementTemplateFlowSheetConfig;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.FlowsheetEditorController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.FlowsheetWindowController;
import io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.MeasurementSettingsController;
import io.github.carlos_emr.carlos.encounter.pageUtil.CalculatorController;
import io.github.carlos_emr.carlos.encounter.pageUtil.EncounterWindowController;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.model.security.Secuserrole;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;

/** Chart pages that need no preparation: which right they ask for, and that the named patient's record has to be open. */
@Tag("unit")
@Tag("security")
@DisplayName("Chart pages without preparation")
class ChartPagesUnitTest extends CarlosUnitTestBase {

    private SecurityInfoManager rights;
    private PageServletFixture pages;
    private MockedStatic<MeasurementTemplateFlowSheetConfig> flowSheetConfig;

    @BeforeEach
    void prepare() {
        rights = createAndRegisterMock(SecurityInfoManager.class);
        createAndRegisterMock(DemographicDao.class);
        createAndRegisterMock(DemographicCustDao.class);
        createAndRegisterMock(FlowSheetCustomizationDao.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.display.EchartCalculatorResolver.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.managers.DemographicManager.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.web.NoteBrowserViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.casemgmt.web.GroupNoteCopies.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO.class);
        createAndRegisterMock(SystemPreferencesDao.class);
        createAndRegisterMock(ProgramManager2.class);
        EchartDisplayPreferenceResolver preferences = createAndRegisterMock(EchartDisplayPreferenceResolver.class);
        when(preferences.resolve(any())).thenReturn(EchartDisplayPreferences.defaults());
        Secuserrole doctor = new Secuserrole();
        doctor.setRoleName("doctor");
        when(rights.getRoles(any())).thenReturn(List.of(doctor));
        SecObjPrivilege notesGrant = new SecObjPrivilege();
        notesGrant.setId(new SecObjPrivilegePrimaryKey("doctor", "_casemgmt.notes"));
        notesGrant.setPrivilege("r");
        SecObjPrivilegeDao privileges = createAndRegisterMock(SecObjPrivilegeDao.class);
        when(privileges.findByObjectNames(List.of("_casemgmt.notes"))).thenReturn(List.of(notesGrant));
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementCustomizationViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementExportViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosMeasurementMapViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.pageUtil.CarlosEncounterErrorViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.pageUtil.CarlosFormListViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.pageUtil.CarlosEchartHistoryPrintViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.pageUtil.CarlosEncounterPrintViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConfirmConsultationViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosDemographicConsultationsViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetPrintViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosAddMeasurementDataViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosEditFlowsheetViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosUpdateFlowsheetViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosNewFlowsheetViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosTemplateFlowsheetViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosHealthTrackerViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.immunization.pageUtil.ImmunizationScheduleViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.config.pageUtil.CarlosConsultationConfigViewModelAssembler.class);
        createAndRegisterMock(io.github.carlos_emr.carlos.encounter.oscarConsultationRequest.pageUtil.CarlosConsultationFormRequestViewModelAssembler.class);
        registerMock(NamedPatientAccess.class, new NamedPatientAccess(rights));
        registerMock(io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosFlowsheetEditorViewModelAssembler.class,
                new io.github.carlos_emr.carlos.encounter.oscarMeasurements.pageUtil.CarlosFlowsheetEditorViewModelAssembler());
        flowSheetConfig = mockStatic(MeasurementTemplateFlowSheetConfig.class);
        flowSheetConfig.when(MeasurementTemplateFlowSheetConfig::getInstance)
                .thenReturn(mock(MeasurementTemplateFlowSheetConfig.class));
        pages = PageServletFixture.withRegisteredMocks(ChartWindowController.class, EncounterWindowController.class,
                CalculatorController.class, ConsultationWindowController.class, ConsultationDirectoryController.class,
                ImmunizationWindowController.class, FlowsheetWindowController.class, FlowsheetEditorController.class,
                MeasurementSettingsController.class, OntarioMdController.class);
        grant("_eChart", "r");
        grant("_con", "r");
        grant("_demographic", "r");
        grant("_flowsheet", "w");
        when(rights.isAllowedAccessToPatientRecord(any(), eq(10))).thenReturn(true);
    }

    @AfterEach
    void release() {
        pages.close();
        flowSheetConfig.close();
    }

    private void grant(String object, String right) {
        when(rights.hasPrivilege(any(), eq(object), eq(right), any())).thenReturn(true);
    }

    private MockHttpServletResponse get(String address) throws Exception {
        return send("GET", address);
    }

    private MockHttpServletResponse send(String verb, String address) throws Exception {
        int query = address.indexOf('?');
        MockHttpServletRequest request = pages.signedIn(verb, query < 0 ? address : address.substring(0, query));
        request.getSession().setAttribute("userrole", "doctor");
        if (query >= 0) {
            for (String pair : address.substring(query + 1).split("&")) {
                String[] parts = pair.split("=", 2);
                request.addParameter(parts[0], parts[1]);
            }
        }
        return pages.send(request);
    }

    private static final String MEASUREMENTS = "/encounter/oscarMeasurements/";

    @Test
    void shouldRedirectViewNoteBrowserToLogout_whenUserRoleMissing() throws Exception {
        MockHttpServletRequest request = pages.signedIn("GET", "/casemgmt/ViewNoteBrowser");
        request.addParameter("demographic_no", "10");
        MockHttpServletResponse response = pages.send(request);
        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo(PageServletFixture.CONTEXT_PATH + "/logoutPage");
    }

    @Test
    void shouldRedirectViewForward_onlyForAPatientWhoseRecordIsOpen() throws Exception {
        MockHttpServletResponse open = get("/casemgmt/ViewForward?demographicNo=10");
        assertThat(open.getStatus()).isEqualTo(302);
        assertThat(open.getRedirectedUrl()).startsWith(PageServletFixture.CONTEXT_PATH
                + "/CaseManagementEntrySetUpMainEncounter?from=casemgmt&chain=list");

        MockHttpServletResponse closed = get("/casemgmt/ViewForward?demographicNo=11");
        assertThat(closed.getStatus()).isEqualTo(403);
        assertThat(send("POST", "/casemgmt/ViewForward?demographicNo=10").getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @CsvSource({
            "/casemgmt/ViewCaseManagementEntry?demographicNo=, casemgmt/CaseManagementEntry",
            "/casemgmt/ViewChartNotes?demographicNo=, casemgmt/ChartNotes",
            "/casemgmt/ViewNoteBrowser?demographic_no=, casemgmt/noteBrowser",
            "/casemgmt/ViewUploadimage?demographicNo=, casemgmt/uploadimage",
            "/casemgmt/ViewGroupNoteSelectAction?demographicNo=, casemgmt/groupNoteSelectAction",
            "/encounter/ViewFormlist?demographic_no=, encounter/formlist",
            "/encounter/ViewEcharthistoryprint?demographic_no=, encounter/echarthistoryprint",
            "/encounter/ViewEncounterPrint?demographicNo=, encounter/encounterPrint",
            "/encounter/ViewCalculators?demographic_no=, encounter/calculators",
            "/encounter/immunization/ViewScheduleEdit?node=1&demographic_no=, encounter/immunization/ScheduleEdit",
            "/encounter/oscarConsultationRequest/ViewConsultationFormRequest?demographicNo=, encounter/oscarConsultationRequest/ConsultationFormRequest",
            "/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest?demographicNo=, encounter/oscarConsultationRequest/ConfirmConsultationRequest",
            "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=10&demographic_no=, encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests",
            "/encounter/oscarMeasurements/ViewTemplateFlowSheet?demographic_no=, encounter/oscarMeasurements/TemplateFlowSheet",
            "/encounter/oscarMeasurements/ViewHealthTracker?demographic_no=, encounter/oscarMeasurements/HealthTracker",
            "/encounter/oscarMeasurements/ViewAddMeasurementData?demographic_no=, encounter/oscarMeasurements/AddMeasurementData",
            "/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet?demographic_no=, encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet",
            "/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet?flowsheet=f&measurement=m&demographic_no=, encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet"})
    void shouldShowThePage_onlyForAPatientWhoseRecordIsOpen(String address, String page) throws Exception {
        assertThat(get(address + 10).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");

        MockHttpServletResponse closed = get(address + 11);
        assertThat(closed.getStatus()).isEqualTo(403);
        assertThat(closed.getForwardedUrl()).isNotEqualTo("/WEB-INF/jsp/" + page + ".jsp");
        assertThat(send("POST", address + 10).getStatus()).isEqualTo(405);
    }

    @ParameterizedTest
    @CsvSource({
            "/casemgmt/ViewError, casemgmt/error",
            "/encounter/ViewAbout, encounter/About",
            "/encounter/ViewHelp, encounter/Help",
            "/encounter/ViewLicense, encounter/License",
            "/encounter/ViewError, encounter/error",
            "/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction, encounter/calculators/CoronaryArteryDiseaseRiskPrediction",
            "/encounter/calculators/ViewGeneralCalculators, encounter/calculators/GeneralCalculators",
            "/encounter/calculators/ViewOsteoporoticFracture, encounter/calculators/OsteoporoticFracture",
            "/encounter/calculators/ViewSimpleCalculator, encounter/calculators/SimpleCalculator",
            "/encounter/immunization/config/ViewCreateImmunizationSetInit, encounter/immunization/config/CreateImmunizationSetInit",
            "/encounter/oscarMeasurements/ViewCustomization, encounter/oscarMeasurements/Customization",
            "/encounter/oscarMeasurements/ViewExportMeasurement, encounter/oscarMeasurements/exportMeasurement"})
    void shouldShowThePage_toReadersOfCharts(String address, String page) throws Exception {
        assertThat(get(address).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + page + ".jsp");
        // No page of CARLOS sends a patient here; a request that does is held to the rule of all chart pages.
        assertThat(get(address + "?demographic_no=11").getStatus()).isEqualTo(403);

        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), any())).thenReturn(false);
        grant("_admin", "r");
        assertThat(get(address).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"AddDepartment", "AddInstitution", "AddService", "AddSpecialist", "DeleteServices", "EditDepartments",
            "EditInstitutions", "EditSpecialists", "EnableRequestResponse"})
    void shouldShowTheDirectoryWriteViews_onlyToConsultAdmins(String page) throws Exception {
        String directory = "encounter/oscarConsultationRequest/config/";
        assertThat(get("/" + directory + "View" + page).getStatus()).isEqualTo(403);
        grant("_admin.consult", "w");
        assertThat(get("/" + directory + "View" + page).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + page + ".jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ShowAllInstitutions", "ShowAllServices"})
    void shouldShowTheDirectoryReadViews_onlyToConsultAdminReaders(String page) throws Exception {
        String directory = "encounter/oscarConsultationRequest/config/";
        assertThat(get("/" + directory + "View" + page).getStatus()).isEqualTo(403);
        grant("_admin.consult", "r");
        assertThat(get("/" + directory + "View" + page).getForwardedUrl()).isEqualTo("/WEB-INF/jsp/" + directory + page + ".jsp");
    }

    @ParameterizedTest
    @ValueSource(strings = {"FlowsheetManager", "FlowsheetEditor", "FlowsheetItemEditor", "FlowsheetAdd", "FlowsheetAddTarget", "FlowsheetAddWarning"})
    void shouldShowTheOlderEditor_onlyWithBothRights(String page) throws Exception {
        assertThat(get(MEASUREMENTS + "adminFlowsheet/View" + page).getStatus()).isEqualTo(403);

        grant("_admin", "r");
        assertThat(get(MEASUREMENTS + "adminFlowsheet/View" + page).getForwardedUrl())
                .isEqualTo("/WEB-INF/jsp" + MEASUREMENTS + "adminFlowsheet/" + page + ".jsp");

        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), any())).thenReturn(false);
        assertThat(get(MEASUREMENTS + "adminFlowsheet/View" + page).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @CsvSource({"ViewViewMeasurementMap, viewMeasurementMap", "ViewAddMeasurementMap, addMeasurementMap2",
            "ViewNewMeasurementMap, newMeasurementMap", "ViewRemapMeasurementMap, remapMeasurementMap"})
    void shouldShowTheMapping_onlyToAdministrators(String address, String page) throws Exception {
        assertThat(get(MEASUREMENTS + address).getStatus()).isEqualTo(403);

        grant("_admin.measurements", "r");
        assertThat(get(MEASUREMENTS + address).getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + MEASUREMENTS + page + ".jsp");
    }

    @Test
    void shouldOpenANewFlowsheet_onlyForAdministratorsOfFlowsheets() throws Exception {
        String address = MEASUREMENTS + "adminFlowsheet/ViewNewFlowsheet";
        assertThat(get(address).getStatus()).isEqualTo(403);

        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), any())).thenReturn(false);
        grant("_admin.flowsheet", "w");
        assertThat(get(address).getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + MEASUREMENTS + "adminFlowsheet/NewFlowsheet.jsp");
    }

    @Test
    void shouldListTheGuidelines_toReadersOfCharts() throws Exception {
        assertThat(get("/common/omdDiseaseList").getForwardedUrl()).isEqualTo("/WEB-INF/jsp/common/omdDiseaseList.jsp");
        assertThat(send("POST", "/common/omdDiseaseList").getStatus()).isEqualTo(405);

        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), any())).thenReturn(false);
        assertThat(get("/common/omdDiseaseList").getStatus()).isEqualTo(403);
    }

    @Test
    void shouldOpenAGuideline_onlyWithBothRights() throws Exception {
        assertThat(get("/common/OntarioMDRedirect").getStatus()).isEqualTo(403);

        grant("_admin", "r");
        assertThat(get("/common/OntarioMDRedirect").getRedirectedUrl()).endsWith("/viewOntarioMDId");

        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), any())).thenReturn(false);
        assertThat(get("/common/OntarioMDRedirect").getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/casemgmt/ViewCaseManagementEntry", "/encounter/immunization/ViewScheduleEdit",
            "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests",
            "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=",
            "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests?de=0",
            "/encounter/oscarMeasurements/ViewAddMeasurementData", "/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet"})
    void shouldAnswerBadRequest_withoutWhatThePageShows(String address) throws Exception {
        assertThat(get(address).getStatus()).isEqualTo(400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "POST"})
    void shouldPrintAFlowsheet_withBothRightsForThePatient(String verb) throws Exception {
        String address = MEASUREMENTS + "ViewTemplateFlowSheetPrint?demographic_no=";
        grant("_flowsheet", "r");
        assertThat(send(verb, address + 10).getForwardedUrl()).isEqualTo("/WEB-INF/jsp" + MEASUREMENTS + "TemplateFlowSheetPrint.jsp");
        assertThat(send(verb, address + 11).getStatus()).isEqualTo(403);

        when(rights.hasPrivilege(any(), eq("_flowsheet"), eq("r"), eq("10"))).thenReturn(false);
        assertThat(send(verb, address + 10).getStatus()).isEqualTo(403);

        grant("_flowsheet", "r");
        when(rights.hasPrivilege(any(), eq("_eChart"), eq("r"), eq("10"))).thenReturn(false);
        assertThat(send(verb, address + 10).getStatus()).isEqualTo(403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?demographic_no=", "?demographic_no=0", "?demographic_no=-1", "?demographic_no=abc",
            "?demographic_no=2147483648", "?demographic_no=00123"})
    void shouldRefuseToPrintAFlowsheet_forANumberThatIsNoPatient(String query) throws Exception {
        assertThat(get(MEASUREMENTS + "ViewTemplateFlowSheetPrint" + query).getStatus()).isEqualTo(400);
    }
}
