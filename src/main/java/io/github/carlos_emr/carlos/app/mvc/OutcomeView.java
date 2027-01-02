/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.web.servlet.View;

/**
 * The declared end of a request. The four kinds are the only ones there are; a handler that needs
 * anything else writes the response itself.
 *
 * <p>Each kind ignores Spring's model. Pages read request attributes, and Spring would copy the
 * model over attributes a handler has set.</p>
 *
 * @since 2026-12-28
 */
sealed interface OutcomeView extends View permits DispatchView, LocalRedirectView, StatusView {

    /** Whether the request goes on inside the server, so that a page can still read its attributes. */
    default boolean handsOver() {
        return false;
    }

    /** Ends the request. */
    void render(HttpServletRequest request, HttpServletResponse response) throws Exception;

    @Override
    default void render(Map<String, ?> model, HttpServletRequest request, HttpServletResponse response)
            throws Exception {
        render(request, response);
    }
}
