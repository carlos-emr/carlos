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

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.log.LogAction;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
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

/**
 * {@code POST /admin/smart/revokeGrants}: POST-only admin mutator revoking active SMART-on-FHIR
 * tokens and unconsumed launches by client, provider, or across the clinic ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
@PageController
public class RevokeSmartGrantsController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<SmartAdminService> adminService;

    @FormField
    private String targetProviderNo;
    @FormField
    private String targetClientId;
    @FormField
    private String scope;

    public RevokeSmartGrantsController(SecurityInfoManager securityInfoManager, ObjectProvider<SmartAdminService> adminService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
    }

    public void setScope(String scope) {
        this.scope = scope;
    }

    public void setTargetProviderNo(String targetProviderNo) {
        this.targetProviderNo = targetProviderNo;
    }

    public void setTargetClientId(String targetClientId) {
        this.targetClientId = targetClientId;
    }

    @RequestMapping(path = "/admin/smart/revokeGrants", method = {RequestMethod.GET, RequestMethod.POST})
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

        boolean hasClient = targetClientId != null || request.getParameterMap().containsKey("targetClientId");
        boolean hasProvider = targetProviderNo != null || request.getParameterMap().containsKey("targetProviderNo");
        boolean valid = switch (scope) {
            case "provider" -> !hasClient && validTarget(targetProviderNo, 16);
            case "client" -> !hasProvider && validTarget(targetClientId, 128);
            case "all", "oneId" -> !hasClient && !hasProvider;
            case null, default -> false;
        };
        if (!valid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        targetProviderNo = targetProviderNo == null ? null : targetProviderNo.trim();
        targetClientId = targetClientId == null ? null : targetClientId.trim();
        try {
            int revoked = "oneId".equals(scope)
                    ? adminService.getObject().revokeOneIdGrants(loggedInInfo)
                    : adminService.getObject().revokeGrants(loggedInInfo, targetClientId, targetProviderNo, "all".equals(scope));
            String target = switch (scope) {
                case "client" -> "client " + targetClientId;
                case "provider" -> "provider " + targetProviderNo;
                case "oneId" -> "ONE ID";
                default -> "all";
            };
            LogAction.addLogSynchronous(loggedInInfo, LogConst.DELETE, LogConst.CON_SMART_GRANTS,
                    StringUtils.left(target, MAX_LOGGED_TARGET), null, "revoked=" + revoked);
            redirectToClients(request, response, revoked);
        } catch (SmartProtocolException ex) {
            response.sendError(ex.getHttpStatus());
            return NONE;
        }
        return NONE;
    }

    private static boolean validTarget(String value, int limit) {
        return value != null && !value.trim().isBlank() && value.length() <= limit;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed SMART admin clients route validated by RedirectValidationUtils")
    private static void redirectToClients(HttpServletRequest request, HttpServletResponse response, int revoked)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/smart/viewClients?revoked=" + revoked;
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static final int MAX_LOGGED_TARGET = 80;
}
