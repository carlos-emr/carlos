/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.casemgmt.web;

import com.google.common.util.concurrent.Striped;
import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.util.WebUtils;

import java.util.Comparator;
import java.util.Date;
import java.util.Objects;
import java.util.concurrent.locks.Lock;

/**
 * Transactional service owning chart note edit lock mutations and lock cache lookups
 * according to the lease rules in {@link NoteLockLease}.
 *
 * @since 2026-12-31
 */
@Service
public class NoteLockService {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Serializes only post-delete refreshes for a chart so the servlet session mutex
     * stays outside database calls.
     */
    private static final Striped<Lock> RELEASE_REFRESH = Striped.lock(256);

    private final CasemgmtNoteLockDao casemgmtNoteLockDao;
    private final NoteLockLeaseService noteLockLeaseService;

    /**
     * Creates the note lock service.
     *
     * @param casemgmtNoteLockDao CasemgmtNoteLockDao persistence access for lock rows
     * @param noteLockLeaseService NoteLockLeaseService stripe-ordered transactional lock acquisition and renewal
     */
    public NoteLockService(CasemgmtNoteLockDao casemgmtNoteLockDao, NoteLockLeaseService noteLockLeaseService) {
        this.casemgmtNoteLockDao = casemgmtNoteLockDao;
        this.noteLockLeaseService = noteLockLeaseService;
    }

    /**
     * Acquires or inspects the lock on a note using {@link NoteLockLeaseService}, keeping the
     * per-patient stripe lock held until the database transaction commits.
     *
     * @param noteId Long the note ID, or 0 for an unsaved new note
     * @param demographicNo Integer the patient demographic ID
     * @param providerNo String the authenticated provider number
     * @param ipAddress String the client IP address
     * @param sessionId String the HTTP session ID
     * @return CasemgmtNoteLock the resulting lock state
     */
    public CasemgmtNoteLock acquire(Long noteId, Integer demographicNo, String providerNo,
                                    String ipAddress, String sessionId) {
        return noteLockLeaseService.acquire(noteId, demographicNo,
                providerNo, ipAddress, sessionId, System.currentTimeMillis(), NoteLockLease.timeoutMillis());
    }

    /**
     * Inspects a note lock without acquiring or renewing it.
     *
     * @param noteId Long the note ID
     * @param demographicNo Integer the patient demographic ID
     * @param providerNo String the authenticated provider number
     * @param sessionId String the HTTP session ID
     * @return CasemgmtNoteLock the blocking or own lock, or null when free
     */
    public CasemgmtNoteLock look(Long noteId, Integer demographicNo, String providerNo, String sessionId) {
        return NoteLockLease.look(casemgmtNoteLockDao, noteId, demographicNo,
                providerNo, sessionId, System.currentTimeMillis(), NoteLockLease.timeoutMillis());
    }

    /**
     * Finds a lock row by primary key.
     *
     * @param id Long the lock row ID
     * @return CasemgmtNoteLock the lock row, or null if absent
     */
    public CasemgmtNoteLock find(Long id) {
        return casemgmtNoteLockDao.find(id);
    }

    /**
     * Finds the lock row for a patient and note.
     *
     * @param demographicNo Integer the patient demographic ID
     * @param noteId Long the note ID
     * @return CasemgmtNoteLock the lock row, or null if absent
     */
    public CasemgmtNoteLock findByNoteDemo(Integer demographicNo, Long noteId) {
        return casemgmtNoteLockDao.findByNoteDemo(demographicNo, noteId);
    }

    /**
     * Finds this provider's new-note lock for a patient.
     *
     * @param demographicNo Integer the patient demographic ID
     * @param providerNo String the authenticated provider number
     * @param sessionId String the HTTP session ID
     * @return CasemgmtNoteLock the matching lock row, or null if absent
     */
    public CasemgmtNoteLock findNewNoteLock(Integer demographicNo, String providerNo, String sessionId) {
        return NoteLockLease.findNewNoteLock(casemgmtNoteLockDao, demographicNo, providerNo,
                sessionId, System.currentTimeMillis(), NoteLockLease.timeoutMillis());
    }

    /**
     * Conditionally moves a lock row to a new session owned by the same provider.
     *
     * @param id Long the lock row ID
     * @param providerNo String the expected owner provider number
     * @param heldBySessionId String the expected current holder session ID
     * @param ipAddress String the new client IP address
     * @param sessionId String the target HTTP session ID
     * @param now Date the new acquisition timestamp
     * @return int number of updated rows (1 on success, 0 on conflict)
     */
    @Transactional
    public int moveToSession(Long id, String providerNo, String heldBySessionId,
                             String ipAddress, String sessionId, Date now) {
        return casemgmtNoteLockDao.moveToSession(id, providerNo, heldBySessionId, ipAddress, sessionId, now);
    }

