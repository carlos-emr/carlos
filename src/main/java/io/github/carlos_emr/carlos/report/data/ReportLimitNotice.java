/*
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.report.data;

import java.io.IOException;

import jakarta.servlet.ServletRequest;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.carlos.utility.ReportCapacityException;

/**
 * Tells the user why a report was refused: a limit stopped a configured (form, antenatal or clinical)
 * report, or the server was busy with other reports and this one never got its turn.
 *
 * <p>These reports fail through the shared error page, which shows nothing about a failure except
 * its status and incident reference. A refusal is not a fault, and the user can act on it (narrow the
 * filters, ask an administrator to raise the limit, or try again in a minute), so the report entry
 * points publish it here and {@code errorpage.jsp} shows the bundle message for it. Only a bundle key,
 * the limit's number and the name of its {@code carlos.properties} setting are published: never the
 * exception, the SQL or any report value.</p>
 *
 * <p>A busy server is answered with status 503 and logged once, by the queue that refused the report
 * ({@code ReportConnectionGate}). Nothing between the queue and the error page logs it again.</p>
 */
public final class ReportLimitNotice {
    /** Request attribute: bundle key of the limit's message. */
    public static final String KEY_ATTRIBUTE = "carlosReportLimitKey";
    /** Request attribute: the limit's value, as an Integer in the unit the message names. */
    public static final String VALUE_ATTRIBUTE = "carlosReportLimitValue";
    /** Request attribute: the setting an administrator can raise; absent when the limit is at its maximum. */
    public static final String SETTING_ATTRIBUTE = "carlosReportLimitSetting";
    /** Bundle key of the message for a report that never got its turn because the server was busy. */
    public static final String BUSY_KEY = "report.busy";

    /** Deep enough for an action's wrapper around a servlet's wrapper around the refusal. */
    private static final int MAX_CAUSE_DEPTH = 16;

    private ReportLimitNotice() { }

    /**
     * Publishes the refusal that caused a report failure, if there is one.
     *
     * @param request the request the error page will be rendered for; ignored when null
     * @param failure the failure, which may wrap the refusal as a cause
     * @return true when the failure was a refusal and it was published
     */
    public static boolean publish(ServletRequest request, Throwable failure) {
        // Checked first: a report whose time ran out while it waited in line also carries its time
        // limit, but a higher limit is not what it needed.
        if (ReportCapacityException.isCauseOf(failure)) {
            if (request == null) {
                return false;
            }
            request.setAttribute(KEY_ATTRIBUTE, BUSY_KEY);
            return true;
        }
        ConfiguredReportQuery.LimitExceededException refusal = find(failure);
        if (refusal == null) {
            return false;
        }
        return publish(request, refusal.limit(), refusal.value());
    }

    /**
     * Publishes a refusal the caller decided itself, such as a download over its size limit.
     *
     * @param request the request the error page will be rendered for; ignored when null
     * @param limit the limit that was exceeded
     * @param value the limit's value in the unit its message names
     * @return true when the notice was published
     */
    public static boolean publish(ServletRequest request, ConfiguredReportQuery.Limit limit, int value) {
        if (request == null || limit == null) {
            return false;
        }
        request.setAttribute(KEY_ATTRIBUTE, limit.messageKey());
        request.setAttribute(VALUE_ATTRIBUTE, value);
        String setting = limit.raisableSetting(value);
        if (setting != null) {
            request.setAttribute(SETTING_ATTRIBUTE, setting);
        }
        return true;
    }

    /** Whether the refusal published for this request is a busy server, which is answered with status 503. */
    public static boolean isBusy(ServletRequest request) {
        return request != null && BUSY_KEY.equals(request.getAttribute(KEY_ATTRIBUTE));
    }

    /**
     * Whether a report was refused, by a limit or by a busy server, rather than broken. A refusal is
     * logged once as a warning where it is decided, so the code in between adds no error entry.
     */
    public static boolean isRefusal(Throwable failure) {
        return ReportCapacityException.isCauseOf(failure) || find(failure) != null;
    }

    /**
     * Answers a printout or download that was refused because the server was busy: status 503 and the
     * error page with the message, with nothing partial sent.
     *
     * @param request the request to answer
     * @param response its response; left alone when it has already been committed
     * @param failure what the caller caught
     * @return true when the failure was a busy server and the request has been answered; false when the
     *         caller still has to handle the failure itself
     * @throws IOException if sending the answer fails
     */
    public static boolean answerBusy(HttpServletRequest request, HttpServletResponse response, Throwable failure)
            throws IOException {
        if (response.isCommitted() || !ReportCapacityException.isCauseOf(failure)) {
            return false;
        }
        publish(request, failure);
        response.reset();
        response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "The server is busy running other reports");
        return true;
    }

    /** The limit refusal in a failure's cause chain, or null. */
    public static ConfiguredReportQuery.LimitExceededException find(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (current instanceof ConfiguredReportQuery.LimitExceededException refusal) {
                return refusal;
            }
            current = current.getCause();
        }
        return null;
    }
}
