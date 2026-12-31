/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The response of an address that a page includes. The container ignores the status and the redirects of such an
 * address. This class remembers a refusal, a failure or a redirect, so that a page which shows nothing else can answer
 * in the same way.
 *
 * @since 2026-12-29
 */
public final class IncludedResponse extends HttpServletResponseWrapper {

    private final HttpServletRequest request;

    IncludedResponse(HttpServletRequest request, HttpServletResponse response) {
        super(response);
        this.request = request;
    }

    /**
     * Refuses, fails or sends the user on as the included address did.
     *
     * @return false if it did nothing of this, and the page can go on
     */
    // The analyzers see an address that is not checked here. The view or filter that sent it has checked it.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT",
            justification = "repeats a redirect that was checked before it was sent")
    public static boolean repeatRefusal(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!(request.getAttribute(Refusal.class.getName()) instanceof Refusal refusal)) {
            return false;
        }
        if (refusal.location() != null) {
            response.sendRedirect(refusal.location()); // NOSONAR javasecurity:S5146
        } else if (refusal.hasPage()) {
            response.setStatus(refusal.status());
        } else {
            response.sendError(refusal.status());
        }
        return true;
    }

    @Override
    public void setStatus(int status) {
        remember(status, true);
        super.setStatus(status);
    }

    @Override
    public void sendError(int status) throws IOException {
        remember(status, false);
        super.sendError(status);
    }

    @Override
    public void sendError(int status, String message) throws IOException {
        remember(status, false);
        super.sendError(status, message);
    }

    @Override
    public void sendRedirect(String location) throws IOException {
        request.setAttribute(Refusal.class.getName(), new Refusal(SC_FOUND, false, location));
        super.sendRedirect(location);
    }

    private void remember(int status, boolean hasPage) {
        if (status >= SC_BAD_REQUEST) {
            request.setAttribute(Refusal.class.getName(), new Refusal(status, hasPage, null));
        }
    }

    /**
     * @param hasPage  whether the address shows something with its status, or leaves that to the error page
     * @param location where the address sends the user, otherwise null
     */
    private record Refusal(int status, boolean hasPage, String location) {
    }
}
