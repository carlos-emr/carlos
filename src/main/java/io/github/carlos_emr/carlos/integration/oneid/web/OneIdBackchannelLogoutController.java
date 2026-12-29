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
import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * Struts 2 action for optional OIDC Back-Channel Logout 1.0 ({@code POST /oneId/backchannelLogout})
 * mapped with {@code carlosBasicStack} and wrapped in {@code SessionCreationForbiddenRequestWrapper}
 * so zero {@code HttpSession} or {@code JSESSIONID} is ever created (§7.2).
 *
 * @since 2026-12-05
 */
@PageController
public class OneIdBackchannelLogoutController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdLogoutService logoutService;

    /** Default Struts constructor using lazy Spring bean resolution. */
    public OneIdBackchannelLogoutController() {
        this(new OneIdFeatureAvailability(), null);
    }

    /** Constructor for deterministic unit testing. */
    public OneIdBackchannelLogoutController(
            OneIdFeatureAvailability availability,
            OneIdLogoutService logoutService) {
        this.availability = availability != null ? availability : new OneIdFeatureAvailability();
        this.logoutService = logoutService;
    }

    // FindSecBugs XSS_SERVLET: writes static allowlisted JSON status codes only, never user HTML.
    @RequestMapping(path = "/oneId/backchannelLogout", method = {RequestMethod.GET, RequestMethod.POST})
    @BarePage
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "writes static allowlisted JSON status codes only")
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
                svc.handleBackchannelLogout(extractLogoutToken(req), req.getRemoteAddr());

        resp.setStatus(outcome.httpStatus());
        if (outcome.httpStatus() == 429) {
            resp.setHeader("Retry-After", "60");
        }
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

    /**
     * Reads {@code logout_token} from the bounded raw form body captured by
     * {@link OneIdProtocolBoundaryFilter} (falling back to {@code getParameter} only when the
     * attribute is absent, such as in direct unit tests).
     *
     * @param req HttpServletRequest incoming back-channel logout request
     * @return String single {@code logout_token} value, or {@code null} when missing or malformed
     */
    static String extractLogoutToken(HttpServletRequest req) {
        Object captured = req.getAttribute(OneIdProtocolBoundaryFilter.ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY);
        if (captured instanceof byte[] rawBytes) {
            return parseLogoutTokenFromFormBody(rawBytes);
        }
        return req.getParameter("logout_token");
    }

    static String parseLogoutTokenFromFormBody(byte[] rawBytes) {
        if (rawBytes == null || rawBytes.length == 0
                || rawBytes.length > OneIdProtocolBoundaryFilter.MAX_BACKCHANNEL_LOGOUT_BYTES) {
            return null;
        }
        String decodedUtf8;
        try {
            decodedUtf8 = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(rawBytes))
                    .toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        String token = null;
        for (String pair : decodedUtf8.split("&", -1)) {
            if (pair.isEmpty()) {
                continue;
            }
            int eq = pair.indexOf('=');
            String rawKey = eq >= 0 ? pair.substring(0, eq) : pair;
            String rawVal = eq >= 0 ? pair.substring(eq + 1) : "";
            String key;
            String val;
            try {
                key = URLDecoder.decode(rawKey, StandardCharsets.UTF_8);
                val = URLDecoder.decode(rawVal, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                return null;
            }
            if ("logout_token".equals(key)) {
                if (token != null) {
                    return null;
                }
                token = val;
            }
        }
        return token;
    }

    private static String staticErrorJson(String errorCode) {
        if (errorCode == null) {
            return "{\"error\":\"invalid_request\"}";
        }
        return switch (errorCode) {
            case "maintenance_active" -> "{\"error\":\"maintenance_active\"}";
            case "backchannel_logout_disabled" -> "{\"error\":\"backchannel_logout_disabled\"}";
            case "invalid_logout_token" -> "{\"error\":\"invalid_logout_token\"}";
            case "rate_limited" -> "{\"error\":\"rate_limited\"}";
            default -> "{\"error\":\"invalid_request\"}";
        };
    }
}
