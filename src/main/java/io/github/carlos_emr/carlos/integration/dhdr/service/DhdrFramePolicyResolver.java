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
import io.github.carlos_emr.carlos.integration.pcoi.PcoiFramePolicyResolver;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

/**
 * The origins the DHDR page may frame (plan section 10): extends the shared
 * {@link PcoiFramePolicyResolver}, combining {@code oneid.viewlet.allowedOrigins} and the ONE ID
 * authorisation origin of the active profile.
 *
 * @since 2026-12-08
 */
@Service
@Lazy
public class DhdrFramePolicyResolver extends PcoiFramePolicyResolver {

    /**
     * @param trustRoots    OneIdDeploymentTrustRoots the server's allowlists
     * @param profileLoader OneIdProfileRuntimeLoader the active ONE ID profile
     */
    public DhdrFramePolicyResolver(OneIdDeploymentTrustRoots trustRoots, OneIdProfileRuntimeLoader profileLoader) {
        super(trustRoots, profileLoader);
    }
}
