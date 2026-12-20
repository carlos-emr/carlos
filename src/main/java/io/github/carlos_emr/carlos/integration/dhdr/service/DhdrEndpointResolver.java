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
package io.github.carlos_emr.carlos.integration.dhdr.service;

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrEndpoint;
import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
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
 * Builds the address a DHDR search is sent to from the FHIR issuer in the ONE ID toolbar and the
 * configured endpoint value (DHDR01.02).
 *
 * <p>The address is never hard-coded and never taken from the browser. The issuer arrives in a
 * token response and the endpoint value is entered by an administrator, so neither is trusted:
 * the issuer must be a plain {@code https} address whose origin the server's own
 * {@code oneid.gateway.allowedOrigins} lists, and both must consist of plain path segments. The
 * database a browser can edit therefore cannot widen where a search may go.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class DhdrEndpointResolver {

    /** Plain segments only: no percent-encoding, no empty, {@code .} or {@code ..} segment. */
    private static final Pattern ISSUER_PATH = issuerPathPattern();

    /** One or more plain segments, without a leading or trailing slash. */
    private static final Pattern ENDPOINT_VALUE = endpointValuePattern();

    private static final int MAX_ISSUER_LENGTH = 512;
    private static final int MAX_ENDPOINT_VALUE_LENGTH = 255;

    private final OneIdDeploymentTrustRoots trustRoots;

    // FindSecBugs REDOS: linear by construction. Every repetition starts with a slash that no segment character
    // matches, so a path splits into segments one way only; the issuer is at most 512 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: every repetition starts with a slash that no segment character matches, so a path splits into segments one way only; the issuer is at most 512 characters")
    private static Pattern issuerPathPattern() {
        return Pattern.compile("^(?:/[A-Za-z0-9_~-][A-Za-z0-9._~-]*+)*+/?$");
    }

    // FindSecBugs REDOS: linear by construction. Every repetition starts with a slash that no segment character
    // matches, so a value splits into segments one way only; the value is at most 255 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: every repetition starts with a slash that no segment character matches, so a value splits into segments one way only; the value is at most 255 characters")
    private static Pattern endpointValuePattern() {
        return Pattern.compile("^[A-Za-z0-9_~-][A-Za-z0-9._~-]*+(?:/[A-Za-z0-9_~-][A-Za-z0-9._~-]*+)*+$");
    }

    /**
     * @param trustRoots OneIdDeploymentTrustRoots the server-owned origin allowlists
     */
    public DhdrEndpointResolver(OneIdDeploymentTrustRoots trustRoots) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
    }

    /**
     * @param settings   DhdrSettings the DHDR settings, which name the toolbar key and the endpoint value
     * @param parameters OneIdLaunchParameters the launch parameters of the grant the search runs under
     * @return DhdrEndpoint the target, or why none could be built
     */
    public DhdrEndpoint resolve(DhdrSettings settings, OneIdLaunchParameters parameters) {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(parameters, "parameters");

        if (!settings.hasEndpointValue()) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ENDPOINT_VALUE_MISSING);
        }
        String endpointValue = settings.endpointValue().trim();
        if (!isPlainEndpointValue(endpointValue)) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ENDPOINT_VALUE_INVALID);
        }

        Optional<String> issuerValue = parameters.toolbarValue(settings.fhirIssuerToolbarKey());
        if (issuerValue.isEmpty() || issuerValue.get().isBlank()) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ISSUER_MISSING);
        }
        String issuer = issuerValue.get().trim();
        if (issuer.length() > MAX_ISSUER_LENGTH || hasUnsafeCharacter(issuer)) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ISSUER_INVALID);
        }
        URI uri;
        String origin;
        try {
            uri = new URI(issuer);
            origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(issuer);
        } catch (URISyntaxException | IllegalArgumentException malformed) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ISSUER_INVALID);
        }
        String path = uri.getRawPath() == null ? "" : uri.getRawPath();
        if (uri.getRawQuery() != null || uri.getRawFragment() != null || uri.getRawUserInfo() != null
                || !ISSUER_PATH.matcher(path).matches()) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ISSUER_INVALID);
        }
        if (!trustRoots.isAllowedGatewayUrl(origin)) {
            return DhdrEndpoint.unusable(DhdrEndpoint.Problem.ORIGIN_NOT_ALLOWED);
        }
        String basePath = path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
        return DhdrEndpoint.of(origin, basePath + "/" + endpointValue);
    }

    /**
     * Whether a value can serve as the endpoint value: one or more plain path segments, at most
     * 255 characters, with no leading or trailing slash. The settings page refuses any other
     * value, and a search re-checks it, because the database can be edited outside that page.
     *
     * @param value String the endpoint value, already trimmed
     * @return boolean whether the value is usable
     */
    public static boolean isPlainEndpointValue(String value) {
        return value != null && value.length() <= MAX_ENDPOINT_VALUE_LENGTH && ENDPOINT_VALUE.matcher(value).matches();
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
