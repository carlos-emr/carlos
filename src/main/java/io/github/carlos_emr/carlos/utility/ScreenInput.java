/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.jsp.JspWriter;

/** Input checks for legacy screens. Only use after the screen's authorization checks. */
public final class ScreenInput {
    private ScreenInput() { }

    /** True when the downstream integer lookup can parse this value. */
    public static boolean isInteger(String value) {
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException invalid) {
            return false;
        }
    }

    /** Discard any JSP preamble before writing the refusal. Call before flushing the page. */
    public static void badRequest(HttpServletResponse response, JspWriter out, String message) throws IOException {
        out.clearBuffer();
        badRequest(response, message);
    }

    /** Return a fixed explanation without dispatching to the application's generic error page. */
    public static void badRequest(HttpServletResponse response, String message) throws IOException {
        response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
        response.setContentType("text/plain;charset=UTF-8");
        response.getWriter().write(message);
    }
}
