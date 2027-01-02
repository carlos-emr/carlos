/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.managers;

import java.util.*;
import java.util.function.Function;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege.PrivilegeRow;

import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.model.security.Secuserrole;

import jakarta.servlet.http.HttpSession;

@Service
public class SecurityInfoManagerImpl implements SecurityInfoManager {

    @Autowired
    private SecuserroleDao secUserRoleDao;

    @Autowired
    private SecobjprivilegeDao secobjprivilegeDao;

    @Autowired
    private SecRoleDao secRoleDao;

    @Override
    public boolean isRoleGroup(String group) {
        return ProviderNumberValidator.isRoleName(secRoleDao, OscarRoleObjectPrivilege.normalizeRole(group));
    }

    /** The group a patient-specific privilege row applies to everyone through. */
    static final String EVERYONE = OscarRoleObjectPrivilege.EVERYONE;

    private record ResolvedIdentity(String providerNo, List<String> activeRoles) {
        boolean matchesRow(PrivilegeRow row) {
            String rowRole = row.normalizedRole();
            if (rowRole.isEmpty() || EVERYONE.equals(rowRole)) {
                return false;
            }
            return providerNo.equals(rowRole) || activeRoles.contains(rowRole);
        }
    }

    @Override
    public List<Secuserrole> getRoles(LoggedInInfo loggedInInfo) {
        if (loggedInInfo == null || loggedInInfo.getLoggedInProviderNo() == null) {
            return Collections.emptyList();
        }

        // Only active (activeyn = 1) provider-role assignments grant access; an inactive role
        // must not feed hasPrivilege / isAllowedAccessToPatientRecord / getSecurityObjects.
        return secUserRoleDao.findActiveByProviderNo(loggedInInfo.getLoggedInProviderNo());
    }

    @Override
    public List<Secobjprivilege> getSecurityObjects(LoggedInInfo loggedInInfo) {

        List<String> roleNames = new ArrayList<>();
        for (Secuserrole role : getRoles(loggedInInfo)) {
            roleNames.add(role.getRoleName());
        }
        String providerGroup = OscarRoleObjectPrivilege.providerGroup(this, loggedInInfo.getLoggedInProviderNo());
        if (!providerGroup.isEmpty()) {
            roleNames.add(providerGroup);
        }

        // Include clinic-wide restrictions when enumerating candidates for patient filtering.
        roleNames.add(OscarRoleObjectPrivilege.EVERYONE);
        return secobjprivilegeDao.getByRoles(roleNames);
    }

