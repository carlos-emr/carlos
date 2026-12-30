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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.common.collect.Lists;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import org.springframework.transaction.annotation.Transactional;
import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@Transactional
public class CaseManagementNoteLinkDAOImpl extends AbstractJpaDao implements CaseManagementNoteLinkDAO {

    private static final int BATCH_SIZE = 500;

    // The export caller owns authorization and one bounded read-only source snapshot. No managed
    // link or note is loaded; the rows are the links of the patient's own notes.
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.read(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table.CASE_NOTE_LINK);
    }

    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_LINK);
    }

    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.count(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_LINK, patient);
    }

    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.page(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_LINK, patient, afterId, limit);
    }

    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.chunk(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_LINK, patient, rowId, column, offset, length);
    }

    @Override
    public CaseManagementNoteLink getNoteLink(Long id) {
        CaseManagementNoteLink noteLink = entityManager().find(CaseManagementNoteLink.class, id);
        return noteLink;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId) {
        String hql = "from CaseManagementNoteLink cLink where cLink.tableName = ?1 and cLink.tableId = ?2 order by cLink.id";
        return (List<CaseManagementNoteLink>) JpqlQueryHelper.find(entityManager(), hql, tableName, tableId);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteLink> getLinkByTableId(Integer tableName, Long tableId, String otherId) {
        String hql = "from CaseManagementNoteLink cLink where cLink.tableName = ?1 and cLink.tableId = ?2 and cLink.otherId=?3 order by cLink.id";
        return (List<CaseManagementNoteLink>) JpqlQueryHelper.find(entityManager(), hql, tableName, tableId, otherId);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId) {
        String hql = "from CaseManagementNoteLink cLink where cLink.tableName = ?1 and cLink.tableId = ?2 order by cLink.id desc";
        return (List<CaseManagementNoteLink>) JpqlQueryHelper.find(entityManager(), hql, tableName, tableId);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteLink> getLinkByTableIdDesc(Integer tableName, Long tableId, String otherId) {
        String hql = "from CaseManagementNoteLink cLink where cLink.tableName = ?1 and cLink.tableId = ?2 and cLink.otherId=?3 order by cLink.id desc";
        return (List<CaseManagementNoteLink>) JpqlQueryHelper.find(entityManager(), hql, tableName, tableId, otherId);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteLink> getLinkByNote(Long noteId) {
        String hql = "from CaseManagementNoteLink cLink where cLink.noteId = ?1 order by cLink.id";
        return (List<CaseManagementNoteLink>) JpqlQueryHelper.find(entityManager(), hql, noteId);
    }

    @Override
    public List<CaseManagementNoteLink> getLinkByNoteForUpdate(Long noteId) {
        return entityManager().createQuery(
                "from CaseManagementNoteLink l where l.noteId = :noteId order by l.id",
                CaseManagementNoteLink.class)
                .setParameter("noteId", noteId)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
    }

    @Override
    public CaseManagementNoteLink getLastLinkByTableId(Integer tableName, Long tableId, String otherId) {
        return getLast(getLinkByTableId(tableName, tableId, otherId));
    }

    @Override
    public CaseManagementNoteLink getLastLinkByTableId(Integer tableName, Long tableId) {
        return getLast(getLinkByTableId(tableName, tableId));
    }

    @Override
    public CaseManagementNoteLink getLastLinkByNote(Long noteId) {
        return getLast(getLinkByNote(noteId));
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, CaseManagementNoteLink> getLastLinksByNote(Collection<Long> noteIds) {
        List<Long> ids = noteIds.stream().filter(Objects::nonNull).distinct().toList();
        Map<Long, CaseManagementNoteLink> links = new HashMap<>();
        for (List<Long> batch : Lists.partition(ids, BATCH_SIZE)) {
            List<CaseManagementNoteLink> latest = entityManager().createQuery("""
                    select l from CaseManagementNoteLink l where l.id in (
                        select max(h.id) from CaseManagementNoteLink h
                        where h.noteId in :ids group by h.noteId
                    )
                    """, CaseManagementNoteLink.class)
                    .setParameter("ids", batch)
                    .getResultList();
            for (CaseManagementNoteLink link : latest) {
                links.put(link.getNoteId(), link);
            }
        }
        return links;
    }

    private CaseManagementNoteLink getLast(List<CaseManagementNoteLink> listLink) {
        if (listLink.isEmpty())
            return null;
        return listLink.get(listLink.size() - 1);
    }

    @Override
    @Transactional(propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public void detachDocumentFromChart(long documentId, String patient) {
        // Lock the notes before their links, in the same order as clinical-note revision writers.
        List<CaseManagementNote> notes = entityManager().createQuery("""
                select n from CaseManagementNote n where n.demographic_no = :patient and exists (
                    select l.id from CaseManagementNoteLink l where l.noteId = n.id
                    and l.tableName = :type and l.tableId = :document) order by n.id
                """, CaseManagementNote.class)
                .setParameter("patient", patient).setParameter("type", CaseManagementNoteLink.DOCUMENT)
                .setParameter("document", documentId).setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        for (CaseManagementNote note : notes) {
            List<CaseManagementNoteLink> links = getLinkByNoteForUpdate(note.getId());
            for (CaseManagementNoteLink link : links) {
                if (!CaseManagementNoteLink.DOCUMENT.equals(link.getTableName()) || !Long.valueOf(documentId).equals(link.getTableId())) continue;
                // Archive only the unedited automatic filing note. Keep independent annotations and
                // clinical revisions visible on their own chart, without a link into another chart.
                String text = note.getNote();
                if (links.size() == 1 && note.isSigned() && text != null && text.equals(note.getHistory())
                        && ((CaseManagementNoteLink.DOCUMENT_ASSIGNMENT.equals(link.getOtherId())
                            && text.equals("Document #" + documentId + " was filed on this chart."))
                        || ("-1".equals(note.getProviderNo()) && "-1".equals(note.getSigning_provider_no())
                            && text.startsWith("Document ") && text.contains(" created at ") && text.contains(" by ")))) {
                    note.setArchived(true);
                }
                entityManager().remove(link);
            }
        }
    }

    @Override
    public void save(CaseManagementNoteLink cLink) {
        entityManager().persist(cLink);
    }
}
