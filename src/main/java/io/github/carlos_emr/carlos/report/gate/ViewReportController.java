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
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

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

    private final SecurityInfoManager securityInfoManager =
            SpringUtils.getBean(SecurityInfoManager.class);

    @RequestMapping(path = "/oscarReport/ViewManageDemographicQueryFavourites",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ManageDemographicQueryFavourites.jsp")
    public String viewManageDemographicQueryFavourites() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewReportDemographicReport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/ReportDemographicReport.jsp")
    public String viewReportDemographicReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewEditCodeDesc", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/editCodeDesc.jsp")
    public String viewEditCodeDesc() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewManageProvider", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/manageProvider.jsp")
    public String viewManageProvider() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/CDMReport.jsp")
    public String viewCDMReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializeFrequencyOfRelevantTestsCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializeFrequencyOfRelevantTestsCDMReport.jsp")
    public String viewInitializeFrequencyOfRelevantTestsCDMReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializePatientsInAbnormalRangeCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsInAbnormalRangeCDMReport.jsp")
    public String viewInitializePatientsInAbnormalRangeCDMReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewInitializePatientsMetGuidelineCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/InitializePatientsMetGuidelineCDMReport.jsp")
    public String viewInitializePatientsMetGuidelineCDMReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/oscarMeasurements/ViewSelectCDMReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarMeasurements/SelectCDMReport.jsp")
    public String viewSelectCDMReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportAgeSex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportAgeSex.jsp")
    public String viewOscarReportAgeSex() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportCalendarPopup",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCalendarPopup.jsp")
    public String viewOscarReportCalendarPopup() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportDxReg", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportDxReg.jsp")
    public String viewOscarReportDxReg() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewPatientlist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/patientlist.jsp")
    public String viewPatientlist() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewProviderServiceReportExport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_export.jsp")
    public String viewProviderServiceReportExport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/ViewProviderServiceReportForm",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/provider_service_report_form.jsp")
    public String viewProviderServiceReportForm() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewClearSession",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/clearSession.jsp")
    public String viewClearSession() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewListTemplates",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/listTemplates.jsp")
    public String viewListTemplates() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewReportConfiguration",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp")
    public String viewReportConfiguration() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewResultReport",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/resultReport.jsp")
    public String viewResultReport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewTemplateGroups",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/templateGroups.jsp")
    public String viewTemplateGroups() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewViewTemplate",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/viewTemplate.jsp")
    public String viewViewTemplate() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewClinicalExport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/ClinicalExport.jsp")
    public String viewClinicalExport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewGenerateLetters", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/GenerateLetters.jsp")
    public String viewGenerateLetters() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportExport", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportExport.jsp")
    public String viewReportExport() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportFilter", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportFilter.jsp")
    public String viewReportFilter() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportResult", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportResult.jsp")
    public String viewReportResult() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportedblist", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportedblist.jsp")
    public String viewReportedblist() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportindex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportindex.jsp")
    public String viewReportindex() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/report/ViewReportonbilledphcp", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/report/reportonbilledphcp.jsp")
    public String viewReportonbilledphcp() throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        return view(false);
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportCatchment", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportCatchment.jsp")
    public String viewOscarReportCatchment() throws Exception {
        return ontarioOnly();
    }

    @RequestMapping(path = "/oscarReport/ViewOscarReportVisitControl", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/oscarReportVisitControl.jsp")
    public String viewOscarReportVisitControl() throws Exception {
        return ontarioOnly();
    }

    /** Gate for Ontario-only administration reports (returns 404 outside billregion=ON). */
    public String ontarioOnly() throws Exception {
        String result = view(false);
        if (SUCCESS.equals(result) && !CarlosProperties.getInstance().isOntarioBillingRegion()) {
            CurrentRequest.getResponse().sendError(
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
    public String templateEditor() throws Exception {
        return view(true);
    }

    /** Supply the policy notice for authorized authors before rendering Template Library. */
    @RequestMapping(path = "/oscarReport/reportByTemplate/ViewHomePage",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp")
    public String templateLibrary() throws Exception {
        String result = view(true);
        HttpServletRequest request = CurrentRequest.getRequest();
        if (SUCCESS.equals(result) && ReportTemplateAuthoring.isAllowed(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request))) {
            request.setAttribute("refusedReportTemplates", new ReportManager().findRefusedTemplates());
        }
        return result;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String view(boolean allowTemplateAuthor) throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        String method = request.getMethod();
        if (!"GET".equalsIgnoreCase(method)
                && !"HEAD".equalsIgnoreCase(method)
                && !"POST".equalsIgnoreCase(method)) {
            response.setHeader("Allow", "GET, HEAD, POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED,
                    "GET, HEAD, or POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null || !(securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)
                || (allowTemplateAuthor && ReportTemplateAuthoring.isAllowed(securityInfoManager, loggedInInfo)))) {
            throw new SecurityException("missing required sec object (_report r)");
        }
        return SUCCESS;
    }
}
