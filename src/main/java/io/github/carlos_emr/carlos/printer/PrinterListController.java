/*
 * Copyright (c) 2012- Centre de Medecine Integree
 * <p>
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
 * This software was written for
 * Centre de Medecine Integree, Saint-Laurent, Quebec, Canada to be provided
 * as part of the OSCAR McMaster EMR System
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */
package io.github.carlos_emr.carlos.printer;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

import jakarta.servlet.http.HttpServletResponse;

import org.openpdf.text.Document;
import org.openpdf.text.pdf.PdfAction;
import org.openpdf.text.pdf.PdfWriter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;

/**
 * Asks the PDF viewer of the user which printers it knows. Only the viewer can tell, so the answer is an empty PDF with a
 * script that sends their names to the page that shows it.
 *
 * @since 2015-08-12
 */
@Controller
public class PrinterListController {

    private static final String SEND_PRINTER_NAMES = """
            this.disclosed = true;
            if (this.external && this.hostContainer) {
                try {
                    this.hostContainer.postMessage(app.printerNames);
                } catch (e) {
                    app.alert(e.message);
                }
            }
            """;

    @GetMapping("/PrinterList")
    @RequiresPrivilege("_admin")
    public void show(HttpServletResponse response) throws IOException {
        byte[] pdf = emptyPdfWithScript();
        response.setHeader("Expires", "0");
        response.setHeader("Cache-Control", "must-revalidate, post-check=0, pre-check=0");
        response.setHeader("Pragma", "public");
        response.setContentType("application/pdf");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf);
    }

    private static byte[] emptyPdfWithScript() {
        ByteArrayOutputStream pdf = new ByteArrayOutputStream();
        try (Document document = new Document()) {
            PdfWriter writer = PdfWriter.getInstance(document, pdf);
            document.open();
            // A PDF needs a page, and OpenPDF leaves out one on which nothing was written.
            writer.setPageEmpty(false);
            writer.setOpenAction(PdfAction.javaScript(SEND_PRINTER_NAMES, writer));
        }
        return pdf.toByteArray();
    }
}
