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
package io.github.carlos_emr.carlos.clinical.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Shared read-privilege view gate for encounter + casemgmt JSPs relocated
 * behind {@code /WEB-INF/jsp/}. Enforces {@code _eChart r} -- the prevailing
 * clinical-work privilege used across both modules -- before the container
 * forwards to the JSP result. In-JSP {@code <security:oscarSec>} taglibs
 * continue to enforce narrower per-page privileges
 * ({@code _casemgmt.notes}, {@code _con}, {@code _flowsheet},
 * {@code _measurement}, {@code _admin.consult}, etc.) as a second line of
 * defense.
 *
 * <p>GET/HEAD only. Some gated JSPs contain self-POST scriptlets that mutate
 * state; those mutations continue to be handled by their own purpose-built
 * {@code *2Action} endpoints, not by hitting the JSP directly. Blocking
 * non-GET at the gate closes the "POST straight to a JSP under a read-only
 * gate" surface.
 */
@PageController
public final class ViewClinicalController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewClinicalController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/ViewAbout", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/About.jsp")
    public String viewAbout() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewHelp", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/Help.jsp")
    public String viewHelp() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewInsertTemplate", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/InsertTemplate.jsp")
    public String viewInsertTemplate() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewInsertTemplate2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/InsertTemplate2.jsp")
    public String viewInsertTemplate2() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewLeftNavBarDisplay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    public String viewLeftNavBarDisplay() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewLeftNavBarError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp")
    public String viewLeftNavBarError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewLicense", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/License.jsp")
    public String viewLicense() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewTimeOut", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/TimeOut.jsp")
    public String viewTimeOut() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewViewAttachment", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/ViewAttachment.jsp")
    public String viewViewAttachment() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewBilling", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/billing.jsp")
    public String viewBilling() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewCalculators", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators.jsp")
    public String viewCalculators() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp")
    public String viewCoronaryArteryDiseaseRiskPrediction() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/calculators/ViewGeneralCalculators",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/GeneralCalculators.jsp")
    public String viewGeneralCalculators() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/calculators/ViewOsteoporoticFracture",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/OsteoporoticFracture.jsp")
    public String viewOsteoporoticFracture() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/calculators/ViewSimpleCalculator",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/SimpleCalculator.jsp")
    public String viewSimpleCalculator() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewClose", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/close.jsp")
    public String viewClose() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewConcurrencyError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/concurrencyError.jsp")
    public String viewConcurrencyError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/decisionSupport/ViewGuidelineDetail",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineDetail.jsp")
    public String viewGuidelineDetail() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/decisionSupport/ViewGuidelineList",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineList.jsp")
    public String viewGuidelineList() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewEcharthistoryprint", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/echarthistoryprint.jsp")
    public String viewEcharthistoryprint() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewEncounterPrint", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/encounterPrint.jsp")
    public String viewEncounterPrint() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/error.jsp")
    public String viewError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/ViewFormlist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/formlist.jsp")
    public String viewFormlist() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/immunization/ViewSchedule", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/Schedule.jsp")
    public String viewSchedule() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/immunization/ViewScheduleConfig",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/ScheduleConfig.jsp")
    public String viewScheduleConfig() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/immunization/ViewScheduleEdit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/ScheduleEdit.jsp")
    public String viewScheduleEdit() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/immunization/config/ViewCreateImmunizationSetInit",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetInit.jsp")
    public String viewCreateImmunizationSetInit() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/ViewCalendarPopup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/CalendarPopup.jsp")
    public String viewCalendarPopup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConfirmConsultationRequest.jsp")
    public String viewConfirmConsultationRequest() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/ViewConsultationFormRequest",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp")
    public String viewConsultationFormRequest() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp")
    public String viewDisplayDemographicConsultationRequests() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewAddDepartment",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddDepartment.jsp")
    public String viewAddDepartment() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewAddInstitution",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp")
    public String viewAddInstitution() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewAddService",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddService.jsp")
    public String viewAddService() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewAddSpecialist",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp")
    public String viewAddSpecialist() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewDeleteServices",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DeleteServices.jsp")
    public String viewDeleteServices() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewDisplayInstitution",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DisplayInstitution.jsp")
    public String viewDisplayInstitution() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewDisplayService",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DisplayService.jsp")
    public String viewDisplayService() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewEditDepartments",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditDepartments.jsp")
    public String viewEditDepartments() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewEditInstitutions",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditInstitutions.jsp")
    public String viewEditInstitutions() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewEditSpecialists",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditSpecialists.jsp")
    public String viewEditSpecialists() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewEnableRequestResponse",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EnableRequestResponse.jsp")
    public String viewEnableRequestResponse() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewShowAllInstitutions",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllInstitutions.jsp")
    public String viewShowAllInstitutions() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/config/ViewShowAllServices",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllServices.jsp")
    public String viewShowAllServices() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarConsultationRequest/ViewNothingtoPrint",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/nothingtoPrint.jsp")
    public String viewNothingtoPrint() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarFacesheet/ViewTokenError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarFacesheet/token_error.jsp")
    public String viewTokenError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewAddMeasurementData",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementData.jsp")
    public String viewAddMeasurementData() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewAddMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementGroup.jsp")
    public String viewAddMeasurementGroup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewCustomization",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/Customization.jsp")
    public String viewCustomization() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewDefineNewMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DefineNewMeasurementGroup.jsp")
    public String viewDefineNewMeasurementGroup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewDisplayHistory",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayHistory.jsp")
    public String viewDisplayHistory() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewDisplayMeasurementStyleSheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayMeasurementStyleSheet.jsp")
    public String viewDisplayMeasurementStyleSheet() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewDisplayMeasurementTypes",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayMeasurementTypes.jsp")
    public String viewDisplayMeasurementTypes() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewEditMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/EditMeasurementGroup.jsp")
    public String viewEditMeasurementGroup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewEditMeasurementGroupStyle",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/EditMeasurementGroupStyle.jsp")
    public String viewEditMeasurementGroupStyle() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewHistoryIndex",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/HistoryIndex.jsp")
    public String viewHistoryIndex() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewMeasurementGroupDSadd",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSadd.jsp")
    public String viewMeasurementGroupDSadd() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewMeasurementGroupDScomplete",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDScomplete.jsp")
    public String viewMeasurementGroupDScomplete() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewMeasurementGroupDSremove",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSremove.jsp")
    public String viewMeasurementGroupDSremove() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewMeasurements",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/Measurements.jsp")
    public String viewMeasurements() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewProcessAddMeasurementGroupAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessAddMeasurementGroupAction.jsp")
    public String viewProcessAddMeasurementGroupAction() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewSelectMeasurementGroup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/SelectMeasurementGroup.jsp")
    public String viewSelectMeasurementGroup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewTemplateFlowSheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheet.jsp")
    public String viewTemplateFlowSheet() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewHealthTracker",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/HealthTracker.jsp")
    public String viewHealthTracker() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp")
    public String viewEditFlowsheet() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAdd",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAdd.jsp")
    public String viewFlowsheetAdd() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddTarget",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddTarget.jsp")
    public String viewFlowsheetAddTarget() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddWarning",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddWarning.jsp")
    public String viewFlowsheetAddWarning() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetEditor",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetEditor.jsp")
    public String viewFlowsheetEditor() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetItemEditor",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetItemEditor.jsp")
    public String viewFlowsheetItemEditor() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetManager",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetManager.jsp")
    public String viewFlowsheetManager() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet.jsp")
    public String viewUpdateFlowsheet() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewClose", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/close.jsp")
    public String oscarMeasurementsViewClose() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewExportMeasurement",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/exportMeasurement.jsp")
    public String viewExportMeasurement() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewNewHistoryIndex",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/newHistoryIndex.jsp")
    public String viewNewHistoryIndex() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewCaseManagementEntry", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp")
    public String viewCaseManagementEntry() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewCaseManagementView", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/CaseManagementView.jsp")
    public String viewCaseManagementView() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewChartNotes", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp")
    public String viewChartNotes() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewChartNotesAjax", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp")
    public String viewChartNotesAjax() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewIssueSearch", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/IssueSearch.jsp")
    public String viewIssueSearch() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewAllergies", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/allergies.jsp")
    public String viewAllergies() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewClientNeverInTheProgramError",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/clientNeverInTheProgramError.jsp")
    public String viewClientNeverInTheProgramError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewClientHistoryPrintPreview", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/client_history_printPreview.jsp")
    public String viewClientHistoryPrintPreview() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewClose", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/close.jsp")
    public String casemgmtViewClose() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewCloseWithError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/closeWithError.jsp")
    public String viewCloseWithError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewDisplayNote", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/displayNote.jsp")
    public String viewDisplayNote() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewDomainError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/domain-error.jsp")
    public String viewDomainError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewEncounterLayout", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/encounterLayout.jsp")
    public String viewEncounterLayout() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewError", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/error.jsp")
    public String casemgmtViewError() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewExpired", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/expired.jsp")
    public String viewExpired() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewFooter", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/footer.jsp")
    public String viewFooter() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewForward", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/forward.jsp")
    public String viewForward() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewGroupNoteSelectAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp")
    public String viewGroupNoteSelectAction() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewHistoryview", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/historyview.jsp")
    public String viewHistoryview() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewIndex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/index.jsp")
    public String viewIndex() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewMessages", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/messages.jsp")
    public String viewMessages() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNewCaseManagementView", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newCaseManagementView.jsp")
    public String viewNewCaseManagementView() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNewEncounterHeader", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp")
    public String viewNewEncounterHeader() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNewEncounterLayout", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp")
    public String viewNewEncounterLayout() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNewNavigation", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newNavigation.jsp")
    public String viewNewNavigation() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNoDemo", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noDemo.jsp")
    public String viewNoDemo() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNoteBrowser", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noteBrowser.jsp")
    public String viewNoteBrowser() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewNoteIssueList", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noteIssueList.jsp")
    public String viewNoteIssueList() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewPrescriptions", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/prescriptions.jsp")
    public String viewPrescriptions() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewReminders", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/reminders.jsp")
    public String viewReminders() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewRightColumn", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/rightColumn.jsp")
    public String viewRightColumn() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewShowHistory", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/showHistory.jsp")
    public String viewShowHistory() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewTaglibs", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/taglibs.jsp")
    public String viewTaglibs() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewTicklers", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ticklers.jsp")
    public String viewTicklers() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewUploadimage", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/uploadimage.jsp")
    public String viewUploadimage() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/casemgmt/ViewViewNotes", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/casemgmt/viewNotes.jsp")
    public String viewViewNotes() throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        return render(false);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/adminFlowsheet/ViewNewFlowsheet",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet.jsp")
    public String newFlowsheet() throws Exception {
        return render(true);
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String render(boolean newFlowsheet) throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (newFlowsheet) {
            if (loggedInInfo == null || !(securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                    || securityInfoManager.hasPrivilege(loggedInInfo, "_admin.flowsheet", "w", null))) {
                throw new SecurityException("missing required sec object (_admin.flowsheet)");
            }
            return SUCCESS;
        }
        if (loggedInInfo == null || !securityInfoManager.hasPrivilege(loggedInInfo, "_eChart", "r", null)) {
            throw new SecurityException("missing required sec object (_eChart)");
        }
        final Integer patient;
        try {
            patient = requestedPatient(request);
        } catch (IllegalArgumentException invalidPatient) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (patient != null && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, patient)) {
            throw new SecurityException("Patient record access denied");
        }
        return SUCCESS;
    }
    private static Integer requestedPatient(HttpServletRequest request) {
        Integer selected = null;
        for (String alias : new String[]{"demographic_no", "demographicNo", "demographicId", "demographicID", "demoNo"}) {
            String[] values = request.getParameterValues(alias);
            if (values == null) continue;
            for (String value : values) {
                final int patient;
                try {
                    if (value == null || !value.matches("[0-9]{1,10}")) throw new NumberFormatException();
                    patient = Integer.parseInt(value);
                } catch (NumberFormatException invalid) {
                    throw new IllegalArgumentException("Invalid patient scope", invalid);
                }
                if (patient <= 0) {
                    throw new IllegalArgumentException("Invalid patient scope");
                }
                if (selected != null && selected != patient) {
                    throw new SecurityException("Conflicting patient scope");
                }
                selected = patient;
            }
        }
        return selected;
    }
}
