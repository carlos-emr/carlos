/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;

/**
 * The response of an address that a page includes. The container ignores the status of such an address. This class
 * remembers a refusal or failure, so that a page which shows nothing else can answer in the same way.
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
     * Refuses or fails as the included address did.
     *
     * @return false if it did neither, and the page can go on
     */
    public static boolean repeatRefusal(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (!(request.getAttribute(Refusal.class.getName()) instanceof Refusal refusal)) {
            return false;
        }
        if (refusal.hasPage()) {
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

    private void remember(int status, boolean hasPage) {
        if (status >= SC_BAD_REQUEST) {
            request.setAttribute(Refusal.class.getName(), new Refusal(status, hasPage));
        }
    }

    /** @param hasPage whether the address shows something with its status, or leaves that to the error page */
    private record Refusal(int status, boolean hasPage) {
    }
}
