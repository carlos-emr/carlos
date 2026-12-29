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
import jakarta.servlet.http.HttpServletResponse;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for {@code rx/Preview2.jsp} (formerly reachable at
 * {@code /rx/Preview2.jsp}). Enforces {@code _rx} {@code r}
 * privilege before forwarding to the JSP at its {@code /WEB-INF/jsp/rx/}
 * location. Part of the oscarRx -> rx rebrand migration.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewPreview2Controller extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewPreview2Controller() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public ViewPreview2Controller(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/carlosrx/ViewPreview2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/carlosrx/Preview2.jsp")
    public String viewPreview2() throws Exception {
        return execute();
    }

    @RequestMapping(path = "/rx/ViewPreview2", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/rx/Preview2.jsp")
    public String rxViewPreview2() throws Exception {
        return execute();
    }

    /**
     * Admits the request to its view only with global {@code _rx} read and, when the request names a
     * patient ({@code demographicNo} / {@code demographic_no}), the same privilege for that patient plus access to
     * the patient's record ({@link RxRequestedPatientAccess#require}). A malformed or conflicting patient is refused.
     *
     * @return {@code success} to render the view
     * @throws SecurityException when the caller may not view the module or the named patient
     */
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_rx", "r", null)) {
            throw new SecurityException("missing required sec object (_rx)");
        }
        // The JSP renders the patient the request names; authorise that patient too (#3875).
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");

        String scriptId = request.getParameter("scriptId");
        if (scriptId != null) {
            RxSessionBean patient = RxRequestedPatientAccess.resolveForRead(
                    securityInfoManager, request, "_rx", "r");
            if (patient == null) {
                CurrentRequest.getResponse().sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            RxPreviewSnapshot snapshot;
            try {
                snapshot = RxPreviewSnapshot.load(patient.getDemographicNo(), scriptId);
            } catch (IllegalArgumentException e) {
                CurrentRequest.getResponse().sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (snapshot == null) {
                CurrentRequest.getResponse().sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            // Browser printing uses the open iframe. Re-read under the same patient access
            // checks immediately before a print or its associated encounter entry.
            String review = request.getHeader("X-Carlos-Rx-Print-Review");
            if (review != null) {
                HttpServletResponse response = CurrentRequest.getResponse();
                response.setHeader("Cache-Control", "no-store");
                boolean current = snapshot.matchesPrintReview(review, request.getHeader("X-Carlos-Rx-Signature"),
                        request.getHeader("X-Carlos-Rx-Comment-Hash"));
                response.setStatus(current ? HttpServletResponse.SC_NO_CONTENT : HttpServletResponse.SC_CONFLICT);
                return NONE;
            }
            request.setAttribute(RxPreviewSnapshot.REQUEST_ATTRIBUTE, snapshot);
        }
        return SUCCESS;
    }
}
