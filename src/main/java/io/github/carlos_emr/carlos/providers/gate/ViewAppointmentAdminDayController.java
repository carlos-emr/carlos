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
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * View gate for {@code provider/appointmentprovideradminday.jsp}. Enforces
 * {@code _appointment} {@code r} privilege before Struts renders the JSP.
 *
 * <p>The day-view JSP contains its own legacy session assumptions, but those are not a substitute
 * for the Struts gate. Keep direct requests routed through this action so unauthenticated or
 * underprivileged users are handled before JSP execution begins.</p>
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAppointmentAdminDayController extends BaseProviderViewGateController {

    ViewAppointmentAdminDayController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String getSecurityObject() {
        return ProviderAppointmentReadGate.SECURITY_OBJECT;
    }

    @Override
    protected String getAccessRight() {
        return ProviderAppointmentReadGate.ACCESS_RIGHT;
    }

    @RequestMapping(path = "/provider/ViewAppointmentAdminDay", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/appointmentprovideradminday.jsp")
    public String viewAppointmentAdminDay(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
