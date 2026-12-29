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
 * Mutation gate for {@code provider/preference_action.jsp}. The JSP scriptlet
 * calls {@code ProviderPreferencesUIBean.updateOrCreateProviderPreferences},
 * so the gate enforces {@code _pref} {@code w} privilege and POST-only (GET
 * returns 405). Named {@code View*} for naming-pattern consistency with
 * sibling gates; see the action mapping for the real routing.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewPreferenceController extends BaseProviderViewGateController {

    public ViewPreferenceController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String getSecurityObject() {
        return "_pref";
    }

    @Override
    protected String getAccessRight() {
        return "w";
    }

    @Override
    protected boolean requirePost() {
        return true;
    }

    @RequestMapping(path = "/provider/ViewPreferenceAction", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/preference_action.jsp")
    public String viewPreferenceAction(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
