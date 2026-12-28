/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;

import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Hands the request to a page or to another address inside the server.
 *
 * <p>The container draws the page, so the filters mapped to forwards, the CSRF token script among
 * them, still run around it.</p>
 *
 * @param location the page file or address, with its query string if it has one
 * @since 2026-12-28
 */
record DispatchView(String location) implements OutcomeView {

    private static final Logger LOGGER = LogManager.getLogger(DispatchView.class);

    /** The servlets that copy every request attribute into the data of a printed form. */
    private static final String[] FORM_PRINTERS = {"/form/createpdf", "/eform/createpdf"};

    @Override
    public boolean handsOver() {
        return true;
    }

    /**
     * Whether the target prints every request attribute it finds. Values published for pages must
     * not reach it, or they would be printed on the form.
     */
    boolean printsRequestAttributes() {
        for (String printer : FORM_PRINTERS) {
            if (location.equals(printer) || location.startsWith(printer + "?")) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void render(HttpServletRequest request, HttpServletResponse response)
            throws ServletException, IOException {
        RequestDispatcher target = request.getRequestDispatcher(location);
        if (target == null) {
            // The location is a constant of a declaration, never request text.
            LOGGER.warn("Nothing answers the declared location {}", location);
            response.sendError(HttpServletResponse.SC_NOT_FOUND);
            return;
        }
        // A forward empties the response first. That would erase the page this output belongs to,
        // and fails once part of the answer has been sent.
        if (response.isCommitted() || PagePath.isIncluded(request)) {
            target.include(request, response);
        } else {
            target.forward(request, response);
        }
    }
}
