/*
 * Copyright (c) 2026 CARLOS EMR Project. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;

/**
 * View gate for measurement-mapping administration pages.
 *
 * <p>Requires {@code _admin} or {@code _admin.measurements} read privilege and
 * accepts only {@code GET}/{@code HEAD} requests, matching the write-side
 * {@code EctAddMeasurementMap2Action} / {@code EctRemoveMeasurementMap2Action}
 * administrative boundary.</p>
 *
 * @since 2026-12-06
 */
public final class ViewMeasurementMap2Action extends ActionSupport {

    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public ViewMeasurementMap2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with an explicit {@link SecurityInfoManager} for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected security manager
     */
    public ViewMeasurementMap2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Verifies measurement-mapping administrative read privilege and HTTP method
     * before forwarding to the configured JSP view.
     *
     * @return String {@link #SUCCESS} when authorized, or {@link #NONE} when rejecting an unsafe HTTP method
     * @throws Exception if writing an HTTP error response fails
     * @throws SecurityException if the caller lacks {@code _admin} or {@code _admin.measurements} read privilege
     */
    @Override
    public String execute() throws Exception {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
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
