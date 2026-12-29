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
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.nio.charset.StandardCharsets;
import java.util.Optional;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

/**
 * {@code GET /oneId/jwks} — Read-only public client JWKS endpoint (mapped with
 * {@code carlosBasicStack} in {@code struts-integration.xml}), publishing strictly public RSA
 * signing keys ONLY when Ontario, profile is {@code ACTIVE}, and {@code publishClientJwks == true}.
 *
 * <p>Never exposes private key parameters, never allocates an {@code HttpSession}, enforces
 * per-IP rate limiting before DB/keystore access, serves cached serialized JWKS via the Spring
 * singleton {@link OneIdKeystoreAccess}, and responds with controlled off-state status
 * ({@code 404} non-ON / {@code 503} ON) when disabled.</p>
 *
 * @since 2026-12-05
 */
@PageController
public final class OneIdJwksController extends OneIdControllerSupport {

    private static final long serialVersionUID = 1L;

    private final transient OneIdFeatureAvailability availability;
    private final transient OneIdProfileRuntimeLoader profileLoader;
    private final transient OneIdKeystoreAccess keystoreAccess;
    private final transient OneIdRateLimiter rateLimiter;

    /**
     * Default Struts constructor using lazy Spring resolution.
     */
    public OneIdJwksController() {
        this(null, null, null, null);
    }

    OneIdJwksController(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdKeystoreAccess keystoreAccess) {
        this(availability, profileLoader, keystoreAccess, new OneIdRateLimiter());
    }

    OneIdJwksController(
            OneIdFeatureAvailability availability,
            OneIdProfileRuntimeLoader profileLoader,
            OneIdKeystoreAccess keystoreAccess,
            OneIdRateLimiter rateLimiter) {
        this.availability = availability;
        this.profileLoader = profileLoader;
        this.keystoreAccess = keystoreAccess;
        this.rateLimiter = rateLimiter;
    }

    // FindSecBugs XSS_SERVLET: response writes application/jwk-set+json serialized by Nimbus JWKSet.toString(true), never HTML.
    @RequestMapping(path = "/oneId/jwks", method = {RequestMethod.GET, RequestMethod.POST})
    @BarePage
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "writes application/jwk-set+json serialized strictly from public RSA key material")
    public String execute() throws Exception {
        HttpServletRequest req = request();
        HttpServletResponse resp = response();
        String method = req.getMethod();

        if (!"GET".equalsIgnoreCase(method) && !"HEAD".equalsIgnoreCase(method)) {
            return rejectMethod(resp, "GET, HEAD");
        }

        OneIdFeatureAvailability avail = availability != null ? availability : new OneIdFeatureAvailability();
        if (!avail.isOntarioBillingRegion()) {
            return sendUnavailable(resp, avail);
        }

        OneIdRateLimiter limiter = resolveBean(rateLimiter, OneIdRateLimiter.class);
        if (limiter != null && !limiter.tryAcquirePerMinute(
                "jwks", OneIdRateLimiter.hashRateLimitIp(resolveClientIp(req)), OneIdRateLimiter.JWKS_PER_IP_PER_MINUTE)) {
            return sendTooManyRequests(resp);
        }

        OneIdProfileRuntimeLoader loader = resolveBean(profileLoader, OneIdProfileRuntimeLoader.class);
        OneIdKeystoreAccess ksAccess = resolveBean(keystoreAccess, OneIdKeystoreAccess.class);
        if (loader == null || ksAccess == null) {
            return sendUnavailable(resp, avail);
        }

        Optional<String> bodyOpt = ksAccess.getOrLoadPublishedJwksJson(loader);
        if (bodyOpt.isEmpty()) {
            return sendUnavailable(resp, avail);
        }

        String body = bodyOpt.get();
        resp.setStatus(HttpServletResponse.SC_OK);
        resp.setContentType("application/jwk-set+json; charset=UTF-8");
        resp.setHeader("Cache-Control", "public, max-age=300");
        resp.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equalsIgnoreCase(method)) {
            resp.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        }
        return NONE;
    }
}
