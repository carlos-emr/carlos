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
package io.github.carlos_emr.carlos.prevention.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * View gate for {@code prevention/index}, the prevention-module
 * landing page launched from the encounter left-nav popup and the demographic
 * "prevention" link. Enforces {@code _prevention r} before forwarding to the
 * JSP at its {@code /WEB-INF/jsp/} location.
 *
 * <p>Callers must target {@code /prevention/ViewPreventionIndex?demographic_no=...}
 * rather than {@code /encounter/displayPrevention}, which is the encounter
 * left-nav sub-dispatcher and does not render the prevention dashboard when
 * invoked as a standalone popup target.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewPreventionIndexController extends AbstractPreventionGateController {

    public ViewPreventionIndexController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String privilegeType() {
        return "r";
    }

    @RequestMapping(path = "/prevention/ViewPreventionIndex", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/prevention/index.jsp")
    public String viewPreventionIndex(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
