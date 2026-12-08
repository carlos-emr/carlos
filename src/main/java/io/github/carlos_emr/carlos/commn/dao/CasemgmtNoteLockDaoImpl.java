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

import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import org.springframework.stereotype.Repository;

import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.util.List;

@Repository
public class CasemgmtNoteLockDaoImpl extends AbstractDaoImpl<CasemgmtNoteLock> implements CasemgmtNoteLockDao {
    public CasemgmtNoteLockDaoImpl() {
        super(CasemgmtNoteLock.class);
    }

    @Override
    public CasemgmtNoteLock findByNoteDemo(Integer demographicNo, Long note_id) {
        Query query = entityManager.createQuery("select lock from CasemgmtNoteLock lock where lock.demographicNo = :demo and lock.noteId = :noteId");

        query.setParameter("demo", demographicNo);
        query.setParameter("noteId", note_id);

        return getSingleResultOrNull(query);
    }

    @Override
    public void remove(String providerNo, Integer demographicNo, Long note_id) {
        Query query = entityManager.createQuery("select lock from CasemgmtNoteLock lock where lock.demographicNo = :demo and lock.providerNo = :providerNo" +
                " and lock.noteId = :note_id");

        query.setParameter("demo", demographicNo);
        query.setParameter("providerNo", providerNo);
        query.setParameter("note_id", note_id);

        CasemgmtNoteLock casemgmtNoteLock = getSingleResultOrNull(query);

        if (casemgmtNoteLock != null) {
            remove(casemgmtNoteLock);
        }
    }

    @Override
    public int removeForSession(String providerNo, Integer demographicNo, Long noteId, String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        // Checking ownership and then deleting by provider/note races with a
        // same-provider takeover from another session. Keep the ownership check
        // in the DELETE itself, including for a delayed pagehide beacon.
        Query query = entityManager.createQuery("delete from CasemgmtNoteLock lock"
                + " where lock.providerNo = :providerNo and lock.demographicNo = :demo"
                + " and lock.noteId = :noteId and lock.sessionId = :sessionId");
        query.setParameter("providerNo", providerNo);
        query.setParameter("demo", demographicNo);
        query.setParameter("noteId", noteId);
        query.setParameter("sessionId", sessionId);
        return query.executeUpdate();
    }

    @Override
    public int removeByIdForSession(Long id, String providerNo, Integer demographicNo, String sessionId) {
        if (id == null || sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        // One conditional DELETE by the row's identity and owners, so that neither a revision move
        // between a read and this delete nor a replacement row for the same note changes what is deleted.
        Query query = entityManager.createQuery("delete from CasemgmtNoteLock lock"
                + " where lock.id = :id and lock.providerNo = :providerNo"
                + " and lock.demographicNo = :demo and lock.sessionId = :sessionId");
        query.setParameter("id", id);
        query.setParameter("providerNo", providerNo);
        query.setParameter("demo", demographicNo);
        query.setParameter("sessionId", sessionId);
        return query.executeUpdate();
    }

    @Override
    public int removeAllForSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        Query query = entityManager.createQuery("delete from CasemgmtNoteLock lock where lock.sessionId = :sessionId");
        query.setParameter("sessionId", sessionId);
        return query.executeUpdate();
    }

    @Override
    public List<CasemgmtNoteLock> findBySession(String sessionId) {
        Query query = entityManager.createQuery("select lock from CasemgmtNoteLock lock where lock.sessionId = :sessionId");

        query.setParameter("sessionId", sessionId);

        List<CasemgmtNoteLock> results = query.getResultList();

        return results;
    }

    @Override
    public boolean lockOwnedNote(Long id, String providerNo, Integer demographicNo, Long noteId, String sessionId) {
        return entityManager.createQuery(
                "select lock.sessionId from CasemgmtNoteLock lock where lock.id = :id and lock.providerNo = :provider"
                        + " and lock.demographicNo = :patient and lock.noteId = :note and lock.sessionId = :session",
                String.class)
                .setParameter("id", id)
                .setParameter("provider", providerNo)
                .setParameter("patient", demographicNo)
                .setParameter("note", noteId)
                .setParameter("session", sessionId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                // Session identifiers are case-sensitive even on a case-insensitive schema.
                .getResultList().contains(sessionId);
    }
}
