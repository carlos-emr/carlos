/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 *
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.web;

import io.github.carlos_emr.carlos.commn.dao.CasemgmtNoteLockDao;
import io.github.carlos_emr.carlos.commn.exception.UserSessionNotFoundException;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.fax.action.Fax2Action;
import io.github.carlos_emr.carlos.integration.smart.service.SmartGrantRevocationCollaborator;
import io.github.carlos_emr.carlos.login.PendingMfaChallenges;
import io.github.carlos_emr.carlos.managers.UserSessionManager;
import io.github.carlos_emr.carlos.managers.UserSessionManagerImpl;
import io.github.carlos_emr.carlos.security.NoteLockSessionHandoff;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import java.util.List;

import jakarta.servlet.http.HttpSession;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;

public class OscarSessionListener implements HttpSessionListener {

    private static final String SMART_REVOCATION_BEAN = "smartGrantRevocationCollaborator";

    @Override
    public void sessionCreated(HttpSessionEvent se) {
        MiscUtils.getLogger().info("Creating new OSCAR session.");
        MiscUtils.getLogger().info("Session id: {}", getSessionLogReference(se.getSession().getId()));
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent se) {
        HttpSession session = se.getSession();
        String id = session.getId();
        String sessionRef = getSessionLogReference(id);
        MiscUtils.getLogger().info("session is being destroyed - {}", sessionRef);

        // Capture the security code upfront while session attributes are guaranteed accessible
        // before any downstream cleanup runs.
        Integer userSecurityCode = readUserSecurityCode(session, sessionRef);
        List<String> pendingHandoffIds = readPendingHandoffIds(session, sessionRef);

        try {
            PendingMfaChallenges.clearFromSession(session);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to clear pending MFA challenge state for destroyed session {}",
                    sessionRef, e);
        }

        try {
            SpringUtils.getBean(EFormRenderApprovalService.class)
                    .invalidateStagedFaxPreviewsForSession(id);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to invalidate staged fax previews for destroyed session {}",
                    sessionRef, e);
        }

        try {
            Fax2Action.clearClaimedFaxFilePathsLockForSession(id);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to clear claimed fax file path locks for destroyed session {}",
                    sessionRef, e);
        }

        // Keep in-process session registry removal independent of database-backed cleanup below:
        // a transient database error releasing note locks must never leave a dead HttpSession
        // referenced in UserSessionManager.
        if (userSecurityCode != null) {
            try {
                UserSessionManager userSessionManager = SpringUtils.getBean(UserSessionManager.class);
                try {
                    userSessionManager.unregisterUserSession(userSecurityCode, session);
                } catch (UserSessionNotFoundException e) {
                    MiscUtils.getLogger().warn("Failed to unregister session on destroy: {}", e.getMessage());
                }
                revokeSmartGrantsIfLastSession(userSecurityCode);
            } catch (RuntimeException e) {
                MiscUtils.getLogger().error("Unexpected error unregistering destroyed session {}",
                        sessionRef, e);
            }
        }

        try {
            // Only a session that held a provider can own chart note locks; an anonymous or
            // pre-login session must not cost a database round trip when it expires.
            if (hasAuthenticatedProvider(session)) {
                CasemgmtNoteLockDao casemgmtNoteLockDao = SpringUtils.getBean(CasemgmtNoteLockDao.class);
                // A takeover may occur while a session expires. Check ownership in the
                // DELETE itself, rather than deleting IDs from an earlier snapshot.
                int removedLocks = casemgmtNoteLockDao.removeAllForSession(id);
                // Lock.toString() includes the raw session token and patient details.
                MiscUtils.getLogger().info("Removed {} note locks for destroyed session", removedLocks);
                removePendingHandoffLocks(casemgmtNoteLockDao, pendingHandoffIds, sessionRef);
            }
        } catch (RuntimeException e) {
            MiscUtils.getLogger().error("Failed to remove note locks for destroyed session {}",
                    sessionRef, e);
        }
    }

    /**
     * Withdraws account-wide native grants only after the last registered session has ended.
     * The departing session's own binding expires independently on invalidation.
     *
     * @param userSecurityCode security number of the signed-out account
     */
    public static void revokeSmartGrantsIfLastSession(Integer userSecurityCode) {
        try {
            if (SpringUtils.getBeanFactory() == null
                    || !SpringUtils.getBeanFactory().containsBean(SMART_REVOCATION_BEAN)
                    || SpringUtils.getBean(UserSessionManager.class).getRegisteredSession(userSecurityCode) != null) {
                return;
            }
            SpringUtils.getBean(SmartGrantRevocationCollaborator.class)
                    .revokeNativeSessionOnLogout(userSecurityCode);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn(
                    "Failed to revoke SMART grants after session ended: {}", e.getClass().getName());
        }
    }

    /**
     * Releases locks still owned by identifiers this session had before a rotation whose lock
     * transfer failed (see {@link NoteLockSessionHandoff}). No live session carries those
     * identifiers, so without this the rows would block other providers until a manual takeover.
     * The ownership-checked DELETE leaves a lock alone once another session has taken it over.
     */
    private static void removePendingHandoffLocks(CasemgmtNoteLockDao noteLocks, List<String> previousIds,
                                                  String sessionRef) {
        for (String previousId : previousIds) {
            try {
                int removed = noteLocks.removeAllForSession(previousId);
                MiscUtils.getLogger().info("Removed {} note locks left under a previous identifier of destroyed session {}",
                        removed, sessionRef);
            } catch (RuntimeException e) {
                MiscUtils.getLogger().error("Failed to remove note locks left under a previous identifier of destroyed session {}",
                        sessionRef, e);
            }
        }
    }

    private static List<String> readPendingHandoffIds(HttpSession session, String sessionRef) {
        try {
            return NoteLockSessionHandoff.pendingPreviousSessionIds(session);
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Unable to read pending note-lock handoffs for destroyed session {}",
                    sessionRef, e);
            return List.of();
        }
    }

    /**
     * Reports whether the session ever held an authenticated provider identity and could
     * therefore own database-backed chart note locks.
     *
     * @param session HttpSession the session being destroyed
     * @return boolean {@code true} when a non-blank {@code user} attribute is present
     */
    private static boolean hasAuthenticatedProvider(HttpSession session) {
        Object user = session.getAttribute("user");
        return user instanceof String providerNo ? !providerNo.isBlank() : user != null;
    }

    private static Integer readUserSecurityCode(HttpSession session, String sessionRef) {
        try {
            Object value = session.getAttribute(UserSessionManagerImpl.KEY_USER_SECURITY_CODE);
            return value instanceof Integer code ? code : null;
        } catch (RuntimeException e) {
            MiscUtils.getLogger().warn("Unable to read security code attribute for destroyed session {}",
                    sessionRef, e);
            return null;
        }
    }

    /**
     * Produces a shortened, log-safe session reference for diagnostic correlation
     * without exposing the full bearer token in application logs.
     *
     * @param sessionId raw servlet session id; may be {@code null}
     * @return an at-most 8-character sanitized reference, with {@code "..."} appended when truncated
     */
    private static String getSessionLogReference(String sessionId) {
        return LogSafe.sanitize(sessionId, 8);
    }

}
