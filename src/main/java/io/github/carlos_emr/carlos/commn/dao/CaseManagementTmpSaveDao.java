/**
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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.Date;
import java.util.List;

import io.github.carlos_emr.carlos.commn.model.CaseManagementTmpSave;

public interface CaseManagementTmpSaveDao extends AbstractDao<CaseManagementTmpSave> {
    /** All drafts of this provider for this patient in this program, in the order they were stored. */
    List<CaseManagementTmpSave> findInProgram(String providerNo, Integer demographicNo, Integer programId);

    /**
     * Removes only the captured persisted draft; a concurrent replacement is retained.
     * @param id Integer identity read before the encounter note was saved
     * @return int number of rows removed, with zero normal after a concurrent replacement
     * @since 2026-10-24
     */
    int removeCaptured(Integer id);

    /** Whether deleting a draft and inserting a note can roll back together. */
    boolean supportsTransactionalNoteSave();

    CaseManagementTmpSave find(String providerNo, Integer demographicNo, Integer programId);

    CaseManagementTmpSave find(String providerNo, Integer demographicNo, Integer programId, Date date);

    /** Finds the current clinic draft, falling back to this provider's latest legacy draft. */
    CaseManagementTmpSave findClinicDraft(String providerNo, Integer demographicNo, Date since);

    /** All drafts of this provider for this patient in any program, ranked as {@link #findClinicDraft} ranks them. */
    List<CaseManagementTmpSave> findClinicDrafts(String providerNo, Integer demographicNo);

    int removeOwnedDraft(int id, String provider, int patient, Integer program);

    boolean noteHasContent(Integer id);
}
