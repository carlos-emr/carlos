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
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.integration.smart.config.SmartPrivileges;
import io.github.carlos_emr.carlos.integration.smart.service.SmartEhrLaunchService;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.JsonResponseWriter;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;

/**
 * Issues the one-time EHR launch parameters to the same-origin CARLOS chart.
 * Direct ONE ID launches must go through the Ontario contextual launch service.
 *
 * @since 2026-12-21
 */
@Controller
public class SmartLaunchController {

    private final SecurityInfoManager rights;
    /** The service needs the key of the SMART store, so it is created with the first launch. */
    private final ObjectProvider<SmartEhrLaunchService> launches;

    public SmartLaunchController(SecurityInfoManager rights, ObjectProvider<SmartEhrLaunchService> launches) {
        this.rights = rights;
        this.launches = launches;
    }

    // FindSecBugs SERVLET_QUERY_STRING: only whether there is a query string counts, its text is never read. A launch
    // parameter must not stand in an address, which logs and the browser history keep.
    @SuppressFBWarnings(value = "SERVLET_QUERY_STRING",
            justification = "Only the presence of a query string is checked, to refuse the request")
    @PostMapping("/smart/launch")
    @RequiresPrivilege(SmartPrivileges.DEMOGRAPHIC)
    public void launch(@ModelAttribute SmartLaunchForm form, BindingResult problems, LoggedInInfo staff,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setHeader("Cache-Control", "no-store");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!request.isSecure() || request.getQueryString() != null || !SmartBrowser.isNativeMfaVerified(staff)
                || SmartBrowser.isDirectOneIdSession(staff.getSession())) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN);
            return;
        }
        if (problems.hasErrors() || form.demographicNo() == null || form.demographicNo() <= 0
                || form.clientId() != null && StringUtils.isBlank(form.clientId())) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }
        if (!rights.hasPrivilege(staff, SmartPrivileges.DEMOGRAPHIC, "r", String.valueOf(form.demographicNo()))) {
            throw new SecurityException("missing required sec object (" + SmartPrivileges.DEMOGRAPHIC + ")");
        }
        var launch = launches.getObject()
                .createEhrLaunch(staff, form.demographicNo(), null, null, null, null, form.clientId());
        String issuer = launch.fhirBaseUrl();
        if (StringUtils.isBlank(issuer)) {
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            return;
        }
        JsonResponseWriter.write(response,
                Map.of("iss", issuer.replaceFirst("/$", ""), "launch", launch.launchToken()));
    }
}
