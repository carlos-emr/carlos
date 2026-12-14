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
import java.util.Date;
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
    public List<CasemgmtNoteLock> findNewNoteLocks(Integer demographicNo, String providerNo) {
        return entityManager.createQuery(
                "select lock from CasemgmtNoteLock lock where lock.demographicNo = :demo"
                        + " and lock.providerNo = :provider and lock.noteId = 0 order by lock.id",
                CasemgmtNoteLock.class)
                .setParameter("demo", demographicNo)
                .setParameter("provider", providerNo)
                .getResultList();
    }

    @Override
    public int claimIdle(Long id, Long noteId, Date idleSince, Date notAfter, String providerNo, String ipAddress,
                         String sessionId, Date now) {
        // Reading the row, deciding it is idle and then merging it races with its holder's
        // renewal or release. Keep the idleness check in the UPDATE itself. The note is checked
        // too: a save that outlasted the lease may commit while this waits on the row, pointing
        // it at the revision it stored (pointAtRevision), and that row is no longer the lock on
        // the note that was asked for.
        return entityManager.createQuery("update CasemgmtNoteLock lock set lock.providerNo = :provider,"
                + " lock.ipAddress = :ip, lock.sessionId = :session, lock.lockAcquired = :now"
                + " where lock.id = :id and lock.noteId = :note and (lock.lockAcquired is null"
                + " or lock.lockAcquired <= :idleSince or lock.lockAcquired > :notAfter)")
                .setParameter("provider", providerNo)
                .setParameter("ip", ipAddress)
                .setParameter("session", sessionId)
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("note", noteId)
                .setParameter("idleSince", idleSince)
                .setParameter("notAfter", notAfter)
                .executeUpdate();
    }

    @Override
    public int renewForSession(Long id, String providerNo, String sessionId, Date now) {
        if (id == null || sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery("update CasemgmtNoteLock lock set lock.lockAcquired = :now"
                + " where lock.id = :id and lock.providerNo = :provider and lock.sessionId = :session")
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("provider", providerNo)
                .setParameter("session", sessionId)
                .executeUpdate();
    }

    @Override
    public int moveToSession(Long id, String providerNo, String heldBySessionId, String ipAddress, String sessionId,
                             Date now) {
        if (id == null || providerNo == null || sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        // Like claimIdle: the ownership that was read is checked by the UPDATE itself, so a lock
        // handed to another editor in between is left with them.
        Query query;
        if (heldBySessionId == null) {
            query = entityManager.createQuery("update CasemgmtNoteLock lock set lock.ipAddress = :ip,"
                    + " lock.sessionId = :session, lock.lockAcquired = :now"
                    + " where lock.id = :id and lock.providerNo = :provider and lock.sessionId is null");
        } else {
            query = entityManager.createQuery("update CasemgmtNoteLock lock set lock.ipAddress = :ip,"
                    + " lock.sessionId = :session, lock.lockAcquired = :now"
                    + " where lock.id = :id and lock.providerNo = :provider and lock.sessionId = :held")
                    .setParameter("held", heldBySessionId);
        }
        return query.setParameter("ip", ipAddress)
                .setParameter("session", sessionId)
                .setParameter("now", now)
                .setParameter("id", id)
                .setParameter("provider", providerNo)
                .executeUpdate();
    }

    @Override
    public int pointAtRevision(Long id, String providerNo, String sessionId, Long noteId) {
        if (id == null || noteId == null || sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        return entityManager.createQuery("update CasemgmtNoteLock lock set lock.noteId = :note"
                + " where lock.id = :id and lock.providerNo = :provider and lock.sessionId = :session")
                .setParameter("note", noteId)
                .setParameter("id", id)
                .setParameter("provider", providerNo)
                .setParameter("session", sessionId)
                .executeUpdate();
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

    // OscarSessionListener calls this when a session is destroyed, including from an afterCommit
    // callback (AccountAccessRevocationService expires a revoked login's sessions after its
    // transaction commits). There the committed transaction's EntityManager is still bound to the
    // thread, so a plain or REQUIRED call would join it and Hibernate would refuse the bulk DELETE
    // (TransactionRequiredException), leaving the destroyed session's note locks held. Spring's
    // TransactionSynchronization#afterCommit contract asks for REQUIRES_NEW here, as
    // transferSessionOwnership already does.
    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public int removeAllForSession(String sessionId) {
        if (sessionId == null || sessionId.isBlank()) {
            return 0;
        }
        Query query = entityManager.createQuery("delete from CasemgmtNoteLock lock where lock.sessionId = :sessionId");
        query.setParameter("sessionId", sessionId);
        return query.executeUpdate();
    }

    @Override
    @org.springframework.transaction.annotation.Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.REQUIRES_NEW)
    public List<Long> transferSessionOwnership(String oldSessionId, String newSessionId) {
        List<CasemgmtNoteLock> transferred = entityManager.createQuery(
                "select lock from CasemgmtNoteLock lock where lock.sessionId = :session", CasemgmtNoteLock.class)
                .setParameter("session", oldSessionId)
                .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                .getResultList().stream()
                .filter(lock -> oldSessionId.equals(lock.getSessionId()))
                .toList();
        transferred.forEach(lock -> lock.setSessionId(newSessionId));
        return transferred.stream().map(CasemgmtNoteLock::getId).toList();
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
