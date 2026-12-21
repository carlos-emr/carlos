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
package io.github.carlos_emr.carlos.integration.olis.config;

/**
 * Security object identifiers used for RBAC privilege checks across the OntarioMD OLIS module.
 *
 * @since 2026-12-20
 */
public final class OlisPrivileges {

    /** Clinical laboratory result access object required for OLIS patient queries. */
    public static final String LAB = "_lab";

    /** Clinical OLIS patient query privilege object. */
    public static final String OLIS = "_olis";

    /** Administrative OLIS configuration, credential vault, polling, and nomenclature object. */
    public static final String ADMIN_OLIS = "_admin.olis";

    /** OAuth2 SMART/ONE ID scope required for OLIS FHIR R4 Provider Query access. */
    public static final String FHIR_OBSERVATION_READ_SCOPE = "user/Observation.read";

    private OlisPrivileges() {
    }
}
