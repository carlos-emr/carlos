/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.eform.web;

import java.io.IOException;

import io.github.carlos_emr.carlos.eform.ApCacheLookupParameterResolver;
import io.github.carlos_emr.carlos.eform.ApCacheLookupService;
import io.github.carlos_emr.carlos.eform.ApCacheLookupViewModel;
import io.github.carlos_emr.carlos.eform.gate.BaseEFormView2Action;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

/**
 * Clean-room GET/HEAD-only Struts 7 MVC action for {@code eform/efmformapconfig_lookup}.
 *
 * <p>Enforces {@code _eform} READ privilege, non-oracle {@code fdid} refusal, and per-patient
 * access via {@link ApCacheLookupParameterResolver} before delegating lookup execution to
 * {@link ApCacheLookupService} and forwarding to the scriptlet-free JSP fragment.</p>
 *
 * @since 2026-12-18
 */
public final class ApCacheLookup2Action extends BaseEFormView2Action {

    private static final long serialVersionUID = 1L;
    public static final String VIEW_MODEL_ATTRIBUTE = "apCacheLookupViewModel";

    private final ApCacheLookupService lookupService;

    public ApCacheLookup2Action() {
        this(new ApCacheLookupService());
    }

    ApCacheLookup2Action(ApCacheLookupService lookupService) {
        this.lookupService = lookupService;
    }

    @Override
    protected String executeView(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = loggedInInfo(request);
        if (loggedInInfo == null
                || securityInfoManager == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, "_eform", SecurityInfoManager.READ, null)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return NONE;
        }

        String fid = ApCacheLookupParameterResolver.resolveFid(request);
        if (fid == null) {
            if (ApCacheLookupParameterResolver.namesSavedForm(request)) {
                response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid fid");
            }
            return NONE;
        }

        String demographicNo = ApCacheLookupParameterResolver.resolveDemographicNo(request);
        if (!ApCacheLookupParameterResolver.mayReadPatient(securityInfoManager, loggedInInfo, demographicNo)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Access denied");
            return NONE;
        }

        HttpSession session = request.getSession(false);
        String providerNo = session == null ? null : (String) session.getAttribute("user");

        ApCacheLookupViewModel viewModel = lookupService.executeLookup(
                fid,
                demographicNo,
                providerNo,
                request.getParameter("appointment"),
                request.getParameter("oscarAPCacheLookupType"),
                request.getParameterValues("key"));

        request.setAttribute(VIEW_MODEL_ATTRIBUTE, viewModel);
        return SUCCESS;
    }
}
