/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import java.io.IOException;

import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.ReportCapacityException;
import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.exception.ExceptionUtils;

/**
 * Tells the user that a report, label or export was refused because others were using every report session.
 *
 * <p>Nothing is wrong with the report and trying again usually works, so {@code errorpage.jsp} says that,
 * under a 503, instead of showing a bare error. The log gets one warning without a stack trace. A report
 * that ran out of time while it was running is not busy; {@link ReportLimitNotice} answers that.</p>
 *
 * @since 2026-12-29
 */
public final class ReportBusyNotice {
    /** Request attribute: {@code true} when the error page should show the busy message. */
    public static final String ATTRIBUTE = "carlosReportBusy";

    private ReportBusyNotice() { }

    /**
     * @param failure the failure, which may wrap the refusal as a cause; may be null
     * @return true when a full report queue is what stopped the report
     */
    public static boolean causedBy(Throwable failure) {
        return ExceptionUtils.indexOfType(failure, ReportCapacityException.class) >= 0;
    }

    /**
     * Publishes a busy refusal for the error page and logs it, if that is what the failure was.
     *
     * @param request the request the error page is rendered for
     * @param failure the failure, which may wrap the refusal as a cause; may be null
     * @return true when the failure was a busy refusal; the response should then have status 503
     */
    public static boolean publish(ServletRequest request, Throwable failure) {
        if (!causedBy(failure)) {
            return false;
        }
        MiscUtils.getLogger().warn("Report refused: all report sessions are in use "
                + "(settings db_report_max_active and db_report_max_waiting)");
        request.setAttribute(ATTRIBUTE, Boolean.TRUE);
        return true;
    }

    /**
     * Answers a direct response, such as a PDF or a download, whose report was refused as busy.
     *
     * @param request the request the error page is rendered for
     * @param response the response, answered only when this returns true
     * @param failure the failure, which may wrap the refusal as a cause; may be null
     * @return true when the failure was a busy refusal and has been answered with a 503
     * @throws IOException if the error cannot be sent
     */
    public static boolean send(HttpServletRequest request, HttpServletResponse response, Throwable failure)
            throws IOException {
        if (response.isCommitted() || !publish(request, failure)) {
            return false;
        }
        response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "Report capacity exhausted");
        return true;
    }
}
