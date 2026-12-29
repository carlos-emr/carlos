/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada

 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.report.pageUtil;

import java.util.Enumeration;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.ReportProviderDao;
import io.github.carlos_emr.carlos.commn.model.ReportProvider;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts2 action for managing report provider lists.
 *
 * <p>Migrated from {@code oscarReport/dbManageProvider.jsp}. Accepts POST only and
 * requires {@code _admin} write or {@code _admin.reporting} write. Deletes all {@link ReportProvider} entries
 * for the given {@code action}, then recreates them from the submitted provider
 * parameters (format {@code providerNo|group}).
 *
 * @since 2026-04-05
 */
@PageController
public class DbManageProviderController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final HttpServletRequest request = CurrentRequest.getRequest();
    private final HttpServletResponse response = CurrentRequest.getResponse();

    private final SecurityInfoManager securityInfoManager;
    private final ReportProviderDao reportProviderDao;

    public DbManageProviderController(SecurityInfoManager securityInfoManager, ReportProviderDao reportProviderDao) {
        this.securityInfoManager = securityInfoManager;
        this.reportProviderDao = reportProviderDao;
    }

    /**
     * Replaces all report provider entries for the given action.
     *
     * <p>Deletes existing entries for {@code action}, then iterates over all request
     * parameters whose name contains {@code "provider"} to rebuild the list. Each
     * parameter value must be in {@code providerNo|group} format.
     *
     * @return {@link #SUCCESS} to forward to the view JSP, or {@link #NONE} if the
     *         method is not POST
     * @throws Exception if an unexpected error occurs during persistence
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/oscarReport/DbManageProvider", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarReport/dbManageProvider.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED, "POST required");
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Changing which providers a report lists is reporting configuration: _admin.reporting write,
        // or full _admin write. Under the unified evaluator a role-level "o" on _admin.reporting
        // (the doctor role's default) wins at equal priority, so an administrator who is also a
        // doctor was refused here unless _admin was accepted too, as every other reporting gate does.
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "w", null)
                && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.reporting", "w", null)) {
            throw new SecurityException("missing required sec object (_admin.reporting)");
        }

        String action = request.getParameter("action");

        if (action == null || action.trim().isEmpty()) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Missing required 'action' parameter");
            return NONE;
        }

        try {
            // Remove all existing providers for this action
            List<ReportProvider> existing = reportProviderDao.findByAction(action);
            for (ReportProvider rp : existing) {
                reportProviderDao.remove(rp.getId());
            }

            // Recreate from submitted provider parameters (name must contain "provider")
            Enumeration<String> paramNames = request.getParameterNames();
            while (paramNames.hasMoreElements()) {
                String paramName = paramNames.nextElement();
                if (!paramName.contains("provider")) {
                    continue;
                }

                String paramValue = request.getParameter(paramName);
                if (paramValue == null) {
                    continue;
                }
                int sepIdx = paramValue.indexOf("|");
                if (sepIdx < 0) {
                    continue;
                }

                String providerNo = paramValue.substring(0, sepIdx);
                String myGroup = paramValue.substring(sepIdx + 1);

                ReportProvider rp = new ReportProvider();
                rp.setAction(action);
                rp.setProviderNo(providerNo);
                rp.setStatus("A");
                rp.setTeam(myGroup);
                reportProviderDao.persist(rp);
            }
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to replace report providers for action={} — data may be inconsistent", action, e);
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Failed to update report providers");
            return NONE;
        }

        request.setAttribute("action", action);
        return SUCCESS;
    }
}
