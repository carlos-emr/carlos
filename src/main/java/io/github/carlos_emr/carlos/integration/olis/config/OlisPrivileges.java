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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Security object identifiers and clinical RBAC enforcement helpers used across the OntarioMD OLIS module.
 *
 * @since 2026-12-20
 */
public final class OlisPrivileges {

    /** Clinical laboratory result access object required for OLIS patient queries. */
    public static final String LAB = "_lab";

    /** Clinical OLIS patient query privilege object. */
    public static final String OLIS = "_olis";

    /** Demographic chart access object required for patient-scoped OLIS operations. */
    public static final String DEMOGRAPHIC = "_demographic";

    /** Administrative OLIS configuration, credential vault, polling, and nomenclature object. */
    public static final String ADMIN_OLIS = "_admin.olis";

    /** OAuth2 SMART/ONE ID scope required for OLIS FHIR R4 Provider Query access. */
    public static final String FHIR_OBSERVATION_READ_SCOPE = "user/Observation.read";

    private OlisPrivileges() {
    }

    /**
     * Enforces clinical OLIS authorization: {@code _lab} ({@code labRight}), {@code _olis r},
     * and — when {@code demographicNo != null} — {@code _demographic r} plus per-patient chart
     * lockout enforcement via {@link SecurityInfoManager#isAllowedAccessToPatientRecord}.
     *
     * @param securityInfoManager SecurityInfoManager RBAC privilege evaluator
     * @param loggedInInfo        LoggedInInfo authenticated clinician session
     * @param labRight            String required right on {@code _lab} ({@code "r"} or {@code "w"})
     * @param demographicNo       Integer optional patient demographic number (nullable for unscoped views)
     * @throws SecurityException if any required privilege or patient-chart access check fails
     */
    public static void requireClinicalAccess(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            String labRight,
            Integer demographicNo) {
        String demoParam = demographicNo == null ? null : String.valueOf(demographicNo);
        if (loggedInInfo == null
                || !securityInfoManager.hasPrivilege(loggedInInfo, LAB, labRight, demoParam)) {
            throw new SecurityException("missing required sec object (" + LAB + ")");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, OLIS, "r", demoParam)) {
            throw new SecurityException("missing required sec object (" + OLIS + ")");
        }
        if (demographicNo != null
                && (!securityInfoManager.hasPrivilege(loggedInInfo, DEMOGRAPHIC, "r", demoParam)
                        || !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo))) {
            throw new SecurityException("missing required sec object (" + DEMOGRAPHIC + ")");
        }
    }
}
