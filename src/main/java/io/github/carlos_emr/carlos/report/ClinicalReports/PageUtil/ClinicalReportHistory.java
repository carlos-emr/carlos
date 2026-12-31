/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 * <p>
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 * <p>
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.report.ClinicalReports.PageUtil;

import java.util.ArrayList;
import java.util.List;

import org.springframework.web.util.WebUtils;

import io.github.carlos_emr.carlos.report.ClinicalReports.ReportEvaluator;
import jakarta.servlet.http.HttpSession;

/**
 * The clinical reports that were run in a session, oldest first.
 *
 * <p>Every change stores a new list, so a page that is being drawn from the old one can finish. A report is named by its
 * {@linkplain ReportEvaluator#getKey() key} and not by its place: a repeated request or a page in a second window removes
 * nothing else.</p>
 */
public final class ClinicalReportHistory {

    /** The oldest report leaves the list when a further one comes. */
    public static final int MAX_REPORTS = 20;

    private static final String ATTRIBUTE = "ClinicalReports";

    private ClinicalReportHistory() {
    }

    public static List<ReportEvaluator> of(HttpSession session) {
        return session.getAttribute(ATTRIBUTE) instanceof List<?> reports
                ? reports.stream().filter(ReportEvaluator.class::isInstance).map(ReportEvaluator.class::cast).toList()
                : List.of();
    }

    static void add(HttpSession session, ReportEvaluator report) {
        synchronized (WebUtils.getSessionMutex(session)) {
            List<ReportEvaluator> reports = new ArrayList<>(of(session));
            reports.add(report);
            store(session, reports.subList(Math.max(0, reports.size() - MAX_REPORTS), reports.size()));
        }
    }

    static void remove(HttpSession session, String key) {
        synchronized (WebUtils.getSessionMutex(session)) {
            List<ReportEvaluator> reports = new ArrayList<>(of(session));
            if (reports.removeIf(report -> report.getKey().equals(key))) {
                store(session, reports);
            }
        }
    }

    static void clear(HttpSession session) {
        synchronized (WebUtils.getSessionMutex(session)) {
            session.removeAttribute(ATTRIBUTE);
        }
    }

    private static void store(HttpSession session, List<ReportEvaluator> reports) {
        if (reports.isEmpty()) {
            session.removeAttribute(ATTRIBUTE);
        } else {
            session.setAttribute(ATTRIBUTE, new ArrayList<>(reports)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- the reports are computed on the server
        }
    }
}
