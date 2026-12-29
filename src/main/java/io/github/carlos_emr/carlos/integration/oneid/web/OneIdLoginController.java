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

import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdFeatureAvailability;
import io.github.carlos_emr.carlos.integration.oneid.crypto.OneIdKeyring;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdAuthorizationFlowService;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdLoginPageBootstrap;
import io.github.carlos_emr.carlos.integration.oneid.session.OneIdReturnDestination;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import java.net.URI;
import java.time.Clock;
import java.util.Locale;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code POST /oneId/login} — Anonymous stateless-CSRF-protected Direct ONE ID Login launch action.
 *
 * <p>Rejects non-POST methods with {@code 405 Method Not Allowed} ({@code Allow: POST}), returns
 * controlled off-state responses ({@code 404} non-ON / {@code 503} ON) when Direct ONE ID Login
 * is inactive, enforces Fetch Metadata ({@code Sec-Fetch-Site: same-origin}), same-origin
 * {@code Origin}/{@code Referer}, and a cluster-shared stateless HMAC-SHA256 launch nonce,
 * refuses launch if an authenticated {@code "user"} session already exists, and returns HTTP
 * {@code 429 Too Many Requests} when rate-limited.</p>
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdLoginController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdAuthorizationFlowService authFlowService;
    private final transient OneIdKeyring keyring;
    private final transient OneIdDeploymentTrustRoots trustRoots;
    private final transient Clock clock;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdLoginController() {
        this(null, null, null, null, null);
    }

    OneIdLoginController(
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService) {
        this(availability, authFlowService, null, null, null);
    }

    OneIdLoginController(
            OneIdFeatureAvailability availability,
            OneIdAuthorizationFlowService authFlowService,
            OneIdKeyring keyring,
            OneIdDeploymentTrustRoots trustRoots,
            Clock clock) {
        this.availability = availability;
        this.authFlowService = authFlowService;
        this.keyring = keyring;
        this.trustRoots = trustRoots;
        this.clock = clock;
    }

    @RequestMapping(path = "/oneId/login", method = {RequestMethod.GET, RequestMethod.POST})
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();

        if (!"POST".equalsIgnoreCase(req.getMethod())) {
            return rejectMethod(resp, "POST");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        // Refuse Direct Login launch when an authenticated primary session already exists.
        HttpSession existing = req.getSession(false);
        if (existing != null && existing.getAttribute("user") != null) {
            return redirectToStatus(req, resp, "ALREADY_AUTHENTICATED", null);
        }

        if (!isSameOriginNavigation(req)) {
            applySensitiveHeaders(resp);
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid ONE ID login launch request");
            return NONE;
        }
        OneIdKeyring.LaunchNonceCheck nonceCheck = checkLaunchNonce(req);
        // A page left open across an upgrade has only the old session token.
        // Offer the same retry as an expired nonce, without starting a sign-in.
        boolean previousPage = existing == null && "same-origin".equals(req.getHeader("Sec-Fetch-Site"))
                && req.getParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM) == null
                && req.getParameter("CSRF-TOKEN") != null;
        if (nonceCheck == OneIdKeyring.LaunchNonceCheck.EXPIRED || previousPage) {
            applySensitiveHeaders(resp);
            return redirectSeeOther(resp,
                    io.github.carlos_emr.carlos.app.ContainerRequestPath.localPath(req, "/index?login=oneIdExpired"));
        }
        if (nonceCheck != OneIdKeyring.LaunchNonceCheck.VALID) {
            applySensitiveHeaders(resp);
            resp.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid ONE ID login launch request");
            return NONE;
        }

        OneIdAuthorizationFlowService flow = resolveBean(authFlowService, OneIdAuthorizationFlowService.class);
        if (flow == null) {
            return sendUnavailable(resp, avail);
        }

        OneIdAuthorizationFlowService.LaunchOutcome outcome = flow.launchAuthorization(
                req,
                resp,
                OneIdAuthorizationFlowService.FLOW_DIRECT_LOGIN,
                null,
                null,
                OneIdReturnDestination.ONEID_DIRECT_CHALLENGE,
                null,
                resolveClientIp(req));

        if (!outcome.launched()) {
            if ("ONEID_UNAVAILABLE".equals(outcome.reasonCode())
                    || "DIRECT_LOGIN_DISABLED".equals(outcome.reasonCode())) {
                return sendUnavailable(resp, avail);
            }
            if ("RATE_LIMITED".equals(outcome.reasonCode())) {
                return sendTooManyRequests(resp);
            }
            return redirectToStatus(req, resp, outcome.reasonCode(), outcome.supportRef());
        }
        return redirectExternalNavigation(resp, outcome.authorizeRedirectUrl());
    }

    private OneIdKeyring.LaunchNonceCheck checkLaunchNonce(HttpServletRequest req) {
        String token = req.getParameter(OneIdLoginPageBootstrap.LAUNCH_TOKEN_PARAM);
        if (token == null || token.isBlank()) {
            return OneIdKeyring.LaunchNonceCheck.INVALID;
        }
        OneIdDeploymentTrustRoots roots = resolveBean(trustRoots, OneIdDeploymentTrustRoots.class);
        OneIdKeyring effectiveKeyring = keyring != null ? keyring : resolveKeyringBean();
        if (roots == null || effectiveKeyring == null) {
            return OneIdKeyring.LaunchNonceCheck.INVALID;
        }
        Clock effectiveClock = clock != null ? clock : Clock.systemUTC();
        return effectiveKeyring.checkLaunchNonce(
                roots.getDeploymentId(), token, effectiveClock.instant(), OneIdLoginPageBootstrap.LAUNCH_TOKEN_TTL);
    }

    private static OneIdKeyring resolveKeyringBean() {
        try {
            Object bean = SpringUtils.getBean("oneIdKeyring");
            return bean instanceof OneIdKeyring kr ? kr : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static boolean isSameOriginNavigation(HttpServletRequest req) {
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
