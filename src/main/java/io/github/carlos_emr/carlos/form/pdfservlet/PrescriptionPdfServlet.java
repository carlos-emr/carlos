/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * You may redistribute it and/or modify it under the terms of version 2
 * of the License, or (at your option) any later version.
 */
package io.github.carlos_emr.carlos.form.pdfservlet;

import java.io.IOException;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * HTTP entry point for prescription PDFs, validating satellite-clinic print input before rendering.
 * The renderer's method guard and session/{@code _rx} read gate run first; this input check runs
 * after them and before any record is read. Older pages must reload to use the dedicated fax action.
 */
public class PrescriptionPdfServlet extends FrmCustomedPDFServlet {
    private static final long serialVersionUID = 1L;
    private static final int MIN_SATELLITE_FIELDS = 6;

    @Override
    public void service(HttpServletRequest request, HttpServletResponse response)
            throws jakarta.servlet.ServletException, IOException {
        // Only the dedicated POST action may queue a prescription fax.
        if ("oscarRxFax".equals(request.getParameter("__method"))) {
            response.setStatus(HttpServletResponse.SC_GONE);
            response.setContentType("text/html");
            response.getWriter().println("<div id='fax-failure'><h3>Error: this page is out of date. Reload it, then fax again.</h3></div>");
            return;
        }
        super.service(request, response);
    }

    @Override
    protected boolean refusesRenderInput(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (Boolean.parseBoolean(request.getParameter("useSC"))
                && !hasSatelliteClinicFields(request.getParameter("scAddress"))) {
            io.github.carlos_emr.carlos.utility.RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.invalidSatelliteClinicAddress", "Invalid satellite clinic address");
            return true;
        }
        return false;
    }

    private static boolean hasSatelliteClinicFields(String address) {
        if (address == null) {
            return false;
        }
        String[] sections = address.split("</b>", 2);
        // One leading separator, three clinic lines, telephone and fax; empty optional fields count.
        return sections.length == 2 && sections[1].startsWith("<br>")
                && sections[1].split("<br>", -1).length >= MIN_SATELLITE_FIELDS;
    }
}
