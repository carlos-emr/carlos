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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.demographic.PatientReadAccess;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code tickler/ticklerAdd.jsp} (the Add Tickler form page).
 * Enforces {@code _tickler w} privilege before forwarding to the JSP at its
 * {@code /WEB-INF/jsp/tickler/} location. Distinct from {@code AddTicklerController}
 * which is the mutating submit handler; this action only renders the form.
 *
 * <p>The {@code w} privilege here deliberately matches the mutating handler:
 * there's no value in letting a read-only user render a form they can't submit.
 * The form rendered by {@code ticklerAdd.jsp} still POSTs to
 * {@code /tickler/AddTickler} (the existing mutating handler) — that endpoint
 * remains in place and is unchanged. This gate exists solely to serve GET
 * requests that open the add-tickler popup/form. See PR #1670.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAddTicklerController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewAddTicklerController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewAddTicklerController(SecurityInfoManager securityInfoManager) {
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
    @RequestMapping(path = "/tickler/ViewAddTickler", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/tickler/ticklerAdd.jsp")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_tickler", "w", null)) {
            throw new SecurityException("missing required sec object (_tickler)");
        }

        final int patient;
        try {
            patient = PatientReadAccess.requestedPatient(request, false);
        } catch (IllegalArgumentException invalid) {
            CurrentRequest.getResponse().setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (patient > 0) {
            PatientReadAccess.requirePatient(securityInfoManager, loggedInInfo, patient, "_tickler", SecurityInfoManager.WRITE);
            request.setAttribute(PatientReadAccess.AUTHORIZED_PATIENT_ATTRIBUTE, Integer.toString(patient));
        }
        return SUCCESS;
    }
}
