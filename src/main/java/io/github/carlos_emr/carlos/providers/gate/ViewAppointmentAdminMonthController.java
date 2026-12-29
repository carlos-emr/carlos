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
 * View gate for {@code provider/appointmentprovideradminmonth.jsp}. Enforces
 * {@code _appointment} {@code r} privilege before forwarding to the JSP.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAppointmentAdminMonthController extends BaseProviderViewGateController {

    public ViewAppointmentAdminMonthController(SecurityInfoManager securityInfoManager) {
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

    @RequestMapping(path = "/provider/ViewAppointmentAdminMonth", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/appointmentprovideradminmonth.jsp")
    public String viewAppointmentAdminMonth(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
