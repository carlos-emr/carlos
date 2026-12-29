/**
 * Copyright (c) 2026 CARLOS EMR
 *
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston, MA 02110-1301, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.providers.gate;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * View gate for {@code provider/providerFaxErr.jsp}. Enforces
 * {@code _appointment} {@code r} privilege before forwarding to the JSP.
 *
 * @since 2026-05-05
 */
@PageController
public final class ViewProviderFaxErrController extends BaseProviderViewGateController {

    public ViewProviderFaxErrController(SecurityInfoManager securityInfoManager) {
        super(securityInfoManager);
    }

    @GetOrPostMapping("/provider/ViewProviderFaxErr")
    @RequiresPrivilege("_appointment")
    @Outcome(view = "/WEB-INF/jsp/provider/providerFaxErr.jsp")
    public String viewProviderFaxErr(HttpServletRequest request, HttpServletResponse response) throws Exception {
        return execute(request, response);
    }
}
