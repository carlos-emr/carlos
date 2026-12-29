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
 * Mutation gate for {@code provider/providersavedemographicaccessory.jsp}. The
 * JSP scriptlet performs {@code demographicAccessoryDao.persist/merge}.
 * Enforces POST-only (GET returns 405) and {@code _demographic} {@code w}
 * privilege.
 *
 * @since 2026-04-13
 */
@PageController
public final class SaveDemographicAccessoryController extends BaseProviderViewGateController {

    public SaveDemographicAccessoryController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String getSecurityObject() {
        return "_demographic";
    }

    @Override
    protected String getAccessRight() {
        return "w";
    }

    @Override
    protected String checkRequest(jakarta.servlet.http.HttpServletRequest request, jakarta.servlet.http.HttpServletResponse response,
                                  io.github.carlos_emr.carlos.utility.LoggedInInfo actor) {
        io.github.carlos_emr.carlos.utility.PatientRecordAccess.require(
                securityInfoManager(), actor, request.getParameter("demographic_no"), "_demographic", "w");
        return null;
    }

    @Override
    protected boolean requirePost() {
        return true;
    }

    @RequestMapping(path = "/provider/SaveDemographicAccessory", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providersavedemographicaccessory.jsp")
    public String saveDemographicAccessory(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
