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

import io.github.carlos_emr.carlos.integration.oneid.config.OneIdDeploymentTrustRoots;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.TreeSet;

/**
 * The origins the DHDR page may frame (plan section 10): the server's viewlet allowlist,
 * {@code oneid.viewlet.allowedOrigins}, and the ONE ID authorisation origin of the active profile.
 *
 * <p>The ONE ID origin is listed because the developer guide says the viewlet signs in to ONE ID
 * itself, re-using the browser's ONE ID session; if it does that by navigating the frame, a policy
 * without that origin would leave the frame blank. It is listed only when it is also in the
 * server's ONE ID allowlist, so no origin reaches the policy from the database alone.</p>
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrFramePolicyResolver {

    private static final Logger LOGGER = LogManager.getLogger(DhdrFramePolicyResolver.class);

    private final OneIdDeploymentTrustRoots trustRoots;
    private final OneIdProfileRuntimeLoader profileLoader;

    /**
     * @param trustRoots    OneIdDeploymentTrustRoots the server's allowlists
     * @param profileLoader OneIdProfileRuntimeLoader the active ONE ID profile
     */
    public DhdrFramePolicyResolver(OneIdDeploymentTrustRoots trustRoots, OneIdProfileRuntimeLoader profileLoader) {
        this.trustRoots = Objects.requireNonNull(trustRoots, "trustRoots");
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
    }

    /**
     * @return List&lt;String&gt; the HTTPS origins the page may frame, sorted; empty when none is allowed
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
            // The page still opens; only a viewlet that signs in by navigating its frame is affected.
            LOGGER.warn("ONE ID authorisation origin could not be read: {}", unreadable.getClass().getName());
            return Optional.empty();
        }
    }
}
