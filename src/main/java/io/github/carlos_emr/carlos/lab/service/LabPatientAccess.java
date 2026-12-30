/* Copyright (c) 2026 CARLOS Contributors. GPL-3.0-or-later. */
package io.github.carlos_emr.carlos.lab.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.lab.ca.on.LabResultData;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/** Patient locks for lab reads, resolved from the lab's source-specific routing rows. */
public final class LabPatientAccess {
    private LabPatientAccess() { }

    public static Integer positiveIdentity(String value) {
        if (value == null || !value.matches("\\d{1,10}")) return null;
        try {
            int identity = Integer.parseInt(value);
            return identity > 0 ? identity : null;
        } catch (NumberFormatException invalid) { return null; }
    }

    public static void requirePatient(SecurityInfoManager security, LoggedInInfo info, int demographicNo) {
        if (demographicNo > 0 && !security.isAllowedAccessToPatientRecord(info, demographicNo)) {
            throw new SecurityException("access to patient record is restricted");
        }
    }

    /**
     * Applies the patient lock to a page's optional, caller-supplied patient parameter before the
     * page reads that patient's lab values. Absent values, the legacy "null"/"undefined" sentinels
     * and 0 (the unassigned-lab bucket) name no patient and stay behind the caller's global gate.
     *
     * @param demographic raw request value
     * @return false when a supplied value is not a patient identity, so the caller answers 400
     * @throws SecurityException when the named patient's record is locked for the caller
     */
    public static boolean requireRequestedPatient(SecurityInfoManager security, LoggedInInfo info, String demographic) {
        if (demographic == null || demographic.isEmpty() || "null".equals(demographic)
                || "undefined".equals(demographic) || "0".equals(demographic)) return true;
        Integer demographicNo = positiveIdentity(demographic);
        if (demographicNo == null) return false;
        requirePatient(security, info, demographicNo);
        return true;
    }

    public static boolean isAllowedLab(SecurityInfoManager security, PatientLabRoutingDao routings,
            LoggedInInfo info, int labNo, String labType) {
        // A source is part of a lab identity: HL7 and BCP can reuse the same lab number.
        List<PatientLabRouting> owners = routings.findByLabNoAndLabType(labNo, labType);
        if (owners == null) throw new SecurityException("lab ownership could not be resolved");
        for (PatientLabRouting owner : owners) {
            if (owner == null) throw new SecurityException("lab ownership could not be resolved");
            Integer demographic = owner.getDemographicNo();
            if (demographic != null && demographic > 0
                    && !security.isAllowedAccessToPatientRecord(info, demographic)) return false;
        }
        // Unmatched lab inbox access still uses the caller's existing global _lab read gate.
        return true;
    }

    public static void requireLab(SecurityInfoManager security, PatientLabRoutingDao routings,
            LoggedInInfo info, int labNo, String labType) {
        if (!isAllowedLab(security, routings, info, labNo, labType)) {
            throw new SecurityException("access to patient record is restricted");
        }
    }

    /**
     * The patient to name in the audit log for a lab: the one it is filed under, whatever patient the
     * request names, so that the entry appears in that patient's audit trail.
     *
     * @return the patient's number, or {@code null} for a lab that is not matched to a patient
     */
    public static String auditPatient(PatientLabRoutingDao routings, int labNo, String labType) {
        String patient = null;
        List<PatientLabRouting> owners = routings.findByLabNoAndLabType(labNo, labType);
        if (owners != null) {
            for (PatientLabRouting owner : owners) {
                Integer demographic = owner == null ? null : owner.getDemographicNo();
                if (demographic != null && demographic > 0) patient = demographic.toString();
            }
        }
        return patient;
    }

    /**
     * Authorizes the other versions a display page reads beside a selected report that the caller
     * has already passed through {@link #requireLab}: version links, acknowledgement history and
     * comments. {@code versions} must be the same server-resolved chain the page itself uses, never
     * a request value. Empty entries (a legacy empty chain) name no report and are skipped.
     *
     * @return false when a resolved version is not a lab identity, so the caller answers 400
     * @throws SecurityException when any version belongs to a locked patient
     */
    public static boolean requireOtherVersions(SecurityInfoManager security, PatientLabRoutingDao routings,
            LoggedInInfo info, int selectedLabNo, String versions, String labType) {
        if (versions == null) return true;
        Set<Integer> checked = new LinkedHashSet<>();
        checked.add(selectedLabNo);
        for (String version : versions.split(",", -1)) {
            if (version.isEmpty()) continue;
            Integer versionNo = positiveIdentity(version);
            if (versionNo == null) return false;
            if (checked.add(versionNo)) requireLab(security, routings, info, versionNo, labType);
        }
        return true;
    }

