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
package io.github.carlos_emr.carlos.admin.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * View gate for {@code admin/eformReportTool/eformReportTool.jsp}. Requires {@code w} on {@code _admin} or {@code _admin.reporting} (matches the source JSP's {@code <security:oscarSec>} OR-list) before forwarding
 * to the JSP at its {@code /WEB-INF/jsp/admin/} location. Part of the admin module
 * security-hardening migration (defense in depth; matches the 2Action
 * gate pattern from #1109, #1629, #1632, #1644, #1662, #1663).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewEformReportToolController extends PageSupport {

    @GetOrPostMapping("/admin/ViewEformReportTool")
    @RequiresPrivilege(value = {"_admin", "_admin.reporting"}, level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/admin/eformReportTool/eformReportTool.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
