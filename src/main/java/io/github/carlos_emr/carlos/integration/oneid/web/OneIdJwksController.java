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
import io.github.carlos_emr.carlos.integration.oneid.protocol.OneIdKeystoreAccess;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdRateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Publishes the public keys with which CARLOS signs its requests to ONE ID. ONE ID calls this address, which is
 * registered with it. No session is made, a sender is limited before a table or the key store is read, and only an
 * active profile that asks for it has its keys published.
 *
 * @since 2026-12-05
 */
@Controller
public class OneIdJwksController {

    private final OneIdFeatureAvailability availability;
    private final ObjectProvider<OneIdProfileRuntimeLoader> profiles;
    private final ObjectProvider<OneIdKeystoreAccess> keys;
    private final ObjectProvider<OneIdRateLimiter> limits;

    public OneIdJwksController(OneIdFeatureAvailability availability,
            ObjectProvider<OneIdProfileRuntimeLoader> profiles, ObjectProvider<OneIdKeystoreAccess> keys,
            ObjectProvider<OneIdRateLimiter> limits) {
        this.availability = availability;
        this.profiles = profiles;
        this.keys = keys;
        this.limits = limits;
    }

    // FindSecBugs XSS_SERVLET: response writes application/jwk-set+json serialized by Nimbus JWKSet.toString(true), never HTML.
    @GetMapping("/oneId/jwks")
    @PublicPage
    @BarePage
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "writes application/jwk-set+json serialized strictly from public RSA key material")
    public String publish(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!availability.isOntarioBillingRegion()) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        OneIdRateLimiter limiter = limits.getIfAvailable();
        if (limiter != null && !limiter.tryAcquirePerMinute("jwks",
                OneIdRateLimiter.hashRateLimitIp(OneIdWebReplies.clientIp(request)),
                OneIdRateLimiter.JWKS_PER_IP_PER_MINUTE)) {
            return OneIdWebReplies.tooManyRequests(response);
        }
        OneIdProfileRuntimeLoader loader = profiles.getIfAvailable();
        OneIdKeystoreAccess store = keys.getIfAvailable();
        Optional<String> published = loader == null || store == null
                ? Optional.empty() : store.getOrLoadPublishedJwksJson(loader);
        if (published.isEmpty()) {
            return OneIdWebReplies.unavailable(response, availability);
        }
        response.setStatus(HttpServletResponse.SC_OK);
        response.setContentType("application/jwk-set+json; charset=UTF-8");
        response.setHeader("Cache-Control", "public, max-age=300");
        response.setHeader("X-Content-Type-Options", "nosniff");
        if (!"HEAD".equalsIgnoreCase(request.getMethod())) {
            response.getOutputStream().write(published.get().getBytes(StandardCharsets.UTF_8));
        }
        return null;
    }
}
