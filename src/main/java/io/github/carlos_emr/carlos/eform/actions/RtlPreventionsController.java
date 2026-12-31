/**
 * Copyright (c) 2024-2026. CARLOS EMR Project. All Rights Reserved.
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
 * Maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.eform.actions;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;

import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.model.Prevention;
import io.github.carlos_emr.carlos.managers.PreventionManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.prevention.PreventionDateService;

/**
 * The preventions of a patient as a table that the Rich Text Letter puts into the text of the letter, for its button
 * "Preventions".
 *
 * <p>The installed letters ask for the address with {@code .do}. The answer goes into the letter as it is, so every value is
 * encoded.
 *
 * @since 2026-03-22
 */
@Controller
public class RtlPreventionsController {

    private static final Logger logger = LogManager.getLogger(RtlPreventionsController.class);

    private final PreventionManager preventionManager;
    private final PreventionDateService preventionDates;

    public RtlPreventionsController(PreventionManager preventionManager,
            PreventionDateService preventionDates) {
        this.preventionManager = preventionManager;
        this.preventionDates = preventionDates;
    }

    @GetOrPostMapping({"/eform/rtlPreventions", "/eform/rtlPreventions.do"})
    @RequiresPrivilege("_eform")
    public String show(@RequestParam(name = "demographic_no", required = false) String patient, LoggedInInfo user,
            HttpServletResponse response) throws IOException {
        Integer demographicNo = numberOf(patient);
        if (demographicNo == null) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid demographic_no");
            return null;
        }

        List<Prevention> preventions;
        try {
            preventions = preventionManager.getPreventionsByDemographicNo(user, demographicNo);
        } catch (SecurityException refusal) {
            // Let the page servlet answer the prevention manager's refusal before writing any HTML.
            throw refusal;
        } catch (RuntimeException failure) {
            return failed(response, failure);
        }

        try {
            // Build HTML table of active preventions. This HTML is inserted directly
            // into the RTL editor iframe by the client-side doHtml() function.
            StringBuilder html = new StringBuilder();
            if (preventions != null && !preventions.isEmpty()) {
                html.append("<table border='1' cellpadding='2' cellspacing='0'>");
                html.append("<tr><th>Prevention</th><th>Date</th></tr>");
                for (Prevention p : preventions) {
                    // Skip soft-deleted preventions, and those recorded as refused or
                    // ineligible: the letter lists them as given, with no marker.
                    // Completed-externally entries were given, so they stay.
                    if (p.isDeleted() || p.isRefused() || p.isIneligible()) {
                        continue;
                    }
                    String type = p.getPreventionType() != null ? p.getPreventionType() : "";
                    // Convert java.util.Date to LocalDate for formatting
                    String date = preventionDates.displayDate(p, new java.text.SimpleDateFormat("yyyy-MM-dd"));
                    // OWASP-encode both values before inserting into HTML
                    html.append("<tr><td>").append(SafeEncode.forHtml(type))
                        .append("</td><td>").append(SafeEncode.forHtml(date))
                        .append("</td></tr>");
                }
                html.append("</table>");
            } else {
                html.append("No preventions on file.");
            }

            response.setContentType("text/html; charset=UTF-8");
            try (PrintWriter out = response.getWriter()) {
                out.print(html.toString());
            }
        } catch (Exception failure) {
            return failed(response, failure);
        }
        return null;
    }

    /** @return null if the text is no number; a sign or blanks are refused as well */
    private static Integer numberOf(String text) {
        if (text == null || !text.matches("\\d+")) {
            return null;
        }
        try {
            return Integer.valueOf(text);
        } catch (NumberFormatException _) {
            return null;
        }
    }

    private static String failed(HttpServletResponse response, Exception failure) throws IOException {
        logger.error("Failed to serve prevention data: {}", LogSafe.exceptionTrace(failure));
        if (!response.isCommitted()) {
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to retrieve prevention data");
        }
        return null;
    }
}
