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
import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.filter.OneIdProtocolBoundaryFilter;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdLogoutService;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * The two addresses for signing out that are registered with ONE ID: its notice from server to server that a user has
 * signed out there, and the page to which it sends the browser after a sign-out from CARLOS. Neither makes a session.
 *
 * @since 2026-12-05
 */
@Controller
@PublicPage
public class OneIdLogoutController {

    private final OneIdFeatureAvailability availability;
    // The services need the key of the ONE ID store, so each is created with the first request that uses it.
    private final ObjectProvider<OneIdLogoutService> endings;
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;

    public OneIdLogoutController(OneIdFeatureAvailability availability, ObjectProvider<OneIdLogoutService> endings,
            ObjectProvider<OneIdProfileRuntimeLoader> profiles) {
        this.availability = availability;
        this.endings = endings;
        this.profiles = profiles;
    }

    /** OpenID Connect Back-Channel Logout 1.0 (§7.2). */
    // FindSecBugs XSS_SERVLET: writes static allowlisted JSON status codes only, never user HTML.
    @PostMapping("/oneId/backchannelLogout")
    @BarePage
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "writes static allowlisted JSON status codes only")
    public String receiveNotice(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!availability.isOntarioBillingRegion()) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        OneIdLogoutService.BackchannelLogoutOutcome outcome =
                endings.getObject().handleBackchannelLogout(extractLogoutToken(request), request.getRemoteAddr());
        response.setStatus(outcome.httpStatus());
        if (outcome.httpStatus() == 429) {
            response.setHeader("Retry-After", "60");
        }
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (outcome.httpStatus() == HttpServletResponse.SC_OK) {
            response.getWriter().write("{\"status\":\"ok\"}"); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static JSON literal with application/json and nosniff
        } else {
            response.getWriter().write(staticErrorJson(outcome.errorCode())); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- static JSON literal allowlist with application/json and nosniff
        }
        return null;
    }

    /**
     * Says what became of the sign-out in CARLOS, of the tokens and at ONE ID, each for itself: a hospital's own
     * sign-in may still be open ({@code DC_GR_14}). Writes nothing.
     */
    @GetMapping("/oneId/logoutReturn")
    @BarePage
    public String show(@RequestParam(required = false) String state, HttpServletResponse response, Model model) {
        OneIdProfileRuntimeLoader loader = availability.isOntarioBillingRegion() ? profiles.getIfAvailable() : null;
        OneIdLogoutService ending = loader == null || loader.loadActiveProfile().isEmpty()
                ? null : endings.getIfAvailable();
        if (ending == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdWebReplies.applySensitiveHeaders(response);
        model.addAttribute("oneIdLogoutState", ending.inspectLogoutReturn(state));
        return "login/oneIdLogoutReturn";
    }

    /**
     * Reads {@code logout_token} from the bounded raw form body captured by
     * {@link OneIdProtocolBoundaryFilter} (falling back to {@code getParameter} only when the
     * attribute is absent, such as in direct unit tests).
     *
     * @param req HttpServletRequest incoming back-channel logout request
     * @return String single {@code logout_token} value, or {@code null} when missing or malformed
     */
    private static String extractLogoutToken(HttpServletRequest req) {
        Object captured = req.getAttribute(OneIdProtocolBoundaryFilter.ATTR_CAPTURED_BACKCHANNEL_LOGOUT_BODY);
        if (captured instanceof byte[] rawBytes) {
            return parseLogoutTokenFromFormBody(rawBytes);
        }
        return req.getParameter("logout_token");
    }

    private static String parseLogoutTokenFromFormBody(byte[] rawBytes) {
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
