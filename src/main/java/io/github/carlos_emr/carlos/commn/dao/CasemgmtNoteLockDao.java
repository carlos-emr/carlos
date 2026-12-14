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

import java.util.Date;
import java.util.List;

public interface CasemgmtNoteLockDao extends AbstractDao<CasemgmtNoteLock> {
    CasemgmtNoteLock findByNoteDemo(Integer demographicNo, Long note_id);

    /**
     * The locks one provider holds on unsaved new notes of one patient, oldest first. A new note
     * has no id yet, so every provider writing one locks note id 0; a lookup by patient and note
     * id alone returns whichever provider's row the database reads first.
     */
    List<CasemgmtNoteLock> findNewNoteLocks(Integer demographicNo, String providerNo);

    /**
     * Hands a lock nobody has renewed since {@code idleSince} to a new editor, in one statement,
     * so that a holder who renews or releases it at the same moment keeps or ends it instead.
     * A lock dated after {@code notAfter} was not written by a renewal and is handed over too.
     *
     * @param noteId the note the lock named when it was read. A save that outlasted the lease can
     *        commit while this waits on the row and point it at the revision it stored; that row
     *        is left with its holder, and the caller looks again for the note it asked for.
     * @return 1 when the lock now belongs to the new editor, 0 when it was renewed, moved, pointed
     *         at another revision or released first
     */
    int claimIdle(Long id, Long noteId, Date idleSince, Date notAfter, String providerNo, String ipAddress,
                  String sessionId, Date now);

    /**
     * Records that the editor holding this lock is still open, only while the lock still belongs
     * to that provider and session.
     *
     * @return 1 when the lock was renewed, 0 when it no longer belongs to that session
     */
    int renewForSession(Long id, String providerNo, String sessionId, Date now);

    /**
     * Moves a lock to another window of the provider who holds it, only while the lock still
     * belongs to that provider and to the session it was read with. Between a read and a write
     * an idle lock can be handed to someone else ({@link #claimIdle}); a write of the whole row
     * would take the note back from them without their knowing.
     *
     * @param heldBySessionId the session the lock named when it was read; null matches a row
     *        that names none
     * @return 1 when the lock now belongs to {@code sessionId}, 0 when it was handed over, moved
     *         or released first
     */
    int moveToSession(Long id, String providerNo, String heldBySessionId, String ipAddress, String sessionId,
                      Date now);

    /**
     * Points a lock at the revision its editor has just saved, only while the lock still belongs
     * to that provider and session. Every save stores a new revision with a new id, and the lock
     * follows it; nothing else of the row is written.
     *
     * @return 1 when the lock now names {@code noteId}, 0 when it no longer belongs to that
     *         session
     */
    int pointAtRevision(Long id, String providerNo, String sessionId, Long noteId);

    void remove(String providerNo, Integer demographicNo, Long note_id);

    /** Atomically release only a lock still owned by this authenticated session. */
    int removeForSession(String providerNo, Integer demographicNo, Long noteId, String sessionId);

    /**
     * Atomically releases one lock row by its id, only while this provider, patient and session still own
     * it. Unlike {@link #removeForSession}, the row's current note does not matter (a Save may have moved
     * it to the note's next revision), and a later row for the same note is never matched.
     *
     * @return the number of rows deleted, 0 or 1
     */
    int removeByIdForSession(Long id, String providerNo, Integer demographicNo, String sessionId);

    /**
     * Atomically removes locks still owned by the destroyed session, in a transaction of its own:
     * the session listener calls it outside any request transaction and from after-commit callbacks.
     */
    int removeAllForSession(String sessionId);

    /** Moves the previous session's persisted note locks and returns the IDs it owned. */
    List<Long> transferSessionOwnership(String oldSessionId, String newSessionId);

    List<CasemgmtNoteLock> findBySession(String sessionId);

    /** Locks the matched lease for the caller's transaction if its observed ownership still holds. */
    boolean lockOwnedNote(Long id, String providerNo, Integer demographicNo, Long noteId, String sessionId);
}
