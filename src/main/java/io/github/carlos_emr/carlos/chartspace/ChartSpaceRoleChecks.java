/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.chartspace;

import io.github.carlos_emr.carlos.services.security.SecurityManager;
import io.github.carlos_emr.carlos.util.OscarRoleObjectPrivilege;

import java.util.List;
import java.util.Properties;
import java.util.Vector;

/**
 * The legacy eChart's role-based checks (#4349), made against the request's role names
 * ({@link ChartSpaceBlockContext#roleNames()}) rather than a patient. A block whose legacy box makes
 * one of these checks makes the same one; an interface so a unit test can supply the answers.
 *
 * @since 2026-12-03
 */
public interface ChartSpaceRoleChecks {

    /** {@code SecurityManager.hasReadAccess}: no rule for the object allows, a rule must grant r or x. */
    boolean hasReadAccess(String objectName, String roleNames);

    /** {@code OscarRoleObjectPrivilege.checkPrivilege} on the object's privilege properties. */
    boolean hasObjectPrivilege(String objectName, String roleNames);

    /** @return the legacy implementations */
    static ChartSpaceRoleChecks legacy() {
        return new ChartSpaceRoleChecks() {
            @Override
            public boolean hasReadAccess(String objectName, String roleNames) {
                return new SecurityManager().hasReadAccess(objectName, roleNames);
            }

            @Override
            @SuppressWarnings("unchecked")
            public boolean hasObjectPrivilege(String objectName, String roleNames) {
                Vector<Object> privilege = OscarRoleObjectPrivilege.getPrivilegeProp(objectName);
                return OscarRoleObjectPrivilege.checkPrivilege(roleNames, (Properties) privilege.get(0),
                        (List<String>) privilege.get(1));
            }
        };
    }
}
