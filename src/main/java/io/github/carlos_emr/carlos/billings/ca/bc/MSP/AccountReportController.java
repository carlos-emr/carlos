/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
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
 * This software was written for the
 * Department of Family Medicine
 * McMaster University
 * Hamilton
 * Ontario, Canada
 * Modifications by CARLOS Contributors, 2026: rewritten from CreateBillingReport2Action.java and CreateBillingReportForm.java.
 */

package io.github.carlos_emr.carlos.billings.ca.bc.MSP;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.server.ResponseStatusException;

import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.OnlyInProvince;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.bc.data.BillingmasterDAO.MissingBcPaymentProviderException;
import io.github.carlos_emr.carlos.report.ReportPdfResponse;
import io.github.carlos_emr.carlos.report.export.BcBillingCsv;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * The accounting and remittance reports of British Columbia as a file to keep. A report is complete before the first
 * byte is sent, so a report that fails is an error page and never half a file.
 *
 * @since 2005-03-01
 */
@Controller
@OnlyInProvince(OnlyInProvince.Province.BRITISH_COLUMBIA)
@RequiresPrivilege("_billing")
public class AccountReportController {

    private final AccountReportComposer reports;

    public AccountReportController(AccountReportComposer reports) {
        this.reports = reports;
    }

    /** The page Accounting Reports posts its form, the page Reconciliation Reports links to its two reports. */
    @GetOrPostMapping("/billing/CA/BC/createBillingReportAction")
    public void download(@ModelAttribute AccountReportForm report, HttpServletResponse response) throws IOException {
        if (!isPossible(report)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        try {
            if ("pdf".equals(report.docFormat())) {
                ReportPdfResponse.write(response, attachment(report), output -> reports.writePdf(report, output));
            } else {
                sendCsv(report, response);
            }
        } catch (MissingBcPaymentProviderException noBillingNumber) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Select a provider with a practitioner number.");
        }
    }

    private static boolean isPossible(AccountReportForm report) {
        if (!"pdf".equals(report.docFormat()) && !"csv".equals(report.docFormat())) return false;
        return switch (report.repType()) {
            case null -> false;
            case MSPReconcile.REP_MSPREM -> isNumber(report.rano()) && report.selPayee() != null && !report.selPayee().isBlank();
            case MSPReconcile.REP_MSPREMSUM -> isNumber(report.rano());
            default -> BcBillingCsv.supports(report.repType());
        };
    }

    private static boolean isNumber(String remittance) {
        return remittance != null && remittance.matches("[0-9]+");
    }

    private static String attachment(AccountReportForm report) {
        return "attachment; filename=\"" + report.repType() + "." + report.docFormat() + "\"";
    }

    private void sendCsv(AccountReportForm report, HttpServletResponse response) throws IOException {
        Path file = PathValidationUtils.createSecureTempFile("carlos-bc-export-", ".csv").toPath();
        try {
            try (OutputStream output = Files.newOutputStream(file)) {
                reports.writeCsv(report, output);
            }
            response.setContentType("application/csv; charset=UTF-8");
            response.setHeader("Content-Disposition", attachment(report));
            response.setContentLengthLong(Files.size(file));
            Files.copy(file, response.getOutputStream());
        } finally {
            Files.deleteIfExists(file);
        }
    }
}
