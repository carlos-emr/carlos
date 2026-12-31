/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.utility;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;

/**
 * Patient-specific privilege and record-access boundary for chart and registry actions.
 *
 * @since 2026-10-24
 */
public final class PatientRecordAccess {
    private PatientRecordAccess() { }

    /**
     * Check both chart lockouts once per patient in a read-only listing. The caller must
     * separately enforce the module and provider permissions for that listing.
     */
    public static Set<Integer> unlockedPatients(SecurityInfoManager security, LoggedInInfo login,
                                                Collection<Integer> patients) {
        Set<Integer> ids = new LinkedHashSet<>();
        if (login == null) return ids;
        for (Integer id : patients) {
            if (id != null && id > 0) ids.add(id);
        }
        if (ids.isEmpty()) return ids;
        var objects = new ArrayList<String>(ids.size() * 2);
        for (Integer id : ids) {
            objects.add("_demographic$" + id);
            objects.add("_eChart$" + id);
        }
        var snapshot = security.readOnlySnapshot(login, objects);
        ids.removeIf(id -> !snapshot.isAllowedAccessToPatientRecord(id));
        return ids;
    }

    /**
     * Validates that {@code demographicNo} is already a canonical positive base-10 ASCII integer
     * (no leading zeros, no {@code +}/{@code -} sign, no whitespace, no commas, and within positive
     * 32-bit {@code int} range).
     *
     * @param demographicNo String candidate patient identifier
     * @return String the validated canonical identifier, or {@code null} if non-canonical or invalid
     */
    public static String canonicalizePositiveDemographicNo(String demographicNo) {
        if (demographicNo == null || demographicNo.isEmpty()) {
            return null;
        }
        char first = demographicNo.charAt(0);
        if (first < '1' || first > '9') {
            return null;
        }
        for (int i = 1; i < demographicNo.length(); i++) {
            char c = demographicNo.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        try {
            int parsed = Integer.parseInt(demographicNo);
            return parsed > 0 ? demographicNo : null;
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * Requires both the operation's privilege and access to this patient's record. Strictly
     * validates that {@code patient} is already a canonical positive base-10 integer string
     * (rejecting leading zeros, {@code +} signs, whitespace, and embedded commas) before invoking
     * {@link SecurityInfoManager#hasPrivilege} and {@link SecurityInfoManager#isAllowedAccessToPatientRecord}.
     *
     * @param security SecurityInfoManager the authorization service
     * @param login LoggedInInfo the authenticated provider; null is refused
     * @param patient String the canonical positive Integer patient identifier
     * @param object String the security object required for the operation
     * @param right String the required privilege, such as {@code r} or {@code w}
     * @throws SecurityException if the login, privilege or patient record access is missing
     * @throws NumberFormatException if patient is not a canonical positive base-10 Integer
     */
    public static void require(SecurityInfoManager security, LoggedInInfo login, String patient,
                               String object, String right) {
        if (login == null) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
        String canonicalPatient = canonicalizePositiveDemographicNo(patient);
        if (canonicalPatient == null) {
            throw new NumberFormatException("Invalid canonical patient identifier");
        }
        if (!security.hasPrivilege(login, object, right, canonicalPatient)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
        if (!security.isAllowedAccessToPatientRecord(login, Integer.valueOf(canonicalPatient))) {
            throw new SecurityException("Patient record access denied");
        }
    }

    /**
     * Enforces canonical patient-record access when {@code rawDemoNo} is non-empty, or general
     * object privilege when {@code rawDemoNo} is {@code null}/empty, throwing
     * {@link SecurityException} on non-canonical patient aliases, missing privileges, or lockouts.
     *
     * @param security  SecurityInfoManager the authorization service
     * @param login     LoggedInInfo the authenticated provider; {@code null} is refused
     * @param rawDemoNo String optional raw {@code demographic_no} parameter
     * @param object    String the security object required for the operation
     * @param right     String the required privilege, such as {@code r} or {@code w}
     * @throws SecurityException if {@code rawDemoNo} is non-canonical or authorization fails
     */
    public static void requireCanonicalOrGeneral(SecurityInfoManager security, LoggedInInfo login,
                                                 String rawDemoNo, String object, String right) {
        if (rawDemoNo != null && !rawDemoNo.isEmpty()) {
            String canonicalDemoNo = canonicalizePositiveDemographicNo(rawDemoNo);
            if (canonicalDemoNo == null) {
                throw new SecurityException("missing required sec object (" + object + ")");
            }
            require(security, login, canonicalDemoNo, object, right);
        } else if (!security.hasPrivilege(login, object, right, null)) {
            throw new SecurityException("missing required sec object (" + object + ")");
        }
    }
}
