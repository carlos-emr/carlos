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

import java.util.List;

public interface CasemgmtNoteLockDao extends AbstractDao<CasemgmtNoteLock> {
    CasemgmtNoteLock findByNoteDemo(Integer demographicNo, Long note_id);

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

    /** Atomically removes locks still owned by the destroyed session. */
    int removeAllForSession(String sessionId);

    List<CasemgmtNoteLock> findBySession(String sessionId);

    /** Locks the matched lease for the caller's transaction if its observed ownership still holds. */
    boolean lockOwnedNote(Long id, String providerNo, Integer demographicNo, Long noteId, String sessionId);
}
