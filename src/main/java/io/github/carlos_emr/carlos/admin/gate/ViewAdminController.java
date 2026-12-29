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
 * View gate for {@code admin/admin.jsp}. Requires {@code r} on any of:
 * <ul>
 *   <li>{@code _admin}</li>
 *   <li>{@code _admin.userAdmin}</li>
 *   <li>{@code _admin.schedule}</li>
 *   <li>{@code _admin.billing}</li>
 *   <li>{@code _admin.invoices}</li>
 *   <li>{@code _admin.resource}</li>
 *   <li>{@code _admin.reporting}</li>
 *   <li>{@code _admin.backup}</li>
 *   <li>{@code _admin.messenger}</li>
 *   <li>{@code _admin.eform}</li>
 *   <li>{@code _admin.encounter}</li>
 *   <li>{@code _admin.misc}</li>
 *   <li>{@code _admin.flowsheet}</li>
 *   <li>{@code _admin.systemMessage}</li>
 *   <li>{@code _admin.issueEditor}</li>
 *   <li>{@code _admin.programs}</li>
 * </ul>
 * (matches the source JSP's {@code <security:oscarSec>} OR-list) before forwarding
 * to the JSP at its {@code /WEB-INF/jsp/admin/} location. Part of the admin module
 * security-hardening migration (defense in depth; matches the 2Action
 * gate pattern from #1109, #1629, #1632, #1644, #1662, #1663).
 *
 * @since 2026-04-13
 */
@PageController
public final class ViewAdminController extends PageSupport {

    @GetOrPostMapping("/admin/ViewAdmin")
    @RequiresPrivilege({"_admin", "_admin.userAdmin", "_admin.schedule", "_admin.billing", "_admin.invoices", "_admin.resource", "_admin.reporting", "_admin.backup", "_admin.messenger", "_admin.eform", "_admin.encounter", "_admin.misc", "_admin.flowsheet", "_admin.systemMessage", "_admin.issueEditor", "_admin.programs"})
    @Outcome(view = "/WEB-INF/jsp/admin/admin.jsp")
    public String execute() throws Exception {
        return SUCCESS;
    }
}
