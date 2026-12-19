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

import java.util.List;

import io.github.carlos_emr.carlos.commn.model.EFormDocs;

public interface EFormDocsDao extends AbstractDao<EFormDocs> {
    List<EFormDocs> findByFdidIdDocNoDocType(Integer fdid, Integer documentNo, String docType);

    List<EFormDocs> findByFdidIdDocType(Integer fdid, String docType);

    List<EFormDocs> findByFdid(Integer fdid);

    /**
     * Locks the current outgoing attachment rows in insertion order. The caller must already
     * hold the source instance lock and execute this query in a write transaction.
     *
     * @param fdid int identifier of the locked source eForm instance
     * @return List of active EFormDocs rows held for update
     */
    List<EFormDocs> findByFdidForUpdate(int fdid);

    List<Object[]> findLabs(Integer fdid);
    List<EFormDocs> findByFdidIdDocTypeForUpdate(Integer id, String docType);

    /** Copy one locked imported marker to a new browser copy of the same patient's same form. */
    void copyImportedLabMarker(int sourceFdid, int rowId, int targetFdid);

    /**
     * Lock active attachments by document number across all patients. For eForm
     * revisions use {@link #findActiveEFormLinksForUpdate(Integer, int)}.
     *
     * @param docType String the attached document's type, such as {@link io.github.carlos_emr.carlos.commn.model.EFormDocs#DOCTYPE_EFORM}
     * @param documentNo Integer the attached document's id
     * @return List&lt;EFormDocs&gt; the active (not deleted) attachment rows owned by current eForms naming it
     */
    List<EFormDocs> findActiveByAttachedDocumentForUpdate(String docType, Integer documentNo);

    /** Lock active links owned by this patient in ID order before moving them to a revision. */
    default List<EFormDocs> findActiveEFormLinksForUpdate(Integer fdid, int patient) {
        throw new UnsupportedOperationException("This DAO cannot lock patient eForm attachments");
    }
}
