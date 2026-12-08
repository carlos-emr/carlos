/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
package io.github.carlos_emr.carlos.app;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.apache.tomcat.util.http.InvalidParameterException;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * The container's refusal to decode a request's parameters, and the one answer CARLOS gives it
 * (issue #6991).
 *
 * <p>Tomcat 11 does not skip a parameter it cannot decode. The first call that needs the
 * parameters ({@code getParameter}, {@code getParameterNames}, ...) throws
 * {@link InvalidParameterException}, an {@link IllegalStateException}. A {@code %} that does not
 * start a valid escape is enough, and pages that join typed text into a query string or a form
 * body send exactly that for "1% hydrocortisone" or "Lymphocytes %".</p>
 *
 * <p>The filters ahead of Struts read parameters, so they meet this failure first. It is a fault
 * of one request, not of the session: the request is answered with the status the container
 * itself would give (400), and the session is left alone. {@code LoginFilter} used to take it
 * for a failed inactivity check and signed the user out.</p>
 *
 * <p>The exception is never logged. Its message quotes the parameter and its value, which is
 * whatever the user typed: a drug, a test name, a patient's name.</p>
 *
 * @since 2026-12-07
 */
public final class MalformedRequestParameters {

    private static final Logger LOGGER = MiscUtils.getLogger();

    private MalformedRequestParameters() {
    }

    /**
     * Finds the container's refusal in a failure.
     *
     * @param failure what a parameter read, or code that reads parameters, threw; may be null
     * @return the refusal when {@code failure} is one or was caused by one, otherwise null
     */
    public static InvalidParameterException in(Throwable failure) {
        // The depth bound guards against a cause chain that loops back on itself.
        Throwable current = failure;
        for (int depth = 0; current != null && depth < 16; depth++) {
            if (current instanceof InvalidParameterException malformed) {
                return malformed;
            }
            current = current.getCause();
        }
        return null;
    }

    /**
     * Answers a request whose parameters could not be decoded. The session is not touched.
     *
     * @param malformed the container's refusal, from {@link #in(Throwable)}
     * @param request   the request; only its path is logged, never its query string or body
     * @param response  the response; left as it is when already committed
     * @throws IOException if the error cannot be sent
     */
    public static void refuse(InvalidParameterException malformed, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        int status = statusOf(malformed);
        LOGGER.warn("Refused a request whose parameters could not be decoded: status={} method={} uri={}",
                status, LogSafe.sanitize(request.getMethod()), LogSafe.sanitizeUri(request.getRequestURI()));
        if (!response.isCommitted()) {
            response.sendError(status);
        }
    }

    /** The container's own status for the refusal; 400 when it names none a client error can carry. */
    private static int statusOf(InvalidParameterException malformed) {
        int status = malformed.getErrorCode();
        return status >= 400 && status < 500 ? status : HttpServletResponse.SC_BAD_REQUEST;
    }
}
