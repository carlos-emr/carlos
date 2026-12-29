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
package io.github.carlos_emr.carlos.prescript.gate;

import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import org.springframework.web.bind.annotation.PostMapping;

/**
 * Mutation gate for {@code rx/updateHiddenResources.jsp}. Enforces {@code _rx} w
 * privilege AND POST-only before forwarding to the JSP. GET returns 405.
 *
 * @since 2026-04-13
 */
@PageController
@RequiresPrivilege(value = "_rx", level = SecurityInfoManager.WRITE)
public final class ViewUpdateHiddenResourcesController extends PageSupport {

    @PostMapping("/carlosrx/ViewUpdateHiddenResources")
    @Outcome(view = "/WEB-INF/jsp/carlosrx/updateHiddenResources.jsp")
    public String viewUpdateHiddenResources() throws Exception {
        return execute();
    }

    @PostMapping("/rx/ViewUpdateHiddenResources")
    @Outcome(view = "/WEB-INF/jsp/rx/updateHiddenResources.jsp")
    public String rxViewUpdateHiddenResources()
            throws Exception {
        return execute();
    }

    public String execute() throws Exception {
        return SUCCESS;
    }
}
