/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.security;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.model.CasemgmtNoteLock;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Hands clinical note locks from a rotated session identifier to the session's current one.
 *
 * <p>A credential change made by the signed-in user rotates their HTTP session identifier while
 * the chart may still have a note open. Note locks are owned by session identifier, so they must
 * follow the rotation. The rotation itself cannot be undone; when moving the stored locks fails
 * (a transient database error), the previous identifier is remembered on the session and the move
 * is retried by {@link #resumePending} before a save may conclude that its lock is gone. Without
 * the retry, one failed transfer would make every later autosave answer
 * {@code X-Carlos-Note-Lock-Lost}, and the editor stops autosaving on that answer.</p>
 *
 * <p>Retrying is idempotent: a lock already moved by a concurrent request is simply not found
 * under the old identifier again.</p>
 *
 * @since 2026-12-07
 */
public final class NoteLockSessionHandoff {

    /** Session attribute holding previous session identifiers whose locks have not moved yet. */
    public static final String PENDING_ATTRIBUTE = "carlos.noteLock.pendingSessionHandoff";

    /** Prefix of the session attributes that cache this session's note locks, one per patient. */
    static final String CACHED_LOCK_ATTRIBUTE_PREFIX = "casemgmtNoteLock";

    private static final Logger logger = MiscUtils.getLogger();

    private NoteLockSessionHandoff() {
    }

    /**
     * Moves the locks owned by {@code previousSessionId} to the session's current identifier, or
     * remembers {@code previousSessionId} for a later retry when the move fails.
     *
     * @param noteLocks CasemgmtNoteLockDao persisted note locks
     * @param session HttpSession the session whose identifier was just changed
     * @param previousSessionId String the identifier the session had before the change
     * @return boolean {@code true} when the locks moved, {@code false} when the move is pending
     */
    public static boolean transfer(CasemgmtNoteLockDao noteLocks, HttpSession session, String previousSessionId) {
        if (moveLocks(noteLocks, session, previousSessionId)) {
            return true;
        }
        remember(session, previousSessionId);
        return false;
    }

    /**
     * Retries every remembered lock transfer for this session.
     *
     * @param noteLocks CasemgmtNoteLockDao persisted note locks
     * @param session HttpSession the current session, or {@code null}
     * @return boolean {@code true} when no transfer is pending any more; {@code false} when a
     *         retry failed again, in which case the caller must not report the lock as lost
     */
    public static boolean resumePending(CasemgmtNoteLockDao noteLocks, HttpSession session) {
        if (session == null) {
            return true;
        }
        List<String> pending = pendingIdentifiers(session);
        if (pending.isEmpty()) {
            return true;
        }
        List<String> stillPending = new ArrayList<>();
        for (String previousSessionId : pending) {
            if (!moveLocks(noteLocks, session, previousSessionId)) {
                stillPending.add(previousSessionId);
            }
        }
        store(session, stillPending);
        return stillPending.isEmpty();
    }

    /**
     * Previous identifiers of this session whose locks have not moved to the current identifier.
     * The session listener releases their locks when the session ends: no live session carries
     * such an identifier, so nothing else would ever delete those rows.
     *
     * @param session HttpSession the session, or {@code null}
     * @return List&lt;String&gt; the pending identifiers, empty when none are pending
     */
    public static List<String> pendingPreviousSessionIds(HttpSession session) {
        return session == null ? List.of() : List.copyOf(pendingIdentifiers(session));
    }

    private static boolean moveLocks(CasemgmtNoteLockDao noteLocks, HttpSession session, String previousSessionId) {
        String currentSessionId = session.getId();
        if (previousSessionId == null || previousSessionId.equals(currentSessionId)) {
            return true;
        }
        List<Long> moved;
        try {
            moved = noteLocks.transferSessionOwnership(previousSessionId, currentSessionId);
        } catch (RuntimeException failure) {
            // Only the exception type: the message can carry SQL with lock identifiers.
            logger.warn("Note lock transfer after session rotation failed; it will be retried ({})",
                    failure.getClass().getSimpleName());
            return false;
        }
        updateCachedLocks(session, previousSessionId, currentSessionId, moved);
        return true;
    }

    private static void updateCachedLocks(HttpSession session, String previousSessionId,
                                          String currentSessionId, Collection<Long> moved) {
        if (moved == null || moved.isEmpty()) {
            return;
        }
        for (String name : Collections.list(session.getAttributeNames())) {
            if (name.startsWith(CACHED_LOCK_ATTRIBUTE_PREFIX)
                    && session.getAttribute(name) instanceof CasemgmtNoteLock cached
                    && Objects.equals(previousSessionId, cached.getSessionId())
                    && moved.contains(cached.getId())) {
                cached.setSessionId(currentSessionId);
            }
        }
    }

    private static void remember(HttpSession session, String previousSessionId) {
        List<String> pending = new ArrayList<>(pendingIdentifiers(session));
        if (!pending.contains(previousSessionId)) {
            pending.add(previousSessionId);
        }
        store(session, pending);
    }

    private static List<String> pendingIdentifiers(HttpSession session) {
        Object stored = session.getAttribute(PENDING_ATTRIBUTE);
        if (!(stored instanceof List<?> list)) {
            return List.of();
        }
        List<String> identifiers = new ArrayList<>();
        for (Object entry : list) {
            if (entry instanceof String identifier) {
                identifiers.add(identifier);
            }
        }
        return identifiers;
    }

    private static void store(HttpSession session, List<String> pending) {
        if (pending.isEmpty()) {
            session.removeAttribute(PENDING_ATTRIBUTE);
        } else {
            // A fresh ArrayList each time so session replication sees the change.
            session.setAttribute(PENDING_ATTRIBUTE, new ArrayList<>(pending));
        }
    }
}
