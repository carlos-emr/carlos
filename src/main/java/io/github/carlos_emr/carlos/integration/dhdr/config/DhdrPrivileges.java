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
package io.github.carlos_emr.carlos.integration.dhdr.config;

/**
 * The security object names of the Ontario DHDR administration pages, checked through
 * {@code SecurityInfoManager}. The clinical DHDR routes use the prescription object, {@code _rx}.
 *
 * <p>Both are seeded and granted to the {@code admin} role by the Ontario migration
 * {@code V1.0.84__dhdr_integration.sql}; {@code DhdrPrivilegesUnitTest} checks that.</p>
 *
 * @since 2026-12-08
 */
public final class DhdrPrivileges {

    /** Reading and changing the DHDR settings. */
    public static final String ADMIN_CONFIG = "_admin.dhdr.config";

    /** Reading the DHDR transaction log and the temporary consent unblock report. */
    public static final String ADMIN_AUDIT = "_admin.dhdr.audit";

    private DhdrPrivileges() {
    }
}
