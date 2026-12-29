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
 * Mutation gate for {@code provider/providerPreferenceQuickLinksAction.jsp}.
 * The JSP scriptlet calls {@code ProviderPreferencesUIBean.addQuickLink} /
 * {@code removeQuickLink}, so the gate enforces {@code _pref} {@code w}
 * privilege and POST-only (GET returns 405).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewProviderPreferenceQuickLinksController extends BaseProviderViewGateController {

    public ViewProviderPreferenceQuickLinksController(SecurityInfoManager securityInfoManager) {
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

    @RequestMapping(path = "/provider/ViewProviderPreferenceQuickLinks",
            method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/provider/providerPreferenceQuickLinksAction.jsp")
    public String viewProviderPreferenceQuickLinks(HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        return execute(request, response);
    }
}
