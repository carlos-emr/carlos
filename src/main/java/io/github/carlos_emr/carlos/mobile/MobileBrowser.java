/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.commn.model.Security;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.util.WebUtils;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Carry only random handles between the two staff session rotations. No OAuth credentials in URLs. */
public final class MobileBrowser {
    private static final String PENDING = MobileBrowser.class.getName();
    private static final String VERIFIED_LOGIN = PENDING + ".verifiedLogin";
    /** Context-relative destination after staff authentication. */
    public static final String CONSENT = "/oauth2/consent";

    private MobileBrowser() {}

    /** Called only on the new authenticated session after CARLOS accepts the staff MFA challenge. */
    public static void recordMfa(HttpSession session, Integer login) {
        session.setAttribute(VERIFIED_LOGIN, login);
    }

    static boolean verified(LoggedInInfo staff) {
        return staff != null && staff.getSession() != null && staff.getLoggedInSecurity() != null
                && staff.getLoggedInSecurity().getId() != null
                && staff.getLoggedInSecurity().getId().equals(staff.getSession().getAttribute(VERIFIED_LOGIN));
    }

    /** A random, session-bound handle and its original deadline survive staff session rotations. */
    public record Attempt(String id, long expiresAt) implements java.io.Serializable {
        @Override
        public String toString() {
            return "Attempt[protected]";
        }
    }

    /** Returns an immutable snapshot of the pending attempt handles before session rotation. */
    public static List<Attempt> pending(HttpSession session) {
        if (session == null || !(session.getAttribute(PENDING) instanceof List<?> values)) return List.of();
        long now = Instant.now().getEpochSecond();
        return values.stream().filter(Attempt.class::isInstance).map(Attempt.class::cast)
                .filter(attempt -> attempt.expiresAt() > now).toList();
    }

    /** Restores the saved handles in the newly established staff session. */
    public static void restore(HttpSession session, List<Attempt> handles) {
        if (!handles.isEmpty()) session.setAttribute(PENDING, List.copyOf(handles));
    }

    /** An interrupted browser update cannot confirm the callback for a paused registration. */
    static final class SessionRotated extends RuntimeException {}

    /** Keep the order of database evictions and browser updates identical across tabs. */
    static String stage(HttpServletRequest request, Supplier<MobileGrantsService.Started> start, long started) {
        HttpSession session = request.getSession(false);
        if (session == null) {
            // A failed authorization must not create a session. A new session has no other tabs yet.
            var attempt = start.get();
            session = request.getSession(true);
            session.setMaxInactiveInterval(300);
            return attach(session, attempt, started);
        }
        Object mutex;
        try {
            mutex = WebUtils.getSessionMutex(session);
        } catch (IllegalStateException rotated) {
            throw new SessionRotated();
        }
        synchronized (mutex) {
            if (request.getSession(false) != session) throw new SessionRotated();
            // Start takes the device lock and releases it at commit. Consent also releases
            // that lock before calling consume(), so it never waits on us with the lock held.
            return attach(session, start.get(), started);
        }
    }

    private static String attach(HttpSession session, MobileGrantsService.Started attempt, long started) {
        String id = attempt.id();
        try {
            var ids = new ArrayList<>(pending(session));
            // Database order can differ from tab order for starts in the same second.
            // Drop any evicted handle before applying the browser-wide FIFO limit.
            ids.removeIf(existing -> attempt.evictedIds().contains(existing.id()));
            if (ids.size() >= MobileGrantsService.MAX_PENDING_ATTEMPTS) ids.removeFirst();
            ids.add(new Attempt(id, started + 300));
            restore(session, ids);
            if (!(session.getAttribute(SessionConstants.LOGGED_IN_SECURITY) instanceof Security login)
                    || login.getId() == null || !login.getId().equals(session.getAttribute(VERIFIED_LOGIN))) {
                return "/?mobileRequest=" + id;
            }
            return CONSENT + "?request=" + id;
        } catch (IllegalStateException rotated) {
            // Never attach a stale concurrent request to the replacement authenticated session.
            throw new SessionRotated();
        }
    }

    /** Only an explicit, live handle in the initiating browser may interrupt a website sign-in. */
    public static String current(HttpServletRequest request) {
        if (request.getParameter("oauth_token") != null) return null;
        return handle(request, "mobileRequest");
    }

    static String handle(HttpServletRequest request, String field) {
        String[] values = request.getParameterValues(field);
        if (values == null || values.length != 1 || !values[0].matches("[A-Za-z0-9_-]{43}")) return null;
        return pending(request.getSession(false)).stream().map(Attempt::id)
                .filter(values[0]::equals).findFirst().orElse(null);
    }

    /** A failed sign-in must not discard attempts from the other tabs in this browser. */
    public static void discard(HttpServletRequest request) {
        String id = current(request);
        if (id != null) consume(request.getSession(false), id);
    }

    static void consume(HttpSession session, String id) {
        synchronized (WebUtils.getSessionMutex(session)) {
            var ids = new ArrayList<>(pending(session));
            ids.removeIf(attempt -> attempt.id().equals(id));
            session.removeAttribute(PENDING);
            restore(session, ids);
        }
    }
}
