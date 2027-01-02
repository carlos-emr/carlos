/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.olis.web;

import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince.Province;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.integration.olis.pdf.OlisLabPdfComposer;
import io.github.carlos_emr.carlos.integration.olis.web.OlisReportLoader.PrintableReports;
import io.github.carlos_emr.carlos.integration.olis.web.OlisRequestResolver.ClinicalRequest;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

/**
 * Stores the results of an OLIS search in the chart, and prints reports of OLIS.
 *
 * @since 2026-12-20
 */
@Controller
@OnlyInProvince(Province.ONTARIO)
public class OlisReportController {

    private final OlisRequestResolver requests;
    // Created on first use, because not every clinic has OLIS: each is asked for by the request that needs it.
    private final ObjectProvider<OlisResultImportService> imports;
    private final ObjectProvider<OlisReportLoader> reports;
    private final ObjectProvider<OlisLabPdfComposer> printouts;
    private final Clock clock;

    public OlisReportController(OlisRequestResolver requests, ObjectProvider<OlisResultImportService> imports,
            ObjectProvider<OlisReportLoader> reports, ObjectProvider<OlisLabPdfComposer> printouts,
            @Qualifier("olisClock") Clock clock) {
        this.requests = requests;
        this.imports = imports;
        this.reports = reports;
        this.printouts = printouts;
        this.clock = clock;
    }

    /** Stores the results that the last search has found. The answer is always JSON. */
    @PostMapping("/olis/import")
    @RequiresSignIn("checks _lab, _olis and _demographic, for the patient when the request names one")
    public void store(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user, Locale locale,
            @ModelAttribute OlisResultImportForm form) throws IOException {
        var asked = requests.clinical(request, user, "w");
        OlisWebReplies.writeJson(response, HttpServletResponse.SC_OK,
                imports.getObject().store(asked, form, request.getSession(false), locale));
    }

    /** Prints a report that lies in the inbox. */
    @GetMapping("/olis/pdf")
    @RequiresSignIn("checks _lab, _olis and _demographic, for the patient when the request names one")
    public void printStored(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @RequestParam(required = false) Integer labNo) throws IOException {
        var asked = requests.clinical(request, user, "r");
        if (labNo == null || labNo <= 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        print(response, asked, labNo, reports.getObject().stored(asked, labNo));
    }

    /** Prints the results that the last search has found. */
    @PostMapping("/olis/pdf")
    @RequiresSignIn("checks _lab, _olis and _demographic, for the patient when the request names one")
    public void printFound(HttpServletRequest request, HttpServletResponse response, LoggedInInfo user,
            @ModelAttribute OlisPrintForm form) throws IOException {
        var asked = requests.clinical(request, user, "r");
        print(response, asked, null,
                reports.getObject().found(asked, form, request.getSession(false), clock.instant()));
    }

    private void print(HttpServletResponse response, ClinicalRequest asked, Integer labNo, PrintableReports printable)
            throws IOException {
        byte[] pdf = printouts.getObject().compose(printable.reports(), printable.incomplete(), clock.instant());
        OlisReportLoader.log(asked, LogConst.READ, labNo, printable.demographicNo());
        OlisWebReplies.applySensitiveHeaders(response);
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition", "inline; filename=\"olis-report.pdf\"");
        response.setContentLength(pdf.length);
        // Binary application/pdf bytes generated by OlisLabPdfComposer with nosniff header (not HTML/text).
        // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer
        response.getOutputStream().write(pdf);
        response.getOutputStream().flush();
    }

    @ExceptionHandler
    public void refuse(OlisRefusedException refused, HttpServletResponse response) throws IOException {
        refused.answer(response);
    }
}
