/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.gate;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * View gate for measurement-mapping administration pages.
 *
 * <p>Requires {@code _admin} or {@code _admin.measurements} read privilege and
 * accepts only {@code GET}/{@code HEAD} requests, matching the write-side
 * {@code EctAddMeasurementMapController} / {@code EctRemoveMeasurementMapController}
 * administrative boundary.</p>
 *
 * @since 2026-12-06
 */
@PageController
public final class ViewMeasurementMapController extends PageSupport {

    private final transient SecurityInfoManager securityInfoManager;

    public ViewMeasurementMapController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewAddMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/addMeasurementMap.jsp")
    public String viewAddMeasurementMap(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewAddMeasurementMap2",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/addMeasurementMap2.jsp")
    public String viewAddMeasurementMap2(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewNewMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/newMeasurementMap.jsp")
    public String viewNewMeasurementMap(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewRemapMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/remapMeasurementMap.jsp")
    public String viewRemapMeasurementMap(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewRemoveMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/removeMeasurementMap.jsp")
    public String viewRemoveMeasurementMap(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    @RequestMapping(path = "/encounter/oscarMeasurements/ViewViewMeasurementMap",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/encounter/oscarMeasurements/viewMeasurementMap.jsp")
    public String viewViewMeasurementMap(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }

    /**
     * Verifies measurement-mapping administrative read privilege and HTTP method
     * before forwarding to the configured JSP view.
     *
     * @return String {@link #SUCCESS} when authorized, or {@link #NONE} when rejecting an unsafe HTTP method
     * @throws Exception if writing an HTTP error response fails
     * @throws SecurityException if the caller lacks {@code _admin} or {@code _admin.measurements} read privilege
     */
    public String execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (loggedInInfo == null
                || (!securityInfoManager.hasPrivilege(loggedInInfo, "_admin", "r", null)
                        && !securityInfoManager.hasPrivilege(loggedInInfo, "_admin.measurements", "r", null))) {
            throw new SecurityException("missing required sec object (_admin.measurements)");
        }
        String method = request.getMethod();
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            response.setHeader("Allow", "GET, HEAD");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        return SUCCESS;
    }
}
