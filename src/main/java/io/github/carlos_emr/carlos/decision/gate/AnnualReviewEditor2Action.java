/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute and/or modify it under GPL version 2 or later.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision.gate;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.decision.AnnualReviewConfig;
import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** The editor and its separate save action share the same administrator check. */
public class AnnualReviewEditor2Action extends ActionSupport {
    private final transient SecurityInfoManager security;

    /** Creates an editor using the application privilege service. */
    public AnnualReviewEditor2Action(SecurityInfoManager security) {
        this.security = security;
    }

    /** Authorizes the editor before rendering either shared document. */

    @Override
    public String execute() throws IOException {
        requireAdministrator(ServletActionContext.getRequest());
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

    protected final String save(AnnualReviewConfig config) throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        if (!"POST".equals(request.getMethod())) {
            HttpServletResponse response = ServletActionContext.getResponse();
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo login = requireAdministrator(request);
        String xml = request.getParameter("checklist");
        try {
            if (!config.saveIfCurrent(request.getServletContext(), request.getParameter("revision"), xml)) {
                ServletActionContext.getResponse().setStatus(HttpServletResponse.SC_CONFLICT);
                request.setAttribute("annualReviewError", "Configuration changed. Reopen the editor before saving.");
                request.setAttribute("annualReviewXml", xml == null ? "" : xml);
                return INPUT;
            }
        } catch (InvalidConfigurationException | IOException e) {
            request.setAttribute("annualReviewError", "Unable to save the configuration. Check the XML and storage settings.");
            request.setAttribute("annualReviewXml", xml == null ? "" : xml);
            return INPUT;
        }
        LogAction.addLogSynchronous(login.getLoggedInProviderNo(), LogConst.UPDATE,
                LogConst.CON_ANNUAL_REVIEW_CONFIG, config.name(), login.getIp());
        return SUCCESS;
    }
}
