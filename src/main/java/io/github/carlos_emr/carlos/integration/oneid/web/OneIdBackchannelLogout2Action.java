/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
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
package io.github.carlos_emr.carlos.integration.oneid.web;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;

/**
 * Struts 2 action for optional OIDC Back-Channel Logout 1.0 ({@code POST /oneId/backchannelLogout})
 * mapped with {@code carlosBasicStack} and wrapped in {@code SessionCreationForbiddenRequestWrapper}
 * so zero {@code HttpSession} or {@code JSESSIONID} is ever created (§7.2).
 *
 * @since 2026-12-05
 */
public class OneIdBackchannelLogout2Action extends OneIdActionSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdLogoutService logoutService;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdBackchannelLogout2Action() {
        this(new OneIdFeatureAvailability(), null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdBackchannelLogout2Action(
            OneIdFeatureAvailability availability,
            OneIdLogoutService logoutService) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.logoutService = logoutService;
    }

    // FindSecBugs XSS_SERVLET: writes static allowlisted JSON status codes only, never user HTML.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "writes static allowlisted JSON status codes only")
    @Override
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        applySensitiveHeaders(resp);

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            resp.setHeader("Allow", "POST");
            resp.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        if (!availability.isOntarioBillingRegion()) {
            return sendUnavailable(resp, availability);
        }

        OneIdLogoutService svc = resolveBean(logoutService, OneIdLogoutService.class);
        OneIdLogoutService.BackchannelLogoutOutcome outcome =
                svc.handleBackchannelLogout(req.getParameter("logout_token"), req.getRemoteAddr());

        resp.setStatus(outcome.httpStatus());
        resp.setCharacterEncoding(StandardCharsets.UTF_8.name());
        resp.setContentType("application/json;charset=UTF-8");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        if (outcome.httpStatus() == HttpServletResponse.SC_OK) {
            resp.getWriter().write("{\"status\":\"ok\"}"); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static JSON literal with application/json and nosniff
        } else {
            resp.getWriter().write(staticErrorJson(outcome.errorCode())); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static JSON literal allowlist with application/json and nosniff
        }
        return NONE;
    }

    private static String staticErrorJson(String errorCode) {
        if (errorCode == null) {
            return "{\"error\":\"invalid_request\"}";
        }
        return switch (errorCode) {
            case "maintenance_active" -> "{\"error\":\"maintenance_active\"}";
            case "backchannel_logout_disabled" -> "{\"error\":\"backchannel_logout_disabled\"}";
            case "invalid_logout_token" -> "{\"error\":\"invalid_logout_token\"}";
            default -> "{\"error\":\"invalid_request\"}";
        };
    }
}
