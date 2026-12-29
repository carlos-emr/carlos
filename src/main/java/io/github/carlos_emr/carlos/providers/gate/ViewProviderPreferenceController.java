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
 * View gate for {@code provider/providerpreference.jsp}. Enforces
 * {@code _pref} {@code r} privilege before forwarding to the JSP — matches
 * the upstream {@code mainMenu.jsp} {@code <security:oscarSec objectName="_pref" rights="r">}
 * taglib that wraps the entry link.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderPreferenceController extends BaseProviderViewGateController {

    public ViewProviderPreferenceController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String getSecurityObject() {
        return "_pref";
    }

    @Override
    protected String getAccessRight() {
        return "r";
    }

    @RequestMapping(path = "/provider/ViewProviderPreference", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providerpreference.jsp")
    public String viewProviderPreference(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
