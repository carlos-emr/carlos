/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.status.action;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * The address of the session heartbeat and the form of its answer. The controller answers a poll here, and so do
 * the filters that turn away a sign-in past its inactivity limit before the poll reaches the controller.
 *
 * @since 2026-12-29
 */
public final class SessionHeartbeat {

    /** Context-relative address of the heartbeat. */
    public static final String PATH = "/status/SessionHeartbeat";

    private SessionHeartbeat() {
    }

    /**
     * Writes the heartbeat's answer for a sign-in that is past its inactivity limit. The filters that
     * refuse such a sign-in use it instead of a redirect: a script follows a redirect without noticing,
     * and takes the logout page for a failed poll. {@code idle} says that the server still holds the
     * session and would turn the next sign-in away, so the window has to end it on the logout page.
     *
     * @param response HttpServletResponse the response to a request for {@link #PATH}
     * @throws IOException if the answer cannot be written
     */
    public static void answerIdle(HttpServletResponse response) throws IOException {
        write(response, "{\"valid\":false,\"idle\":true}");
    }

    // FindSecBugs XSS_SERVLET: the answer is JSON made of fixed words, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the answer is JSON made of fixed words, not an HTML XSS sink")
    static void write(HttpServletResponse response, String answer) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setDateHeader("Expires", 0);
        try (PrintWriter out = response.getWriter()) {
            out.write(answer);
        }
    }
}
