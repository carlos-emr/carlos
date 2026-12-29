/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.sec;

import java.io.IOException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;

/**
 * Answers a page whose session another request ended while the page was still running.
 *
 * <p>A logout invalidates the session at once: one in another tab, or the browser checks' teardown
 * logout, which ends a context's session while its schedule page may still be loading. A page of
 * that session still rendering on another thread then reads its {@code session}, and Tomcat refuses
 * with {@link IllegalStateException} ("getAttribute: Session already invalidated"). The legacy pages
 * read the session all through their markup (the schedule page and the day sheet it includes among
 * them), so the failure reaches the shared error page, which answered 500 and logged an ERROR with
 * a stack trace: a sign-out reported as a server fault.</p>
 *
 * <p>Such a request is answered as signed out through
 * {@link UnauthenticatedRejectionResolver#rejectEndedSessionRequest}: a page goes straight to the
 * sign-in page, a script or a download gets a 401, decided on the address the client asked for. A
 * page is not sent to {@code /logoutPage}, whose logout broadcast and {@code /logout} POST would
 * act on whatever session the browser holds by then: a clinician who has already signed in again
 * in another tab would be signed out of the new session. It is recognised narrowly: the request
 * arrived with a session id, that session no longer exists, and the failure is Tomcat's own session
 * object refusing an invalidated session. Any other failure, and any failure while the session is
 * still live, stays with the error page and is logged as an ERROR as before.</p>
 *
 * @since 2026-12-09
 */
public final class SessionEndedDuringRequest {

    private static final Logger LOGGER = MiscUtils.getLogger();

    /**
     * Package of Tomcat's session objects. Their methods refuse a session that has been invalidated
     * with an {@link IllegalStateException} thrown from inside this package, which is what tells
     * that refusal apart from an {@code IllegalStateException} raised anywhere else.
     */
    static final String TOMCAT_SESSION_PACKAGE = "org.apache.catalina.session.";

    /** Bound on the cause chain walked, against an unusually deep or cyclic chain. */
    private static final int MAX_CAUSES = 32;

    private SessionEndedDuringRequest() {
        // Static utility.
    }

    /**
     * Answers the request as signed out when its failure is the session ending under it.
     *
     * <p>Called first by {@code errorpage.jsp}, before it sets a 500 or logs anything.</p>
     *
     * @param failure the error page's exception; when {@code null}, the
     *                {@code jakarta.servlet.error.exception} request attribute is read instead
     * @param request the request the error page was given
     * @param response the response, answered with the login redirect or a 401 when this returns
     *                 {@code true}
     * @return {@code true} when the request has been answered and the error page must stop;
     *         {@code false} when the failure is not this case and the error page goes on as before
     * @throws IOException when the redirect or the 401 body cannot be written
     */
    public static boolean answer(Throwable failure, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        Throwable cause = failure;
        if (cause == null && request.getAttribute(RequestDispatcher.ERROR_EXCEPTION) instanceof Throwable recorded) {
            cause = recorded;
        }
        if (!explains(cause, request)) {
            return false;
        }
        HttpServletRequest asReceived = asReceived(request);
        // INFO, not ERROR: a clinician signing out while a page loads is not a fault. Path only, as
        // ErrorPageLogger logs it: no query string, no path parameters, no session id.
        LOGGER.info("Session ended by another request while the page ran; answering it as signed out: "
                        + "method={}, uri={}",
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitizeUri(asReceived.getRequestURI()));
        UnauthenticatedRejectionResolver.rejectEndedSessionRequest(asReceived, response);
        return true;
    }

    /**
     * Whether the failure is this request's session being ended by another request while it ran.
     *
     * @param failure the failure the error page received; may be {@code null}
     * @param request the request
     * @return {@code true} when the request arrived with a session that no longer exists and the
     *         failure is Tomcat refusing to use that invalidated session
     */
    static boolean explains(Throwable failure, HttpServletRequest request) {
        return failure != null && sessionEnded(request) && refusedByEndedSession(failure);
    }

    /**
     * Whether the session this request arrived with has ended since. True for a request that
     * {@code LoginFilter} admitted with a live session that a logout then invalidated; a page that
     * reaches for its session afterwards is handed a new, empty one and finds no user in it.
     *
     * <p>Lets a page's own "no user in the session" guard tell this ordinary sign-out from a session
     * that is live but incomplete, which is still worth an ERROR.</p>
     *
     * @param request the request
     * @return {@code true} when the request carried a session id and that session no longer exists
     */
    // FindSecBugs SERVLET_SESSION_ID: only whether the request carried a session id, and whether that session is still valid; the id value is never logged, stored, compared or trusted.
    @SuppressFBWarnings(value = "SERVLET_SESSION_ID", justification = "presence and validity check only; the requested session id value is never logged, stored, compared or trusted")
    public static boolean sessionEnded(HttpServletRequest request) {
        return request.getRequestedSessionId() != null && !request.isRequestedSessionIdValid(); // NOSONAR java:S2254 — only null/non-null is checked; the session ID value is never logged, stored, compared or trusted
    }

    /**
     * Whether the failure, or one of its causes, is an {@link IllegalStateException} thrown by
     * Tomcat's session objects. Jasper wraps a failure in an included page (the schedule's day sheet)
     * in a {@code JasperException}, so the cause chain is walked rather than only the outer type.
     */
    static boolean refusedByEndedSession(Throwable failure) {
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Throwable current = failure; current != null && seen.size() < MAX_CAUSES && seen.add(current);
                current = current.getCause()) {
            if (current instanceof IllegalStateException) {
                StackTraceElement[] frames = current.getStackTrace();
                if (frames.length > 0 && frames[0].getClassName().startsWith(TOMCAT_SESSION_PACKAGE)) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The request as the client sent it. The error page is reached by a forward (the JSP's
     * {@code errorPage}, or a Struts result), so the request's own URI is the error page's. The
     * address the client asked for is what decides between a login redirect and a 401
     * ({@code /servlet/OscarDownload} is answered with a status), and what the log line names.
     */
    private static HttpServletRequest asReceived(HttpServletRequest request) {
        if (!(request.getAttribute(RequestDispatcher.FORWARD_REQUEST_URI) instanceof String original)
                || original.equals(request.getRequestURI())) {
            return request;
        }
        return new HttpServletRequestWrapper(request) {
            @Override
            public String getRequestURI() {
                return original;
            }
        };
    }
}
