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
 * Modifications by CARLOS Contributors, 2026.
 */

package io.github.carlos_emr.carlos.casemgmt.dao;

import java.sql.Timestamp;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import java.util.Arrays;

import org.apache.logging.log4j.Logger;
import org.hibernate.Hibernate;

import jakarta.persistence.Query;
import jakarta.persistence.Tuple;
import jakarta.persistence.TypedQuery;

import io.github.carlos_emr.carlos.PMmodule.model.Program;
import io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteListDTO;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementSearchBean;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.dao.AbstractJpaDao;
import io.github.carlos_emr.carlos.utility.EncounterUtil;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.utility.JpqlQueryHelper;

@Transactional
public class CaseManagementNoteDAOImpl extends AbstractJpaDao implements CaseManagementNoteDAO {

    @Override
    public int replaceUnassignedReporterRole(int roleId) {
        if (roleId <= 0) throw new IllegalArgumentException("Invalid reporter role");
        return entityManager().createNativeQuery("UPDATE casemgmt_note SET reporter_caisi_role=?1 WHERE reporter_caisi_role='0'")
                .setParameter(1, String.valueOf(roleId)).executeUpdate();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportIssueLinkSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTE_ISSUE_LINK);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportIssueLinkReceiptColumns() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.read(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table.CASE_NOTE_ISSUE_LINK);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportIssueLinks(int patient) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.noteIssueLinkCount(entityManager(), patient);
    }
    @Override
    @org.springframework.transaction.annotation.Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public List<io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto> findCdsExportIssueLinksAfter(
            int patient, io.github.carlos_emr.carlos.casemgmt.dto.CdsExportNoteIssueLinkDto after, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.noteIssueLinkPage(entityManager(), patient, after, limit);
    }


    private static Logger log = MiscUtils.getLogger();

    // The export caller owns authorization and one bounded read-only source snapshot. No managed note is loaded.
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.demographic.cds.contract.CdsNativeRowDigest.Column> readCdsExportReceiptColumns() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.read(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportNativeMetadataReadSupport.Table.CASE_NOTES);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public io.github.carlos_emr.carlos.commn.dto.CdsExportTableSchemaDto readCdsExportSourceSchema() {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.schema(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTES);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public long countCdsExportRows(int patient) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.count(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTES, patient);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public java.util.List<io.github.carlos_emr.carlos.commn.dto.CdsExportRawRowDto> findCdsExportRowsAfter(int patient, Long afterId, int limit) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.page(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTES, patient, afterId, limit);
    }
    @Override
    @Transactional(readOnly = true, propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
    public byte[] readCdsExportValueChunk(int patient, long rowId, String column, long offset, int length) {
        return io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.chunk(entityManager(), io.github.carlos_emr.carlos.commn.dao.CdsExportPatientTableReadSupport.Plan.CASE_NOTES, patient, rowId, column, offset, length);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> findAll() {
        log.warn(
                "A METHOD THAT IS LIKELY TO CAUSE A CRASH HAS BEEN INVOKED. PLEASE LIMIT THE USE OF THIS METHOD, AS IT'S LIKELY TO EXHAUST MEMORY AND MAY LEAD TO A SERVER CRASH. CONSIDER PAGINATING THE INVOCATION INSTEAD");
        return (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), "FROM CaseManagementNote");
    }

    /**
     * Returns the distinct providers who edited this note's revision group.
     * A missing or blank revision UUID limits the lookup to the recorded
     * provider; if that provider is absent, the result is empty.
     *
     * @param note the non-null note whose recorded author or revision UUID identifies its editors
     * @return a {@code List<Provider>} of matching editors, possibly empty
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<Provider> getEditors(CaseManagementNote note) {
        String uuid = note.getUuid();
        if (uuid == null || uuid.isBlank()) {
            // Older OSCAR notes may have no revision UUID. Their recorded
            // author still applies; an empty UUID must not join other notes.
            String providerNo = note.getProviderNo();
            if (providerNo == null || providerNo.isBlank()) return Collections.emptyList();
            return (List<Provider>) JpqlQueryHelper.find(entityManager(),
                    "select p from Provider p where p.providerNo = ?1", providerNo);
        }
        String hql = "select distinct p from Provider p, CaseManagementNote cmn where p.providerNo = cmn.providerNo and cmn.uuid = ?1";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, uuid);
    }

    // Load All requests may select far more notes than an ordinary 20-row page.
    private static final int TIMELINE_BATCH_SIZE = 500;

    @Override
    public Map<Long, List<Provider>> getTimelineEditors(List<CaseManagementNote> notes) {
        return timelineEditors(notes, "p", row -> (Provider) row[2], this::getEditors);
    }

    @Override
    public Map<Long, List<String>> getTimelineEditorNames(List<CaseManagementNote> notes) {
        // Keep providerNo in DISTINCT for namesakes, but leave the MEDIUMTEXT comments
        // out of the temporary table used to deduplicate revisions.
        return timelineEditors(notes, "p.providerNo, p.lastName, p.firstName",
                row -> Provider.formatName((String) row[3], (String) row[4]),
                note -> getEditors(note).stream().map(Provider::getFormattedName).toList());
    }

    private <T> Map<Long, List<T>> timelineEditors(List<CaseManagementNote> notes, String projection,
                                                  Function<Object[], T> editor, Function<CaseManagementNote, List<T>> fallback) {
        Map<Long, List<T>> result = new HashMap<>();
        for (int start = 0; start < notes.size(); start += TIMELINE_BATCH_SIZE) {
            List<CaseManagementNote> batch = notes.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, notes.size()));
            Map<Long, String> revisions = new HashMap<>();
            Map<Long, String> authors = new HashMap<>();
            for (CaseManagementNote note : batch) {
                if (result.containsKey(note.getId())) continue;
                if (note.getUuid() != null && !note.getUuid().isBlank()) {
                    revisions.put(note.getId(), note.getUuid());
                } else if (note.getProviderNo() != null && !note.getProviderNo().isBlank()) {
                    authors.put(note.getId(), note.getProviderNo());
                } else {
                    result.put(note.getId(), new ArrayList<>());
                }
            }
            loadTimelineEditors(revisions, true, result, projection, editor);
            loadTimelineEditors(authors, false, result, projection, editor);
            for (CaseManagementNote note : batch) {
                // A row can change or disappear between loading its body and reading its
                // editors. Preserve the original snapshot's author or UUID in that case.
                result.computeIfAbsent(note.getId(), ignored -> fallback.apply(note));
            }
        }
        return result;
    }

    private <T> void loadTimelineEditors(Map<Long, String> keys, boolean revisions, Map<Long, List<T>> result,
                                         String projection, Function<Object[], T> editor) {
        if (keys.isEmpty()) return;
        // Group by the selected primary key. UUID and provider matching must use the
        // database collation, including legacy values that differ only by case.
        String hql = revisions
                ? "select distinct n.id, n.uuid, " + projection + " from CaseManagementNote n "
                    + "left join CaseManagementNote r on r.uuid = n.uuid left join Provider p on p.providerNo = r.providerNo "
                    + "where n.id in :ids"
                : "select n.id, n.providerNo, " + projection + " from CaseManagementNote n "
                    + "left join Provider p on p.providerNo = n.providerNo where n.id in :ids";
        for (Object[] row : entityManager().createQuery(hql, Object[].class).setParameter("ids", keys.keySet()).getResultList()) {
            Long id = (Long) row[0];
            if (keys.get(id).equals(row[1])) {
                List<T> editors = result.computeIfAbsent(id, ignored -> new ArrayList<>());
                if (row[2] != null) editors.add(editor.apply(row));
            }
        }
    }

    @Override
    public Map<Long, List<CaseManagementIssue>> getTimelineIssues(List<Long> noteIds) {
        Map<Long, List<CaseManagementIssue>> result = new HashMap<>();
        List<Long> ids = noteIds.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += TIMELINE_BATCH_SIZE) {
            List<Long> batch = ids.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, ids.size()));
            var rows = entityManager().createQuery(
                    "select n.id, i from CaseManagementNote n join n.issues i left join fetch i.issue where n.id in :ids", Object[].class)
                    .setParameter("ids", batch).getResultList();
            for (Object[] row : rows) {
                result.computeIfAbsent((Long) row[0], ignored -> new ArrayList<>()).add((CaseManagementIssue) row[1]);
            }
        }
        return result;
    }

    @Override
    public Set<Long> getSupersededNoteIds(Collection<Long> noteIds) {
        Set<Long> superseded = new HashSet<>();
        List<Long> ids = noteIds.stream().distinct().toList();
        for (int start = 0; start < ids.size(); start += TIMELINE_BATCH_SIZE) {
            superseded.addAll(entityManager().createQuery("select n.id from CaseManagementNote n where n.id in :ids"
                            + " and n.uuid <> '' and exists (select later.id from CaseManagementNote later"
                            + " where later.uuid = n.uuid and later.demographic_no = n.demographic_no and later.id > n.id)", Long.class)
                    .setParameter("ids", ids.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, ids.size()))).getResultList());
        }
        return superseded;
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Provider> getAllEditors(String demographicNo) {
        if (demographicNo == null) return Collections.emptyList();
        String hql = "select distinct p from Provider p, CaseManagementNote cmn where p.providerNo = cmn.providerNo and cmn.demographic_no = ?1";
        return (List<Provider>) JpqlQueryHelper.find(entityManager(), hql, demographicNo);
    }

    /**
     * Returns notes sharing the revision UUID, ordered by update date and ID.
     * A missing or blank UUID yields no history, so unrelated legacy notes
     * never become a shared revision group.
     *
     * @param note the non-null note whose revision UUID identifies its history
     * @return a {@code List<CaseManagementNote>} in revision order, or empty when no UUID is recorded
     */
    @Override
    public List<CaseManagementNote> getHistory(CaseManagementNote note) {
        String uuid = note.getUuid();
        if (uuid == null || uuid.isBlank()) return Collections.emptyList();
        return notesWithAuthors(entityManager().createQuery(DISPLAY_NOTES
                        + "where cmn.uuid = :uuid order by cmn.update_date asc, cmn.id asc", Tuple.class)
                .setParameter("uuid", uuid).getResultList());
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getIssueHistory(String issueIds, String demoNo) {
        List<CaseManagementNote> issueListReturn = new ArrayList<CaseManagementNote>();

        List<Long> issueIdList = parseIssueIds(issueIds.split(","));

        Map<String, Object> params = new HashMap<>();
        params.put("issueIds", issueIdList);
        params.put("demoNo", demoNo);

        String hql = "select cmn from CaseManagementNote cmn join cmn.issues i where i.issue_id in (:issueIds) and cmn.demographic_no = :demoNo ORDER BY cmn.observation_date asc";
        List<CaseManagementNote> issueList = (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql, params);

        hql = "select max(cmn.id) from CaseManagementNote cmn join cmn.issues i where i.issue_id in (:issueIds) and cmn.demographic_no = :demoNo group by cmn.uuid order by max(cmn.id)";
        List<Long> currNoteList = (List<Long>) JpqlQueryHelper.find(entityManager(), hql, params);

        for (CaseManagementNote issueNote : issueList) {
            if (currNoteList.contains(issueNote.getId())) {
                issueListReturn.add(issueNote);
            }
        }

        return completeDisplayPage(issueListReturn);
    }

    @Override
    public CaseManagementNote getNote(Long id) {
        CaseManagementNote note = entityManager().find(CaseManagementNote.class, id);
        // Keep find() here. A query could flush the caller's submitted changes
        // before a legacy revision has locked and re-read the stored note.
        if (note != null) {
            note.setProvider(note.getProviderNo() == null ? null : entityManager().find(Provider.class, note.getProviderNo()));
            for (CaseManagementIssue link : note.getIssues()) Hibernate.initialize(link.getIssue());
        }
        return note;
    }

    @Override
    public CaseManagementNote getNoteForUpdate(Long id) {
        // A locking query can otherwise return an older or edited first-level-cache instance.
        // Keep the caller's draft intact, but load the historical values from a current read.
        CaseManagementNote cached = entityManager().find(CaseManagementNote.class, id);
        if (cached != null) entityManager().detach(cached);
        List<CaseManagementNote> notes = entityManager().createQuery(
                "select n from CaseManagementNote n where n.id = :id", CaseManagementNote.class)
                .setParameter("id", id)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        return notes.isEmpty() ? null : notes.getFirst();
    }

    @Override
    public List<CaseManagementNote> getNotes(List<Long> ids) {
        if (ids.isEmpty()) return new ArrayList<>();
        // The timeline reads issue links once for the visible page, after filtering
        // group notes. It does not render CPP extensions.
        return notesWithAuthors(entityManager().createQuery("""
                select n, p from CaseManagementNote n left join Provider p on p.providerNo = n.providerNo
                where n.id in :ids
                """, Tuple.class).setParameter("ids", ids).getResultList());
    }

    private static List<CaseManagementNote> notesWithAuthors(List<Tuple> rows) {
        // A fetch join returns one tuple per link. Keep root order, including
        // unlinked notes and authors that have disappeared from the directory.
        Map<Long, CaseManagementNote> notes = new LinkedHashMap<>();
        for (Tuple row : rows) {
            CaseManagementNote note = row.get(0, CaseManagementNote.class);
            note.setProvider(row.get(1, Provider.class));
            notes.put(note.getId(), note);
        }
        return new ArrayList<>(notes.values());
    }

    private static final String DISPLAY_NOTES = """
            select cmn, p from CaseManagementNote cmn
            left join Provider p on p.providerNo = cmn.providerNo
            left join fetch cmn.issues link left join fetch link.issue
            """;

    /**
     * Keep limits and issue filters on the original roots. Loading links in a
     * separate query also prevents a Cartesian product with CPP extensions.
     * Both queries run in this transaction and share the managed note instances.
     */
    private List<CaseManagementNote> completeDisplayPage(List<CaseManagementNote> notes) {
        List<Long> ids = notes.stream().map(CaseManagementNote::getId).distinct().toList();
        for (int start = 0; start < ids.size(); start += TIMELINE_BATCH_SIZE) {
            List<Long> batch = ids.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, ids.size()));
            notesWithAuthors(entityManager().createQuery(DISPLAY_NOTES + "where cmn.id in :ids", Tuple.class)
                    .setParameter("ids", batch).getResultList());
        }
        return notes;
    }

    @Override
    public CaseManagementNote getMostRecentNote(String uuid) {
        List<CaseManagementNote> notes = notesWithAuthors(entityManager().createQuery(DISPLAY_NOTES + """
                where cmn.uuid = :uuid and cmn.id = (
                    select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.uuid = :uuid)
                """, Tuple.class).setParameter("uuid", uuid).getResultList());
        return notes.isEmpty() ? null : notes.getFirst();
    }

    @Override
    public CaseManagementNote getMostRecentNoteForUpdate(String uuid) {
        // Lock in a stable order so competing edits serialize on the same logical note.
        // This is a current locking read, including under MariaDB's REPEATABLE READ isolation.
        List<CaseManagementNote> revisions = entityManager().createQuery(
                "select n from CaseManagementNote n where n.uuid = :uuid order by n.id", CaseManagementNote.class)
                .setParameter("uuid", uuid)
                .setLockMode(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
                .getResultList();
        return revisions.isEmpty() ? null : revisions.getLast();
    }

    @Override
    public List<CaseManagementNote> getNotesByUUID(String uuid) {
        return notesWithAuthors(entityManager().createQuery(DISPLAY_NOTES
                        + "where cmn.uuid = :uuid order by cmn.id", Tuple.class)
                .setParameter("uuid", uuid).getResultList());
    }

    @Override
    public List<CaseManagementNote> getCPPNotes(String demoNo, long issueId, String staleDate) {
        Date d;
        GregorianCalendar cal = new GregorianCalendar(1970, 1, 1);
        if (staleDate != null) {

            try {
                SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
                d = formatter.parse(staleDate);
            } catch (ParseException e) {
                d = cal.getTime();
                MiscUtils.getLogger().error("Error", e);
            }
        } else {
            d = cal.getTime();
        }

        String hql = "select distinct cmn from CaseManagementNote cmn join cmn.issues i where i.issue_id = ?1 and cmn.demographic_no = ?2 and (cmn.observation_date >= ?3 or cmn.observation_date is null) and cmn.id in (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.demographic_no = ?4 GROUP BY cmn2.uuid) ORDER BY cmn.observation_date asc, cmn.id asc";

        @SuppressWarnings("unchecked")
        List<CaseManagementNote> result = (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql,
                issueId, demoNo, d, demoNo);
        return completeDisplayPage(result);
    }

    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no, String[] issues, String staleDate) {
        if (issues == null || issues.length == 0) {
            return new ArrayList<CaseManagementNote>();
        }

        List<Long> issueIdList = parseIssueIds(issues);

        Date d;
        try {
            SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");
            d = formatter.parse(staleDate);
        } catch (ParseException e) {
            GregorianCalendar cal = new GregorianCalendar(1970, 1, 1);
            d = cal.getTime();
            MiscUtils.getLogger().error("Error", e);
        }

        String hql = "select distinct cmn from CaseManagementNote cmn join cmn.issues i where i.issue_id in (:issueIds) and cmn.demographic_no = :demoNo and (cmn.observation_date >= :staleDate or cmn.observation_date is null) and cmn.id in (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.demographic_no = :demoNo GROUP BY cmn2.uuid) ORDER BY cmn.observation_date asc, cmn.id asc";
        Map<String, Object> params = new HashMap<>();
        params.put("issueIds", issueIdList);
        params.put("demoNo", demographic_no);
        params.put("staleDate", d);

        @SuppressWarnings("unchecked")
        List<CaseManagementNote> result = (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql, params);
        return completeDisplayPage(result);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no, String staleDate) {
        Query q = entityManager().createNamedQuery("mostRecentTime");
        q.setParameter("demographicNo", demographic_no);
        q.setParameter("staleDate", staleDate);
        return completeDisplayPage((List<CaseManagementNote>) q.getResultList());
    }

    // A revision can move a note to another patient. Find the latest ID across the entire
    // UUID chain before filtering by patient, or a superseded note reappears on the old chart.
    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no) {
        return notesWithAuthors(entityManager().createQuery(DISPLAY_NOTES + """
                where cmn.demographic_no = :patient and cmn.id = (
                    select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.uuid = cmn.uuid)
                order by cmn.observation_date
                """, Tuple.class).setParameter("patient", demographic_no).getResultList());
    }

    @Override
    public List<CaseManagementNote> getNotesByDemographicSince(String demographic_no, Date date) {
        if (demographic_no == null || date == null) return Collections.emptyList();
        String hql = "select cmn from CaseManagementNote cmn where cmn.demographic_no = ?1 and cmn.update_date > ?2 and cmn.locked = false and cmn.id = (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.uuid = cmn.uuid) order by cmn.observation_date";
        return (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql, demographic_no, date);
    }

    @Override
    public long getNotesCountByDemographicId(String demographic_no) {
        String hql = "select count(*) from CaseManagementNote cmm where cmm.demographic_no = ?1";
        return ((Long) JpqlQueryHelper.find(entityManager(), hql, demographic_no).get(0)).longValue();
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Object[]> getRawNoteInfoByDemographic(String demographic_no) {
        String hql = "select cmn.id,cmn.observation_date,cmn.providerNo,cmn.program_no,cmn.reporter_caisi_role,cmn.uuid from CaseManagementNote cmn where cmn.demographic_no = ?1 order by cmn.update_date DESC";
        return (List<Object[]>) JpqlQueryHelper.find(entityManager(), hql, demographic_no);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Map<String, Object>> getRawNoteInfoMapByDemographic(String demographic_no) {
        String hql = "select new map(cmn.id as id,cmn.observation_date as observation_date,cmn.providerNo as providerNo,cmn.program_no as program_no,cmn.reporter_caisi_role as reporter_caisi_role,cmn.uuid as uuid, cmn.update_date as update_date) from CaseManagementNote cmn where cmn.demographic_no = ?1 order by cmn.update_date DESC, cmn.id DESC";
        return (List<Map<String, Object>>) JpqlQueryHelper.find(entityManager(), hql, demographic_no);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Map<String, Object>> getUnsignedRawNoteInfoMapByDemographic(String demographic_no) {
        String hql = """
                select new map(cmn.id as id, cmn.observation_date as observation_date, cmn.providerNo as providerNo,
                    cmn.program_no as program_no, cmn.reporter_caisi_role as reporter_caisi_role,
                    cmn.uuid as uuid, cmn.update_date as update_date)
                from CaseManagementNote cmn
                where cmn.demographic_no = ?1 and cmn.signed = ?2
                  and (cmn.uuid is null or trim(cmn.uuid) = ''
                    or cmn.id = (select max(revision.id) from CaseManagementNote revision where revision.uuid = cmn.uuid))
                order by cmn.update_date desc, cmn.id desc
                """;
        return (List<Map<String, Object>>) JpqlQueryHelper.find(entityManager(), hql, demographic_no, false);
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no, Integer maxNotes) {
        String hql = "select cmn from CaseManagementNote cmn where cmn.demographic_no = ?1 and cmn.id = (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.uuid = cmn.uuid) order by cmn.observation_date desc";
        return completeDisplayPage((List<CaseManagementNote>) JpqlQueryHelper.findWithLimit(entityManager(), hql, maxNotes, demographic_no));
    }

    // Test membership separately so matching two issues cannot multiply extension rows.
    private static final String ACTIVE_NOTES = """
            select n from CaseManagementNote n
            left join fetch n.extend
            where n.demographic_no = :demoNo and n.archived = false
              and exists (select 1 from CaseManagementNote linked join linked.issues i
                          where linked.id = n.id and i.issue_id in (:issueIds))
            """;
    // Only the single-issue view groups null UUIDs within this patient.
    private static final String ACTIVE_NOTES_SINGLE_ISSUE = ACTIVE_NOTES + """
              and n.id in (select max(r.id) from CaseManagementNote r where r.demographic_no = :demoNo group by r.uuid)
            order by n.position, n.observation_date desc
            """;
    private static final String ACTIVE_NOTES_MULTIPLE_ISSUES = ACTIVE_NOTES + """
              and n.id = (select max(r.id) from CaseManagementNote r where r.uuid = n.uuid)
            order by n.position, n.observation_date desc
            """;

    @Override
    public List<CaseManagementNote> getActiveNotesByDemographic(String demographic_no, String[] issues) {
        if (issues == null || issues.length == 0) {
            return new ArrayList<>();
        }

        var query = issues.length == 1
                ? entityManager().createQuery(ACTIVE_NOTES_SINGLE_ISSUE, CaseManagementNote.class)
                : entityManager().createQuery(ACTIVE_NOTES_MULTIPLE_ISSUES, CaseManagementNote.class);
        return completeDisplayPage(query
                .setParameter("demoNo", demographic_no)
                .setParameter("issueIds", parseIssueIds(issues))
                .getResultList());
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no, String[] issueIds, Integer maxNotes) {
        if (issueIds == null || issueIds.length == 0) {
            return new ArrayList<CaseManagementNote>();
        }

        List<Long> issueIdList = parseIssueIds(issueIds);
        String hql = "select cmn from CaseManagementNote cmn join cmn.issues i where i.issue_id in (:issueIds) and cmn.demographic_no = :demoNo and cmn.id = (select max(cmn2.id) from CaseManagementNote cmn2 where cmn.uuid = cmn2.uuid) order by cmn.observation_date desc";
        Map<String, Object> params = new HashMap<>();
        params.put("issueIds", issueIdList);
        params.put("demoNo", demographic_no);
        return completeDisplayPage((List<CaseManagementNote>) JpqlQueryHelper.findWithLimit(entityManager(), hql, maxNotes, params));
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographic(String demographic_no, String[] issueIds) {
        if (issueIds == null || issueIds.length == 0) {
            return new ArrayList<CaseManagementNote>();
        }

        List<Long> issueIdList = parseIssueIds(issueIds);
        // Match the active CPP order, including legacy null positions, and break date ties by revision ID.
        String hql = """
                select cmn from CaseManagementNote cmn join cmn.issues i
                where i.issue_id in (:issueIds) and cmn.demographic_no = :demoNo
                  and cmn.id = (select max(cmn2.id) from CaseManagementNote cmn2 where cmn.uuid = cmn2.uuid)
                order by cmn.position asc nulls first, cmn.observation_date desc nulls last, cmn.id desc
                """;
        Map<String, Object> params = new HashMap<>();
        params.put("issueIds", issueIdList);
        params.put("demoNo", demographic_no);
        return completeDisplayPage((List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql, params));
    }

    @Override
    public Collection<CaseManagementNote> findNotesByDemographicAndIssueCode(Integer demographic_no,
                                                                             String[] issueCodes) {
        StringBuilder sqlCommand = new StringBuilder(
                "select distinct casemgmt_note.note_id from issue,casemgmt_issue,casemgmt_issue_notes,casemgmt_note " +
                "where casemgmt_issue.issue_id=issue.issue_id and casemgmt_issue.demographic_no=:demographicNo ");
            
        if (issueCodes != null && issueCodes.length > 0) {
            sqlCommand.append("and issue.code in (:issueCodes) ");
        }
            
        sqlCommand.append("and casemgmt_issue_notes.id=casemgmt_issue.id and casemgmt_issue_notes.note_id=casemgmt_note.note_id");
            
        Query query = entityManager().createNativeQuery(sqlCommand.toString());
        query.setParameter("demographicNo", demographic_no);

        if (issueCodes != null && issueCodes.length > 0) {
            // Hibernate 7 extension: setParameter with a List on a native query expands the collection
            // into the IN clause — this is not guaranteed by the JPA spec but is supported by Hibernate
            // as NativeQueryImplementor (replaces the pre-migration setParameterList() call).
            query.setParameter("issueCodes", Arrays.asList(issueCodes));
        }

        @SuppressWarnings("unchecked")
        List<?> ids = query.getResultList();
        List<Long> noteIds = new ArrayList<>(ids.size());
        for (Object id : ids) {
            if (id instanceof Number) {
                noteIds.add(((Number) id).longValue());
            } else {
                log.warn("findNotesByDemographicAndIssueCode: unexpected non-Number id type: {}", id == null ? "null" : id.getClass().getName());
            }
        }
        if (noteIds.isEmpty()) {
            return new ArrayList<>();
        }

        List<CaseManagementNote> notes = new ArrayList<>(noteIds.size());
        for (int start = 0; start < noteIds.size(); start += TIMELINE_BATCH_SIZE) {
            List<Long> chunk = noteIds.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, noteIds.size()));
            // An old issue link survives a chart transfer. Check the note itself
            // and exclude chains moved away since that link, even when the new
            // revision no longer carries the issue. Legacy blank UUIDs are local.
            List<CaseManagementNote> loaded = notesWithAuthors(entityManager().createQuery("""
                    select n, p from CaseManagementNote n left join Provider p on p.providerNo = n.providerNo
                    left join fetch n.issues i left join fetch i.issue
                    where n.id in (:ids) and n.demographic_no = :patient
                      and (n.uuid is null or trim(n.uuid) = '' or not exists (
                          select 1 from CaseManagementNote later
                          where later.uuid = n.uuid and later.id > n.id
                            and (later.demographic_no is null or later.demographic_no <> :patient)))
                    """, Tuple.class)
                    .setParameter("ids", chunk)
                    .setParameter("patient", String.valueOf(demographic_no))
                    .getResultList());
            notes.addAll(loaded);
        }

        // Keep the newest revision per UUID; database timestamp precision can leave tied updates.
        HashMap<String, CaseManagementNote> uniqueForUuid = new HashMap<String, CaseManagementNote>();
        for (CaseManagementNote note : notes) {
            CaseManagementNote existingNote = uniqueForUuid.get(note.getUuid());
            if (existingNote == null || note.getUpdate_date().after(existingNote.getUpdate_date())
                    || (note.getUpdate_date().compareTo(existingNote.getUpdate_date()) == 0
                        && note.getId() > existingNote.getId()))
                uniqueForUuid.put(note.getUuid(), note);
        }

        // Observation dates are sort keys, not note identities: distinct UUIDs can share one date.
        List<CaseManagementNote> sortedResults = new ArrayList<>(uniqueForUuid.size());
        sortedResults.addAll(uniqueForUuid.values());
        sortedResults.sort(CaseManagementNote.observationDateComparator(true));

        return sortedResults;
    }


    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographicDateRange(String demographic_no, Date startDate,
                                                                   Date endDate) {
        Query q = entityManager().createNamedQuery("mostRecentDateRange");
        q.setParameter("demographicNo", demographic_no);
        q.setParameter("startDate", startDate);
        q.setParameter("endDate", endDate);
        return completeDisplayPage((List<CaseManagementNote>) q.getResultList());
    }

    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNote> getNotesByDemographicLimit(String demographic_no, Integer offset,
                                                               Integer numToReturn) {
        Query q = entityManager().createNamedQuery("mostRecentLimit");
        q.setParameter("demographicNo", demographic_no);
        q.setFirstResult(offset);
        q.setMaxResults(numToReturn);
        return completeDisplayPage((List<CaseManagementNote>) q.getResultList());
    }

    @Override
    @Transactional(readOnly = false)
    public void updateNote(CaseManagementNote note) {
        note.setUpdate_date(new Date());
        entityManager().merge(note);
        entityManager().flush();
    }

    /**
     * Saves a case management note, handling both new and existing (detached) entities.
     *
     * <p>New notes (null or zero ID) are persisted; existing notes (positive ID) are
     * merged back into the persistence context. A UUID and update_date are assigned
     * automatically if not already set.</p>
     *
     * @param note CaseManagementNote the note entity to save; must not be null
     */
    @Override
    @Transactional(readOnly = false)
    public void saveNote(CaseManagementNote note) {
        if (note.getUuid() == null) {
            UUID uuid = UUID.randomUUID();
            note.setUuid(uuid.toString());
        }
        if (note.getUpdate_date() == null) {
            note.setUpdate_date(new Date());
        }
        // Callers (e.g. saveCaseManagementNote) may pass detached entities with
        // existing IDs — merge reattaches them. persist is for new notes only.
        // updateNote() also exists but callers historically use saveNote for both.
        if (note.getId() != null && note.getId() > 0) {
            entityManager().merge(note);
        } else {
            entityManager().persist(note);
        }
        entityManager().flush();
    }

    /**
     * Saves a case management note and returns the managed entity.
     *
     * <p>For new notes (null or zero ID), the original instance is persisted and returned.
     * For existing notes (positive ID), the detached entity is merged and the newly managed
     * instance is returned — callers should use the returned reference, not the original.</p>
     *
     * @param note CaseManagementNote the note entity to save; must not be null
     * @return Object the managed CaseManagementNote instance after persist or merge
     */
    @Override
    @Transactional(readOnly = false)
    public Object saveAndReturn(CaseManagementNote note) {
        if (note.getUuid() == null) {
            UUID uuid = UUID.randomUUID();
            note.setUuid(uuid.toString());
        }
        if (note.getUpdate_date() == null) {
            note.setUpdate_date(new Date());
        }
        if (note.getId() != null && note.getId() > 0) {
            return entityManager().merge(note);
        } else {
            entityManager().persist(note);
            return note;
        }
    }

    @Override
    public List<CaseManagementNote> search(CaseManagementSearchBean searchBean) {
        SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");

        try {
            String hql = "FROM CaseManagementNote cmn WHERE cmn.demographic_no = :demoNo";
            Map<String, Object> params = new HashMap<>();
            params.put("demoNo", searchBean.getDemographicNo());

            if (searchBean.getSearchRoleId() > 0) {
                hql += " AND cmn.reporter_caisi_role = :roleId";
                params.put("roleId", String.valueOf(searchBean.getSearchRoleId()));
            }

            if (searchBean.getSearchProgramId() > 0) {
                hql += " AND cmn.program_no = :programId";
                params.put("programId", String.valueOf(searchBean.getSearchProgramId()));
            }

            Date startDate;
            Date endDate;
            if (searchBean.getSearchStartDate().length() > 0) {
                startDate = formatter.parse(searchBean.getSearchStartDate());
            } else {
                startDate = formatter.parse("1970-01-01");
            }
            if (searchBean.getSearchEndDate().length() > 0) {
                endDate = formatter.parse(searchBean.getSearchEndDate());
            } else {
                endDate = new Date();
            }
            hql += " AND cmn.update_date BETWEEN :startDate AND :endDate";
            params.put("startDate", startDate);
            params.put("endDate", endDate);

            hql += " ORDER BY cmn.update_date DESC";

            @SuppressWarnings("unchecked")
            List<CaseManagementNote> results = (List<CaseManagementNote>) JpqlQueryHelper.find(
                    entityManager(), hql, params);
            return completeDisplayPage(results);

        } catch (ParseException e) {
            log.warn("search: failed to parse date range from search bean", e);
            return Collections.emptyList();
        }
    }

    @Override
    public List<Long> getAllNoteIds() {
        @SuppressWarnings("unchecked")
        List<Long> results = (List<Long>) JpqlQueryHelper.find(entityManager(), "select n.id from CaseManagementNote n");
        return results;
    }

    @Override
    public boolean haveIssue(Long issid, String demoNo) {
        Query query = entityManager().createNativeQuery(
                "SELECT * FROM casemgmt_issue_notes WHERE id = :issId");
        query.setParameter("issId", issid);
        List<?> results = query.getResultList();
        return !results.isEmpty();
    }

    @Override
    public boolean haveIssue(String issueCode, Integer demographicId) {
        Query query = entityManager().createNativeQuery(
                "SELECT casemgmt_issue.id FROM casemgmt_issue_notes, casemgmt_issue, issue WHERE issue.issue_id = casemgmt_issue.issue_id AND casemgmt_issue.id = casemgmt_issue_notes.id AND demographic_no = :demographicId AND issue.code = :issueCode");
        query.setParameter("demographicId", demographicId);
        query.setParameter("issueCode", issueCode);
        return !query.setMaxResults(1).getResultList().isEmpty();
    }

    @Override
    @Transactional(readOnly = true)
    public Set<Long> findUsedIssueIds(Integer demographicId, Collection<Long> issueIds) {
        List<Long> ids = issueIds.stream().distinct().toList();
        Set<Long> used = new HashSet<>();
        // Only the outer selection is filtered for display. Compare codes in SQL so the
        // database collation also applies to links on hidden issues and archived notes.
        for (int start = 0; start < ids.size(); start += TIMELINE_BATCH_SIZE) {
            List<?> rows = entityManager().createNativeQuery("""
                    SELECT displayed.id
                    FROM casemgmt_issue displayed
                    JOIN issue catalog ON catalog.issue_id = displayed.issue_id
                    WHERE displayed.demographic_no = :demographicId AND displayed.id IN (:ids)
                      AND EXISTS (
                          SELECT 1 FROM casemgmt_issue linked
                          JOIN issue matching ON matching.issue_id = linked.issue_id
                          JOIN casemgmt_issue_notes links ON links.id = linked.id
                          WHERE linked.demographic_no = displayed.demographic_no
                            AND matching.code = catalog.code
                      )
                    """)
                    .setParameter("demographicId", demographicId)
                    .setParameter("ids", ids.subList(start, Math.min(start + TIMELINE_BATCH_SIZE, ids.size())))
                    .getResultList();
            for (Object row : rows) used.add(((Number) row).longValue());
        }
        return used;
    }

    /*
     * select issue_id from issue where code = 'Concerns';
     */

    @Override
    public int getNoteCountForProviderForDateRange(String providerNo, Date startDate, Date endDate) {
        try {
            String sqlCommand = "select count(distinct uuid) from casemgmt_note where provider_no = :providerNo and observation_date >= :startDate and observation_date <= :endDate";

            Query query = entityManager().createNativeQuery(sqlCommand);
            query.setParameter("providerNo", providerNo);
            query.setParameter("startDate", new Timestamp(startDate.getTime()));
            query.setParameter("endDate", new Timestamp(endDate.getTime()));

            Number result = (Number) query.getSingleResult();
            return result != null ? result.intValue() : 0;
        } catch (RuntimeException e) {
            log.error("getNoteCountForProviderForDateRange failed for providerNo={}", providerNo, e);
            throw e;
        }
    }

    @Override
    public int getNoteCountForProviderForDateRangeWithIssueId(String providerNo, Date startDate, Date endDate,
                                                              String issueCode) {
        try {
            // Step 1: Get issue_id from issue code
            String getIssueIdSql = "SELECT issue_id FROM issue WHERE code = :issueCode";
            log.debug(getIssueIdSql);

            Query issueQuery = entityManager().createNativeQuery(getIssueIdSql);
            issueQuery.setParameter("issueCode", issueCode);

            List<?> issueResults = issueQuery.getResultList();
            if (issueResults.isEmpty()) {
                log.debug("Could not find issueCode: " + issueCode);
                return 0;
            }
            int issueId = ((Number) issueResults.get(0)).intValue();

            log.debug("issue Code " + issueCode + " id :" + issueId);

            // Step 2: Count notes with the issue_id
            String sqlCommand = "select count(distinct uuid) from casemgmt_issue c, casemgmt_issue_notes cin, casemgmt_note cn where c.issue_id = :issueId and c.id = cin.id and cin.note_id = cn.note_id and cn.provider_no = :providerNo and observation_date >= :startDate and observation_date <= :endDate";
            log.debug(sqlCommand);

            Query countQuery = entityManager().createNativeQuery(sqlCommand);
            countQuery.setParameter("issueId", issueId);
            countQuery.setParameter("providerNo", providerNo);
            countQuery.setParameter("startDate", new Timestamp(startDate.getTime()));
            countQuery.setParameter("endDate", new Timestamp(endDate.getTime()));

            Number result = (Number) countQuery.getSingleResult();
            int finalCount = result != null ? result.intValue() : 0;
            return finalCount;
        } catch (RuntimeException e) {
            log.error("getNoteCountForProviderForDateRangeWithIssueId failed for issueCode={}", issueCode, e);
            throw e;
        }
    }

    // used by decision support to search through the notes for a string
    @Override
    public List<CaseManagementNote> searchDemographicNotes(String demographic_no, String searchString) {
        String hql = "select distinct cmn from CaseManagementNote cmn where cmn.id in (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.demographic_no = ?1 GROUP BY cmn2.uuid) and cmn.demographic_no = ?2 and cmn.note like ?3 and cmn.archived = false";

        @SuppressWarnings("unchecked")
        List<CaseManagementNote> result = (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), hql,
                demographic_no, demographic_no, searchString);
        return result;
    }

    @Override
    public List<CaseManagementNote> getCaseManagementNoteByProgramIdAndObservationDate(Integer programId,
                                                                                       Date minObservationDate, Date maxObservationDate) {
        String queryStr = "FROM CaseManagementNote x WHERE x.program_no=?1 and x.observation_date>=?2 and x.observation_date<=?3";

        @SuppressWarnings("unchecked")
        List<CaseManagementNote> rs = (List<CaseManagementNote>) JpqlQueryHelper.find(entityManager(), queryStr,
                programId.toString(), minObservationDate, maxObservationDate);

        return rs;
    }

    @Override
    public List<CaseManagementNote> getMostRecentNotesByAppointmentNo(int appointmentNo) {
        // Follow changes of appointment within the same chart. A historical link
        // must never pull in a revision that now belongs to another patient.
        return entityManager().createQuery("""
                select distinct latest from CaseManagementNote linked, CaseManagementNote latest
                where linked.appointmentNo = :appointment
                  and latest.demographic_no = linked.demographic_no
                  and latest.id = case when linked.uuid is null or trim(linked.uuid) = '' then linked.id
                      else (select max(r.id) from CaseManagementNote r where r.uuid = linked.uuid) end
                """, CaseManagementNote.class)
                .setParameter("appointment", appointmentNo)
                .getResultList();
    }

    @Override
    public List<CaseManagementNote> getMostRecentNotes(Integer demographicNo) {
        // Print legacy entries individually. A missing UUID cannot identify a
        // revision chain, even if another chart has the same blank value.
        return notesWithAuthors(entityManager().createQuery("""
                select n, p from CaseManagementNote n left join Provider p on p.providerNo = n.providerNo
                left join fetch n.issues i left join fetch i.issue
                where n.demographic_no = :patient
                  and (n.uuid is null or trim(n.uuid) = ''
                    or n.id = (select max(r.id) from CaseManagementNote r where r.uuid = n.uuid))
                order by n.observation_date asc nulls last, n.id
                """, Tuple.class)
                .setParameter("patient", String.valueOf(demographicNo))
                .getResultList());
    }

    @Override
    public Long findMaxNoteId() {
        String sql = "select max(c.id) from CaseManagementNote c";
        @SuppressWarnings("unchecked")
        List<Object> r = (List<Object>) JpqlQueryHelper.find(entityManager(), sql);
        if (r.isEmpty()) {
            return 0L;
        }
        return (Long) r.get(0);

    }

    @SuppressWarnings("unchecked")
    @Override
    public List<Integer> getNotesByFacilitySince(Date date, List<Program> programs) {
        if (programs == null || programs.isEmpty()) {
            return new ArrayList<Integer>();
        }

        List<String> programIds = new ArrayList<String>();
        for (Program p : programs) {
            programIds.add(String.valueOf(p.getId()));
        }

        String hql = "select distinct cmn.demographic_no from CaseManagementNote cmn where cmn.program_no in (:programIds) and cmn.update_date > :updateDate and cmn.locked = false and cmn.id = (select max(cmn2.id) from CaseManagementNote cmn2 where cmn2.uuid = cmn.uuid) order by cmn.observation_date";
        Map<String, Object> params = new HashMap<>();
        params.put("programIds", programIds);
        params.put("updateDate", date);
        List<String> results = (List<String>) JpqlQueryHelper.find(entityManager(), hql, params);

        List<Integer> results2 = new ArrayList<Integer>();
        for (String r : results) {
            results2.add(Integer.parseInt(r));
        }
        return results2;
    }

    private static List<Long> parseIssueIds(String[] ids) {
        List<Long> issueIdList = new ArrayList<Long>();
        for (String id : ids) {
            issueIdList.add(Long.parseLong(id.trim()));
        }
        return issueIdList;
    }

    /**
     * Returns lightweight case management note list DTOs for a demographic, ordered by
     * observation date descending. The projection includes the optional author
     * without the note body, extension rows or linked issues.
     *
     * @param demographicNo String the demographic number
     * @return List&lt;CaseManagementNoteListDTO&gt; ordered by observation_date descending; empty if none found
     * @throws org.hibernate.HibernateException if the underlying query fails
     * @since 2026-04-11
     */
    @SuppressWarnings("unchecked")
    @Override
    public List<CaseManagementNoteListDTO> findNoteDTOsByDemographicNo(String demographicNo) {
        // Provider is annotation-mapped with JavaBean property names; HQL uses providerNo, lastName, and firstName.
        TypedQuery<CaseManagementNoteListDTO> query = entityManager().createQuery("""
                SELECT NEW io.github.carlos_emr.carlos.casemgmt.dto.CaseManagementNoteListDTO(
                    cmn.id, cmn.update_date, cmn.observation_date, cmn.demographic_no,
                    cmn.signed, cmn.providerNo, cmn.signing_provider_no, cmn.encounter_type,
                    cmn.billing_code, cmn.program_no, cmn.uuid,
                    coalesce(cmn.locked, false), coalesce(cmn.archived, false), coalesce(cmn.appointmentNo, 0),
                    p.lastName, p.firstName)
                FROM CaseManagementNote cmn
                LEFT JOIN Provider p ON p.providerNo = cmn.providerNo
                WHERE cmn.demographic_no = :demoNo
                ORDER BY cmn.observation_date DESC
                """,
                CaseManagementNoteListDTO.class);
        query.setParameter("demoNo", demographicNo);
        return query.getResultList();
    }

    /**
     * Returns encounter counts grouped by {@link EncounterUtil.EncounterType} for the
     * notes in the given role (and optionally program) in the date range.
     *
     * <p>Migrated from the legacy static JDBC helper on {@link CaseManagementNoteDAO}:
     * converting to an instance method lets this query participate in the Spring
     * {@link Transactional @Transactional} context via {@link #entityManager()},
     * rather than running outside Spring transactions on an autoCommit connection.</p>
     *
     * @param programId Integer the program number, or {@code null} to span all programs
     * @param roleId int the reporter_caisi_role to match
     * @param startDate Date inclusive lower bound on observation_date
     * @param endDate Date exclusive upper bound on observation_date
     * @return EncounterCounts non-null aggregate, zero-initialised for types with no matches
     */
    @Override
    @Transactional(readOnly = true)
    public EncounterCounts getDemographicEncounterCountsByProgramAndRoleId(Integer programId, int roleId,
                                                                           Date startDate, Date endDate) {
        EncounterCounts results = new EncounterCounts();
        String roleIdParam = String.valueOf(roleId);
        String programIdParam = programId == null ? null : String.valueOf(programId);

        // Broken down by encounter type
        String breakdownSql = String.join(" ",
                "select encounter_type, count(demographic_no), count(distinct demographic_no)",
                "from casemgmt_note n",
                "where reporter_caisi_role = :roleId",
                "and archived = false",
                // Select the latest revision before date/role/program filtering, so an older
                // revision cannot reappear after the current note is moved or archived.
                "and (n.uuid is null or n.uuid = '' or not exists (",
                "select 1 from casemgmt_note newer where newer.uuid = n.uuid",
                "and newer.note_id > n.note_id))",
                "and observation_date >= :startDate",
                "and observation_date < :endDate",
                (programIdParam == null ? "" : "and program_no = :programId"),
                "group by encounter_type");

        Query breakdownQuery = entityManager().createNativeQuery(breakdownSql);
        breakdownQuery.setParameter("roleId", roleIdParam);
        breakdownQuery.setParameter("startDate", new Timestamp(startDate.getTime()));
        breakdownQuery.setParameter("endDate", new Timestamp(endDate.getTime()));
        if (programIdParam != null) breakdownQuery.setParameter("programId", programIdParam);

        @SuppressWarnings("unchecked")
        List<Object[]> breakdownRows = breakdownQuery.getResultList();
        for (Object[] row : breakdownRows) {
            EncounterUtil.EncounterType encounterType = EncounterUtil
                    .getEncounterTypeFromOldDbValue((String) row[0]);
            results.nonUniqueCounts.put(encounterType, ((Number) row[1]).intValue());
            results.uniqueCounts.put(encounterType, ((Number) row[2]).intValue());
        }

        // Total unique count (not broken down)
        String totalSql = String.join(" ",
                "select count(distinct demographic_no)",
                "from casemgmt_note n",
                "where reporter_caisi_role = :roleId",
                "and archived = false",
                // Select the latest revision before date/role/program filtering, so an older
                // revision cannot reappear after the current note is moved or archived.
                "and (n.uuid is null or n.uuid = '' or not exists (",
                "select 1 from casemgmt_note newer where newer.uuid = n.uuid",
                "and newer.note_id > n.note_id))",
                "and observation_date >= :startDate",
                "and observation_date < :endDate",
                (programIdParam == null ? "" : "and program_no = :programId"));

        Query totalQuery = entityManager().createNativeQuery(totalSql);
        totalQuery.setParameter("roleId", roleIdParam);
        totalQuery.setParameter("startDate", new Timestamp(startDate.getTime()));
        totalQuery.setParameter("endDate", new Timestamp(endDate.getTime()));
        if (programIdParam != null) totalQuery.setParameter("programId", programIdParam);

        results.totalUniqueCount = ((Number) totalQuery.getSingleResult()).intValue();

        return results;
    }
}
