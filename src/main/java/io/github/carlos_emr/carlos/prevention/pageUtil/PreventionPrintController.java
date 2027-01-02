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


/*
 * PreventionReportController.java
 *
 * Created on May 30, 2005, 7:52 PM
 */

package io.github.carlos_emr.carlos.prevention.pageUtil;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.apache.logging.log4j.Logger;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.prevention.PreventionData;
import io.github.carlos_emr.carlos.prevention.dto.PreventionSourceUnavailableException;
import io.github.carlos_emr.carlos.prevention.web.PreventionIndexViewModelAssembler;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Prints the ticked preventions of a patient.
 *
 * <p>Everything printed is read from the chart by {@link PreventionPrintLoader}, which also asks for the right to read
 * the patient's record. The PDF is drawn and checked before any header is set, so that a failure can still show the page
 * of the preventions with a message instead of a download.</p>
 *
 * @since 2007-03-14
 */
@Controller
public class PreventionPrintController {

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final byte[] PDF_MAGIC = "%PDF-".getBytes(StandardCharsets.ISO_8859_1);

    private final PreventionPrintLoader printLoader;
    private final PreventionIndexViewModelAssembler indexAssembler;

    /**
     * Creates the controller with its printout loader and index view-model assembler.
     *
     * @param printLoader    PreventionPrintLoader reads chart records to print
     * @param indexAssembler PreventionIndexViewModelAssembler builds the index page when printing fails
     */
    public PreventionPrintController(PreventionPrintLoader printLoader,
            PreventionIndexViewModelAssembler indexAssembler) {
        this.printLoader = printLoader;
        this.indexAssembler = indexAssembler;
    }

    /** A new composer for every print: it keeps the page it is on. */
    PreventionPrintPdf newPdf() {
        return new PreventionPrintPdf();
    }

    /**
     * @param types             the names of the ticked types; {@code null} if none is ticked
     * @param immunizationsOnly {@code true} leaves the screenings out
     * @return {@code null} if the PDF was sent, otherwise the page of the preventions, with status 400 if there was
     *         nothing to print, 500 if drawing failed and 503 if a prevention could not be read
     */
    @GetOrPostMapping("/prevention/printPrevention")
    @RequiresPrivilege("_prevention")
    public String print(@RequestParam String demographicNo, @RequestParam(name = "printHP", required = false) String[] types,
            @RequestParam(name = "immunizationOnly", required = false) String immunizationsOnly,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response, Model model) throws IOException {
        if (!demographicNo.matches("[1-9]\\d{0,9}")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        PreventionPrintLoader.Printout printout;
        try {
            printout = printLoader.load(user, demographicNo, types, "true".equals(immunizationsOnly));
        } catch (IllegalArgumentException _) {
            // No patient has that number.
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        } catch (PreventionSourceUnavailableException _) {
            // Nothing is printed: the types read so far would go on paper as the patient's whole history.
            PreventionData.logUnreadable("prevention print", null);
            return showError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, true, user, demographicNo, request, response, model);
        }
        if (printout.sections().isEmpty()) {
            return showError(HttpServletResponse.SC_BAD_REQUEST, false, user, demographicNo, request, response, model);
        }
        byte[] pdf = draw(printout);
        if (pdf.length == 0) {
            return showError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, false, user, demographicNo, request, response, model);
        }
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "attachment; filename=\"Prevention.pdf\"");
        response.setContentLength(pdf.length);
        response.getOutputStream().write(pdf);
        return null;
    }

    /** @return the PDF, empty if it could not be drawn */
    private byte[] draw(PreventionPrintLoader.Printout printout) {
        ByteArrayOutputStream drawn = new ByteArrayOutputStream();
        try {
            newPdf().printPdf(printout, drawn);
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("Unable to generate the prevention print: {}", LogSafe.exceptionTrace(failure));
            return new byte[0];
        }
        byte[] pdf = drawn.toByteArray();
        if (!Arrays.equals(Arrays.copyOf(pdf, PDF_MAGIC.length), PDF_MAGIC)) {
            LOGGER.error("The prevention print produced {} bytes that are not a PDF", pdf.length);
            return new byte[0];
        }
        return pdf;
    }

    private String showError(int status, boolean printUnreadable, LoggedInInfo user, String demographicNo,
            HttpServletRequest request, HttpServletResponse response, Model model) {
        model.addAttribute("page", indexAssembler.assemble(
                user,
                demographicNo,
                request.getSession(false),
                request.getContextPath(),
                true,
                printUnreadable,
                LocaleUtils.resolveBundleLocale(request)));
        response.setStatus(status);
        return "prevention/index";
    }
}
