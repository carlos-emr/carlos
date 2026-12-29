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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /admin/smart/rotateKey}: POST-only admin mutator rotating CARLOS's active
 * SMART-on-FHIR OIDC signing JWK ({@code ES384} or {@code RS384}) or immediately deactivating a
 * compromised signing key ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
@PageController
public class RotateSmartSigningKeyController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<SmartAdminService> adminService;

    @FormField
    private String algorithm;
    @FormField
    private String deactivateKid;
    @FormField
    private String actionMode;

    public RotateSmartSigningKeyController(
            SecurityInfoManager securityInfoManager,
            ObjectProvider<SmartAdminService> adminService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
    }

    public void setAlgorithm(String algorithm) {
        this.algorithm = algorithm;
    }

    public void setDeactivateKid(String deactivateKid) {
        this.deactivateKid = deactivateKid;
    }

    public void setActionMode(String actionMode) {
        this.actionMode = actionMode;
    }

    @RequestMapping(path = "/admin/smart/rotateKey", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "w", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.SMART_ADMIN + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        boolean deactivated = false;
        try {
            if ("deactivate".equals(actionMode)) {
                if (deactivateKid == null || deactivateKid.isBlank()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                adminService.getObject().deactivateSigningKey(loggedInInfo, deactivateKid);
                deactivated = true;
            } else if ("rotate".equals(actionMode)) {
                if (deactivateKid != null && !deactivateKid.isBlank()) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                String selected = algorithm == null || algorithm.isBlank() ? "RS256" : algorithm.trim();
                if (!"ES384".equals(selected) && !"RS256".equals(selected)) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                adminService.getObject().rotateSigningKey(loggedInInfo, selected);
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        } catch (SmartProtocolException invalid) {
            response.sendError(invalid.getHttpStatus());
            return NONE;
        } catch (IllegalArgumentException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        redirectToClients(request, response, deactivated ? "deactivated=1" : "rotated=1");
        return NONE;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed SMART admin clients route validated by RedirectValidationUtils")
    private static void redirectToClients(
            HttpServletRequest request, HttpServletResponse response, String queryParam)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/smart/viewClients?" + queryParam;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }
}
