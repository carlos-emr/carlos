/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.lab.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.lab.ca.all.web.ManualLabSubmissionReceipt;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code oscarMDS/CreateLab.jsp}. Enforces {@code _lab}
 * {@code w} privilege before forwarding to the JSP. Separates the GET
 * (display form) path from the POST (submit form) path handled by
 * {@code SubmitLabByFormController} at {@code oscarMDS/SubmitLab}.
 *
 * @since 2026-05-01
 */
@PageController
public final class ViewCreateLabController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;

    public ViewCreateLabController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }
    
    /**
     * Enforces the create-lab view gate and forwards to the configured success result.
     *
     * `@return` {`@link` `#SUCCESS`} when the caller has required lab write privilege
     * `@throws` Exception when action processing fails
     */
    @RequestMapping(path = "/oscarMDS/ViewCreateLab", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/oscarMDS/CreateLab.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null) {
            throw new SecurityException("missing LoggedInInfo");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        // HEAD probes and unrelated POSTs must not swallow a redirected GET's notice.
        if ("GET".equals(request.getMethod())) {
            ManualLabSubmissionReceipt.Outcome outcome = ManualLabSubmissionReceipt.consume(
                    request.getSession(false), request.getParameter("submission"));
            if (outcome == ManualLabSubmissionReceipt.Outcome.STORED) {
                addActionMessage(getText("oscarMDS.createLab.submitSuccess"));
            } else if (outcome == ManualLabSubmissionReceipt.Outcome.ALREADY_RECORDED) {
                addActionError(getText("oscarMDS.createLab.submitDuplicate"));
            } else if (outcome == ManualLabSubmissionReceipt.Outcome.UNKNOWN) {
                addActionError(getText("oscarMDS.createLab.submitUnknown"));
            }
        }
        return SUCCESS;
    }
}
