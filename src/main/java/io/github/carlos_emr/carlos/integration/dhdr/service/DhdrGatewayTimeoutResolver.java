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

import io.github.carlos_emr.carlos.integration.oneid.gateway.OneAccessGatewayConfig;
import io.github.carlos_emr.carlos.integration.oneid.service.OneIdProfileRuntimeLoader;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.util.Objects;
import java.util.OptionalInt;

/**
 * The gateway read timeout in force for DHDR (plan section 13, OAG03.02). DHDR has no timeout of
 * its own: the active ONE ID profile's gateway read timeout applies to DHDR calls, context
 * service calls and the viewlet's load wait. The settings page shows the value and warns while
 * it is under {@value #RECOMMENDED_MINIMUM_SECONDS} seconds, the period Ontario Health's gateway
 * specification gives.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrGatewayTimeoutResolver {

    /** The read timeout Ontario Health's gateway specification gives. */
    public static final int RECOMMENDED_MINIMUM_SECONDS = 60;

    private static final Logger LOGGER = LogManager.getLogger(DhdrGatewayTimeoutResolver.class);

    private final OneIdProfileRuntimeLoader profileLoader;

    /**
     * @param profileLoader OneIdProfileRuntimeLoader the active ONE ID profile
     */
    public DhdrGatewayTimeoutResolver(OneIdProfileRuntimeLoader profileLoader) {
        this.profileLoader = Objects.requireNonNull(profileLoader, "profileLoader");
    }

    /**
     * @return OptionalInt the read timeout in seconds the gateway client applies, bounded as the
     *         client bounds it; empty when there is no active ONE ID profile or it cannot be read
     */
    public OptionalInt readTimeoutSeconds() {
        try {
            return profileLoader.loadActiveProfile()
                    .map(loaded -> OptionalInt.of(
                            OneAccessGatewayConfig.boundedReadSeconds(loaded.profile().getGatewayReadTimeoutSeconds())))
                    .orElse(OptionalInt.empty());
        } catch (RuntimeException unreadable) {
            LOGGER.warn("ONE ID profile could not be read for the DHDR settings page: {}",
                    unreadable.getClass().getName());
            return OptionalInt.empty();
        }
    }
}
