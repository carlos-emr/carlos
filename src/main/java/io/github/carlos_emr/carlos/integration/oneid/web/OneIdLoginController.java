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

import io.github.carlos_emr.carlos.app.mvc.access.PublicPage;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLaunchNonceValidator;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.OptionalBean;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.net.URI;
import java.util.Locale;
import java.util.Set;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * Starts a sign-in to CARLOS with ONE ID from the button on the login page.
 *
 * <p>Nobody has a session yet, so CSRFGuard cannot protect the form. Instead the browser has to say that the request
 * comes from CARLOS's own page ({@code Sec-Fetch-Site}, {@code Origin}, {@code Referer}), and the form carries a
 * token that every server of the clinic can check and that expires. A user who is signed in is not sent to ONE ID
 * again.</p>
 *
 * @since 2026-12-05
 */
@Controller
public class OneIdLoginController {

    private static final Set<String> NOT_IN_USE = Set.of("ONEID_UNAVAILABLE", "DIRECT_LOGIN_DISABLED");

    private final OneIdFeatureAvailability availability;
    private final ObjectProvider<OneIdAuthorizationFlowService> flows;
    private final ObjectProvider<OneIdLaunchNonceValidator> launchTokens;
    private final ObjectProvider<OneIdDeploymentTrustRoots> trustRoots;

    public OneIdLoginController(OneIdFeatureAvailability availability,
            ObjectProvider<OneIdAuthorizationFlowService> flows,
            ObjectProvider<OneIdLaunchNonceValidator> launchTokens,
            ObjectProvider<OneIdDeploymentTrustRoots> trustRoots) {
        this.availability = availability;
        this.flows = flows;
        this.launchTokens = launchTokens;
        this.trustRoots = trustRoots;
    }

    @PostMapping("/oneId/login")
    @PublicPage
    public String start(@RequestParam(name = OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM, required = false) String token,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!availability.isOntarioBillingRegion()) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        HttpSession session = request.getSession(false);
        if (session != null && session.getAttribute("user") != null) {
            return OneIdWebReplies.status(request, response, "ALREADY_AUTHENTICATED", null);
        }
        if (!isSameOriginNavigation(request)) {
            return refuse(response);
        }
        OneIdKeyring.LaunchNonceCheck check = checkToken(token);
        // A page left open across an upgrade has only the old session token.
        // Offer the same retry as an expired nonce, without starting a sign-in.
        boolean previousPage = session == null && "same-origin".equals(request.getHeader("Sec-Fetch-Site"))
                && token == null && request.getParameter("CSRF-TOKEN") != null;
        if (check == OneIdKeyring.LaunchNonceCheck.EXPIRED || previousPage) {
            return OneIdWebReplies.seeOther(response,
                    io.github.carlos_emr.carlos.app.ContainerRequestPath.localPath(request, "/index?login=oneIdExpired"));
        }
        if (check != OneIdKeyring.LaunchNonceCheck.VALID) {
            return refuse(response);
        }
        OneIdAuthorizationFlowService flow = flows.getIfAvailable();
        if (flow == null) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(request, response,
                OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN, null, null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE, null, OneIdWebReplies.clientIp(request));
        String reason = outcome.launched() ? "" : StringUtils.defaultString(outcome.reasonCode());
        if (NOT_IN_USE.contains(reason)) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        return "RATE_LIMITED".equals(reason)
                ? OneIdWebReplies.tooManyRequests(response) : OneIdWebReplies.launch(request, response, outcome);
    }

    private static String refuse(HttpServletResponse response) throws IOException {
        OneIdWebReplies.applySensitiveHeaders(response);
        response.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid ONE ID login launch request");
        return null;
    }

    private OneIdKeyring.LaunchNonceCheck checkToken(String token) {
        if (StringUtils.isBlank(token)) {
            return OneIdKeyring.LaunchNonceCheck.INVALID;
        }
        String deploymentId = trustRoots.getObject().getDeploymentId();
        // Without a readable key file this server cannot have issued the token.
        OneIdLaunchNonceValidator validator = OptionalBean.orNull(launchTokens);
        return validator == null ? OneIdKeyring.LaunchNonceCheck.INVALID : validator.check(deploymentId, token);
    }

    private static boolean isSameOriginNavigation(HttpServletRequest req) {
        String secFetchSite = req.getHeader("Sec-Fetch-Site");
        boolean secFetchSameOrigin = secFetchSite != null
                && "same-origin".equalsIgnoreCase(secFetchSite.trim());
        if (secFetchSite != null && !secFetchSite.isBlank() && !secFetchSameOrigin) {
            return false;
        }
        String origin = req.getHeader("Origin");
        if (origin != null && !origin.isBlank()) {
            String trimmedOrigin = origin.trim();
            if ("null".equalsIgnoreCase(trimmedOrigin)) {
                // Behind Referrer-Policy: no-referrer, browsers send Origin: null on same-origin
                // form POSTs; accept it only when Fetch Metadata explicitly attests same-origin.
                return secFetchSameOrigin;
            }
            return matchesRequestOrigin(req, trimmedOrigin);
        }
        String referer = req.getHeader("Referer");
        if (referer != null && !referer.isBlank()) {
            return matchesRequestOrigin(req, referer.trim());
        }
        // Allow absent Origin/Referer only when Sec-Fetch-Site explicitly attested same-origin.
        return secFetchSameOrigin;
    }

    private static boolean matchesRequestOrigin(HttpServletRequest req, String headerUri) {
        try {
            URI parsed = URI.create(headerUri);
            String scheme = parsed.getScheme();
            String host = parsed.getHost();
            if (scheme == null || host == null) {
                return false;
            }
            String reqScheme = req.getScheme();
            String reqHost = req.getServerName();
            if (reqScheme == null || reqHost == null) {
                return false;
            }
            return scheme.equalsIgnoreCase(reqScheme)
                    && host.equalsIgnoreCase(reqHost)
                    && effectivePort(scheme, parsed.getPort()) == effectivePort(reqScheme, req.getServerPort());
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private static int effectivePort(String scheme, int port) {
        if (port > 0) {
            return port;
        }
        return "https".equals(scheme.toLowerCase(Locale.ROOT)) ? 443 : 80;
    }
}
