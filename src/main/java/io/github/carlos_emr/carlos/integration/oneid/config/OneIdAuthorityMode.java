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
 * Under Authority Of (UAO) authorization source mode ({@code DC_GR_3}, {@code DC_GR_16}, OIDC §3.3.1).
 *
 * @since 2026-12-05
 */
public enum OneIdAuthorityMode {
    /** Clinic-managed local UAO assignments persisted in {@code oneid_uao_authority}. */
    LOCAL_AUTHORIZATION,
    /** Broker-issued Base64 {@code serviceEntitlements} JSON payload containing verified UAO entries. */
    FEDERATION_ENTITLEMENT
}
