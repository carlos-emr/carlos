/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.admin.web;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Security gate for the Group No ACL admin page.
 *
 * <p>Requires {@code _admin} write privilege. This action adds a previously
 * missing privilege check — the original JSP only validated that a session
 * existed, leaving the page accessible to any authenticated user.</p>
 *
 * @since 2026-04-05
 */
@PageController
public class GroupNoAclController extends PageSupport {

    @GetOrPostMapping("/admin/GroupNoAcl")
    @RequiresPrivilege(value = "_admin", level = SecurityInfoManager.WRITE)
    @Outcome(view = "/WEB-INF/jsp/admin/groupnoacl.jsp")
    public String execute() {
        return SUCCESS;
    }
}
