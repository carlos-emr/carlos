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
package io.github.carlos_emr.carlos.report.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Shared read-privilege view gate for oscarReport/ + report/ JSPs relocated
 * behind {@code /WEB-INF/jsp/}. Enforces {@code _report r} at the action
 * boundary before the container forwards to the JSP result. GET / HEAD / POST
 * only — POST is accepted because several report JSPs (reportFilter,
 * reportFormConfig, reportonbilledphcp, etc.) self-post filter/config forms
 * back through the gate.
 *
 * <p>In-JSP {@code <security:oscarSec>} taglibs continue to enforce narrower
 * per-page privileges ({@code _admin.reports}, {@code _report.econsult},
 * etc.) as a second line of defense. Scriptlet self-posts inside these JSPs
 * (e.g. Save/Generate/Export actions) run only after the gate has verified
 * the session.
 */
@PageController
@RequiresPrivilege("_report")
public final class ViewReportController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/oscarReport/ViewManageDemographicQueryFavourites")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ManageDemographicQueryFavourites.jsp")
    public String viewManageDemographicQueryFavourites(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewReportDemographicReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp")
    public String viewReportDemographicReport(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewEditCodeDesc")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/editCodeDesc.jsp")
    public String viewEditCodeDesc(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewManageProvider")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/manageProvider.jsp")
    public String viewManageProvider(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/ViewCDMReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/CDMReport.jsp")
    public String viewCDMReport(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/ViewInitializeFrequencyOfRelevantTestsCDMReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport.jsp")
    public String viewInitializeFrequencyOfRelevantTestsCDMReport(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/ViewInitializePatientsInAbnormalRangeCDMReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport.jsp")
    public String viewInitializePatientsInAbnormalRangeCDMReport(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/ViewInitializePatientsMetGuidelineCDMReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport.jsp")
    public String viewInitializePatientsMetGuidelineCDMReport(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/oscarMeasurements/ViewSelectCDMReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/SelectCDMReport.jsp")
    public String viewSelectCDMReport(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewOscarReportAgeSex")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp")
    public String viewOscarReportAgeSex(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewOscarReportCalendarPopup")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCalendarPopup.jsp")
    public String viewOscarReportCalendarPopup(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewOscarReportDxReg")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp")
    public String viewOscarReportDxReg(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewPatientlist")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/patientlist.jsp")
    public String viewPatientlist(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewProviderServiceReportExport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_export.jsp")
    public String viewProviderServiceReportExport(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/ViewProviderServiceReportForm")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_form.jsp")
    public String viewProviderServiceReportForm(HttpServletResponse response)
            throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewClearSession")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/clearSession.jsp")
    public String viewClearSession(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewListTemplates")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/listTemplates.jsp")
    public String viewListTemplates(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewReportConfiguration")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp")
    public String viewReportConfiguration(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewResultReport")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/resultReport.jsp")
    public String viewResultReport(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewTemplateGroups")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/templateGroups.jsp")
    public String viewTemplateGroups(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewViewTemplate")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/viewTemplate.jsp")
    public String viewViewTemplate(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewClinicalExport")
    @Outcome(view = "/WEB-INF/jsp/report/ClinicalExport.jsp")
    public String viewClinicalExport(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewGenerateLetters")
    @Outcome(view = "/WEB-INF/jsp/report/GenerateLetters.jsp")
    public String viewGenerateLetters(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportExport")
    @Outcome(view = "/WEB-INF/jsp/report/reportExport.jsp")
    public String viewReportExport(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportFilter")
    @Outcome(view = "/WEB-INF/jsp/report/reportFilter.jsp")
    public String viewReportFilter(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportResult")
    @Outcome(view = "/WEB-INF/jsp/report/reportResult.jsp")
    public String viewReportResult(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportedblist")
    @Outcome(view = "/WEB-INF/jsp/report/reportedblist.jsp")
    public String viewReportedblist(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportindex")
    @Outcome(view = "/WEB-INF/jsp/report/reportindex.jsp")
    public String viewReportindex(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    @GetOrPostMapping("/report/ViewReportonbilledphcp")
    @Outcome(view = "/WEB-INF/jsp/report/reportonbilledphcp.jsp")
    public String viewReportonbilledphcp(HttpServletResponse response) throws Exception {
        return execute(response);
    }

    public String execute(HttpServletResponse response) throws Exception {
        return view();
    }

    @GetOrPostMapping("/oscarReport/ViewOscarReportCatchment")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCatchment.jsp")
    public String viewOscarReportCatchment(HttpServletResponse response) throws Exception {
        return ontarioOnly(response);
    }

    @GetOrPostMapping("/oscarReport/ViewOscarReportVisitControl")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportVisitControl.jsp")
    public String viewOscarReportVisitControl(HttpServletResponse response)
            throws Exception {
        return ontarioOnly(response);
    }

    /** Gate for Ontario-only administration reports (returns 404 outside billregion=ON). */
    public String ontarioOnly(HttpServletResponse response) throws Exception {
        String result = view();
        if (SUCCESS.equals(result) && !CarlosProperties.getInstance().isOntarioBillingRegion()) {
            response.sendError(
                    HttpServletResponse.SC_NOT_FOUND,
                    "Report is only available under the Ontario billing profile");
            return NONE;
        }
        return result;
    }

    /** The template editor also serves delegated authors without report-run permissions. */
    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewAddEditTemplate")
    @RequiresSignIn("needs _report read, _admin write or _admin.reporting write")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp")
    public String templateEditor(HttpServletRequest request, HttpServletResponse response) throws Exception {
        requireTemplateAccess(request);
        return SUCCESS;
    }

    /** Supply the policy notice for authorized authors before rendering Template Library. */
    @GetOrPostMapping("/oscarReport/reportByTemplate/ViewHomePage")
    @RequiresSignIn("needs _report read, _admin write or _admin.reporting write")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp")
    public String templateLibrary(HttpServletRequest request, HttpServletResponse response) throws Exception {
        requireTemplateAccess(request);
        if (ReportTemplateAuthoring.isAllowed(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request))) {
            request.setAttribute("refusedReportTemplates", new ReportManager().findRefusedTemplates());
        }
        return SUCCESS;
    }

    private String view() {
        return SUCCESS;
    }

    /** Running reports and writing templates are two rights; either one opens the template pages. */
    private void requireTemplateAccess(HttpServletRequest request) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)
                && !ReportTemplateAuthoring.isAllowed(securityInfoManager, loggedInInfo)) {
            throw new SecurityException("missing required sec object (_report)");
        }
    }
}
