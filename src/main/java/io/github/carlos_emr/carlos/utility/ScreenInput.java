/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.jsp.JspWriter;

/** Input checks for legacy screens. Only use after the screen's authorization checks. */
public final class ScreenInput {
    private ScreenInput() { }

    /** Parse a database identifier, returning null for absent, malformed or non-positive values. */
    public static Integer positiveId(String value) {
        try {
            int id = Integer.parseInt(value);
            return id > 0 ? id : null;
        } catch (NumberFormatException invalid) {
            return null;
        }
    }

    private static void prepareBadRequest(HttpServletResponse response) {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("text/plain;charset=UTF-8");
    }

    /** Discard any JSP preamble before writing the refusal. Call before flushing the page. */
    public static void badRequest(HttpServletResponse response, JspWriter out, String message) throws IOException {
        out.clearBuffer();
        prepareBadRequest(response);
        out.write(message);
    }

    /** Return a fixed explanation without dispatching to the application's generic error page. */
    public static void badRequest(HttpServletResponse response, String message) throws IOException {
        prepareBadRequest(response);
        response.getWriter().write(message);
    }
}
