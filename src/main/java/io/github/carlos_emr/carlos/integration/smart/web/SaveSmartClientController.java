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

import java.util.Map;
import java.util.HashMap;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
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
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /admin/smart/saveClient}: POST-only admin mutator registering, updating, or
 * enabling/disabling a confidential SMART-on-FHIR v2.0 client ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
@PageController
public class SaveSmartClientController extends PageSupport {

    private static final long serialVersionUID = 1L;

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<SmartAdminService> adminService;

    @FormField
    private String clientId;
    @FormField
    private String displayName;
    @FormField
    private String authMethod;
    @FormField
    private String clientSecret;
    @FormField
    private String jwksUri;
    @FormField
    private String jwksJson;
    @FormField
    private String redirectUris;
    @FormField
    private String allowedScopes;
    @FormField
    private Boolean enabled;
    @FormField
    private String actionMode;

    public SaveSmartClientController(
            SecurityInfoManager securityInfoManager,
            ObjectProvider<SmartAdminService> adminService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    public void setAuthMethod(String authMethod) {
        this.authMethod = authMethod;
    }

    public void setClientSecret(String clientSecret) {
        this.clientSecret = clientSecret;
    }

    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    public void setJwksJson(String jwksJson) {
        this.jwksJson = jwksJson;
    }

    public void setRedirectUris(String redirectUris) {
        this.redirectUris = redirectUris;
    }

    public void setAllowedScopes(String allowedScopes) {
        this.allowedScopes = allowedScopes;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public void setActionMode(String actionMode) {
        this.actionMode = actionMode;
    }

    @RequestMapping(path = "/admin/smart/saveClient", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "invalid", view = "/WEB-INF/jsp/integration/smart/adminClients.jsp")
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

        try {
            if ("toggle".equals(actionMode)) {
                if (enabled == null) {
                    response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                    return NONE;
                }
                adminService.getObject().setClientEnabled(loggedInInfo, clientId, enabled);
            } else if (actionMode == null || "save".equals(actionMode)) {
                List<String> uris = redirectUris == null ? List.of()
                        : Arrays.stream(redirectUris.split("[\\r\\n,]+"))
                                .map(String::trim)
                                .filter(s -> !s.isEmpty())
                                .toList();
                adminService.getObject().registerClient(
                        loggedInInfo, clientId, displayName, authMethod, clientSecret,
                        jwksUri, jwksJson, uris, allowedScopes, enabled);
            } else {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
            }
        } catch (SmartClientEntryException refused) {
            return showAgain(request, response, loggedInInfo, refused);
        } catch (SmartProtocolException invalid) {
            response.sendError(invalid.getHttpStatus());
            return NONE;
        } catch (IllegalArgumentException invalid) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }

        redirectToClients(request, response);
        return NONE;
    }

    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "Same-application context-relative redirect to fixed SMART admin clients route validated by RedirectValidationUtils")
    private static void redirectToClients(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        String ctx = request.getContextPath() != null ? request.getContextPath() : "";
        String target = ctx + "/admin/smart/viewClients?saved=1";
        if (!RedirectValidationUtils.isValidRelativeRedirect(target)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        response.setStatus(HttpServletResponse.SC_SEE_OTHER);
        response.setHeader("Location", target);
    }

    private static final String INVALID = "invalid";

    private String showAgain(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, SmartClientEntryException refused) {
        ViewSmartClientsController.fillPage(request, adminService.getObject(), loggedInInfo, true);
        Map<String, String> entries = new HashMap<>();
        entries.put("clientId", clientId);
        entries.put("displayName", displayName);
        entries.put("authMethod", authMethod);
        entries.put("jwksUri", jwksUri);
        entries.put("redirectUris", redirectUris);
        entries.put("allowedScopes", allowedScopes);
        request.setAttribute("smartClientEntries", entries);
        request.setAttribute("smartClientErrors", Map.of(refused.getField(), refused.getMessageKey()));
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        return INVALID;
    }
}
