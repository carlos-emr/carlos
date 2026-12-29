/**
 * Copyright (c) 2024. Magenta Health. All Rights Reserved.
 * <p>
 * Copyright (c) 2005-2012. Centre for Research on Inner City Health, St. Michael's Hospital, Toronto. All Rights Reserved.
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
 * This software was written for
 * Centre for Research on Inner City Health, St. Michael's Hospital,
 * Toronto, Ontario, Canada
 * <p>
 * Modifications made by Magenta Health in 2024.
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.casemgmt.dao;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;

/**
 * Note links ("this note is attached to that record"). It also owns the read-only CDS export
 * projection of the links of one patient's notes ({@link
 * io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan#CASE_NOTE_LINK}).
 */
public interface CaseManagementNoteLinkDAO
        extends io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadDao {

    public CaseManagementNoteLink getNoteLink(Long id);

    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId);

    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId, String otherId);

    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId);

    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId, String otherId);

    public List<CaseManagementNoteLink> getLinkByNote(Long noteId);

    /** Reads current link rows and holds their locks until the caller's transaction completes. */
    List<CaseManagementNoteLink> getLinkByNoteForUpdate(Long noteId);

    public CaseManagementNoteLink getLastLinkByTableId(Integer tableName, Long tableId, String otherId);

    public CaseManagementNoteLink getLastLinkByTableId(Integer tableName, Long tableId);

    public CaseManagementNoteLink getLastLinkByNote(Long noteId);

    /**
     * Batch equivalent of {@link #getLastLinkByNote(Long)} for an authorized page of notes.
     *
     * @param noteIds selected note IDs, ignoring duplicates and null entries
     * @return the highest-ID link across all types per note, omitting notes without links
     */
    Map<Long, CaseManagementNoteLink> getLastLinksByNote(Collection<Long> noteIds);

    /** Retire links to a moved document on the former chart, retaining the signed note history. */
    void detachDocumentFromChart(long documentId, String patient);

    public void save(CaseManagementNoteLink cLink);
}
