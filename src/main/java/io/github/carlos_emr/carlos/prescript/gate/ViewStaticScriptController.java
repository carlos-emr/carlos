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
package io.github.carlos_emr.carlos.prescript.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code StaticScript2.jsp} (formerly reachable at
 * {@code /oscarRx/StaticScript2.jsp}). Renders a read-only static prescription
 * view identified by {@code regionalIdentifier}/{@code cn} query parameters.
 * Enforces {@code _rx} read privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/rx/} location. The page lists, and offers to re-prescribe, the saved drugs
 * of the patient named by {@code demographicNo}, so that patient is also authorised here
 * (patient-level {@code _rx} read and chart access) before the JSP opens Rx for them.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewStaticScriptController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewStaticScriptController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewStaticScriptController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/ViewStaticScript2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/StaticScript2.jsp")
    public String viewStaticScript2() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/ViewStaticScript2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/StaticScript2.jsp")
    public String rxViewStaticScript2() throws Exception {
        return execute();
    }

    /**
     * Admits the static-script page with global {@code _rx} read and the patient the request names
     * ({@link RxRequestedPatientAccess#require}); the page itself refuses a request that names no patient.
     *
     * @return {@code success} to render StaticScript2.jsp
     * @throws SecurityException when the caller may not view the named patient
     */
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }

        // The JSP activates and renders the requested patient's Rx. Global _rx read alone must not
        // let a caller pick any patient by URL: authorise the named patient first. A request that
        // names no valid patient is left to the JSP, which refuses it without rendering anything.
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");

        return SUCCESS;
    }
}