    @Override
    public boolean hasPrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege, int demographicNo) {
        return hasPrivilege(loggedInInfo, objectName, privilege, String.valueOf(demographicNo));
    }

    /**
     * Checks whether this provider holds the requested privilege on the given security object.
     *
     * <p>Evaluates the provider's active database roles ({@code activeyn = 1}) and provider number
     * through {@link OscarRoleObjectPrivilege#evaluateRows}, enforcing:</p>
     * <ul>
     *   <li>Strict canonical positive integer validation when {@code demographicNo} is supplied.</li>
     *   <li>Patient-specific overrides ({@code objectName$demographicNo}) taking precedence over
     *       general object rules when any patient-specific row matches the provider or roles, plus
     *       {@code _all} read-only ({@code |or|}) and {@code _all} {@code o} lockouts.</li>
     *   <li>Explicit {@code o} ({@code NORIGHTS}) overrides across both general and patient-scoped
     *       checks (per-provider {@code o} at any priority, {@code _all} {@code o}, priority-elevated
     *       role {@code o}, and patient-specific role {@code o}).</li>
     *   <li>Privilege hierarchy {@code x > w > u > r} with independent {@code d} delete.</li>
     * </ul>
     */
    @Override
    public boolean hasPrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege, String demographicNo) {
        return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, true);
    }

    @Override
    public boolean hasPrivilegeReadOnly(LoggedInInfo loggedInInfo, String objectName, String privilege, String demographicNo) {
        return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, false);
    }

    @Override
    public boolean hasPrivilegeOrThrow(LoggedInInfo loggedInInfo, String objectName,
            String privilege, String demographicNo) {
        return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, true,
                resolveIdentity(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);
    }

    @Override
    public boolean hasPrivilegeReadOnlyOrThrow(LoggedInInfo loggedInInfo, String objectName,
            String privilege, String demographicNo) {
        return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, false,
                resolveIdentity(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);
    }

    private boolean evaluatePrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege,
                                      String demographicNo, boolean markAccountLocked) {
        try {
            return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, markAccountLocked,
                    resolveIdentity(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);

        } catch (PatientDirectiveException ex) {
            throw (ex);
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error checking privileges", ex);
        }

        return false;
    }

    private ResolvedIdentity resolveIdentity(LoggedInInfo loggedInInfo) {
        Objects.requireNonNull(loggedInInfo, "loggedInInfo");
        String providerNo = OscarRoleObjectPrivilege.normalizeRole(
                OscarRoleObjectPrivilege.providerGroup(this, loggedInInfo.getLoggedInProviderNo()));
        List<String> roles = new ArrayList<>();
        for (Secuserrole role : getRoles(loggedInInfo)) {
            String normalized = OscarRoleObjectPrivilege.normalizeRole(role.getRoleName());
            if (!normalized.isEmpty()) {
                roles.add(normalized);
            }
        }
        return new ResolvedIdentity(providerNo, List.copyOf(roles));
    }

    /** Uses the same patient policy and session effects with one operation-local role/privilege snapshot. */
    @Override
    public boolean hasDemographicReadPrivileges(LoggedInInfo loggedInInfo, Collection<Integer> demographicNos) {
        if (demographicNos.isEmpty()) return true;
        try {
            Set<Integer> ids = new LinkedHashSet<>(demographicNos);
            ResolvedIdentity identity = resolveIdentity(loggedInInfo);
            List<String> objects = new ArrayList<>();
            objects.add("_demographic");
            for (Integer id : ids) objects.add("_demographic$" + Objects.requireNonNull(id));
            Map<String, Vector<Object>> privileges = OscarRoleObjectPrivilege.getPrivilegeProps(objects);
            for (Integer id : ids) {
                if (!evaluatePrivilege(loggedInInfo, "_demographic", READ, id.toString(), true,
                        identity, privileges::get)) return false;
            }
            return true;
        } catch (PatientDirectiveException ex) {
            throw ex;
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error checking privileges", ex);
            return false;
        }
    }

    /** One operation-local policy snapshot; list discovery must not lock the user's session. */
    @Override
    public Set<Integer> getReadableDemographicIds(LoggedInInfo info, Collection<Integer> demographicNos) {
        Set<Integer> result = new LinkedHashSet<>();
        if (demographicNos.isEmpty()) return result;
        Set<Integer> ids = new LinkedHashSet<>(demographicNos);
        ResolvedIdentity identity = resolveIdentity(info);
        List<String> objects = new ArrayList<>();
        objects.add("_demographic");
        for (Integer id : ids) objects.add("_demographic$" + Objects.requireNonNull(id));
        Map<String, Vector<Object>> privileges = OscarRoleObjectPrivilege.getPrivilegeProps(objects);
        for (Integer id : ids) {
            if (evaluatePrivilege(info, "_demographic", READ, id.toString(), false, identity, privileges::get)) {
                result.add(id);
            }
        }
        return result;
    }

    private boolean evaluatePrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege,
                                      String demographicNo, boolean markAccountLocked, ResolvedIdentity identity,
                                      Function<String, ? extends List<Object>> privilegeLookup) {
        if (StringUtils.isBlank(objectName) || StringUtils.isBlank(privilege)) {
            return false;
        }
        String trimmedObjectName = objectName.trim();
        String normalizedPrivilege = OscarRoleObjectPrivilege.asciiLowerCase(privilege.trim());
        boolean requestingNoRights = NORIGHTS.equals(normalizedPrivilege);

        String canonicalDemoNo = null;
        if (demographicNo != null && !demographicNo.isEmpty()) {
            canonicalDemoNo = OscarRoleObjectPrivilege.canonicalizePositiveDemographicNo(demographicNo);
            if (canonicalDemoNo == null) {
                // Non-canonical numeric aliases ("00123", "+123", " 123") or comma-smuggled IDs
                // ("42,_demographic") must fail closed rather than missing object$N lockouts.
                return false;
            }
        }

        // Each object of a comma-separated list is an alternative, evaluated (and looked up) on its
        // own, with or without a patient: a grant or denial on one never reaches another (#6955).
        if (trimmedObjectName.indexOf(',') >= 0) {
            for (String singleObject : trimmedObjectName.split(",")) {
                String trimmed = singleObject.trim();
                if (!trimmed.isEmpty() && evaluatePrivilege(loggedInInfo, trimmed, privilege,
                        canonicalDemoNo, markAccountLocked, identity, privilegeLookup)) {
                    return true;
                }
            }
            return false;
        }

        if (canonicalDemoNo != null) {
            Boolean decision = patientDecision(loggedInInfo, trimmedObjectName, normalizedPrivilege,
                    canonicalDemoNo, markAccountLocked, identity, privilegeLookup);
            if (decision != null) return decision;
        }

        if (requestingNoRights) {
            return false;
        }

        List<Object> generalVec = privilegeLookup.apply(trimmedObjectName);
        if (generalVec == null || generalVec.size() < 2) {
            return false;
        }
        List<PrivilegeRow> generalRows = OscarRoleObjectPrivilege.extractRows(generalVec, trimmedObjectName);
        return OscarRoleObjectPrivilege.evaluateRows(generalRows, trimmedObjectName,
                identity.providerNo(), identity.activeRoles(), false, normalizedPrivilege);
    }

    @Override
    public boolean hasPatientDenial(LoggedInInfo info, String object, String privilege, int patient, boolean markLocked) {
        return Boolean.FALSE.equals(patientDecision(info, object, privilege, Integer.toString(patient), markLocked,
                resolveIdentity(info), OscarRoleObjectPrivilege::getPrivilegeProp));
    }

    // null means no applicable patient override. A missing global grant is not a patient denial.
    private Boolean patientDecision(LoggedInInfo loggedInInfo, String trimmedObjectName, String normalizedPrivilege,
            String canonicalDemoNo, boolean markAccountLocked, ResolvedIdentity identity,
            Function<String, ? extends List<Object>> privilegeLookup) {
        String patientObjectName = trimmedObjectName + "$" + canonicalDemoNo;
        List<Object> patientVec = privilegeLookup.apply(patientObjectName);
        // getPrivilegeProp() always returns a 4-element structural vector even when zero DB rows exist;
        // null or <2 elements indicates a malformed lookup response and fails closed.
        if (patientVec == null || patientVec.size() < 2) {
            return false;
        }
        List<PrivilegeRow> patientRows = OscarRoleObjectPrivilege.extractRows(patientVec, patientObjectName);
        if (OscarRoleObjectPrivilege.hasEveryoneNoRights(patientRows)) {
            lockSessionIfRequested(loggedInInfo, markAccountLocked);
            return false;
        }

        boolean matchedSpecificPatient = false;
        for (PrivilegeRow row : patientRows) {
            if (identity.matchesRow(row)) {
                matchedSpecificPatient = true;
                break;
            }
        }
        if (matchedSpecificPatient && OscarRoleObjectPrivilege.evaluateRows(patientRows, patientObjectName,
                identity.providerNo(), identity.activeRoles(), true, NORIGHTS)) {
            lockSessionIfRequested(loggedInInfo, markAccountLocked);
            return false;
        }
        if (!READ.equals(normalizedPrivilege) && OscarRoleObjectPrivilege.isReadOnlyForEveryone(patientRows)) {
            return false;
        }
        if (matchedSpecificPatient) {
            if (NORIGHTS.equals(normalizedPrivilege)) {
                return false;
            }
            return OscarRoleObjectPrivilege.evaluateRows(patientRows, patientObjectName,
                    identity.providerNo(), identity.activeRoles(), true, normalizedPrivilege);
        }
        return null;
    }

    private static void lockSessionIfRequested(LoggedInInfo loggedInInfo, boolean markAccountLocked) {
        HttpSession session = markAccountLocked ? loggedInInfo.getSession() : null;
        if (session != null) {
            // nosemgrep: tainted-session-from-http-request -- value is hardcoded boolean true, not user input
            session.setAttribute("accountLocked", true);
            loggedInInfo.setSession(session);
        }
    }

    @Override
    public boolean isAllowedAccessToPatientRecord(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return allowedAccessToPatientRecord(
                resolveIdentity(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp, demographicNo);
    }

    /** The patient-record lockout rule, over the given identity and privilege rows. */
    private static boolean allowedAccessToPatientRecord(ResolvedIdentity identity,
            Function<String, ? extends List<Object>> privilegeLookup, Integer demographicNo) {
        if (demographicNo == null || demographicNo <= 0) {
            return false;
        }
        String demoObj = "_demographic$" + demographicNo;
        if (isPatientObjectLockedOut(identity, privilegeLookup, demoObj)) {
            return false;
        }

        String eChartObj = "_eChart$" + demographicNo;
        if (isPatientObjectLockedOut(identity, privilegeLookup, eChartObj)) {
            return false;
        }

        return true;
    }

    private static boolean isPatientObjectLockedOut(ResolvedIdentity identity,
            Function<String, ? extends List<Object>> privilegeLookup, String patientObjectName) {
        List<Object> v = privilegeLookup.apply(patientObjectName);
        // getPrivilegeProp() always returns a 4-element structural vector even when zero DB rows exist;
        // null or <2 elements indicates a malformed lookup response and fails closed as locked out.
        if (v == null || v.size() < 2) {
            return true;
        }
        List<PrivilegeRow> rows = OscarRoleObjectPrivilege.extractRows(v, patientObjectName);
        return OscarRoleObjectPrivilege.hasEveryoneNoRights(rows)
                || OscarRoleObjectPrivilege.evaluateRows(rows, patientObjectName,
                        identity.providerNo(), identity.activeRoles(), true, NORIGHTS);
    }

    @Override
    public PrivilegeSnapshot readOnlySnapshot(LoggedInInfo loggedInInfo, Collection<String> objectNames) {
        return new Snapshot(loggedInInfo, objectNames);
    }

    /**
     * One identity's role names and privilege rows, each read once and then evaluated by the
     * ordinary rules ({@link #evaluatePrivilege} without the account-lock side effect, and
     * {@link #allowedAccessToPatientRecord}). The rows are read when the first question is asked,
     * inside the caller's operation, so a failed read is answered as a refusal exactly as
     * {@link #hasPrivilegeReadOnly} answers it, or thrown to a caller that asked to be told
     * ({@link #hasPrivilegeOrThrow}), and is tried again by the next question.
     */
    private final class Snapshot implements PrivilegeSnapshot {
        private final LoggedInInfo identityInfo;
        private final List<String> expected;
        private ResolvedIdentity resolvedIdentity;
        private Map<String, Vector<Object>> rows;

        private Snapshot(LoggedInInfo identity, Collection<String> objectNames) {
            this.identityInfo = Objects.requireNonNull(identity);
            List<String> names = new ArrayList<>();
            for (String name : new LinkedHashSet<>(objectNames)) {
                // A comma separates several objects in the single-object reader; never batch one.
                if (name != null && !name.isEmpty() && name.indexOf(',') < 0) names.add(name);
            }
            this.expected = List.copyOf(names);
        }

        private void load() {
            if (rows != null) return;
            ResolvedIdentity resolved = resolveIdentity(identityInfo);
            Map<String, Vector<Object>> read;
            try {
                read = OscarRoleObjectPrivilege.getPrivilegeProps(expected);
            } catch (NullPointerException unattributed) {
                // The batch reader could not give a returned row to one requested object (a stored
                // name the database's collation equates with a requested one); it reports that as
                // a missing entry. Nothing is guessed: every object is then read by the
                // single-object reader, as hasPrivilegeReadOnly reads it. Only this is answered
                // here. A read that failed is not: it leaves the snapshot unread, so the question
                // is refused, exactly as hasPrivilegeReadOnly refuses it, and never retried by
                // other reads inside a transaction the failure may already have doomed.
                read = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            }
            // Both reads succeeded, or neither is kept.
            rows = read;
            resolvedIdentity = resolved;
        }

        /** The object's rows from this snapshot; an object not read ahead is read once, now. */
        private List<Object> rows(String objectName) {
            if (objectName.indexOf(',') >= 0) return OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
            Vector<Object> known = rows.get(objectName);
            if (known == null) {
                // The single-object reader, exactly as hasPrivilegeReadOnly reads this object.
                known = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                rows.put(objectName, known);
            }
            return known;
        }

        @Override
        public boolean hasPrivilege(String objectName, String privilege, String demographicNo) {
            try {
                return hasPrivilegeOrThrow(objectName, privilege, demographicNo);
            } catch (PatientDirectiveException ex) {
                throw ex;
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Error checking privileges", ex);
            }
            return false;
        }

        @Override
        public boolean hasPrivilegeOrThrow(String objectName, String privilege, String demographicNo) {
            load();
            return evaluatePrivilege(identityInfo, objectName, privilege, demographicNo, false,
                    resolvedIdentity, this::rows);
        }

        @Override
        public boolean hasPatientDenialOrThrow(String objectName, String privilege, int patient) {
            load();
            return Boolean.FALSE.equals(patientDecision(identityInfo, objectName, privilege, Integer.toString(patient),
                    false, resolvedIdentity, this::rows));
        }

        @Override
        public boolean isAllowedAccessToPatientRecord(Integer demographicNo) {
            load();
            return allowedAccessToPatientRecord(resolvedIdentity, this::rows, demographicNo);
        }
    }
}
