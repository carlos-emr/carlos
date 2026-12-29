/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.smart.web;

import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /admin/smart/viewClients}: read-only SMART-on-FHIR v2.0 client registry and key
 * administration page ({@code _admin.smart r}).
 *
 * @since 2026-12-21
 */
@PageController
public class ViewSmartClientsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartAdminService adminService;

    public ViewSmartClientsController() {
        this(
                SpringUtils.getBean(SecurityInfoManager.class),
                SpringUtils.getBean(SmartAdminService.class));
    }

    public ViewSmartClientsController(
            SecurityInfoManager securityInfoManager,
            SmartAdminService adminService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
    }

    @RequestMapping(path = "/admin/smart/viewClients", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(view = "/WEB-INF/jsp/integration/smart/adminClients.jsp")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "r", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.SMART_ADMIN + ")");
        }
        if (!"GET".equals(request.getMethod())) {
            response.setHeader("Allow", "GET");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        try {
            fillPage(request, adminService, loggedInInfo,
                    securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "w", null));
            setOutcome(request);
            return SUCCESS;
        } catch (SmartProtocolException ex) {
            response.sendError(ex.getHttpStatus());
            return NONE;
        }
    }

    private static void setOutcome(HttpServletRequest request) {
        for (String outcome : List.of("saved", "rotated", "withdrawn")) {
            if ("1".equals(request.getParameter(outcome))) {
                request.setAttribute("smartOutcome", "smart.admin.done." + outcome);
                return;
            }
        }
        String revoked = request.getParameter("revoked");
        if (revoked != null && revoked.matches("[0-9]{1,9}")) {
            request.setAttribute("smartOutcome", "smart.admin.done.revoked");
            request.setAttribute("smartOutcomeCount", Integer.valueOf(revoked));
        }
    }

    static void fillPage(
            HttpServletRequest request, SmartAdminService adminService, LoggedInInfo loggedInInfo, boolean canWrite) {
        request.setAttribute("smartAdminLocale", LocaleUtils.resolveBundleLocale(request));
        request.setAttribute("smartConfig", adminService.platformConfig(loggedInInfo));
        request.setAttribute("smartClients", adminService.listClients(loggedInInfo));
        request.setAttribute("smartSigningKeys",
                adminService.listSigningKeys(loggedInInfo).stream().map(SmartSigningKeyDto::of).toList());
        request.setAttribute("canWriteSmart", canWrite);
    }
}
