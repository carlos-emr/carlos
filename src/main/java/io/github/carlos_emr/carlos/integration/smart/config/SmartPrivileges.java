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

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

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

    /** Stored clinical document object required for FHIR DocumentReference reads/searches. */
    public static final String EDOC = "_edoc";

    /** Clinical consultation object checked alongside {@link #EREFERRAL_CLINICAL} for referral access. */
    public static final String CON = "_con";

    private SmartPrivileges() {
    }

    /**
     * Checks both {@code _demographic} read privilege and #3903 per-patient chart lockout
     * ({@link SecurityInfoManager#isAllowedAccessToPatientRecord}) for a clinician and patient.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} only when both chart privilege and patient lockout permit access
     */
    public static boolean hasPatientChartAccess(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        if (securityInfoManager == null || loggedInInfo == null
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        return securityInfoManager.hasPrivilege(loggedInInfo, DEMOGRAPHIC, "r", String.valueOf(demographicNo))
                && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo);
    }

    /**
     * Checks both global and patient-scoped {@code _edoc r} privileges matching CARLOS's canonical
     * stored-document read gate ({@code IncomingDocumentCapacityResponse}).
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} only when both global and patient-scoped {@code _edoc r} are granted
     */
    public static boolean hasDocumentReadAccess(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        if (securityInfoManager == null || loggedInInfo == null
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        return securityInfoManager.hasPrivilege(loggedInInfo, EDOC, "r", (String) null)
                && securityInfoManager.hasPrivilege(loggedInInfo, EDOC, "r", String.valueOf(demographicNo));
    }

    /**
     * Checks whether the clinician holds Ontario eReferral or consultation read privilege
     * ({@code _ereferral r} or {@code _con r}) for the target patient.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} when {@code _ereferral r} or {@code _con r} is granted
     */
    public static boolean hasEReferralReadAccess(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        if (securityInfoManager == null || loggedInInfo == null
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        String demoStr = String.valueOf(demographicNo);
        return securityInfoManager.hasPrivilege(loggedInInfo, EREFERRAL_CLINICAL, "r", demoStr)
                || securityInfoManager.hasPrivilege(loggedInInfo, CON, "r", demoStr);
    }

    /**
     * Checks whether the clinician holds Ontario eReferral or consultation write privilege
     * ({@code _ereferral w} or {@code _con w}) for the target patient.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} when {@code _ereferral w} or {@code _con w} is granted
     */
    public static boolean hasEReferralWriteAccess(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        if (securityInfoManager == null || loggedInInfo == null
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        String demoStr = String.valueOf(demographicNo);
        return securityInfoManager.hasPrivilege(loggedInInfo, EREFERRAL_CLINICAL, "w", demoStr)
                || securityInfoManager.hasPrivilege(loggedInInfo, CON, "w", demoStr);
    }
}
