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
package io.github.carlos_emr.carlos.commn.web;

import java.io.IOException;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.billings.ca.on.support.BillingOnConstants;
import io.github.carlos_emr.carlos.commn.service.BillingInvoicePdfService;
import io.github.carlos_emr.carlos.commn.service.PdfRecordPrinter;
import io.github.carlos_emr.carlos.managers.BillingONManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * The PDF of an invoice, and of the invoices that are ticked in the list. Each print is noted in the comments of the
 * invoice, so nothing here answers GET.
 *
 * @since 2026-12-31
 */
@Controller
@RequiresPrivilege("_billing")
public class BillingInvoiceController {

    private final BillingInvoicePdfService pdfs;
    private final BillingONManager invoices;

    public BillingInvoiceController(BillingInvoicePdfService pdfs, BillingONManager invoices) {
        this.pdfs = pdfs;
        this.invoices = invoices;
    }

    @PostMapping("/BillingInvoicePrint")
    public void print(@RequestParam int invoiceNo, Locale locale, HttpServletResponse response) throws IOException {
        byte[] pdf = pdfs.invoice(invoiceNo, locale);
        send(pdf, "BillingInvoice" + invoiceNo, response);
        notePrint(invoiceNo, locale);
    }

    /** The first address of the print. The review of the unused addresses (#5332) wants it kept. */
    @PostMapping(value = "/BillingInvoice", params = "!method")
    public void printAtFirstAddress(@RequestParam int invoiceNo, Locale locale, HttpServletResponse response) throws IOException {
        print(invoiceNo, locale, response);
    }

    @PostMapping("/BillingInvoiceListPrint")
    public void printTicked(@RequestParam("invoiceAction") List<Integer> numbers, Locale locale,
                            HttpServletRequest request, HttpServletResponse response) throws IOException {
        if (numbers.size() > BillingOnConstants.MAX_INVOICES_PER_LIST_PRINT) {
            // The list counts the ticks before it posts; this answers a page that did not.
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.billingInvoiceListTooLarge", "Too many invoices selected for one print");
            return;
        }
        byte[] pdf = pdfs.invoices(numbers, locale);
        send(pdf, "BillingInvoices", response);
        numbers.forEach(number -> notePrint(number, locale));
    }

    private static void send(byte[] pdf, String name, HttpServletResponse response) throws IOException {
        response.setContentType("application/pdf");
        response.setHeader("Content-Disposition",
                "attachment; filename=\"" + name + "_" + BillingInvoicePdfService.now() + ".pdf\"");
        response.getOutputStream().write(pdf);
    }

    /**
     * Answers HTTP 404 when a requested billing invoice header does not exist.
     *
     * @param response HttpServletResponse response to send the 404 status on
     * @throws IOException if sending the error fails
     * @since 2027-01-01
     */
    @ExceptionHandler(PdfRecordPrinter.InvoiceNotFoundException.class)
    public void missingInvoice(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_NOT_FOUND);
    }

    /** The user has the PDF already, so a comment that cannot be stored is no failure of the print. */
    private void notePrint(int number, Locale locale) {
        try {
            invoices.addPrintedBillingComment(number, locale);
        } catch (RuntimeException failure) {
            MiscUtils.getLogger().error("The print of an invoice was not noted: {}", LogSafe.exceptionTrace(failure));
        }
    }
}
