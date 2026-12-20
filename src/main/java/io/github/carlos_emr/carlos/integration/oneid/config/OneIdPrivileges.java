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
 * Canonical non-inheriting security object names enforced via {@code SecurityInfoManager} for
 * Ontario ONE ID identity and ONE Access Provider Gateway operations.
 *
 * @since 2026-12-05
 */
public final class OneIdPrivileges {

    /** Clinician self-service linking, step-up, direct login, UAO selection, and gateway eligibility. */
    public static final String USE = "_oneid.use";

    /** Identity and gateway configuration draft/validate/activate administration. */
    public static final String ADMIN_CONFIG = "_admin.oneid.config";

    /** Read-only access to redacted ONE ID security audit and PHI-free gateway transaction logs. */
    public static final String ADMIN_AUDIT = "_admin.oneid.audit";

    /** Supervised enrollment verification, emergency unlink recovery, and outbox retry (unseeded by default). */
    public static final String ADMIN_RECOVERY = "_admin.oneid.recovery";

    private OneIdPrivileges() {
    }
}
