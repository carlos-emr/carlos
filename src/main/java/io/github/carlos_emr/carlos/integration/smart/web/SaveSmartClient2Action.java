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
import io.github.carlos_emr.carlos.integration.smart.config.SmartFeatureAvailability;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartAdminService;
import io.github.carlos_emr.carlos.integration.smart.service.SmartClientEntryException;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.RedirectValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

/**
 * {@code POST /admin/smart/saveClient}: POST-only admin mutator registering or updating a
 * confidential SMART-on-FHIR v2.0 client ({@code _admin.smart w}).
 *
 * @since 2026-12-21
 */
public class SaveSmartClient2Action extends ActionSupport {

    private static final long serialVersionUID = 1L;

    private static final String INVALID = "invalid";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient SmartFeatureAvailability availability;
    private final transient SmartAdminService adminService;

    private String clientId;
    private String displayName;
    private String authMethod;
    private String clientSecret;
    private String jwksUri;
    private String jwksJson;
    private String redirectUris;
    private String allowedScopes;

    public SaveSmartClient2Action(
            SecurityInfoManager securityInfoManager,
            SmartFeatureAvailability availability,
            SmartAdminService adminService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.availability = Objects.requireNonNull(availability, "availability");
        this.adminService = Objects.requireNonNull(adminService, "adminService");
    }

    @StrutsParameter
    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    @StrutsParameter
    public void setDisplayName(String displayName) {
        this.displayName = displayName;
    }

    @StrutsParameter
    public void setAuthMethod(String authMethod) {
        this.authMethod = authMethod;
    }

    @StrutsParameter
    public void setClientSecret(String clientSecret) {
        this.clientSecret = clientSecret;
    }

    @StrutsParameter
    public void setJwksUri(String jwksUri) {
        this.jwksUri = jwksUri;
    }

    @StrutsParameter
    public void setJwksJson(String jwksJson) {
        this.jwksJson = jwksJson;
    }

    @StrutsParameter
    public void setRedirectUris(String redirectUris) {
        this.redirectUris = redirectUris;
    }

    @StrutsParameter
    public void setAllowedScopes(String allowedScopes) {
        this.allowedScopes = allowedScopes;
    }

    @Override
    public String execute() throws IOException {
        HttpServletRequest request = ServletActionContext.getRequest();
        HttpServletResponse response = ServletActionContext.getResponse();
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, SmartPrivileges.SMART_ADMIN, "w", null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.SMART_ADMIN + ")");
        }
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return NONE;
        }

        List<String> uris = redirectUris == null ? List.of()
                : Arrays.stream(redirectUris.split("[\\r\\n,]+"))
                        .map(String::trim)
                        .filter(s -> !s.isEmpty())
                        .toList();

        try {
            adminService.registerClient(
                    loggedInInfo, clientId, displayName, authMethod, clientSecret,
                    jwksUri, jwksJson, uris, allowedScopes);
        } catch (SmartClientEntryException refused) {
            return showAgain(request, response, loggedInInfo, refused);
        }

        redirectToClients(request, response);
        return NONE;
    }

    /** Shows the form again with the entries, except the secret and the key set, and the reason for the refusal. */
    private String showAgain(HttpServletRequest request, HttpServletResponse response,
            LoggedInInfo loggedInInfo, SmartClientEntryException refused) {
        ViewSmartClients2Action.fillPage(request, adminService, loggedInInfo, true);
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
}
