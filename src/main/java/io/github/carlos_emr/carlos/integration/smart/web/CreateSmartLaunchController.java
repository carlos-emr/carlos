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

import com.fasterxml.jackson.databind.ObjectMapper;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.config.SmartProtocolException;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Issues the one-time EHR launch parameters to the same-origin CARLOS chart.
 * Direct ONE ID launches must go through the Ontario contextual launch service.
 */
@PageController
public class CreateSmartLaunchController extends PageSupport {

    private static final long serialVersionUID = 1L;
    private static final ObjectMapper JSON = new ObjectMapper();

    private final transient SecurityInfoManager securityInfoManager;
    private final ObjectProvider<SmartEhrLaunchService> launchService;
    @FormField
    private int demographicNo;
    @FormField
    private String clientId;

    public CreateSmartLaunchController(SecurityInfoManager securityInfoManager, ObjectProvider<SmartEhrLaunchService> launchService) {
        this.securityInfoManager = Objects.requireNonNull(securityInfoManager, "securityInfoManager");
        this.launchService = Objects.requireNonNull(launchService, "launchService");
    }

    public void setDemographicNo(int demographicNo) {
        this.demographicNo = demographicNo;
    }

    public void setClientId(String clientId) {
        this.clientId = clientId;
    }

    @RequestMapping(path = "/smart/launch", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", error = 400)
    @SuppressFBWarnings(
            value = "SERVLET_QUERY_STRING",
            justification = "Strictly checks for presence of any query string only to reject the request with 403; never parses or trusts query parameters")
    public String execute() throws IOException {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        LoggedInInfo staff = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!securityInfoManager.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", (String) null)) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.DEMOGRAPHIC + ")");
        }
        if (!request.isSecure() || request.getQueryString() != null || !SmartBrowser.isNativeMfaVerified(staff)
                || SmartBrowser.isDirectOneIdSession(staff.getSession())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return NONE;
        }
        if (demographicNo <= 0 || (clientId != null && clientId.isBlank())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        if (!securityInfoManager.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", String.valueOf(demographicNo))) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.DEMOGRAPHIC + ")");
        }
        try {
            var launch = launchService.getObject().createEhrLaunch(staff, demographicNo, null, null, null, null, clientId);
            String issuer = launch.fhirBaseUrl();
            if (issuer == null || issuer.isBlank()) {
                response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                return NONE;
            }
            response.setContentType("application/json;charset=UTF-8");
            JSON.writeValue(response.getOutputStream(), Map.of(
                    "iss", issuer.replaceFirst("/$", ""), "launch", launch.launchToken()));
        } catch (SmartProtocolException invalid) {
            response.sendError(invalid.getHttpStatus());
        }
        return NONE;
    }
}
