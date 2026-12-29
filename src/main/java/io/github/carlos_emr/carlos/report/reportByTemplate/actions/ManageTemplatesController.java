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

//Action that takes place when adding or editing template XML
/*
 * GenerateReport.java
 *
 * Created on March 02/2007, 10:47 PM
 *
 */

package io.github.carlos_emr.carlos.report.reportByTemplate.actions;

import java.io.IOException;
import java.util.Locale;
import java.util.Set;
import java.util.function.Supplier;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportManager;
import io.github.carlos_emr.carlos.report.reportByTemplate.ReportTemplateAuthoring;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Saves, edits and deletes Report by Template definitions from the template editor's
 * textarea ({@code xmltext}) and the configuration page's Delete button.
 *
 * <p>Every operation that changes a template ({@code action=add|edit|delete}) is POST-only and
 * requires {@code _admin} or {@code _admin.reporting} write; reading the editor needs {@code _report} read. The SQL a
 * template carries is checked by {@link ReportManager} before it is stored (see
 * {@code ReportTemplateSqlValidator}), which is the control the packaged WAF exclusion for
 * {@code ARGS:xmltext} on this route depends on.</p>
 *
 * @since 2007-03-02
 */
@PageController
public class ManageTemplatesController extends PageSupport {
    private static final Set<String> MUTATING_ACTIONS = Set.of("add", "edit", "delete");

    private final SecurityInfoManager securityInfoManager;
    private final Supplier<ReportManager> reportManagerFactory;

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();

    public ManageTemplatesController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), ReportManager::new);
    }

    ManageTemplatesController(SecurityInfoManager securityInfoManager, Supplier<ReportManager> reportManagerFactory) {
        this.securityInfoManager = securityInfoManager;
        this.reportManagerFactory = reportManagerFactory;
    }

    /**
     * Applies one template operation and returns to the editor or the configuration page.
     *
     * @return {@code "done"}, {@code "deleted"}, {@link #SUCCESS}, or {@link #NONE} after a 405
     * @throws IOException if the 405 response cannot be written
     * @throws SecurityException if the user lacks {@code _report} read or the administrator privilege for a mutation
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/oscarReport/reportByTemplate/addEditTemplatesAction",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "done", view = "/WEB-INF/jsp/oscarReport/reportByTemplate/reportConfiguration.jsp")
    @Outcome(view = "/WEB-INF/jsp/oscarReport/reportByTemplate/addEditTemplate.jsp")
    @Outcome(name = "deleted", view = "/WEB-INF/jsp/oscarReport/reportByTemplate/homePage.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String action = request.getParameter("action");
        boolean mutation = action != null && MUTATING_ACTIONS.contains(action);
        if (mutation && "POST".equals(request.getMethod())) {
            ReportTemplateAuthoring.require(securityInfoManager, loggedInInfo);
        } else {
            if (!securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)
                    && !ReportTemplateAuthoring.isAllowed(securityInfoManager, loggedInInfo)) {
                throw new SecurityException("missing required sec object (_report)");
            }
            if (mutation) {
                response.setHeader("Allow", "POST");
                response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
                return NONE;
            }
        }

        String templateId = request.getParameter("templateid");
        String xmltext = request.getParameter("xmltext");
        String uuid = request.getParameter("uuid");
        String message = "Error: Improper request - Action param missing";
        if ("delete".equals(action)) {
            ReportManager manager = reportManagerFactory.get();
            message = manager.deleteTemplate(templateId, loggedInInfo);
            if (message.isEmpty()) {
                if (securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)) {
                    request.setAttribute("refusedReportTemplates", manager.findRefusedTemplates());
                    return "deleted";
                }
                request.setAttribute("message", "Deleted Successfully");
                return SUCCESS;
            }
        } else if ("add".equals(action)) {
            message = reportManagerFactory.get().addTemplate(uuid, xmltext, loggedInInfo);
        } else if ("edit".equals(action)) {
            message = reportManagerFactory.get().updateTemplate(uuid, templateId, xmltext, loggedInInfo);
        }
        String outcome = message.toLowerCase(Locale.ROOT);
        boolean failed = outcome.startsWith("error") || outcome.startsWith("exception");
        request.setAttribute("message", message);
        request.setAttribute("action", action);
        request.setAttribute("templateid", request.getParameter("templateid"));
        request.setAttribute("opentext", request.getParameter("opentext"));
        if (failed && xmltext != null) {
            // A refused save re-shows what the author typed instead of the stored copy, so the
            // message can be acted on without retyping the template.
            request.setAttribute("submittedXml", xmltext);
        }

        if (request.getParameter("done") != null
                && "done".equalsIgnoreCase(request.getParameter("done"))
                && !failed
                && securityInfoManager.hasPrivilege(loggedInInfo, "_report", SecurityInfoManager.READ, null)) {
            return "done";
        }

        return SUCCESS;
    }

}
