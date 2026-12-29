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
 * View gate for {@code prevention/AddPreventionData.jsp}. This popup is a
 * write-entry workflow, so the gate preserves the historical
 * {@code _prevention w} requirement while allowing GET/HEAD to render the form
 * under a dedicated view route. The form itself still posts to
 * {@code /prevention/AddPrevention} for the actual save/update/delete.
 *
 * @see io.github.carlos_emr.carlos.prevention.pageUtil.AddPreventionController
 * @since 2026-04-21
 */
@PageController
public final class ViewAddPreventionDataController extends AbstractPreventionGateController {

    public ViewAddPreventionDataController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @Override
    protected String privilegeType() {
        return "w";
    }

    @RequestMapping(path = "/prevention/ViewAddPreventionData", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/prevention/AddPreventionData.jsp")
    public String viewAddPreventionData(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
