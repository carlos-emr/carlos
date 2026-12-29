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

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService;
import io.github.carlos_emr.carlos.lab.service.PathnetPatientLinkService.Selection;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Conditional-POST gate for {@code lab/CA/BC/index}. An explicit POST links the selected patient through a transactional service. Enforces
 * {@code _lab} w privilege always, plus POST-only when the mutation
 * trigger is supplied (CSRF hardening). GET without trigger params is
 * allowed so the initial form renders via popup/navigation.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewLabBcIndexController extends PageSupport {

    private final SecurityInfoManager securityInfoManager;
    private final PathnetPatientLinkService pathnetPatientLinkService;

    public ViewLabBcIndexController(SecurityInfoManager securityInfoManager,
            PathnetPatientLinkService pathnetPatientLinkService) {
        this.securityInfoManager = securityInfoManager;
        this.pathnetPatientLinkService = pathnetPatientLinkService;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @RequestMapping(path = "/lab/CA/BC/ViewIndex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/lab/CA/BC/index.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute() throws Exception {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_lab", "w", null)) {
            throw new SecurityException("missing required sec object (_lab)");
        }

        boolean hasMutationTrigger = hasMutationTrigger(request);
        if (hasMutationTrigger && !"POST".equalsIgnoreCase(request.getMethod())) {
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        if (hasMutationTrigger) {
            try {
                linkSelectedPatients(request, loggedInInfo);
            } catch (io.github.carlos_emr.carlos.lab.service.LabAssignmentReviewService.Changed conflict) {
                response.sendError(HttpServletResponse.SC_CONFLICT, conflict.getMessage());
                return NONE;
            } catch (IllegalArgumentException _) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a valid lab and patient");
                return NONE;
            }
        }
        return SUCCESS;
    }

    /** Recognizes both explicit picker submissions and checkbox confirmations. */
    private static boolean hasMutationTrigger(HttpServletRequest request) {
        return request.getParameter("submit") != null
                || request.getParameter("action") != null
                || request.getParameter("method") != null
                || request.getParameter("linkChoice") != null
                || request.getParameter("buttonAction") != null
                || request.getParameterValues("chk") != null
                || (request.getParameter("demo_id") != null && request.getParameter("pid") != null);
    }

    private void linkSelectedPatients(HttpServletRequest request, LoggedInInfo actor) {
        var selections = new java.util.ArrayList<Selection>();
        String pid = request.getParameter("pid");
        String demographic = request.getParameter("demo_id");
        if (pid != null && !pid.isBlank() && demographic != null && !demographic.isBlank()) {
            selections.add(new Selection(
                    parseIdentifier(pid), parseIdentifier(demographic), request.getParameter("revision_" + pid)));
        }
        String[] checked = request.getParameterValues("chk");
        if (checked != null) {
            for (String id : checked) selections.add(new Selection(
                    parseIdentifier(id), null, request.getParameter("revision_" + id)));
        }
        pathnetPatientLinkService.linkAll(selections, actor);
    }

    private static int parseIdentifier(String value) {
        int id = Integer.parseInt(value);
        if (id <= 0) throw new IllegalArgumentException("Identifier must be positive");
        return id;
    }
}
