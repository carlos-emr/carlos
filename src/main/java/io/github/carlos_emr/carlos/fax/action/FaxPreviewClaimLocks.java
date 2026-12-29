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

import jakarta.servlet.http.HttpSession;

/**
 * One lock for each session that has claimed a fax preview: the requests of one session create the map of its
 * claims once, and no session waits for another.
 *
 * @since 2026-12-29
 */
public final class FaxPreviewClaimLocks {

    // Guards the get-or-create of the session's claim-map attribute in FaxController. Deliberately a private
    // lock object per session, not the HttpSession itself: synchronizing on a method parameter (or
    // any object this class does not exclusively own) risks unpredictable contention or deadlock
    // with unrelated code that might also lock on the same shared session object. A single shared
    // lock object was tried first, but that made every session's fax preview/queue requests
    // contend on one process-wide monitor -- unrelated users blocking each other for no reason.
    // ConcurrentHashMap.computeIfAbsent is itself thread-safe (no external synchronization needed
    // to create an entry), and its per-key locking only ever contends for the SAME session id.
    // Cleared on session destruction (see OscarSessionListener) so this map does not grow
    // unboundedly over the life of the JVM.
    private static final java.util.concurrent.ConcurrentHashMap<String, Object> CLAIMED_FAX_FILE_PATHS_LOCKS =
            new java.util.concurrent.ConcurrentHashMap<>();

    private FaxPreviewClaimLocks() {
    }

    static Object claimedFaxFilePathsLockForSession(HttpSession session) {
        return CLAIMED_FAX_FILE_PATHS_LOCKS.computeIfAbsent(session.getId(), id -> new Object());
    }

    /**
     * Removes this session's dedicated claimed-fax-file-paths lock object. Invoked from
     * {@link io.github.carlos_emr.carlos.web.OscarSessionListener#sessionDestroyed} alongside its
     * other per-session cleanup (e.g. {@code EFormRenderApprovalService}'s own staged-preview
     * invalidation), so the per-session lock registry above does not accumulate one stray entry
     * per login for the life of the JVM.
     *
     * @param sessionId the destroyed session's id
     */
    public static void clearClaimedFaxFilePathsLockForSession(String sessionId) {
        CLAIMED_FAX_FILE_PATHS_LOCKS.remove(sessionId);
    }

    /** Test seam: reports whether a lock object is currently registered for the given session id. */
    public static boolean hasClaimedFaxFilePathsLockForTest(String sessionId) {
        return CLAIMED_FAX_FILE_PATHS_LOCKS.containsKey(sessionId);
    }

    /** Test seam: registers a lock object for the given session id, as a real request would. */
    public static void registerClaimedFaxFilePathsLockForTest(String sessionId) {
        CLAIMED_FAX_FILE_PATHS_LOCKS.computeIfAbsent(sessionId, id -> new Object());
    }
}
