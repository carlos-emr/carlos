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
package io.github.carlos_emr.carlos.commn.dao;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.Query;

import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementIssue;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@Transactional
public class CaseManagementIssueNotesDaoImpl implements CaseManagementIssueNotesDao {

    private static final int BATCH_SIZE = 500;

    @PersistenceContext(unitName = "entityManagerFactory")
    protected EntityManager entityManager = null;

    @Override
    public List<CaseManagementIssue> getNoteIssues(Integer noteId) {
        Query query = entityManager.createNativeQuery(
                "select casemgmt_issue.* from casemgmt_issue_notes, casemgmt_issue where note_id=?1 and casemgmt_issue_notes.id=casemgmt_issue.id",
                CaseManagementIssue.class);
        query.setParameter(1, noteId);

        @SuppressWarnings("unchecked")
        List<CaseManagementIssue> results = query.getResultList();
        return (results);
    }

    @Override
    public Map<Integer, List<CaseManagementIssue>> getNoteIssuesByNoteIds(Collection<Integer> noteIds) {
        if (noteIds == null || noteIds.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Long> distinctIds = noteIds.stream().filter(Objects::nonNull).distinct().map(Integer::longValue).toList();
        if (distinctIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Integer, List<CaseManagementIssue>> byNoteId = new HashMap<>();
        for (int offset = 0; offset < distinctIds.size(); offset += BATCH_SIZE) {
            List<Long> chunk = distinctIds.subList(offset, Math.min(distinctIds.size(), offset + BATCH_SIZE));
            List<Object[]> rows = entityManager.createQuery(
                            "select n.id, i from CaseManagementNote n join n.issues i left join fetch i.issue where n.id in (:ids)",
                            Object[].class)
                    .setParameter("ids", chunk)
                    .getResultList();
            for (Object[] row : rows) {
                Long noteId = (Long) row[0];
                if (noteId != null) {
                    byNoteId.computeIfAbsent(noteId.intValue(), ignored -> new ArrayList<>())
                            .add((CaseManagementIssue) row[1]);
                }
            }
        }
        return byNoteId;
    }

    @Override
    public List<Integer> getNoteIdsWhichHaveIssues(String[] issueId) {
        if (issueId == null || issueId.length == 0)
            return null;
        if (issueId.length == 1 && issueId[0].equals(""))
            return null;

        // Build parameterized IN clause
        StringBuilder placeholders = new StringBuilder();
        for (int i = 0; i < issueId.length; i++) {
            if (i > 0) {
                placeholders.append(",");
            }
            placeholders.append("?").append(i + 1);
        }

        // nosemgrep: jpa-sqli -- placeholders are generated positional params (?1, ?2, ...) from array length, bound via setParameter below
        String sql = "select note_id from casemgmt_issue_notes where id in (" + placeholders.toString() + ")";

        Query query = entityManager.createNativeQuery(sql); // nosemgrep: jpa-sqli — positional placeholders (?1,?2,...) generated from array length; values bound via setParameter

        for (int i = 0; i < issueId.length; i++) {
            query.setParameter(i + 1, issueId[i]);
        }

        @SuppressWarnings("unchecked")
        List<Integer> results = query.getResultList();
        return (results);
    }

}
