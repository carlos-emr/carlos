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
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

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
public final class ViewReportController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewReportController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/oscarReport/ViewManageDemographicQueryFavourites",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ManageDemographicQueryFavourites.jsp")
    public String viewManageDemographicQueryFavourites(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewReportDemographicReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp")
    public String viewReportDemographicReport(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewEditCodeDesc", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/editCodeDesc.jsp")
    public String viewEditCodeDesc(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewManageProvider", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/manageProvider.jsp")
    public String viewManageProvider(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/CDMReport.jsp")
    public String viewCDMReport(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializeFrequencyOfRelevantTestsCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport.jsp")
    public String viewInitializeFrequencyOfRelevantTestsCDMReport(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializePatientsInAbnormalRangeCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport.jsp")
    public String viewInitializePatientsInAbnormalRangeCDMReport(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializePatientsMetGuidelineCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport.jsp")
    public String viewInitializePatientsMetGuidelineCDMReport(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewSelectCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/SelectCDMReport.jsp")
    public String viewSelectCDMReport(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportAgeSex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp")
    public String viewOscarReportAgeSex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportCalendarPopup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCalendarPopup.jsp")
    public String viewOscarReportCalendarPopup(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportDxReg", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp")
    public String viewOscarReportDxReg(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewPatientlist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/patientlist.jsp")
    public String viewPatientlist(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewProviderServiceReportExport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_export.jsp")
    public String viewProviderServiceReportExport(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewProviderServiceReportForm",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_form.jsp")
    public String viewProviderServiceReportForm(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewClearSession",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/clearSession.jsp")
    public String viewClearSession(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewListTemplates",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/listTemplates.jsp")
    public String viewListTemplates(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewReportConfiguration",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp")
    public String viewReportConfiguration(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewResultReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/resultReport.jsp")
    public String viewResultReport(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewTemplateGroups",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/templateGroups.jsp")
    public String viewTemplateGroups(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewViewTemplate",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/viewTemplate.jsp")
    public String viewViewTemplate(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewClinicalExport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/ClinicalExport.jsp")
    public String viewClinicalExport(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewGenerateLetters", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/GenerateLetters.jsp")
    public String viewGenerateLetters(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportExport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportExport.jsp")
    public String viewReportExport(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportFilter", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFilter.jsp")
    public String viewReportFilter(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportResult", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportResult.jsp")
    public String viewReportResult(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportedblist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportedblist.jsp")
    public String viewReportedblist(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportindex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportindex.jsp")
    public String viewReportindex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/report/ViewReportonbilledphcp", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportonbilledphcp.jsp")
    public String viewReportonbilledphcp(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return view(request, response, false);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportCatchment", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCatchment.jsp")
    public String viewOscarReportCatchment(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return ontarioOnly(request, response);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportVisitControl", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportVisitControl.jsp")
    public String viewOscarReportVisitControl(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return ontarioOnly(request, response);
    }

    /** Gate for Ontario-only administration reports (returns 404 outside billregion=ON). */
    public String ontarioOnly(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String result = view(request, response, false);
        if (SUCCESS.equals(result) && !CarlosProperties.getInstance().isOntarioBillingRegion()) {
            response.sendError(
                    HttpServletResponse.SC_NOT_FOUND,
                    "Report is only available under the Ontario billing profile");
            return NONE;
        }
        return result;
    }

    /** The template editor also serves delegated authors without report-run permissions. */
    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewAddEditTemplate",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp")
    public String templateEditor(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return view(request, response, true);
    }

    /** Supply the policy notice for authorized authors before rendering Template Library. */
    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewHomePage",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp")
    public String templateLibrary(HttpServletRequest request, HttpServletResponse response) throws Exception {
        String result = view(request, response, true);
        if (SUCCESS.equals(result) && ReportTemplateAuthoring.isAllowed(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request))) {
            request.setAttribute("refusedReportTemplates", new ReportManager().findRefusedTemplates());
        }
        return result;
    }

    private String view(HttpServletRequest request, HttpServletResponse response,
            boolean allowTemplateAuthor) throws Exception {
        return ReportPageAccess.granted(securityInfoManager, allowTemplateAuthor,
                request, response) ? SUCCESS : NONE;
    }
}
