/**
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
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */


package io.github.carlos_emr.carlos.eform;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Vector;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

/**
 * Which of a patient's saved eForms a user may see in the chart. An eForm can carry a role type, and then only
 * the holders of the security object {@code _eform.} plus this type see it.
 *
 * @since 2026-12-29
 */
public final class EFormRoleAccess {

    private EFormRoleAccess() {
    }

    /**
     * Filters eForm instances using an explicit provider number and active role list so
     * alphanumeric {@code provider_no} accounts enforce per-provider overrides deterministically.
     *
     * @param eFormDatas  List of eForm records to filter
     * @param providerNo  String authenticated provider number (numeric or alphanumeric)
     * @param activeRoles Collection of active role names
     * @return List of eForm records authorized for read access
     */
    public static List<EFormData> filterRoles(List<EFormData> eFormDatas, String providerNo, Collection<String> activeRoles) {
        ArrayList<EFormData> filteredResults = new ArrayList<EFormData>();
        java.util.Map<String, Boolean> allowedByRoleType = new java.util.HashMap<>();

        for (EFormData eFormData : eFormDatas) {
            String roleType = eFormData.getRoleType();
            if (org.apache.commons.lang3.StringUtils.isNotEmpty(roleType)) {
                boolean allowed = allowedByRoleType.computeIfAbsent(roleType, rt -> {
                    String objectName = "_eform." + rt;
                    Vector<Object> v = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                    return OscarRoleObjectPrivilege.checkPrivilege(providerNo, activeRoles, v,
                            io.github.carlos_emr.carlos.managers.SecurityInfoManager.READ);
                });
                if (!allowed) {
                    continue;
                }
            }

            filteredResults.add(eFormData);
        }

        return (filteredResults);
    }

    /**
     * Filters the panel when no provider number comes from the login, using the session's legacy
     * {@code user} attribute as the provider identity.
     *
     * <p>The legacy role CSV ({@code userrole,user}) cannot tell an alphanumeric provider number
     * such as {@code dr001} from a role name, so a provider-specific deny row for that number would
     * be read as a role row and lose to a role grant. Passing the session provider number separately
     * keeps it in the provider tier, as the explicit-identity overload does. Only when the session
     * holds no provider number does the CSV path remain.</p>
     *
     * @param eFormDatas      List of stored eForms
     * @param roleNameCsv     String legacy role CSV, possibly ending with the provider number
     * @param sessionProvider Object the session {@code user} attribute, or {@code null}
     * @return List the eForms the caller may see
     */
    public static List<EFormData> filterRolesWithoutLogin(List<EFormData> eFormDatas, String roleNameCsv,
                                                          Object sessionProvider) {
        String providerNo = sessionProvider instanceof String value ? value.trim() : "";
        if (providerNo.isEmpty()) {
            return filterRoles(eFormDatas, roleNameCsv);
        }
        List<String> roles = new ArrayList<String>();
        if (roleNameCsv != null) {
            for (String token : roleNameCsv.split(",")) {
                String role = token.trim();
                // "null" is what the legacy concatenation renders for a missing userrole attribute.
                if (!role.isEmpty() && !role.equals(providerNo) && !"null".equals(role)) {
                    roles.add(role);
                }
            }
        }
        return filterRoles(eFormDatas, providerNo, roles);
    }

    public static List<EFormData> filterRoles(List<EFormData> eFormDatas, String roleName) {
        ArrayList<EFormData> filteredResults = new ArrayList<EFormData>();
        java.util.Map<String, Boolean> allowedByRoleType = new java.util.HashMap<>();

        for (EFormData eFormData : eFormDatas) {
            String roleType = eFormData.getRoleType();
            if (roleType != null && !roleType.equals("")) {
                // ojectName: "_admin, _admin.eform"
                // roleName: "doctor, admin"
                boolean allowed = allowedByRoleType.computeIfAbsent(roleType, rt -> {
                    String objectName = "_eform." + rt;
                    Vector<Object> v = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                    return OscarRoleObjectPrivilege.checkPrivilege(roleName, v,
                            io.github.carlos_emr.carlos.managers.SecurityInfoManager.READ);
                });
                if (!allowed) {
                    continue;
                }
            }

            filteredResults.add(eFormData);
        }

        return (filteredResults);
    }
}
