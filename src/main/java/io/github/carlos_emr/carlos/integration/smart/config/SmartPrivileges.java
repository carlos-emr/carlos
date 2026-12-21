/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.smart.config;

/**
 * RBAC security object names for SMART-on-FHIR v2.0, OntarioMD Contextual Launch, and
 * Ontario eReferral-eConsult.
 *
 * @since 2026-12-21
 */
public final class SmartPrivileges {

    /** Clinical eReferral / eConsult access object. */
    public static final String EREFERRAL_CLINICAL = "_ereferral";

    /** Alias for {@link #EREFERRAL_CLINICAL}. */
    public static final String EREFERRAL = EREFERRAL_CLINICAL;

    /** Administrative eReferral / eConsult configuration object. */
    public static final String EREFERRAL_ADMIN = "_admin.ereferral";

    /** Administrative SMART-on-FHIR v2.0 client and signing-key management object. */
    public static final String SMART_ADMIN = "_admin.smart";

    /** Chart/patient demographic object checked for #3903 patient-chart authorization. */
    public static final String DEMOGRAPHIC = "_demographic";

    private SmartPrivileges() {
    }
}
