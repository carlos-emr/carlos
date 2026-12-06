/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
import org.apache.commons.lang3.Strings;
import io.github.carlos_emr.carlos.commn.exception.PatientDirectiveException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

import io.github.carlos_emr.carlos.daos.security.SecobjprivilegeDao;
import io.github.carlos_emr.carlos.daos.security.SecuserroleDao;
import io.github.carlos_emr.carlos.model.security.Secobjprivilege;
import io.github.carlos_emr.carlos.model.security.Secuserrole;

import jakarta.servlet.http.HttpSession;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

@Service
public class SecurityInfoManagerImpl implements SecurityInfoManager {

    @Autowired
    private SecuserroleDao secUserRoleDao;

    @Autowired
    private SecobjprivilegeDao secobjprivilegeDao;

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
        roleNames.add(loggedInInfo.getLoggedInProviderNo());

        return secobjprivilegeDao.getByRoles(roleNames);
    }

    @Override
    public boolean hasPrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege, int demographicNo) {
        return hasPrivilege(loggedInInfo, objectName, privilege, String.valueOf(demographicNo));
    }

    /**
     * Checks to see if this provider has the privilege to the sec object being
     * requested.
     * <p>
     * The way it's coded now
     * <p>
     * get all the roles associated with the logged in providers, including the
     * roleName=providerNo.
     * find the privileges using the roles list.
     * <p>
     * Loop through all the rights, if we find one that can evaluate to true, we
     * exit..else we keep checking
     * <p>
     * if r then an entry with r | u |w | x is required
     * if u then an entry with u | w | x is required
     * if w then an entry with w | x is required
     * if d then an entry with d | x is required
     * <p>
     * Privileges priority is taken care of by
     * OscarRoleObjectPrivilege.checkPrivilege()
     * <p>
     * If patient-specific privileges are present, it takes priority over the
     * general privileges.
     * For checking non-patient-specific object privileges, call with
     * demographicNo==null.
     */
    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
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
                roleNames(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);
    }

    @Override
    public boolean hasPrivilegeReadOnlyOrThrow(LoggedInInfo loggedInInfo, String objectName,
            String privilege, String demographicNo) {
        return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, false,
                roleNames(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);
    }

    // Existing shared privilege evaluator; locale-safe hardening tracked in #2496.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Existing shared privilege evaluator; locale-safe hardening tracked in #2496")
    private boolean evaluatePrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege,
                                      String demographicNo, boolean markAccountLocked) {
        try {
            return evaluatePrivilege(loggedInInfo, objectName, privilege, demographicNo, markAccountLocked,
                    roleNames(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp);

        } catch (PatientDirectiveException ex) {
            throw (ex);
        } catch (Exception ex) {
            MiscUtils.getLogger().error("Error checking privileges", ex);
        }

        return false;
    }

    private String roleNames(LoggedInInfo loggedInInfo) {
        List<String> names = new ArrayList<>();
        for (Secuserrole role : getRoles(loggedInInfo)) names.add(role.getRoleName());
        names.add(loggedInInfo.getLoggedInProviderNo());
        return StringUtils.join(names, ",");
    }

    /** Uses the same patient policy and session effects with one operation-local role/privilege snapshot. */
    @Override
    public boolean hasDemographicReadPrivileges(LoggedInInfo loggedInInfo, Collection<Integer> demographicNos) {
        if (demographicNos.isEmpty()) return true;
        try {
            Set<Integer> ids = new LinkedHashSet<>(demographicNos);
            String roles = roleNames(loggedInInfo);
            List<String> objects = new ArrayList<>();
            objects.add("_demographic");
            for (Integer id : ids) objects.add("_demographic$" + Objects.requireNonNull(id));
            Map<String, Vector<Object>> privileges = OscarRoleObjectPrivilege.getPrivilegeProps(objects);
            for (Integer id : ids) {
                if (!evaluatePrivilege(loggedInInfo, "_demographic", READ, id.toString(), true,
                        roles, privileges::get)) return false;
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
        String roles = roleNames(info);
        List<String> objects = new ArrayList<>();
        objects.add("_demographic");
        for (Integer id : ids) objects.add("_demographic$" + Objects.requireNonNull(id));
        Map<String, Vector<Object>> privileges = OscarRoleObjectPrivilege.getPrivilegeProps(objects);
        for (Integer id : ids) {
            if (evaluatePrivilege(info, "_demographic", READ, id.toString(), false, roles, privileges::get)) {
                result.add(id);
            }
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    // Shared privilege policy; locale-safe hardening tracked in #2496.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Shared privilege policy; locale-safe hardening tracked in #2496")
    private boolean evaluatePrivilege(LoggedInInfo loggedInInfo, String objectName, String privilege,
                                      String demographicNo, boolean markAccountLocked, String roleNames,
                                      Function<String, ? extends List<Object>> privilegeLookup) {
        if (demographicNo == null && objectName.indexOf(',') >= 0) {
            for (String alternative : objectName.split(",")) {
                String name = alternative.trim();
                if (!name.isEmpty() && evaluatePrivilege(loggedInInfo, name, privilege, null,
                        markAccountLocked, roleNames, privilegeLookup)) return true;
            }
            return false;
        }
        if (demographicNo != null && demographicNo.matches("[0-9]+")) {
            try {
                demographicNo = String.valueOf(Integer.parseInt(demographicNo));
            } catch (NumberFormatException e) {
                return false;
            }
        }
        boolean noMatchingRoleToSpecificPatient = true;
        List<Object> v = null;
        if (demographicNo != null) {
            v = privilegeLookup.apply(objectName + "$" + demographicNo);
            if (!READ.equals(privilege) && isReadOnlyForEveryone(v)) {
                return false;
            }
            List<String> roleInObj = (List<String>) v.get(1);

            for (String objRole : roleInObj) {
                String trimmedObjRole = StringUtils.trim(objRole);
                boolean matchedRole = Arrays.stream(roleNames.split(","))
                    .map(StringUtils::trim)
                    .anyMatch(roleName -> Strings.CI.equals(roleName, trimmedObjRole));
                if (matchedRole || (EVERYONE.equalsIgnoreCase(trimmedObjRole) && OscarRoleObjectPrivilege.checkPrivilege(
                        EVERYONE, (Properties) v.get(0), roleInObj, (List<String>) v.get(2), NORIGHTS))) {
                    noMatchingRoleToSpecificPatient = false;
                    break;
                }
            }
        }

        if (noMatchingRoleToSpecificPatient) {
            v = privilegeLookup.apply(objectName);
        }

        if (OscarRoleObjectPrivilege.checkPrivilege(roleNames,
                (Properties) v.get(0), (List<String>) v.get(1), (List<String>) v.get(2), NORIGHTS)) {
            HttpSession session = markAccountLocked && !noMatchingRoleToSpecificPatient ? loggedInInfo.getSession() : null;
            if (session != null) {
                // nosemgrep: tainted-session-from-http-request -- value is hardcoded boolean true, not user input
                session.setAttribute("accountLocked", true);
                loggedInInfo.setSession(session);
            }
        } else if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0),
                (List<String>) v.get(1), (List<String>) v.get(2), "x")) {
            return true;
        } else if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0),
                (List<String>) v.get(1), (List<String>) v.get(2), WRITE)) {
            return ((READ + UPDATE + WRITE).contains(privilege));
        } else if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0),
                (List<String>) v.get(1), (List<String>) v.get(2), UPDATE)) {
            return ((READ + UPDATE).contains(privilege));
        } else if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0),
                (List<String>) v.get(1), (List<String>) v.get(2), READ)) {
            return (READ.equals(privilege));
        } else if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0),
                (List<String>) v.get(1), (List<String>) v.get(2), DELETE)) {
            return (DELETE.equals(privilege));
        }

        return false;
    }

    /** The group a patient-specific privilege row applies to everyone through. */
    static final String EVERYONE = "_all";

    /**
     * Whether a patient-specific object carries a read-only row for {@link #EVERYONE}.
     *
     * <p>Merge Records writes {@code _all / _eChart$<chart> / |or|} for each chart merged into
     * another, so the merged-away chart stays readable but can no longer be written. The legacy
     * encounter editor honoured that row through its JSP tag (Index2.jsp); the modern chart checks
     * {@code _eChart} write through this manager, which only matched rows for the user's own roles,
     * so the merged-away chart stayed writable there (#5890). The row now caps every user's rights
     * on that object for that patient at read. It never grants anything.</p>
     */
    @SuppressWarnings("unchecked")
    private static boolean isReadOnlyForEveryone(List<Object> patientSpecific) {
        if (patientSpecific == null || patientSpecific.size() < 2
                || !((List<String>) patientSpecific.get(1)).contains(EVERYONE)) {
            return false;
        }
        Properties privileges = (Properties) patientSpecific.get(0);
        List<String> roles = (List<String>) patientSpecific.get(1);
        return OscarRoleObjectPrivilege.checkPrivilege(EVERYONE, privileges, roles, null, READ)
                && !OscarRoleObjectPrivilege.checkPrivilege(EVERYONE, privileges, roles, null, WRITE)
                && !OscarRoleObjectPrivilege.checkPrivilege(EVERYONE, privileges, roles, null, UPDATE)
                && !OscarRoleObjectPrivilege.checkPrivilege(EVERYONE, privileges, roles, null, DELETE);
    }

    @Override
    public boolean isAllowedAccessToPatientRecord(LoggedInInfo loggedInInfo, Integer demographicNo) {
        return allowedAccessToPatientRecord(
                roleNames(loggedInInfo), OscarRoleObjectPrivilege::getPrivilegeProp, demographicNo);
    }

    /** The patient-record lockout rule, over the given role names and privilege rows. */
    @SuppressWarnings("unchecked")
    private static boolean allowedAccessToPatientRecord(String roleNames,
            Function<String, ? extends List<Object>> privilegeLookup, Integer demographicNo) {
        List<Object> v = privilegeLookup.apply("_demographic$" + demographicNo);
        if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0), (List<String>) v.get(1),
                (List<String>) v.get(2), "o")) {
            return false;
        }

        v = privilegeLookup.apply("_eChart$" + demographicNo);
        if (OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) v.get(0), (List<String>) v.get(1),
                (List<String>) v.get(2), "o")) {
            return false;
        }

        return true;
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
     * {@link #hasPrivilegeReadOnly} answers it, and is tried again by the next question.
     */
    private final class Snapshot implements PrivilegeSnapshot {
        private final LoggedInInfo identity;
        private final List<String> expected;
        private String roles;
        private Map<String, Vector<Object>> rows;

        private Snapshot(LoggedInInfo identity, Collection<String> objectNames) {
            this.identity = Objects.requireNonNull(identity);
            List<String> names = new ArrayList<>();
            for (String name : new LinkedHashSet<>(objectNames)) {
                // A comma separates several objects in the single-object reader; never batch one.
                if (name != null && !name.isEmpty() && name.indexOf(',') < 0) names.add(name);
            }
            this.expected = List.copyOf(names);
        }

        private void load() {
            if (rows != null) return;
            String names = roleNames(identity);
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
            roles = names;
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
                load();
                return evaluatePrivilege(identity, objectName, privilege, demographicNo, false, roles, this::rows);
            } catch (PatientDirectiveException ex) {
                throw ex;
            } catch (Exception ex) {
                MiscUtils.getLogger().error("Error checking privileges", ex);
            }
            return false;
        }

        @Override
        public boolean isAllowedAccessToPatientRecord(Integer demographicNo) {
            load();
            return allowedAccessToPatientRecord(roles, this::rows, demographicNo);
        }
    }
}
