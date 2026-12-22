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

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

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
public final class ViewReport2Action extends ActionSupport {

    private final SecurityInfoManager securityInfoManager =
            SpringUtils.getBean(SecurityInfoManager.class);

    @Override
    public String execute() throws Exception {
        return view(false);
    }

    /** Gate for Ontario-only administration reports (returns 404 outside billregion=ON). */
    public String ontarioOnly() throws Exception {
        String result = view(false);
        if (SUCCESS.equals(result) && !CarlosProperties.getInstance().isOntarioBillingRegion()) {
            ServletActionContext.getResponse().sendError(
                    HttpServletResponse.SC_NOT_FOUND,
                    "Report is only available under the Ontario billing profile");
            return NONE;
        }
        return result;
    }

    /** The template editor also serves delegated authors without report-run permissions. */
    public String templateEditor() throws Exception {
        return view(true);
    }

    /** Supply the policy notice for authorized authors before rendering Template Library. */
    public String templateLibrary() throws Exception {
        String result = view(true);
        HttpServletRequest request = ServletActionContext.getRequest();
        if (SUCCESS.equals(result) && ReportTemplateAuthoring.isAllowed(
                securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request))) {
            request.setAttribute("refusedReportTemplates", new ReportManager().findRefusedTemplates());
        }
        return result;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String view(boolean allowTemplateAuthor) throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();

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
