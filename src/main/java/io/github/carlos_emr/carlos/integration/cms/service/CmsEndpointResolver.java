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
package io.github.carlos_emr.carlos.integration.cms.service;

import io.github.carlos_emr.carlos.integration.cms.dto.CmsEndpoint;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Reads the CMS address from the ONE ID toolbar (CM01.02). The address is never hard-coded and
 * never taken from the browser. It arrives in a token response, so it is not trusted: it must be
 * a plain {@code https} address with plain path segments, and its origin must be one the
 * server's own {@code oneid.gateway.allowedOrigins} lists. The published example address is on a
 * different host from the gateway, so an administrator lists both.
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class CmsEndpointResolver {

    /** Plain segments only: no percent-encoding, no empty, {@code .} or {@code ..} segment. */
    private static final Pattern PLAIN_PATH = plainPathPattern();

    private static final int MAX_ADDRESS_LENGTH = 512;

    // FindSecBugs REDOS: linear by construction. Every repetition starts with a slash that no segment character
    // matches, so a path splits into segments one way only; the address is at most 512 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: every repetition starts with a slash that no segment character matches, so a path splits into segments one way only; the address is at most 512 characters")
    private static Pattern plainPathPattern() {
        return Pattern.compile("^(?:/[A-Za-z0-9_~-][A-Za-z0-9._~-]*+)*+/?$");
    }

    private final OneIdDeploymentTrustRoots trustRoots;

    /**
     * @param trustRoots OneIdDeploymentTrustRoots the server-owned origin allowlists
     */
    public CmsEndpointResolver(OneIdDeploymentTrustRoots trustRoots) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
    }

    /**
     * @param toolbarKey String the toolbar key the address is under, by default {@code hub.url}
     * @param parameters OneIdLaunchParameters the launch parameters of the grant the calls run under
     * @return CmsEndpoint the address, or why none could be used
     */
    public CmsEndpoint resolve(String toolbarKey, OneIdLaunchParameters parameters) {
        Objects.requireNonNull(parameters, "parameters");
        if (toolbarKey == null || toolbarKey.isBlank()) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_MISSING);
        }
        Optional<String> value = parameters.toolbarValue(toolbarKey.trim());
        if (value.isEmpty() || value.get().isBlank()) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_MISSING);
        }
        String address = value.get().trim();
        if (address.length() > MAX_ADDRESS_LENGTH || hasUnsafeCharacter(address)) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_INVALID);
        }
        URI uri;
        String origin;
        try {
            uri = new URI(address);
            origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(address);
        } catch (URISyntaxException | IllegalArgumentException malformed) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_INVALID);
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        if (uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawUserInfo() != null
                || !PLAIN_PATH.matcher(path).matches()) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ADDRESS_INVALID);
        }
        if (!trustRoots.isAllowedGatewayUrl(origin)) {
            return CmsEndpoint.unusable(CmsEndpoint.Problem.ORIGIN_NOT_ALLOWED);
        }
        String basePath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return CmsEndpoint.of(origin, basePath);
    }

    private static boolean hasUnsafeCharacter(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c <= ' ' || c >= 0x7F || c == '\\') {
                return true;
            }
        }
        return false;
    }
}
