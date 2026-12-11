/**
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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Collection;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.SecObjPrivilege;
import io.github.carlos_emr.carlos.commn.model.SecObjPrivilegePrimaryKey;

public interface SecObjPrivilegeDao extends AbstractDao<SecObjPrivilege> {
    /** Reads and locks the current privilege row in the caller's write transaction. */
    SecObjPrivilege findForUpdate(SecObjPrivilegePrimaryKey id);

    List<SecObjPrivilege> findByRoleUserGroupAndObjectName(String roleUserGroup, String objectName);

    List<SecObjPrivilege> findByObjectNames(Collection<String> objectNames);

    List<SecObjPrivilege> findByRoleUserGroup(String roleUserGroup);

    List<SecObjPrivilege> findByObjectName(String objectName);

    int countObjectsByName(String objName);

    List<Object[]> findByFormNamePrivilegeAndProviderNo(String formName, String privilege, String providerNo);

    /**
     * CDS export read: the structure of {@code secObjPrivilege}. The caller owns the read-only
     * capture snapshot.
     */
    io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportMergePrivilegeSchema();

    /**
     * CDS export read: the privilege rows Merge Records writes for a merged chart (role {@code _all},
     * object {@code _eChart$} and the chart number), found as CARLOS finds them, under the columns'
     * own collation, every column exactly as stored. The caller owns the read-only capture
     * snapshot; the rows are carried, never used to authorize anything.
     */
    List<io.github.carlos_emr.carlos.commn.dto.CdsExportMergePrivilegeRowDto> findCdsExportMergePrivileges(int patient);
}
