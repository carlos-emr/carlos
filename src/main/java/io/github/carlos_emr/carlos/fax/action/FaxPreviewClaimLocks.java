/**
 * Copyright (c) 2015-2019. The Pharmacists Clinic, Faculty of Pharmaceutical Sciences, University of British Columbia. All Rights Reserved.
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
 * This software was written for the
 * The Pharmacists Clinic
 * Faculty of Pharmaceutical Sciences
 * University of British Columbia
 * Vancouver, British Columbia, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.fax.action;

import java.util.concurrent.ConcurrentHashMap;

import jakarta.servlet.http.HttpSession;

/**
 * One lock for each session that has claimed a fax preview: the requests of one session create the map of its
 * claims once, and no session waits for another.
 *
 * @since 2026-12-29
 */
public final class FaxPreviewClaimLocks {

    // An object of our own for each session: other code may lock the HttpSession itself, and one lock for all
    // sessions would let users who have nothing to do with each other wait. OscarSessionListener removes the
    // lock with the session, so that the map does not grow for the life of the JVM.
    private static final ConcurrentHashMap<String, Object> LOCKS = new ConcurrentHashMap<>();

    private FaxPreviewClaimLocks() {
    }

    public static Object lockFor(HttpSession session) {
        return LOCKS.computeIfAbsent(session.getId(), id -> new Object());
    }

    /** Removes the lock of a session that has ended. */
    public static void forget(String sessionId) {
        LOCKS.remove(sessionId);
    }
}
