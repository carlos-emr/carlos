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
import java.util.ArrayList;
import java.util.List;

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

    private static final String CONSULTATIONS = "_con";
    private static final String DOCUMENTS = "_edoc";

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
     * Asks {@link #hasPatientChartAccess} for many patients with a few queries.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNos      List patients to check
     * @return List the patients whose chart the clinician may open, in the same order
     * @throws RuntimeException when the rights cannot be read, because leaving patients out would look like there are
     *                          none
     */
    public static List<Integer> withPatientChartAccess(
            SecurityInfoManager securityInfoManager, LoggedInInfo loggedInInfo, List<Integer> demographicNos) {
        List<String> objects = new ArrayList<>();
        objects.add(DEMOGRAPHIC);
        for (Integer demographicNo : demographicNos) {
            objects.add(DEMOGRAPHIC + "$" + demographicNo);
            objects.add("_eChart$" + demographicNo);
        }
        SecurityInfoManager.PrivilegeSnapshot access = securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
        return demographicNos.stream()
                .filter(demographicNo -> access.hasPrivilegeOrThrow(
                        DEMOGRAPHIC, SecurityInfoManager.READ, String.valueOf(demographicNo))
                        && access.isAllowedAccessToPatientRecord(demographicNo))
                .toList();
    }

    /**
     * Checks the right that the CARLOS pages with the same data ask for. An application never sees more than its
     * user, so this comes on top of the scope of its token and of {@link #hasPatientChartAccess}.
     *
     * <p>Referral data needs the right to consultations or to eReferrals. Either can be taken away for one patient,
     * as in {@code _con$42}. The other one does not make up for that, because it opens the same records.</p>
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo the user of the application
     * @param resourceType        String FHIR resource type
     * @param demographicNo       Integer the patient whose records are read, or {@code null} to ask whether the user
     *                            may read records of this type at all
     * @return boolean whether the user may read them
     */
    public static boolean mayReadResourceType(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            String resourceType,
            Integer demographicNo) {
        List<String> rights = switch (resourceType) {
            case "DocumentReference" -> List.of(DOCUMENTS);
            case "ServiceRequest", "Task", "Appointment", "Communication", "QuestionnaireResponse" ->
                    List.of(EREFERRAL, CONSULTATIONS);
            default -> List.of();
        };
        if (rights.isEmpty()) {
            return true;
        }
        List<String> objects = new ArrayList<>(rights);
        if (demographicNo != null) {
            rights.forEach(right -> objects.add(right + "$" + demographicNo));
        }
        SecurityInfoManager.PrivilegeSnapshot access = securityInfoManager.readOnlySnapshot(loggedInInfo, objects);
        List<String> held = rights.stream()
                .filter(right -> access.hasPrivilege(right, SecurityInfoManager.READ, null)).toList();
        return !held.isEmpty() && (demographicNo == null || held.stream().allMatch(right ->
                access.hasPrivilege(right, SecurityInfoManager.READ, String.valueOf(demographicNo))));
    }
}
