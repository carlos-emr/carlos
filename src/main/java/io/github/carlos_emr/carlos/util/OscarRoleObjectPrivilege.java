/**
 * Modifications by CARLOS Contributors, 2026.
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.util;

import java.util.Collection;
import java.util.Map;
import java.util.TreeMap;
import java.util.LinkedHashSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.Vector;

import jakarta.servlet.jsp.PageContext;

import org.apache.commons.lang3.StringUtils;
import io.github.carlos_emr.carlos.commn.dao.SecObjPrivilegeDao;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class OscarRoleObjectPrivilege {

    private static PageContext pageContext;
    private static String rights = "r";

    /**
     * Ordered privilege hierarchy: read &lt; update &lt; write.
     * Delete ("d") is intentionally absent — it is an independent privilege that
     * does not imply any of r/u/w and is matched by exact equality instead.
     */
    private static final String PRIVILEGE_HIERARCHY = "ruw";

    /**
     * Reads independent security objects in bounded batches, retaining priority order per object.
     * No result is cached: callers own this snapshot for one bulk authorization operation.
     * @param objectNames individual object names, without comma-separated expressions
     * @return a privilege vector for each requested object, including absent objects
     */
    @SuppressWarnings("unchecked")
    public static Map<String, Vector<Object>> getPrivilegeProps(Collection<String> objectNames) {
        List<String> names = new ArrayList<>(new LinkedHashSet<>(objectNames));
        Map<String, Vector<Object>> results = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (String name : names) {
            Vector<Object> vector = new Vector<>();
            vector.add(new Properties());
            vector.add(new Vector<String>());
            vector.add(new ArrayList<String>());
            results.put(name, vector);
        }
        if (names.isEmpty()) return results;
        SecObjPrivilegeDao dao = SpringUtils.getBean(SecObjPrivilegeDao.class);
        for (int start = 0; start < names.size(); start += 500) {
            for (SecObjPrivilege row : dao.findByObjectNames(names.subList(start, Math.min(start + 500, names.size())))) {
                Vector<Object> vector = results.get(row.getId().getObjectName().stripTrailing());
                ((Properties) vector.get(0)).setProperty(row.getId().getRoleUserGroup(), row.getPrivilege());
                ((List<String>) vector.get(1)).add(row.getId().getRoleUserGroup());
                ((List<String>) vector.get(2)).add(String.valueOf(row.getPriority()));
            }
        }
        return results;
    }

    /** Each listed object is an alternative. A denial applies to the object on which it was assigned. */
    @SuppressWarnings("unchecked")
    public static boolean hasPrivilegeForAnyObject(String roleNames, String objectNames, String requestedRights) {
        if (objectNames == null) return false;
        List<String> objects = Arrays.stream(objectNames.split(",")).map(String::trim)
                .filter(name -> !name.isEmpty()).toList();
        for (Vector<Object> grants : getPrivilegeProps(objects).values()) {
            if (checkPrivilege(roleNames, (Properties) grants.get(0), (List<String>) grants.get(1),
                    (List<String>) grants.get(2), requestedRights)) return true;
        }
        return false;
    }

    public static Vector<Object> getPrivilegeProp(String objName) {
        Properties prop = new Properties();
        Vector<String> roleInObj = new Vector<String>();
        ArrayList<String> priority = new ArrayList<String>();

        String[] objectNames = getVecObjectName(objName);
        SecObjPrivilegeDao dao = SpringUtils.getBean(SecObjPrivilegeDao.class);
        for (SecObjPrivilege s : dao.findByObjectNames(Arrays.asList(objectNames))) {
            prop.setProperty(s.getId().getRoleUserGroup(), s.getPrivilege());
            roleInObj.add(s.getId().getRoleUserGroup());
            priority.add("" + s.getPriority());
        }

        Vector<Object> ret = new Vector<Object>();
        ret.add(prop);
        ret.add(roleInObj);
        ret.add(priority);
        return ret;
    }

    public static ArrayList<Object> getPrivilegePropAsArrayList(String objName) {
        ArrayList<Object> ret = new ArrayList<Object>();
        Properties prop = new Properties();

        SecObjPrivilegeDao dao = (SecObjPrivilegeDao) SpringUtils.getBean(SecObjPrivilegeDao.class);
        String[] objectNames = getVecObjectName(objName);
        ArrayList<String> objects = new ArrayList<String>();

        for (String t : objectNames) {
            objects.add(t);
        }

        List<SecObjPrivilege> privileges = dao.findByObjectNames(objects);

        ArrayList<String> roleInObj = new ArrayList<String>();
        for (SecObjPrivilege sop : privileges) {
            prop.setProperty(sop.getId().getRoleUserGroup(), sop.getPrivilege());
            roleInObj.add(sop.getId().getRoleUserGroup());
        }
        ret.add(prop);
        ret.add(roleInObj);

        return ret;
    }

    /**
     * returns the providers roles as properties object
     */
    private static String[] getVecObjectName(String objectName) {
        String[] temp = objectName.split("\\,");
        return temp;
    }

    private static ArrayList<String> getPrivilege(String privilege) {
        ArrayList<String> vec = new ArrayList<String>();
        if (privilege != null) {
            String[] temp = privilege.split("\\|");
            for (int i = 0; i < temp.length; i++) {
                temp[i] = StringUtils.trimToNull(temp[i]);
                if (temp[i] == null) continue;
                vec.add(temp[i]);
            }
        }

        return vec;
    }


    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj) {
        return checkPrivilege(roleName, propPrivilege, roleInObj, rights);
    }

    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj, String rightCustom) {
        return checkPrivilege(roleName, propPrivilege, roleInObj, null, rightCustom);
    }

    // FindSecBugs IMPROPER_UNICODE: role names are case-folded with Locale.ROOT and right checks match ASCII sentinel 'o'; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "role names are case-folded with Locale.ROOT and right checks match ASCII sentinel 'o'; locale-safe hardening tracked in #2496")
    public static boolean checkPrivilege(String roleName, Properties propPrivilege, List<String> roleInObj, List<String> priority, String rightCustom) {
        if (roleName == null || rightCustom == null) return false;
        java.util.Set<String> held = new java.util.HashSet<>();
        for (String name : roleName.split(",")) held.add(name.trim().toLowerCase(Locale.ROOT));
        int best = Integer.MIN_VALUE;
        boolean bestIsProvider = false;
        boolean denied = false;
        boolean granted = false;
        for (int i = 0; i < roleInObj.size(); i++) {
            String key = roleInObj.get(i);
            if (key == null) continue;
            String role = key.trim().toLowerCase(Locale.ROOT);
            boolean provider = role.matches("[0-9]+");
            var rights = getPrivilege(propPrivilege.getProperty(key));
            boolean rowDenies = rights.stream().anyMatch("o"::equalsIgnoreCase);
            if ("_all".equals(role) && rowDenies) return "o".equalsIgnoreCase(rightCustom);
            if (!held.contains(role)) continue;
            if (provider && rowDenies) return "o".equalsIgnoreCase(rightCustom);
            int rank = priority == null || i >= priority.size() ? 0
                    : org.apache.commons.lang3.math.NumberUtils.toInt(priority.get(i), 0);
            if (rank < best || (rank == best && bestIsProvider && !provider)) continue;
            if (rank > best || (provider && !bestIsProvider)) {
                best = rank;
                bestIsProvider = provider;
                denied = false;
                granted = false;
            }
            denied |= rowDenies;
            for (String right : rights) {
                if (checkRights(right, rightCustom)[0]) granted = true;
            }
        }
        return denied ? "o".equalsIgnoreCase(rightCustom) : granted;
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private static boolean[] checkRights(String privilege, String rights1) {
        boolean[] ret = {false, false}; // (gotRights, onlyPrivilege-break)

        // Null safety: no rights granted if either side is missing.
        if (privilege == null || rights1 == null) {
            return ret;
        }

        String rightsLower = rights1.toLowerCase(Locale.ROOT);
        String privilegeLower = privilege.toLowerCase(Locale.ROOT);

        // Handle legacy "o<right>" tokens (e.g., "or", "ou", "ow") — the "only" prefix.
        // DemographicMerged stores "|or|" for patient-specific read-only eChart access;
        // after getPrivilege() parses it, "or" reaches here. The leading "o" means:
        // "match at this privilege level, then stop checking other roles" (ret[1]=true).
        boolean onlyFlag = privilegeLower.length() > 1 && privilegeLower.charAt(0) == 'o';
        if (onlyFlag) {
            privilegeLower = privilegeLower.substring(1); // strip the "only" prefix
        }

        if ("o".equals(rightsLower)) {
            // NORIGHTS check: only a bare "o" privilege locks the account.
            // "o<right>" tokens do NOT satisfy this — they grant level-limited access.
            ret[0] = !onlyFlag && "o".equals(privilegeLower);
        } else if ("x".equals(privilegeLower)) {
            // Full access matches any non-NORIGHTS check.
            ret[0] = true;
        } else {
            // Hierarchy r < u < w (see PRIVILEGE_HIERARCHY).
            // indexOf returns -1 for anything not in the hierarchy (e.g. "d"),
            // which causes the condition to be false and falls through to exact match.
            int privLevel = PRIVILEGE_HIERARCHY.indexOf(privilegeLower);
            int requiredLevel = PRIVILEGE_HIERARCHY.indexOf(rightsLower);
            if (privLevel >= 0 && requiredLevel >= 0) {
                // Both are in the r/u/w hierarchy: higher level implies lower ones.
                ret[0] = privLevel >= requiredLevel;
            } else {
                // Not in the r/u/w hierarchy (e.g. "d" delete): exact match only.
                ret[0] = privilegeLower.equals(rightsLower);
            }
        }

        // For "only" tokens (o-prefix), signal the caller to break after this privilege
        // so that higher-priority roles are not consulted for this patient.
        if (onlyFlag) {
            ret[1] = true;
        }

        return ret;
    }

    public ApplicationContext getAppContext() {
        return WebApplicationContextUtils.getWebApplicationContext(pageContext.getServletContext());
    }
}
