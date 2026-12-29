/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute and/or modify it under GPL version 3 or later.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision.gate;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.decision.AnnualReviewConfig;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/** The editor and its separate save action share the same administrator check. */
@PageController
public class AnnualReviewEditorController extends PageSupport {
    private final transient SecurityInfoManager security;

    /** Creates an editor using the application privilege service. */
    public AnnualReviewEditorController(SecurityInfoManager security) {
        this.security = security;
    }

    @RequestMapping(path = "/decision/annualreview/checklistedit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/annualreview/checklistedit.jsp")
    public String checklistedit(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }

    @RequestMapping(path = "/decision/annualreview/riskedit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/decision/annualreview/riskedit.jsp")
    public String riskedit(HttpServletRequest request, HttpServletResponse response) throws IOException {
        return execute(request, response);
    }

    /** Authorizes the editor before rendering either shared document. */
    public String execute(HttpServletRequest request, HttpServletResponse response) throws IOException {
        requireAdministrator(request);
        return SUCCESS;
    }

    private LoggedInInfo requireAdministrator(HttpServletRequest request) {
        LoggedInInfo login = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (login == null || !security.hasPrivilege(login, "_form", "r", null)
                || !security.hasPrivilege(login, "_form", "w", null)) {
            throw new SecurityException("missing required sec object (_form)");
        }
        if (!security.hasPrivilege(login, "_admin", "w", null)
                && !security.hasPrivilege(login, "_admin.misc", "w", null)) {
            throw new SecurityException("missing required sec object (_admin)");
        }
        return login;
    }

    protected final String save(HttpServletRequest request, HttpServletResponse response,
            AnnualReviewConfig config) throws IOException {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo login = requireAdministrator(request);
        String xml = request.getParameter("checklist");
        try {
            if (!config.saveIfCurrent(request.getServletContext(), request.getParameter("revision"), xml)) {
                response.setStatus(HttpServletResponse.SC_CONFLICT);
                request.setAttribute("annualReviewError", "Configuration changed. Reopen the editor before saving.");
                request.setAttribute("annualReviewXml", xml == null ? "" : xml);
                return INPUT;
            }
        } catch (InvalidConfigurationException | IOException _) {
            request.setAttribute("annualReviewError", "Unable to save the configuration. Check the XML and storage settings.");
            request.setAttribute("annualReviewXml", xml == null ? "" : xml);
            return INPUT;
        }
        LogAction.addLogSynchronous(login.getLoggedInProviderNo(), LogConst.UPDATE,
                LogConst.CON_ANNUAL_REVIEW_CONFIG, config.name(), login.getIp());
        return SUCCESS;
    }
}
