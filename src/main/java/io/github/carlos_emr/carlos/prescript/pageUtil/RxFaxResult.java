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
 *
 * Modifications by CARLOS Contributors, 2026. Derived from FrmCustomedPDFServlet.
 */
package io.github.carlos_emr.carlos.prescript.pageUtil;

import java.time.Instant;

import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The answer to the fax button. The prescription page looks for the id of its element: {@code fax-success},
 * {@code fax-failure} or {@code fax-uncertain}. After a failure the prescription can be sent again.
 */
record RxFaxResult(int status, String contentType, String html) {

    /**
     * Also for a prescription that does not exist or that the user may not read. One wording for all three, so that nobody
     * learns which prescriptions exist.
     */
    static final RxFaxResult NOT_SIGNED = failure(HttpServletResponse.SC_OK,
            "the prescription is not signed. Sign it before faxing.");
    static final RxFaxResult NOT_PERMITTED = failure(HttpServletResponse.SC_OK,
            "you do not have permission to fax this prescription.");
    static final RxFaxResult INCOMPLETE = failure(HttpServletResponse.SC_OK,
            "the prescription record is incomplete and cannot be faxed.");
    static final RxFaxResult INVALID_NUMBER = failure(HttpServletResponse.SC_BAD_REQUEST, "Valid fax number not found!");
    static final RxFaxResult INVALID_ATTEMPT = failure(HttpServletResponse.SC_BAD_REQUEST, "Unable to generate fax.");
    static final RxFaxResult UNKNOWN_LINE = failure(HttpServletResponse.SC_BAD_REQUEST, "the selected fax line is not configured.");
    static final RxFaxResult PHARMACY_CHANGED = failure(HttpServletResponse.SC_BAD_REQUEST,
            "Pharmacy fax changed. Reload the preview.");
    static final RxFaxResult STALE_PREVIEW = new RxFaxResult(HttpServletResponse.SC_CONFLICT, "text/html;charset=UTF-8",
            "<div id='fax-failure' data-stale-preview='true'>"
                    + "The prescription changed. Reopen it and review it before faxing.</div>");
    static final RxFaxResult FAILED = html(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
            "<div id='fax-failure'><h3>Error: Unable to generate fax.</h3>"
                    + "<p>Please try again or contact support if the problem persists.</p></div>");
    /** The fax may have been queued. The files stay, and the user is not invited to send it again. */
    static final RxFaxResult UNCERTAIN = html(HttpServletResponse.SC_SERVICE_UNAVAILABLE,
            "<div id='fax-uncertain'><h3>The fax result could not be confirmed.</h3>"
                    + "<p>The job may already be queued. Check the fax outbox before sending again.</p></div>");

    static RxFaxResult queued(String recipient, String number, Instant at) {
        return html(HttpServletResponse.SC_OK, "<div id='fax-success' data-queued-at='" + at
                + "' style='color:green;'><h3>Fax successfully generated</h3><p>" + SafeEncode.forHtml(recipient) + " ("
                + SafeEncode.forHtml(number) + ")</p><br><p>This window will close after follow-up processing completes.</p></div>");
    }

    private static RxFaxResult failure(int status, String text) {
        return html(status, "<div id='fax-failure'><h3>Error: " + text + "</h3></div>");
    }

    private static RxFaxResult html(int status, String html) {
        return new RxFaxResult(status, "text/html", html);
    }
}
