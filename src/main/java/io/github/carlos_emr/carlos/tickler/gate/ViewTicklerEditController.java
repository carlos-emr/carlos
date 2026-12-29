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
package io.github.carlos_emr.carlos.tickler.gate;

import jakarta.servlet.http.HttpServletRequest;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code tickler/ticklerEdit.jsp}. Enforces {@code _tickler}
 * {@code w} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/tickler/} location. Part of the tickler-module JSP-gating migration (PR #1670).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewTicklerEditController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewTicklerEditController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewTicklerEditController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Executes the privilege check and forwards to the gated JSP.
     *
     * @return {@code SUCCESS} when the caller holds {@code _tickler w};
     *         the package-level {@code global-exception-mappings} in
     *         {@code struts-scheduling.xml} routes the {@link SecurityException}
     *         thrown on denial to {@code /securityError}.
     * @throws SecurityException when the caller lacks {@code _tickler w}
     * @throws Exception if the underlying {@code ActionSupport.execute} contract
     *         declares one (not thrown by this implementation)
     * @since 2026-04-13
     */
    @RequestMapping(path = "/tickler/ViewTicklerEdit", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/tickler/ticklerEdit.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        String id = PatientRecordAccess.canonicalizePositiveDemographicNo(request.getParameter("tickler_no"));
        if (id == null) throw new SecurityException("Invalid tickler");
        var tickler = SpringUtils.getBean(io.github.carlos_emr.carlos.managers.TicklerManager.class)
                .getTickler(loggedInInfo, Integer.valueOf(id));
        if (tickler == null || tickler.getDemographicNo() == null || tickler.getDemographicNo() <= 0) {
            throw new SecurityException("Tickler is not available");
        }
        PatientRecordAccess.require(securityInfoManager, loggedInInfo, tickler.getDemographicNo().toString(), "_tickler", "w");
        request.setAttribute("authorizedTickler", tickler);
        return SUCCESS;
    }
}
