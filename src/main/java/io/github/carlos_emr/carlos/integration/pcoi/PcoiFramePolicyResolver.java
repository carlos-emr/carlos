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
package io.github.carlos_emr.carlos.integration.pcoi;

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Resolves the sorted CSP {@code frame-src} origins permitted to host the Ontario Health PCOI
 * consent viewlet across provincial EHR integrations (DHDR, OLIS).
 *
 * <p>Combines the server-owned viewlet allowlist ({@code oneid.viewlet.allowedOrigins}) with the
 * active ONE ID profile's authorization origin (strictly filtered through the server's OIDC
 * allowlist so browser-editable database settings can never widen frame origins).</p>
 *
 * @since 2026-12-20
 */
@Service
@Lazy
@Primary
public class PcoiFramePolicyResolver {

    private final Logger logger = LogManager.getLogger(getClass());

    private final OneIdDeploymentTrustRoots trustRoots;
    private final OneIdProfileRuntimeLoader profileLoader;

    /**
     * Constructs the shared frame policy resolver.
     *
     * @param trustRoots    OneIdDeploymentTrustRoots server-owned allowlists
     * @param profileLoader OneIdProfileRuntimeLoader active ONE ID profile loader
     */
    public PcoiFramePolicyResolver(OneIdDeploymentTrustRoots trustRoots, OneIdProfileRuntimeLoader profileLoader) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
    }

    /**
     * Returns the sorted HTTPS origins a page hosting the PCOI viewlet may frame.
     *
     * @return List&lt;String&gt; sorted canonical HTTPS origins; empty when none is configured
     */
    public List<String> frameOrigins() {
        TreeSet<String> origins = new TreeSet<>(trustRoots.getAllowedViewletOrigins());
        authorisationOrigin().ifPresent(origins::add);
        return List.copyOf(origins);
    }

    private Optional<String> authorisationOrigin() {
        try {
            return profileLoader.loadActiveProfile()
                    .map(loaded -> loaded.profile().getAuthorizeUrl())
                    .filter(url -> url != null && trustRoots.isAllowedOidcUrl(url))
                    .map(OneIdDeploymentTrustRoots::extractCanonicalHttpsOrigin);
        } catch (RuntimeException unreadable) {
            logger.warn("ONE ID authorisation origin could not be read: {}", unreadable.getClass().getName());
            return Optional.empty();
        }
    }
}
