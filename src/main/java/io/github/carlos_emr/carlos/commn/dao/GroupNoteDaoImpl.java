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

import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import jakarta.persistence.Query;
import jakarta.persistence.FlushModeType;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import io.github.carlos_emr.carlos.commn.model.GroupNoteLink;
import org.springframework.stereotype.Repository;

@Repository
public class GroupNoteDaoImpl extends AbstractDaoImpl<GroupNoteLink> implements GroupNoteDao {

    public GroupNoteDaoImpl() {
        super(GroupNoteLink.class);
    }

    /** Scalar locking read first: no entity hydration or AUTO flush may establish an earlier snapshot. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockNoteForGroupUpdate(Integer noteId) {
        return !entityManager.createNativeQuery("SELECT note_id FROM casemgmt_note WHERE note_id=:noteId FOR UPDATE")
                .setParameter("noteId", noteId).setFlushMode(FlushModeType.COMMIT).getResultList().isEmpty();
    }

    @Override
    public List<GroupNoteLink> findLinksByDemographic(Integer demographicNo) {
        String sqlCommand = "select * from GroupNoteLink where demographicNo=?1 and active=true";

        Query query = entityManager.createNativeQuery(sqlCommand, modelClass);
        query.setParameter(1, demographicNo);

        @SuppressWarnings("unchecked")
        List<GroupNoteLink> results = query.getResultList();

        return (results);
    }

    @Override
    public List<GroupNoteLink> findLinksByNoteId(Integer noteId) {

        String sqlCommand = "select * from GroupNoteLink where noteId=?1 and active=true";

        Query query = entityManager.createNativeQuery(sqlCommand, modelClass);
        query.setParameter(1, noteId);

        @SuppressWarnings("unchecked")
        List<GroupNoteLink> results = query.getResultList();

        return (results);
    }

    @Override
    public List<GroupNoteLink> findLinksOfEveryRevision(Integer noteId) {
        // Revisions share the UUID; the patient is compared too, so a copied UUID never reaches another chart's note.
        List<?> revisions = entityManager.createNativeQuery("select other.note_id from casemgmt_note opened"
                        + " join casemgmt_note other on other.uuid = opened.uuid and other.demographic_no = opened.demographic_no"
                        + " where opened.note_id = ?1 and opened.uuid <> ''")
                .setParameter(1, noteId).getResultList();
        Set<Integer> noteIds = new TreeSet<>();
        noteIds.add(noteId);
        for (Object revision : revisions) {
            noteIds.add(((Number) revision).intValue());
        }
        return entityManager.createQuery("select l from GroupNoteLink l where l.noteId in (:noteIds) and l.active = true"
                        + " order by l.id", GroupNoteLink.class)
                .setParameter("noteIds", noteIds).getResultList();
    }

    /** One conditional update: it sees a withdrawal committed since the link was read, so it cannot undo one. */
    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean retireLink(Integer linkId) {
        return entityManager.createQuery("update GroupNoteLink l set l.active = false where l.id = :id and l.active = true")
                .setParameter("id", linkId).executeUpdate() == 1;
    }

    @Override
    public int getNumberOfLinksByNoteId(Integer noteId) {
        return this.findLinksByNoteId(noteId).size();
    }
}
