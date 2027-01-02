/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Answers with a status alone.
 *
 * @param status    the HTTP status
 * @param errorPage whether the application's error page goes with it; otherwise the body stays empty
 * @since 2026-12-28
 */
record StatusView(int status, boolean errorPage) implements OutcomeView {

    @Override
    public void render(HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (errorPage) {
            response.sendError(status);
        } else {
            response.setStatus(status);
        }
    }
}