    /**
     * Removes a lock row bound to the specified provider, patient, note, and HTTP session.
     *
     * @param providerNo String the owner provider number
     * @param demographicNo Integer the patient demographic ID
     * @param noteId Long the note ID
     * @param sessionId String the HTTP session ID
     * @return int number of removed rows
     */
    @Transactional
    public int removeForSession(String providerNo, Integer demographicNo, Long noteId, String sessionId) {
        return casemgmtNoteLockDao.removeForSession(providerNo, demographicNo, noteId, sessionId);
    }

    /**
     * Checks whether the current HTTP session owns a valid note lock for the given demographic.
     *
     * @param request HttpServletRequest the current HTTP request
     * @param demo String the demographic number to check lock ownership for
     * @return boolean true if this session owns the lock, false otherwise
     */
    public boolean hasNoteLock(HttpServletRequest request, String demo) {
        return heldNoteLock(request, demo) != null;
    }

    /**
     * Returns the persisted lock row currently held by the request's session for the patient,
     * refreshing the cached session copy when a move updated the database row.
     *
     * @param request HttpServletRequest the current HTTP request
     * @param demo String the validated demographic number
     * @return CasemgmtNoteLock the persisted lock row if still owned by this session, or null
     */
    public CasemgmtNoteLock heldNoteLock(HttpServletRequest request, String demo) {
        HttpSession session = request.getSession();
        // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): read of own-session lock keyed by demographic scope
        CasemgmtNoteLock casemgmtNoteLockSession = (CasemgmtNoteLock) session.getAttribute("casemgmtNoteLock" + demo);
        try {
            if (casemgmtNoteLockSession == null) {
                return null;
            }
            CasemgmtNoteLock casemgmtNoteLock = casemgmtNoteLockDao.find(casemgmtNoteLockSession.getId());
            String currentSessionId = session.getId();
            if (casemgmtNoteLock == null || !Objects.equals(currentSessionId, casemgmtNoteLock.getSessionId())) {
                return null;
            }
            if (!Objects.equals(currentSessionId, casemgmtNoteLockSession.getSessionId())) {
                EncounterDraftService.replaceCachedNoteLockIfCurrent(session, "casemgmtNoteLock" + demo,
                        casemgmtNoteLockSession, casemgmtNoteLock);
            }
            return casemgmtNoteLock;
        } catch (Exception e) {
            logger.warn("Lock check failed unexpectedly: {}", LogSafe.exceptionTrace(e));
            return null;
        }
    }

    /**
     * Clears the patient's cached lock if it matches the released row, then repoints the cache
     * to the newest remaining lock held by this session and provider for the patient, if any.
     *
     * @param session HttpSession the HTTP session owning the released lock
     * @param patient int the patient demographic ID
     * @param note long the released note ID
     * @param provider String the authenticated provider number
     */
    public void refreshAfterRelease(HttpSession session, int patient, long note, String provider) {
        String cacheKey = "casemgmtNoteLock" + patient;
        Lock refresh = RELEASE_REFRESH.get(session.getId() + ":" + patient);
        refresh.lock();
        try {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- own-session patient lock cache keyed by parsed integer demographic number
            CasemgmtNoteLock cached = (CasemgmtNoteLock) session.getAttribute(cacheKey);
            if (cached == null || !Objects.equals(cached.getDemographicNo(), patient)
                    || !Objects.equals(cached.getNoteId(), note)
                    || !Objects.equals(cached.getProviderNo(), provider)
                    || !Objects.equals(cached.getSessionId(), session.getId())) {
                return;
            }
            removeCachedNoteLockIfCurrent(session, cacheKey, cached);
            CasemgmtNoteLock remaining = newestHeldNoteLock(session.getId(), patient, provider);
            if (remaining != null) {
                EncounterDraftService.replaceCachedNoteLockIfCurrent(session, cacheKey, null, remaining);
            }
        } finally {
            refresh.unlock();
        }
    }

    /**
     * Removes only the captured cache object if a newer editor has not replaced it.
     *
     * @param session HttpSession the HTTP session holding the lock cache
     * @param key String the session attribute key
     * @param expected CasemgmtNoteLock the exact cached object to remove
     */
    public static void removeCachedNoteLockIfCurrent(HttpSession session, String key, CasemgmtNoteLock expected) {
        if (expected == null) {
            return;
        }
        synchronized (WebUtils.getSessionMutex(session)) {
            // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- server-owned cache key checked against exact captured lock object
            if (session.getAttribute(key) == expected) {
                // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- only the exact previously authorized cache object
                session.removeAttribute(key);
            }
        }
    }

    private CasemgmtNoteLock newestHeldNoteLock(String sessionId, int patient, String provider) {
        return casemgmtNoteLockDao.findBySession(sessionId).stream()
                .filter(held -> Objects.equals(held.getDemographicNo(), patient)
                        && Objects.equals(provider, held.getProviderNo()))
                .max(Comparator.comparing(CasemgmtNoteLock::getLockAcquired,
                                Comparator.nullsFirst(Comparator.naturalOrder()))
                        .thenComparing(CasemgmtNoteLock::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
    }
}
