/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.app.ContainerRequestPath;

/**
 * Sends the browser to an address of this application, and refuses any other.
 *
 * @param location the address within the application, starting with a single slash
 * @since 2026-12-28
 */
record LocalRedirectView(String location) implements OutcomeView {

    @Override
    public void render(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.sendRedirect(response.encodeRedirectURL(ContainerRequestPath.localPath(request, location)));
    }
}
