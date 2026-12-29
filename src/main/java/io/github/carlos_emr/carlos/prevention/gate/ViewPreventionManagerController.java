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
 * Conditional-POST gate for {@code prevention/PreventionManager.jsp}. The JSP is
 * self-posting: initial GET renders the admin form; form submits to itself
 * with {@code formAction=update} or {@code formAction=custom} which triggers
 * scriptlet mutations ({@code propDao.merge(p)} / {@code propDao.persist(x)}).
 * Requires POST when {@code formAction} is present so the mutation path
 * cannot be triggered via GET (CSRF hardening). Pattern mirrors
 * ViewSettleBGController from #1632.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewPreventionManagerController extends AbstractPreventionGateController {

    public ViewPreventionManagerController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String privilegeType() {
        return "w";
    }

    @Override
    protected boolean requireConditionalPost() {
        return true;
    }

    @RequestMapping(path = "/prevention/ViewPreventionManager", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/prevention/PreventionManager.jsp")
    public String viewPreventionManager(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