    /** Preflight every selected version before a forwarded JSP parses its first report. */
    public static void requireLabs(SecurityInfoManager security, PatientLabRoutingDao routings,
            LoggedInInfo info, String[] labIds, String labType) {
        if (labIds == null || labIds.length == 0) throw new IllegalArgumentException("Missing lab identity");
        Set<Integer> checked = new LinkedHashSet<>();
        for (String labId : labIds) {
            Integer labNo = positiveIdentity(labId);
            if (labNo == null) throw new IllegalArgumentException("Invalid lab identity");
            if (checked.add(labNo)) requireLab(security, routings, info, labNo, labType);
        }
    }

    private record Report(String type, int number) { }

    /**
     * Filter by every stored owner of the actual report, preserving list order and duplicates.
     * The caller's global lab gate still covers reports without a patient. Rows with
     * an invalid segment ID or no lab type are dropped.
     *
     * @param results {@code List<LabResultData>} to check before grouping or rendering
     * @param security SecurityInfoManager providing the request's patient privileges
     * @param routings PatientLabRoutingDao providing source-specific ownership
     * @param info LoggedInInfo for the requesting user
     * @return {@code ArrayList<LabResultData>} containing only rows with no locked owner
     * @throws SecurityException if a null DAO result prevents resolution of ownership
     * @since 2026-12-29
     */
    public static ArrayList<LabResultData> visibleResults(List<LabResultData> results,
            SecurityInfoManager security, PatientLabRoutingDao routings, LoggedInInfo info) {
        Map<String, Set<Integer>> bySource = new HashMap<>();
        for (LabResultData lab : results) {
            Integer labNo = positiveIdentity(lab.segmentID);
            if (labNo != null && lab.labType != null) {
                bySource.computeIfAbsent(lab.labType, ignored -> new LinkedHashSet<>()).add(labNo);
            }
        }

        Map<Report, Set<Integer>> owners = new HashMap<>();
        bySource.forEach((type, numbers) -> {
            var routes = routings.findDemographicNosByLabTypeAndLabNos(type, numbers);
            if (routes == null) throw new SecurityException("lab ownership could not be resolved");
            routes.forEach((number, patients) -> owners.put(new Report(type, number), patients));
        });
        Set<Integer> locked = lockedPatients(owners, security, info);

        ArrayList<LabResultData> visible = new ArrayList<>();
        for (LabResultData lab : results) {
            Integer labNo = positiveIdentity(lab.segmentID);
            if (labNo == null || lab.labType == null) continue;
            var patients = owners.getOrDefault(new Report(lab.labType, labNo), Set.of());
            if (!Collections.disjoint(patients, locked)) continue;
            cachePatientMatch(lab, patients);
            visible.add(lab);
        }
        return visible;
    }

    private static Set<Integer> lockedPatients(Map<Report, Set<Integer>> owners,
            SecurityInfoManager security, LoggedInInfo info) {
        Set<Integer> patients = new HashSet<>();
        for (var links : owners.values()) {
            for (Integer patient : links) {
                if (patient != null && patient > 0) patients.add(patient);
            }
        }
        if (patients.isEmpty()) return patients;
        Set<String> objects = new HashSet<>();
        for (Integer patient : patients) {
            objects.add("_demographic$" + patient);
            objects.add("_eChart$" + patient);
        }
        var snapshot = security.readOnlySnapshot(info, objects);
        patients.removeIf(snapshot::isAllowedAccessToPatientRecord);
        return patients;
    }

    private static void cachePatientMatch(LabResultData lab, Set<Integer> owners) {
        if (lab.isMatchedToPatient != null || LabResultData.DOCUMENT.equals(lab.labType)
                || LabResultData.HRM.equals(lab.labType)) return;
        boolean matched = false;
        boolean unmatched = false;
        for (Integer patient : owners) {
            if (patient == null || patient == 0) unmatched = true;
            else matched = true;
        }
        // Only a mix of linked and unlinked routes makes the colour depend on which row
        // findDemographics returns first. Leave those few to the original lazy lookup.
        if (!matched || !unmatched) lab.isMatchedToPatient = matched;
    }
}
