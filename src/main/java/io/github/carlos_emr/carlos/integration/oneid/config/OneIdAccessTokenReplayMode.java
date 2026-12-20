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
package io.github.carlos_emr.carlos.integration.oneid.config;

/**
 * Replay prevention contract for broker-issued access tokens ({@code DC_GR_10}).
 *
 * <p>{@link #OPAQUE} is intentionally refused activation until Ontario Health's supported opaque
 * token replay/introspection contract is explicitly verified and implemented.</p>
 *
 * @since 2026-12-05
 */
public enum OneIdAccessTokenReplayMode {
    /** Default: JWT access token carrying a unique {@code jti} atomically recorded in {@code oneid_consumed_token_jti}. */
    JWT_JTI,
    /** Unsupported for activation: opaque access tokens lacking verifiable {@code jti} replay guarantees. */
    OPAQUE
}
