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
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxPreviewSnapshot;
import io.github.carlos_emr.carlos.prescript.pageUtil.RxSessionBean;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * View gate for {@code rx/Preview2.jsp} (formerly reachable at
 * {@code /rx/Preview2.jsp}). Enforces {@code _rx} {@code r}
 * privilege before forwarding to the JSP at its {@code /WEB-INF/jsp/rx/}
 * location. Part of the oscarRx -> rx rebrand migration.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege("_rx")
public final class ViewPreview2Controller extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewPreview2Controller(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @GetOrPostMapping("/carlosrx/ViewPreview2")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/Preview2.jsp")
    public String viewPreview2(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @GetOrPostMapping("/rx/ViewPreview2")
    @Outcome(view = "/WEB-INF/jsp/rx/Preview2.jsp")
    public String rxViewPreview2(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    /**
     * Admits the request to its view only with global {@code _rx} read and, when the request names a
     * patient ({@code demographicNo} / {@code demographic_no}), the same privilege for that patient plus access to
     * the patient's record ({@link RxRequestedPatientAccess#require}). A malformed or conflicting patient is refused.
     *
     * @return {@code success} to render the view
     * @throws SecurityException when the caller may not view the module or the named patient
     */
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        // The JSP renders the patient the request names; authorise that patient too (#3875).
        RxRequestedPatientAccess.require(securityInfoManager, loggedInInfo, request, "_rx", "r");

        String scriptId = request.getParameter("scriptId");
        if (scriptId != null) {
            RxSessionBean patient = RxRequestedPatientAccess.resolveForRead(
                    securityInfoManager, request, "_rx", "r");
            if (patient == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            RxPreviewSnapshot snapshot;
            try {
                snapshot = RxPreviewSnapshot.load(patient.getDemographicNo(), scriptId);
            } catch (IllegalArgumentException e) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
            if (snapshot == null) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND);
                return NONE;
            }
            // Browser printing uses the open iframe. Re-read under the same patient access
            // checks immediately before a print or its associated encounter entry.
            String review = request.getHeader("X-Carlos-Rx-Print-Review");
            if (review != null) {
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
