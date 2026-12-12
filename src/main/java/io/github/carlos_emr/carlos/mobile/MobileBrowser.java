/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.mobile;

import io.github.carlos_emr.carlos.utility.SessionConstants;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.springframework.web.util.WebUtils;

import java.util.ArrayList;
import java.util.List;

/** Carry only random handles between the two staff session rotations. No OAuth credentials in URLs. */
public final class MobileBrowser {
    private static final String PENDING = MobileBrowser.class.getName();
    /** Context-relative destination after authentication and facility selection. */
    public static final String CONSENT = "/oauth2/consent";

    private MobileBrowser() {}

    /** Returns an immutable snapshot of the pending attempt handles before session rotation. */
    public static List<String> pending(HttpSession session) {
        if (session == null || !(session.getAttribute(PENDING) instanceof List<?> values)) return List.of();
        return values.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }

    /** Restores the saved handles in the newly established staff session. */
    public static void restore(HttpSession session, List<String> handles) {
        if (!handles.isEmpty()) session.setAttribute(PENDING, List.copyOf(handles));
    }

    static String stage(HttpServletRequest request, String id) {
        HttpSession session = request.getSession();
        synchronized (WebUtils.getSessionMutex(session)) {
            var ids = new ArrayList<>(pending(session));
            if (ids.size() >= 8) ids.removeFirst();
            ids.add(id);
            restore(session, ids);
        }
        if (session.getAttribute(SessionConstants.LOGGED_IN_SECURITY) == null) return "/";
        if (Boolean.TRUE.equals(session.getAttribute(SessionConstants.PENDING_FACILITY_SELECTION))) {
            return "/select_facility";
        }
        return CONSENT + "?request=" + id;
    }

    /** Detaches pending attempts after authentication fails or the login must be reset. */
    public static void clear(HttpSession session) {
        if (!pending(session).isEmpty()) session.removeAttribute(PENDING);
    }

    static void consume(HttpSession session, String id) {
        synchronized (WebUtils.getSessionMutex(session)) {
            var ids = new ArrayList<>(pending(session));
            ids.remove(id);
            session.removeAttribute(PENDING);
            restore(session, ids);
        }
    }
}
