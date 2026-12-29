/*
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
package io.github.carlos_emr.carlos.app.mvc;

import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.web.method.HandlerMethod;

import io.github.carlos_emr.carlos.app.PublicExceptionDetails;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;

/**
 * Logs why a page request failed, once, under an id that the error page shows to the user.
 *
 * <p>Server logs are not a place for patient information. The message of an exception can be built
 * from anything, a file name or a value from the request, so it is never logged as it is.</p>
 *
 * @since 2026-12-28
 */
public final class IncidentLog {

    /** Request attribute with the id of the log entry, for the error pages. */
    public static final String ATTRIBUTE = "carlosIncidentId";

    /**
     * Request attribute with the status that belongs to the incident. A page that includes another address
     * needs it, because the container ignores the status of what is included.
     */
    public static final String STATUS_ATTRIBUTE = "carlosIncidentStatus";

    private static final Logger LOGGER = LogManager.getLogger(IncidentLog.class);

    /** Canonical refusal text (see CLAUDE.md); the object name is a bare identifier. */
    private static final Pattern SECURITY_OBJECT_REFUSAL =
            Pattern.compile("^missing required sec object \\(([A-Za-z0-9_.]+)\\)$");
    private static final String REFUSAL_MESSAGE_WITHHELD = "refusal message withheld";

    private IncidentLog() {
    }

    /** A user without the right to do this. There is nothing a trace would add. */
    static String refusal(Throwable failure, String controller, HttpServletRequest request) {
        String incident = newIncident();
        LOGGER.warn("Authorization refused [incident {}] {} in action {} ({}) provider={}: {}",
                incident, failure.getClass().getName(), LogSafe.sanitize(controller),
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitize(providerNo(request)), refusalDetail(failure));
        return incident;
    }

    /**
     * A condition with a page of its own, for an {@code @ExceptionHandler}. One line ties the id to the
     * type of the exception. The page finds the id, and under {@code exception} what may be shown.
     */
    public static void expected(Exception failure, HandlerMethod handler, HttpServletRequest request) {
        String incident = newIncident();
        LOGGER.warn("Handled {} [incident {}] in action {} ({}) provider={}",
                failure.getClass().getName(), incident, LogSafe.sanitize(handler.getBeanType().getName()),
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitize(providerNo(request)));
        request.setAttribute(ATTRIBUTE, incident);
        request.setAttribute("exception", PublicExceptionDetails.forView(failure));
    }

    /** Not a fault: others were using every report session, and the page asks the user to try again. */
    static String busy(String controller, HttpServletRequest request) {
        String incident = newIncident();
        LOGGER.warn("Report refused [incident {}]: all report sessions are in use (setting db_report_max_active)"
                + " in action {} ({}) provider={}", incident, LogSafe.sanitize(controller),
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitize(providerNo(request)));
        return incident;
    }

    /** A fault. The trace is logged without the messages of the exceptions in it. */
    static String fault(Throwable failure, String controller, HttpServletRequest request) {
        String incident = newIncident();
        LOGGER.error("Unhandled {} [incident {}] in action {} ({}) provider={}{}",
                failure.getClass().getName(), incident, LogSafe.sanitize(controller),
                LogSafe.sanitize(request.getMethod()), LogSafe.sanitize(providerNo(request)),
                LogSafe.exceptionTrace(failure));
        return incident;
    }

    /**
     * A fresh, unguessable reference for one failure. It is not a secret, only a correlation key,
     * so a random UUID is the right shape: unique across nodes and restarts without coordination,
     * and free of anything derived from the request.
     */
    private static String newIncident() {
        return UUID.randomUUID().toString();
    }

    /**
     * The one piece of a refusal message that is safe to log: the security object name from the
     * canonical {@code missing required sec object (_name)} form, re-emitted from the validated
     * capture rather than the message. Any other message is replaced by a fixed marker, because its
     * content is whatever the throwing site interpolated.
     */
    static String refusalDetail(Throwable failure) {
        String message = failure.getMessage();
        if (message != null) {
            Matcher matcher = SECURITY_OBJECT_REFUSAL.matcher(message);
            if (matcher.matches()) {
                return "missing required sec object (" + matcher.group(1) + ")";
            }
        }
        return REFUSAL_MESSAGE_WITHHELD;
    }

    private static String providerNo(HttpServletRequest request) {
        try {
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            String providerNo = loggedInInfo == null ? null : loggedInInfo.getLoggedInProviderNo();
            return providerNo == null ? "anonymous" : providerNo;
        } catch (RuntimeException lookupFailure) {
            // Logging the failure must never become a second failure; the incident is what matters.
            return "unknown";
        }
    }
}
