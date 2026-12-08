/**
 * Copyright (c) 2005, 2009 IBM Corporation and others.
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
 * Contributors:
 * <Quatro Group Software Systems inc.>  <OSCAR Team>
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.services.security;

import java.util.Hashtable;
import java.util.List;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

/**
 * Legacy security manager retained for compatibility while delegating all authorization
 * decisions to the unified fail-closed, priority- and {@code o}-aware
 * {@link OscarRoleObjectPrivilege} evaluator.
 *
 * <p>Missing {@code secObjPrivilege} rows always fail closed ({@code false}). New callers should
 * inject {@link SecurityInfoManager} directly.</p>
 */
public class SecurityManager {
    public static final String ACCESS_NONE = "o";
    public static final String ACCESS_READ = "r";
    public static final String ACCESS_UPDATE = "u";
    public static final String ACCESS_WRITE = "w";
    public static final String ACCESS_ALL = "x";
    Hashtable _userFunctionAccessList;
    List _userOrgAccessList;    /* list of all orgs the user has at least read only rights */

    public void setUserFunctionAccessList(Hashtable functionAccessList) {
        _userFunctionAccessList = functionAccessList;
    }

    public List getUserOrgAccessList() {
        return _userOrgAccessList;
    }

    public void setUserOrgAccessList(List orgAccessList) {
        _userOrgAccessList = orgAccessList;
    }

    /**
     * Checks read access on {@code objectName} for {@code roleNames}, failing closed when no
     * privilege rows exist and honoring explicit {@code o} denials and rule priorities.
     *
     * @param objectName String security object name
     * @param roleNames  String comma-separated role list (and optional provider number)
     * @return boolean {@code true} only when an applicable rule grants read access
     */
    public boolean hasReadAccess(String objectName, String roleNames) {
        return OscarRoleObjectPrivilege.checkPrivilegeForRoleString(objectName, roleNames, SecurityInfoManager.READ);
    }

    /**
     * Checks write access on {@code objectName} for {@code roleNames}, failing closed when no
     * privilege rows exist and honoring explicit {@code o} denials and rule priorities.
     *
     * @param objectName String security object name
     * @param roleNames  String comma-separated role list (and optional provider number)
     * @return boolean {@code true} only when an applicable rule grants write access
     */
    public boolean hasWriteAccess(String objectName, String roleNames) {
        return hasWriteAccess(objectName, roleNames, true);
    }

    /**
     * Checks write access on {@code objectName} for {@code roleNames}. Always fails closed when
     * no privilege rows exist; the legacy {@code required} parameter is retained for binary
     * compatibility only.
     *
     * @param objectName String security object name
     * @param roleNames  String comma-separated role list (and optional provider number)
     * @param required   boolean retained for binary compatibility (always enforced fail-closed)
     * @return boolean {@code true} only when an applicable rule grants write access
     */
    public boolean hasWriteAccess(String objectName, String roleNames, boolean required) {
        return OscarRoleObjectPrivilege.checkPrivilegeForRoleString(objectName, roleNames, SecurityInfoManager.WRITE);
    }

    /**
     * Checks delete access on {@code objectName} for {@code roleNames}, failing closed when no
     * privilege rows exist and honoring explicit {@code o} denials and rule priorities.
     *
     * @param objectName String security object name
     * @param roleNames  String comma-separated role list (and optional provider number)
     * @return boolean {@code true} only when an applicable rule grants delete access
     */
    public boolean hasDeleteAccess(String objectName, String roleNames) {
        return OscarRoleObjectPrivilege.checkPrivilegeForRoleString(objectName, roleNames, SecurityInfoManager.DELETE);
    }

    /**
     * Checks read privilege on {@code objectName} for {@code roleName}, honoring priorities and
     * explicit {@code o} denials.
     *
     * @param objectName String security object name
     * @param roleName   String comma-separated role list (and optional provider number)
     * @return boolean {@code true} only when an applicable rule grants read access
     */
    public static boolean hasPrivilege(String objectName, String roleName) {
        return OscarRoleObjectPrivilege.checkPrivilegeForRoleString(objectName, roleName, SecurityInfoManager.READ);
    }
}
