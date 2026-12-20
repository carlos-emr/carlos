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
 * Expected JWE encryption requirement for incoming ONE ID {@code id_token} values.
 *
 * <p>When set to {@link #REQUIRED}, unencrypted JWS tokens are rejected without downgrade.</p>
 *
 * @since 2026-12-05
 */
public enum OneIdJweMode {
    /** Incoming {@code id_token} is a signed JWS. */
    NONE,
    /** Incoming {@code id_token} must be an encrypted JWE wrapping a signed inner JWS. */
    REQUIRED
}
