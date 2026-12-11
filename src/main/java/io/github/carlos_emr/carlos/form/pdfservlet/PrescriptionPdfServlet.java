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
 * after them and before any record is read. Fax requests retain the renderer's signature and
 * record-binding checks: their clinic header is selected from server-side records before its
 * address is parsed.
 */
public class PrescriptionPdfServlet extends FrmCustomedPDFServlet {
    private static final long serialVersionUID = 1L;
    private static final int MIN_SATELLITE_FIELDS = 6;

    @Override
    protected boolean refusesRenderInput(HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (!"oscarRxFax".equals(request.getParameter("__method"))
                && Boolean.parseBoolean(request.getParameter("useSC"))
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
