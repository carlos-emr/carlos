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

package io.github.carlos_emr.carlos.encounter.pageUtil;

import java.util.List;

import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Who may read a module of the chart: the right that a panel of the eChart and the ChartSpace block of the same
 * name both ask for.
 *
 * @since 2026-12-29
 */
public final class ChartModuleAccess {

    private ChartModuleAccess() {
    }

    /**
     * The gate of a chart panel ({@link EctDisplayController}) for a module object already built
     * from its command ({@code "_" + command} in lower case). ChartSpace's block endpoint (#4349)
     * applies it to the same boxes, so a box is hidden from a login there exactly when it is hidden
     * on the chart page.
     *
     * @param securityInfoManager SecurityInfoManager resolving live active roles and privileges
     * @param login               LoggedInInfo the signed-in user
     * @param moduleObject        String the module's security object, such as {@code _allergies}
     * @param demographicNo       String the patient
     * @return boolean {@code true} when the module may be shown for this patient
     */
    public static boolean canReadModuleObject(SecurityInfoManager securityInfoManager, LoggedInInfo login,
                                              String moduleObject, String demographicNo) {
        if (OscarRoleObjectPrivilege.getPrivilegeRows(moduleObject).isEmpty()) {
            // An unconfigured module is shown unless a row for this patient applies to this
            // login. Patient rows that name only other roles or providers do not hide it, and an
            // _all read-only cap (e.g. a merged chart's |or|) still leaves the module readable.
            List<OscarRoleObjectPrivilege.PrivilegeRow> applicable = OscarRoleObjectPrivilege.rowsAppliedToCaller(
                    OscarRoleObjectPrivilege.getPrivilegeRows(moduleObject + "$" + demographicNo),
                    OscarRoleObjectPrivilege.resolveCallerTokens(securityInfoManager, login));
            if (applicable.isEmpty() || OscarRoleObjectPrivilege.isOnlyEveryoneReadOnlyCap(applicable)) {
                return true;
            }
        }
        return securityInfoManager.hasPrivilege(login, moduleObject, SecurityInfoManager.READ, demographicNo);
    }
}
