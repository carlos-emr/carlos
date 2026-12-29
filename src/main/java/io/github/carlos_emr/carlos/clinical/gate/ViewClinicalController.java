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

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.GetMapping;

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
@RequiresPrivilege("_eChart")
public final class ViewClinicalController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewClinicalController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetMapping("/encounter/ViewAbout")
    @Outcome(view = "/WEB-INF/jsp/encounter/About.jsp")
    public String viewAbout(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewHelp")
    @Outcome(view = "/WEB-INF/jsp/encounter/Help.jsp")
    public String viewHelp(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewInsertTemplate")
    @Outcome(view = "/WEB-INF/jsp/encounter/InsertTemplate.jsp")
    public String viewInsertTemplate(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewInsertTemplate2")
    @Outcome(view = "/WEB-INF/jsp/encounter/InsertTemplate2.jsp")
    public String viewInsertTemplate2(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewLeftNavBarDisplay")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarDisplay.jsp")
    public String viewLeftNavBarDisplay(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewLeftNavBarError")
    @Outcome(view = "/WEB-INF/jsp/encounter/LeftNavBarError.jsp")
    public String viewLeftNavBarError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewLicense")
    @Outcome(view = "/WEB-INF/jsp/encounter/License.jsp")
    public String viewLicense(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewTimeOut")
    @Outcome(view = "/WEB-INF/jsp/encounter/TimeOut.jsp")
    public String viewTimeOut(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewViewAttachment")
    @Outcome(view = "/WEB-INF/jsp/encounter/ViewAttachment.jsp")
    public String viewViewAttachment(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewBilling")
    @Outcome(view = "/WEB-INF/jsp/encounter/billing.jsp")
    public String viewBilling(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewCalculators")
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators.jsp")
    public String viewCalculators(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/calculators/ViewCoronaryArteryDiseaseRiskPrediction")
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/CoronaryArteryDiseaseRiskPrediction.jsp")
    public String viewCoronaryArteryDiseaseRiskPrediction(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/calculators/ViewGeneralCalculators")
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/GeneralCalculators.jsp")
    public String viewGeneralCalculators(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/calculators/ViewOsteoporoticFracture")
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/OsteoporoticFracture.jsp")
    public String viewOsteoporoticFracture(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/calculators/ViewSimpleCalculator")
    @Outcome(view = "/WEB-INF/jsp/encounter/calculators/SimpleCalculator.jsp")
    public String viewSimpleCalculator(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewClose")
    @Outcome(view = "/WEB-INF/jsp/encounter/close.jsp")
    public String viewClose(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewConcurrencyError")
    @Outcome(view = "/WEB-INF/jsp/encounter/concurrencyError.jsp")
    public String viewConcurrencyError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/decisionSupport/ViewGuidelineDetail")
    @Outcome(view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineDetail.jsp")
    public String viewGuidelineDetail(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/decisionSupport/ViewGuidelineList")
    @Outcome(view = "/WEB-INF/jsp/encounter/decisionSupport/guidelineList.jsp")
    public String viewGuidelineList(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewEcharthistoryprint")
    @Outcome(view = "/WEB-INF/jsp/encounter/echarthistoryprint.jsp")
    public String viewEcharthistoryprint(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewEncounterPrint")
    @Outcome(view = "/WEB-INF/jsp/encounter/encounterPrint.jsp")
    public String viewEncounterPrint(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewError")
    @Outcome(view = "/WEB-INF/jsp/encounter/error.jsp")
    public String viewError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/ViewFormlist")
    @Outcome(view = "/WEB-INF/jsp/encounter/formlist.jsp")
    public String viewFormlist(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/immunization/ViewSchedule")
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/Schedule.jsp")
    public String viewSchedule(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/immunization/ViewScheduleConfig")
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/ScheduleConfig.jsp")
    public String viewScheduleConfig(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/immunization/ViewScheduleEdit")
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/ScheduleEdit.jsp")
    public String viewScheduleEdit(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/immunization/config/ViewCreateImmunizationSetInit")
    @Outcome(view = "/WEB-INF/jsp/encounter/immunization/config/CreateImmunizationSetInit.jsp")
    public String viewCreateImmunizationSetInit(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewCalendarPopup")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/CalendarPopup.jsp")
    public String viewCalendarPopup(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewConfirmConsultationRequest")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConfirmConsultationRequest.jsp")
    public String viewConfirmConsultationRequest(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewConsultationFormRequest")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/ConsultationFormRequest.jsp")
    public String viewConsultationFormRequest(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewDisplayDemographicConsultationRequests")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/DisplayDemographicConsultationRequests.jsp")
    public String viewDisplayDemographicConsultationRequests(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddDepartment")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddDepartment.jsp")
    public String viewAddDepartment(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddInstitution")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddInstitution.jsp")
    public String viewAddInstitution(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddService")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddService.jsp")
    public String viewAddService(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewAddSpecialist")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/AddSpecialist.jsp")
    public String viewAddSpecialist(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewDeleteServices")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DeleteServices.jsp")
    public String viewDeleteServices(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewDisplayInstitution")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DisplayInstitution.jsp")
    public String viewDisplayInstitution(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewDisplayService")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/DisplayService.jsp")
    public String viewDisplayService(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditDepartments")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditDepartments.jsp")
    public String viewEditDepartments(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditInstitutions")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditInstitutions.jsp")
    public String viewEditInstitutions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEditSpecialists")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EditSpecialists.jsp")
    public String viewEditSpecialists(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewEnableRequestResponse")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/EnableRequestResponse.jsp")
    public String viewEnableRequestResponse(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllInstitutions")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllInstitutions.jsp")
    public String viewShowAllInstitutions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/config/ViewShowAllServices")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/config/ShowAllServices.jsp")
    public String viewShowAllServices(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarConsultationRequest/ViewNothingtoPrint")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarConsultationRequest/nothingtoPrint.jsp")
    public String viewNothingtoPrint(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarFacesheet/ViewTokenError")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarFacesheet/token_error.jsp")
    public String viewTokenError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementData")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementData.jsp")
    public String viewAddMeasurementData(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewAddMeasurementGroup")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/AddMeasurementGroup.jsp")
    public String viewAddMeasurementGroup(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewCustomization")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/Customization.jsp")
    public String viewCustomization(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewDefineNewMeasurementGroup")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DefineNewMeasurementGroup.jsp")
    public String viewDefineNewMeasurementGroup(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewDisplayHistory")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayHistory.jsp")
    public String viewDisplayHistory(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewDisplayMeasurementStyleSheet")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayMeasurementStyleSheet.jsp")
    public String viewDisplayMeasurementStyleSheet(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewDisplayMeasurementTypes")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/DisplayMeasurementTypes.jsp")
    public String viewDisplayMeasurementTypes(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewEditMeasurementGroup")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/EditMeasurementGroup.jsp")
    public String viewEditMeasurementGroup(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewEditMeasurementGroupStyle")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/EditMeasurementGroupStyle.jsp")
    public String viewEditMeasurementGroupStyle(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewHistoryIndex")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/HistoryIndex.jsp")
    public String viewHistoryIndex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewMeasurementGroupDSadd")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSadd.jsp")
    public String viewMeasurementGroupDSadd(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewMeasurementGroupDScomplete")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDScomplete.jsp")
    public String viewMeasurementGroupDScomplete(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewMeasurementGroupDSremove")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/MeasurementGroupDSremove.jsp")
    public String viewMeasurementGroupDSremove(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewMeasurements")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/Measurements.jsp")
    public String viewMeasurements(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewProcessAddMeasurementGroupAction")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/ProcessAddMeasurementGroupAction.jsp")
    public String viewProcessAddMeasurementGroupAction(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewSelectMeasurementGroup")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/SelectMeasurementGroup.jsp")
    public String viewSelectMeasurementGroup(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewTemplateFlowSheet")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/TemplateFlowSheet.jsp")
    public String viewTemplateFlowSheet(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewHealthTracker")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/HealthTracker.jsp")
    public String viewHealthTracker(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewEditFlowsheet")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/EditFlowsheet.jsp")
    public String viewEditFlowsheet(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAdd")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAdd.jsp")
    public String viewFlowsheetAdd(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddTarget")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddTarget.jsp")
    public String viewFlowsheetAddTarget(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetAddWarning")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetAddWarning.jsp")
    public String viewFlowsheetAddWarning(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetEditor")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetEditor.jsp")
    public String viewFlowsheetEditor(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetItemEditor")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetItemEditor.jsp")
    public String viewFlowsheetItemEditor(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewFlowsheetManager")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/FlowsheetManager.jsp")
    public String viewFlowsheetManager(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewUpdateFlowsheet")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/UpdateFlowsheet.jsp")
    public String viewUpdateFlowsheet(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewClose")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/close.jsp")
    public String oscarMeasurementsViewClose(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewExportMeasurement")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/exportMeasurement.jsp")
    public String viewExportMeasurement(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/encounter/oscarMeasurements/ViewNewHistoryIndex")
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/newHistoryIndex.jsp")
    public String viewNewHistoryIndex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewCaseManagementEntry")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/CaseManagementEntry.jsp")
    public String viewCaseManagementEntry(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewCaseManagementView")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/CaseManagementView.jsp")
    public String viewCaseManagementView(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewChartNotes")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ChartNotes.jsp")
    public String viewChartNotes(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewChartNotesAjax")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ChartNotesAjax.jsp")
    public String viewChartNotesAjax(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewIssueSearch")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/IssueSearch.jsp")
    public String viewIssueSearch(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewAllergies")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/allergies.jsp")
    public String viewAllergies(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewClientNeverInTheProgramError")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/clientNeverInTheProgramError.jsp")
    public String viewClientNeverInTheProgramError(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewClientHistoryPrintPreview")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/client_history_printPreview.jsp")
    public String viewClientHistoryPrintPreview(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewClose")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/close.jsp")
    public String casemgmtViewClose(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewCloseWithError")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/closeWithError.jsp")
    public String viewCloseWithError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewDisplayNote")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/displayNote.jsp")
    public String viewDisplayNote(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewDomainError")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/domain-error.jsp")
    public String viewDomainError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewEncounterLayout")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/encounterLayout.jsp")
    public String viewEncounterLayout(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewError")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/error.jsp")
    public String casemgmtViewError(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewExpired")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/expired.jsp")
    public String viewExpired(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewFooter")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/footer.jsp")
    public String viewFooter(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewForward")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/forward.jsp")
    public String viewForward(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewGroupNoteSelectAction")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/groupNoteSelectAction.jsp")
    public String viewGroupNoteSelectAction(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewHistoryview")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/historyview.jsp")
    public String viewHistoryview(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewIndex")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/index.jsp")
    public String viewIndex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewMessages")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/messages.jsp")
    public String viewMessages(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNewCaseManagementView")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newCaseManagementView.jsp")
    public String viewNewCaseManagementView(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNewEncounterHeader")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newEncounterHeader.jsp")
    public String viewNewEncounterHeader(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNewEncounterLayout")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newEncounterLayout.jsp")
    public String viewNewEncounterLayout(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNewNavigation")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/newNavigation.jsp")
    public String viewNewNavigation(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNoDemo")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noDemo.jsp")
    public String viewNoDemo(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNoteBrowser")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noteBrowser.jsp")
    public String viewNoteBrowser(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewNoteIssueList")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/noteIssueList.jsp")
    public String viewNoteIssueList(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewPrescriptions")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/prescriptions.jsp")
    public String viewPrescriptions(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewReminders")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/reminders.jsp")
    public String viewReminders(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewRightColumn")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/rightColumn.jsp")
    public String viewRightColumn(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewShowHistory")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/showHistory.jsp")
    public String viewShowHistory(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewTaglibs")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/taglibs.jsp")
    public String viewTaglibs(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewTicklers")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/ticklers.jsp")
    public String viewTicklers(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewUploadimage")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/uploadimage.jsp")
    public String viewUploadimage(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetMapping("/casemgmt/ViewViewNotes")
    @Outcome(view = "/WEB-INF/jsp/casemgmt/viewNotes.jsp")
    public String viewViewNotes(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return render(request, response, false);
    }

    @GetMapping("/encounter/oscarMeasurements/adminFlowsheet/ViewNewFlowsheet")
    @RequiresPrivilege(value = {"_admin", "_admin.flowsheet"}, level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/adminFlowsheet/NewFlowsheet.jsp")
    public String newFlowsheet(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return render(request, response, true);
    }

    private String render(HttpServletRequest request, HttpServletResponse response,
            boolean newFlowsheet) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (newFlowsheet) {
            return SUCCESS;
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
