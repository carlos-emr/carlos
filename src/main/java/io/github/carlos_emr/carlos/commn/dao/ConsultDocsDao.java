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

import io.github.carlos_emr.carlos.commn.model.ConsultDocs;

public interface ConsultDocsDao extends AbstractDao<ConsultDocs> {
    List<ConsultDocs> findByRequestIdDocNoDocType(Integer requestId, Integer documentNo, String docType);

    List<ConsultDocs> findByRequestIdDocType(Integer requestId, String docType);

    List<ConsultDocs> findByRequestId(Integer requestId);

    List<Object[]> findLabs(Integer consultationId);

    /**
     * Lock active attachments by document number across all patients. For eForm
     * revisions use {@link #findActiveEFormLinksForUpdate(Integer, int)}.
     *
     * @param docType the attached document's type, such as {@link io.github.carlos_emr.carlos.commn.model.ConsultDocs#DOCTYPE_EFORM}
     * @param documentNo the attached document's id
     * @return the active (not deleted) attachment rows naming it
     */
    List<ConsultDocs> findActiveByAttachedDocumentForUpdate(String docType, Integer documentNo);

    /** Lock active links owned by this patient in ID order before moving them to a revision. */
    default List<ConsultDocs> findActiveEFormLinksForUpdate(Integer fdid, int patient) {
        throw new UnsupportedOperationException("This DAO cannot lock patient eForm attachments");
    }
    List<ConsultDocs> findUnavailableActiveConsultAttachments(Integer requestId);

    List<ConsultDocs> findByRequestIdDocTypeForUpdate(Integer id, String docType);
}
