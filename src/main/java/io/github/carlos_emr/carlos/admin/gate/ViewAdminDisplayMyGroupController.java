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

/**
 * Opens the schedule group list for users with administration or schedule administration read
 * access. The view scopes the displayed memberships when site privacy applies. Changes use the
 * group creation privilege on the receiving action.
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAdminDisplayMyGroupController extends PageSupport {

    @GetOrPostMapping("/admin/ViewAdminDisplayMyGroup")
    @RequiresPrivilege({"_admin", "_admin.schedule"})
    @Outcome(view = "/WEB-INF/jsp/admin/admindisplaymygroup.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
