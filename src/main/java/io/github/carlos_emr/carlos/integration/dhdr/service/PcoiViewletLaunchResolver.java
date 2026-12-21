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

import io.github.carlos_emr.carlos.integration.dhdr.dto.DhdrSettings;
import io.github.carlos_emr.carlos.integration.dhdr.dto.PcoiViewletLaunch;
import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.dto.OneIdLaunchParameters;
import io.github.carlos_emr.carlos.integration.pcoi.PcoiViewletSettings;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URISyntaxException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Pattern;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Builds the PCOI consent viewlet's launch address from the ONE ID toolbar of the grant the
 * consent step runs under (DHDR09.01; developer guide appendix B.4).
 *
 * <p>The address is the toolbar's PCOI value under the configured key (default {@code PCOI_url},
 * matched without regard to case), never a hard-coded one. It must be a plain HTTPS address with
 * no query, fragment or user information, and its origin must be in the server file's
 * {@code oneid.viewlet.allowedOrigins}, which has no default: a deployment that lists none cannot
 * open the viewlet. The launch adds the hub topic as {@code launch}, the toolbar's FHIR issuer as
 * {@code iss} and the grant's authorisation identifier as {@code inheritanceID}.</p>
 *
 * @since 2026-12-08
 */
@Component
@Lazy
public class PcoiViewletLaunchResolver {

    private static final int MAX_ADDRESS = 512;
    /**
     * Plain segments only, as {@code DhdrEndpointResolver} requires of the FHIR issuer: no
     * percent-encoding and no empty, {@code .} or {@code ..} segment. The page's viewlet-attempt
     * reports are checked against the same pattern ({@code DhdrConsentStepValidator}).
     */
    public static final Pattern PLAIN_PATH = plainPathPattern();

    private final OneIdDeploymentTrustRoots trustRoots;

    // FindSecBugs REDOS: linear by construction. Every repetition starts with a slash that no segment character
    // matches, so a path splits into segments one way only; both callers pass at most 512 characters.
    @SuppressFBWarnings(value = "REDOS", justification = "linear by construction: every repetition starts with a slash that no segment character matches, so a path splits into segments one way only; both callers pass at most 512 characters")
    private static Pattern plainPathPattern() {
        return Pattern.compile("^(?:/[A-Za-z0-9_~-][A-Za-z0-9._~-]*+)*+/?$");
    }

    /**
     * @param trustRoots OneIdDeploymentTrustRoots the server's viewlet allowlist
     */
    public PcoiViewletLaunchResolver(OneIdDeploymentTrustRoots trustRoots) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
    }

    /**
     * Says, before anything is sent, why the viewlet could not be launched under this grant.
     *
     * @param settings   DhdrSettings the toolbar keys
     * @param parameters OneIdLaunchParameters the grant's toolbar and authorisation identifier
     * @return Optional&lt;PcoiViewletLaunch.Problem&gt; the problem, or empty when it can be launched
     */
    public Optional<PcoiViewletLaunch.Problem> problem(DhdrSettings settings, OneIdLaunchParameters parameters) {
        return problem((PcoiViewletSettings) settings, parameters);
    }

    /**
     * Says, before anything is sent, why the viewlet could not be launched under this grant.
     *
     * @param settings   PcoiViewletSettings the toolbar keys
     * @param parameters OneIdLaunchParameters the grant's toolbar and authorisation identifier
     * @return Optional&lt;PcoiViewletLaunch.Problem&gt; the problem, or empty when it can be launched
     */
    public Optional<PcoiViewletLaunch.Problem> problem(PcoiViewletSettings settings, OneIdLaunchParameters parameters) {
        PcoiViewletLaunch launch = resolve(settings, parameters, "check");
        return Optional.ofNullable(launch.problem());
    }

    /**
     * @param settings   DhdrSettings the toolbar keys
     * @param parameters OneIdLaunchParameters the grant's toolbar and authorisation identifier
     * @param hubTopic   String the CMS topic the context was sent on
     * @return PcoiViewletLaunch the launch, or why there is none
     */
    public PcoiViewletLaunch resolve(DhdrSettings settings, OneIdLaunchParameters parameters, String hubTopic) {
        return resolve((PcoiViewletSettings) settings, parameters, hubTopic);
    }

    /**
     * @param settings   PcoiViewletSettings the toolbar keys
     * @param parameters OneIdLaunchParameters the grant's toolbar and authorisation identifier
     * @param hubTopic   String the CMS topic the context was sent on
     * @return PcoiViewletLaunch the launch, or why there is none
     */
    public PcoiViewletLaunch resolve(PcoiViewletSettings settings, OneIdLaunchParameters parameters, String hubTopic) {
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(hubTopic, "hubTopic");
        OneIdLaunchParameters values = parameters == null ? OneIdLaunchParameters.EMPTY : parameters;
        Optional<String> address = values.toolbarValue(settings.pcoiToolbarKey()).map(String::trim)
                .filter(value -> !value.isEmpty());
        if (address.isEmpty()) {
            return PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ADDRESS_MISSING);
        }
        URI uri = plainHttps(address.get());
        if (uri == null || uri.getRawQuery() != null || uri.getRawPath() == null
                || !PLAIN_PATH.matcher(uri.getRawPath()).matches()) {
            return PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ADDRESS_INVALID);
        }
        if (!trustRoots.isAllowedViewletUrl(address.get())) {
            return PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ORIGIN_NOT_ALLOWED);
        }
        // The issuer is refused with a query, as DhdrEndpointResolver refuses it for a search.
        Optional<String> issuer = values.toolbarValue(settings.fhirIssuerToolbarKey()).map(String::trim)
                .filter(value -> {
                    URI parsed = plainHttps(value);
                    return parsed != null && parsed.getRawQuery() == null;
                });
        if (issuer.isEmpty()) {
            return PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.ISSUER_MISSING);
        }
        if (values.authzid() == null) {
            return PcoiViewletLaunch.unusable(PcoiViewletLaunch.Problem.AUTHORIZATION_MISSING);
        }
        String origin = OneIdDeploymentTrustRoots.extractCanonicalHttpsOrigin(address.get());
        String path = uri.getRawPath().isEmpty() ? "/" : uri.getRawPath();
        String launchUrl = origin + path
                + "?launch=" + encode(hubTopic)
                + "&iss=" + encode(issuer.get())
                + "&inheritanceID=" + encode(values.authzid());
        return PcoiViewletLaunch.of(origin, path, launchUrl);
    }

    /** An absolute HTTPS address without user information or fragment, or {@code null}. */
    // FindSecBugs IMPROPER_UNICODE: The scheme of a parsed java.net.URI, which admits only ASCII scheme letters, so no other character folds to https; the address must also match an allowed viewlet origin. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "the scheme of a parsed java.net.URI, which admits only ASCII scheme letters, so no other character folds to https; the address must also match an allowed viewlet origin")
    private static URI plainHttps(String value) {
        if (value.length() > MAX_ADDRESS) {
            return null;
        }
        try {
            URI uri = new URI(value);
            if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null) {
                return null;
            }
            return uri;
        } catch (URISyntaxException notAnAddress) {
            return null;
        }
    }

    private static String encode(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
