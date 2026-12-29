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
package io.github.carlos_emr.carlos.billings.ca.on.web;

import java.util.ArrayList;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.BillingReportCenterViewModel;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code billing/CA/ON/billingReportCenter.jsp}. Enforces {@code _report}
 * {@code r} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/} location.
 *
 * <p>Admin / doctor roles are redirected to the new-report dashboard to
 * preserve the legacy {@code request.getRequestDispatcher("...").include}
 * behaviour the JSP body used to perform inline.</p>
 *
 * <p>Resolves the provider-list select rows + the three echoed parameters
 * ({@code xml_vdate}, {@code xml_appointment_date}, {@code providerview})
 * into a {@link BillingReportCenterViewModel} so the JSP body renders pure
 * EL/JSTL with no inline DAO lookups or parameter scriptlets.</p>
 *
 * @since 2026-04-13
 */
@PageController
public class ViewBillingReportCenterController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final ReportProviderDao reportProviderDao;

    public ViewBillingReportCenterController(SecurityInfoManager securityInfoManager,
                                          ReportProviderDao reportProviderDao) {
        this.securityInfoManager = securityInfoManager;
        this.reportProviderDao = reportProviderDao;
    }
    @RequestMapping(path = "/billing/CA/ON/ViewBillingReportCenter", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/billing/CA/ON/billingReportCenter.jsp")
    @Outcome(name = "newReport", forward = "/billing/CA/ON/ViewBillingONNewReport")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing session");
        }

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", "r", null)) {
            throw new SecurityException("missing required sec object (_report)");
        }

        // Mirror the legacy admin/doctor early-redirect to the new-report
        // dashboard. The original JSP did this via
        // request.getRequestDispatcher("...").include before any other body
        // rendering; we replace it with a struts result so the redirect
        // happens before forwarding to the JSP at all.
        if (OscarRoleObjectPrivilege.hasExactActiveRole(securityInfoManager, loggedInInfo, "admin", "doctor")) {
            return "newReport";
        }

        // Provider rows from the legacy "billingreport" report scope.
        List<BillingReportCenterViewModel.ProviderRow> rows = new ArrayList<>();
        List<io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow> joined =
                reportProviderDao.search_reportprovider("billingreport");
        if (joined != null) {
            for (io.github.carlos_emr.carlos.commn.dao.projection.ReporterRow row : joined) {
                rows.add(new BillingReportCenterViewModel.ProviderRow(
                        row.providerNo(), row.firstName(), row.lastName()));
            }
        }

        BillingReportCenterViewModel model = BillingReportCenterViewModel.builder()
                .providerRows(rows)
                .selectedProviderView(request.getParameter("providerview"))
                .xmlVdate(request.getParameter("xml_vdate"))
                .xmlAppointmentDate(request.getParameter("xml_appointment_date"))
                .build();

        request.setAttribute("reportCenterModel", model);

        return SUCCESS;
    }
}
