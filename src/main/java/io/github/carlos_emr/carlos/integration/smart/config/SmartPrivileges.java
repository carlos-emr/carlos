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

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DemographicDao;
import io.github.carlos_emr.carlos.commn.dao.DemographicMergedDao;
import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import java.util.ArrayList;
import java.util.List;

/**
 * RBAC security object names and shared authorization predicates for SMART-on-FHIR v2.0,
 * OntarioMD Contextual Launch, and Ontario eReferral-eConsult.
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
     * Checks that the clinician may launch on an existing, unmerged chart. Repeat this check
     * when consent is submitted because a patient may have been merged while the page was open.
     *
     * @param securityInfoManager chart privilege evaluator
     * @param caseManagementManager program-domain evaluator
     * @param demographicDao patient lookup
     * @param demographicMergedDao current merge links
     * @param staff authenticated clinician
     * @param demographicNo requested patient number
     * @return true if the clinician may use this chart as the launch context
     */
    public static boolean hasLaunchChartAccess(
            SecurityInfoManager securityInfoManager,
            CaseManagementManager caseManagementManager,
            DemographicDao demographicDao,
            DemographicMergedDao demographicMergedDao,
            LoggedInInfo staff,
            Integer demographicNo) {
        return hasPatientChartAccess(securityInfoManager, staff, demographicNo)
                && isInProgramDomain(caseManagementManager, staff.getLoggedInProviderNo(), demographicNo)
                && findCurrentChart(demographicDao, demographicMergedDao, demographicNo) != null;
    }

    /** Returns the live chart after privilege checks, or null if missing, merged or unverifiable. */
    public static Demographic findCurrentChart(
            DemographicDao demographicDao, DemographicMergedDao demographicMergedDao, Integer demographicNo) {
        if (demographicDao == null || demographicMergedDao == null || demographicNo == null || demographicNo <= 0) {
            return null;
        }
        Demographic chart = demographicDao.getDemographicById(demographicNo);
        return chart == null || isMergedChart(demographicMergedDao, chart) ? null : chart;
    }

    /**
     * Side-effect-free variant of {@link #hasPatientChartAccess} for multi-patient list discovery
     * (such as clinic-wide workqueue filtering) so inspecting rows for restricted patients never
     * mutates {@code session.accountLocked}.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} only when both read-only chart privilege and patient lockout permit access
     */
    public static boolean hasPatientChartAccessReadOnly(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        if (securityInfoManager == null || loggedInInfo == null
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        return securityInfoManager.hasPrivilegeReadOnly(loggedInInfo, DEMOGRAPHIC, "r", String.valueOf(demographicNo))
                && securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo);
    }

    /**
     * Returns {@code true} when CARLOS's CAISI program-domain chart boundary is enforced.
     *
     * @return boolean {@code true} when program domains restrict eChart/clinical access
     */
    public static boolean isProgramDomainEnforced() {
        CarlosProperties props = CarlosProperties.getInstance();
        return props.isProgramsEnabled()
                && !"true".equals(props.getProperty("program_domain.show_echart", "false"));
    }

    /**
     * Evaluates CAISI program-domain isolation, failing closed whenever program domains are
     * enforced and {@code caseManagementManager}, {@code providerNo}, or {@code demographicNo} is
     * unavailable or denies access.
     *
     * @param caseManagementManager CaseManagementManager CAISI program-domain evaluator
     * @param providerNo            String clinician provider number
     * @param demographicNo         Integer target patient demographic number
     * @return boolean {@code true} if program domains are disabled or the patient is in the provider's domain
     */
    public static boolean isInProgramDomain(
            CaseManagementManager caseManagementManager,
            String providerNo,
            Integer demographicNo) {
        if ("true".equals(CarlosProperties.getInstance().getProperty("program_domain.show_echart", "false"))) {
            return true;
        }
        if (caseManagementManager == null) {
            return !isProgramDomainEnforced();
        }
        if (providerNo == null || providerNo.isBlank()
                || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        return caseManagementManager.isClientInProgramDomain(providerNo.trim(), String.valueOf(demographicNo));
    }

    /**
     * Checks whether a patient demographic record is a merged child chart via either CARLOS's
     * canonical {@code demographic_merged} table ({@link DemographicMergedDao}) or an explicit
     * {@code patientStatus = "MERGED"} marker.
     *
     * @param demographicMergedDao DemographicMergedDao canonical merge lookup DAO
     * @param demo                 Demographic patient entity
     * @return boolean {@code true} if the demographic record is a merged child chart
     */
    public static boolean isMergedChart(DemographicMergedDao demographicMergedDao, Demographic demo) {
        return demo != null && (hasMergedStatus(demo)
                || isMergedChart(demographicMergedDao, demo.getDemographicNo()));
    }

    /** Checks the legacy marker independently when current merge links are loaded in bulk. */
    public static boolean hasMergedStatus(Demographic demo) {
        return demo != null && demo.getPatientStatus() != null
                && com.google.common.base.Ascii.equalsIgnoreCase("MERGED", demo.getPatientStatus().trim());
    }

    /**
     * Checks whether {@code demographicNo} has an active non-deleted merge row in
     * {@code demographic_merged}.
     *
     * @param demographicMergedDao DemographicMergedDao canonical merge lookup DAO
     * @param demographicNo        Integer patient demographic number
     * @return boolean {@code true} if {@code demographicNo} is a merged child chart
     */
    public static boolean isMergedChart(DemographicMergedDao demographicMergedDao, Integer demographicNo) {
        if (demographicMergedDao == null || demographicNo == null || demographicNo <= 0) {
            return false;
        }
        var merged = demographicMergedDao.findCurrentByDemographicNo(demographicNo);
        return merged != null && !merged.isEmpty();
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
        return referralAccess(securityInfoManager, loggedInInfo, demographicNo, "r", false);
    }

    /**
     * Side-effect-free variant of {@link #hasEReferralReadAccess} for clinic-wide workqueue filtering.
     *
     * @param securityInfoManager SecurityInfoManager privilege evaluator
     * @param loggedInInfo        LoggedInInfo clinician session context
     * @param demographicNo       Integer target patient demographic number
     * @return boolean {@code true} when read-only {@code _ereferral r} or {@code _con r} is granted
     */
    public static boolean hasEReferralReadAccessReadOnly(
            SecurityInfoManager securityInfoManager,
            LoggedInInfo loggedInInfo,
            Integer demographicNo) {
        return referralAccess(securityInfoManager, loggedInInfo, demographicNo, "r", true);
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
        return referralAccess(securityInfoManager, loggedInInfo, demographicNo, "w", false);
    }

    /** Patient-specific denials also take precedence in the workqueue's batch of read-only decisions. */
    public static boolean hasEReferralReadAccessOrThrow(SecurityInfoManager.PrivilegeSnapshot access, int patient) {
        return patient > 0 && !referralReadDenied(access, patient)
                && (access.hasPrivilegeOrThrow(CON, SecurityInfoManager.READ, Integer.toString(patient))
                    || access.hasPrivilegeOrThrow(EREFERRAL, SecurityInfoManager.READ, Integer.toString(patient)));
    }

    private static boolean referralReadDenied(SecurityInfoManager.PrivilegeSnapshot access, int patient) {
        return access.hasPatientDenialOrThrow(CON, SecurityInfoManager.READ, patient)
                || access.hasPatientDenialOrThrow(EREFERRAL, SecurityInfoManager.READ, patient);
    }

    /** Write affordances must respect both patient overrides without locking a listing session. */
    public static boolean hasEReferralWriteAccessReadOnly(SecurityInfoManager manager, LoggedInInfo info, Integer patient) {
        return referralAccess(manager, info, patient, "w", true);
    }

    private static boolean referralAccess(SecurityInfoManager manager, LoggedInInfo info, Integer patient,
                                          String privilege, boolean readOnly) {
        if (manager == null || info == null || patient == null || patient <= 0
                || manager.hasPatientDenial(info, CON, privilege, patient, !readOnly)
                || manager.hasPatientDenial(info, EREFERRAL, privilege, patient, !readOnly)) {
            return false;
        }
        String id = patient.toString();
        if (readOnly) {
            return manager.hasPrivilegeReadOnly(info, EREFERRAL, privilege, id)
                    || manager.hasPrivilegeReadOnly(info, CON, privilege, id);
        }
        return manager.hasPrivilege(info, EREFERRAL, privilege, id)
                || manager.hasPrivilege(info, CON, privilege, id);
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
            case "DocumentReference" -> List.of(EDOC);
            case "ServiceRequest", "Task", "Appointment", "Communication", "QuestionnaireResponse" ->
                    List.of(EREFERRAL, CON);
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
        if (demographicNo != null && rights.contains(EREFERRAL) && referralReadDenied(access, demographicNo)) {
            return false;
        }
        List<String> held = rights.stream()
                .filter(right -> access.hasPrivilege(right, SecurityInfoManager.READ, null)).toList();
        return !held.isEmpty() && (demographicNo == null || held.stream().allMatch(right ->
                access.hasPrivilege(right, SecurityInfoManager.READ, String.valueOf(demographicNo))));
    }
}
