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

import io.github.carlos_emr.carlos.billings.ca.on.service.BillingCorrectionAccessService;
import io.github.carlos_emr.carlos.commn.dao.BillingONCHeader1Dao;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Locale;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.commn.service.PdfRecordPrinter;
import io.github.carlos_emr.carlos.managers.BillingONManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.RefusalNotice;
import io.github.carlos_emr.carlos.utility.SpringUtils;

import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

/**
 * @author mweston4
 */
import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import io.github.carlos_emr.carlos.utility.LogSafe;

public class BillingInvoice2Action extends ActionSupport {
    /**
     * Most invoices one list print renders (#7154 F6). Each one is rendered, staged in
     * {@code INVOICE_DIR} and merged in memory, so an unbounded selection could tie the server up
     * with thousands; a larger selection is refused before anything is written.
     */
    public static final int MAX_INVOICES_PER_LIST_PRINT = 100;

    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private SecurityInfoManager securityInfoManager = SpringUtils.getBean(SecurityInfoManager.class);

    public String execute() throws Exception {
        String method = request.getParameter("method");
        if ("getPrintPDF".equals(method)) {
            return getPrintPDF();
        } else if ("getListPrintPDF".equals(method)) {
            return getListPrintPDF();
        } else if ("sendEmail".equals(method)) {
            return sendEmail();
        } else if ("sendEmail".equals(method)) {
            return sendEmail();
        }
        return getPrintPDF();
    }

    public String getPrintPDF() throws IOException {
        String invoiceNo = request.getParameter("invoiceNo");

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!isPost()) {
            return refuseNonPost();
        }

        if (invoiceNo != null) {
            // Sanitize invoiceNo to prevent HTTP Response Splitting
            // Remove any characters that could be used to inject headers
            String sanitizedInvoiceNo = sanitizeInvoiceNumber(invoiceNo);

            // Check if we have a valid invoice number after sanitization
            if (sanitizedInvoiceNo.isEmpty()) {
                return failPdfResponse("Invalid invoice number - no digits found: " + LogSafe.sanitize(invoiceNo), null);
            }

            try {
                int invoiceId = Integer.parseInt(sanitizedInvoiceNo);
                boolean recordComment = authorizePrint(invoiceId);

                // Buffer before touching the servlet response: PdfRecordPrinter logs and swallows
                // Jasper failures, so direct streaming can turn Struts error JSPs into corrupt PDF downloads.
                ByteArrayOutputStream pdfBuffer = new ByteArrayOutputStream();
                boolean bResult;
                try {
                    bResult = renderPrintPDF(invoiceId, request.getLocale(), pdfBuffer);
                } catch (RuntimeException e) {
                    return failPdfResponse("Billing invoice PDF generation failed for invoiceNo " + invoiceId, e);
                } catch (LinkageError e) {
                    return failPdfResponse("Billing invoice PDF exporter dependency failure for invoiceNo " + invoiceId, e);
                }
                
                if (bResult && isPdf(pdfBuffer)) {
                    try {
                        response.setContentType("application/pdf"); // octet-stream
                        response.setHeader("Content-Disposition", "attachment; filename=\"BillingInvoice" + sanitizedInvoiceNo + "_" + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf\"");
                        pdfBuffer.writeTo(response.getOutputStream());
                        if (recordComment) addPrintedBillingComment(invoiceId, request.getLocale());
                    } catch (RuntimeException | IOException e) {
                        return failPdfResponse("Billing invoice PDF response write failed for invoiceNo " + invoiceId, e);
                    }

                    // Direct-response PDF actions must not return JSP result names. See:
                    // https://github.com/carlos-emr/carlos/issues/2064
                    // Returning a named result would forward a JSP into the download and corrupt the PDF.
                    return NONE;
                }
                return failPdfResponse("Billing invoice PDF generation produced no PDF output for invoiceNo " + invoiceId, null);
            } catch (NumberFormatException e) {
                return failPdfResponse("Invoice number too large or invalid: " + sanitizedInvoiceNo, e);
            }
        }
        return failPdfResponse("Billing invoice PDF generation requested without invoiceNo", null);
    }

    private String sanitizeInvoiceNumber(String input) {
        if (input == null) return "";
    
        // Remove all non-digits for invoice numbers
        return input.replaceAll("[^0-9]", "").trim();
    }

    // FindSecBugs PATH_TRAVERSAL_IN: path derived from trusted configuration/constant/DB value, not user-controllable input
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path derived from trusted configuration/constant/DB value, not user-controllable input")
    public String getListPrintPDF() throws IOException {

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "r", null)) {
            throw new SecurityException("missing required sec object (_billing)");
        }
        if (!isPost()) {
            return refuseNonPost();
        }

        String[] invoiceNos = request.getParameterValues("invoiceAction");
        if (invoiceNos != null && invoiceNos.length > MAX_INVOICES_PER_LIST_PRINT) {
            // The status page checks the count before it posts; this answers a page that did not.
            RefusalNotice.send(request, response, HttpServletResponse.SC_BAD_REQUEST,
                    "error.refusal.billingInvoiceListTooLarge", "Too many invoices selected for one print");
            return NONE;
        }

        ArrayList<Object> fileList = new ArrayList<Object>();
        try {
            ArrayList<Integer> commentableInvoices = new ArrayList<Integer>();
            if (invoiceNos != null) {
                for (String invoiceNoStr : invoiceNos) {
                    try {
                        Integer invoiceNo = Integer.parseInt(invoiceNoStr);
                        boolean recordComment = authorizePrint(invoiceNo);
                        // PdfRecordPrinter logs and swallows Jasper fill/export and logo failures, leaving
                        // no bytes or no PDF. Render to memory and check it, as the single print does, so
                        // such an invoice refuses the list instead of being merged away and still stamped
                        // "Printed" (#7154 F6). A refused invoice leaves no empty copy in INVOICE_DIR.
                        ByteArrayOutputStream invoicePdf = new ByteArrayOutputStream();
                        renderPrintPDF(invoiceNo, request.getLocale(), invoicePdf);
                        if (!isPdf(invoicePdf)) {
                            return failPdfResponse("Billing invoice list PDF render produced no PDF output for invoiceNo " + invoiceNo, null);
                        }
                        File file = PathValidationUtils.createSecureTempFile("BillingInvoice", ".pdf");
                        fileList.add(file.getAbsolutePath());
                        try (OutputStream fos = new FileOutputStream(PathValidationUtils.resolveTrustedPath(file))) {
                            invoicePdf.writeTo(fos);
                        }
                        if (recordComment) commentableInvoices.add(invoiceNo);
                    } catch (SecurityException denied) {
                        throw denied;
                    } catch (Exception | LinkageError e) {
                        // One invoice that cannot be rendered refuses the whole list: a merged PDF
                        // silently missing a selected bill reads as a complete print (#7154 F6).
                        return failPdfResponse("Billing invoice list PDF render failed", e);
                    }
                }
            }
            if (!fileList.isEmpty()) {
                try {
                    // Merge to memory first for the same reason as the single-invoice path above:
                    // Struts result handling must only be bypassed after real PDF bytes exist.
                    ByteArrayOutputStream pdfBuffer = new ByteArrayOutputStream();
                    int skipped = ConcatPDF.concat(fileList, pdfBuffer);
                    if (skipped > 0) {
                        // The lenient merge leaves out a copy it cannot read (one that starts "%PDF" but
                        // is damaged); the list would then lack that bill but still stamp it "Printed".
                        return failPdfResponse("Billing invoice list PDF merge left out " + skipped + " of "
                                + fileList.size() + " invoice(s)", null);
                    }
                    if (isPdf(pdfBuffer)) {
                        try {
                            response.setContentType("application/pdf"); // octet-stream
                            response.setHeader("Content-Disposition", "attachment; filename=\"BillingInvoices" + "_" + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf\"");
                            pdfBuffer.writeTo(response.getOutputStream());
                            for (Integer invoiceNo : commentableInvoices) {
                                addPrintedBillingComment(invoiceNo, request.getLocale());
                            }
                        } catch (RuntimeException | IOException e) {
                            return failPdfResponse("Billing invoice list PDF response write failed", e);
                        }
                        // Direct-response PDF actions must not return JSP result names. See:
                        // https://github.com/carlos-emr/carlos/issues/2064
                        return NONE;
                    }
                    return failPdfResponse("Billing invoice list PDF merge produced no PDF output for " + fileList.size() + " invoice(s)", null);
                } catch (Exception | LinkageError e) {
                    return failPdfResponse("Billing invoice list PDF merge failed", e);
                }
            }

            return failPdfResponse("Billing invoice list PDF generation produced no invoices", null);
        } finally {
            for (Object path : fileList) {
                File file = new File(path.toString());
                if (!file.delete() && file.exists()) {
                    MiscUtils.getLogger().warn("Unable to remove temporary invoice PDF");
                }
            }
        }
    }

    /*
     * The sendInvoiceEmailNotification method in BillingManager is no longer supported.
     * For more details, please refer to the sendInvoiceEmailNotification method.
     */
    @Deprecated
    public String sendEmail() {
        throw new UnsupportedOperationException("This method is no longer supported.");
        //  if(!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "w", null)) {
        //  	throw new SecurityException("missing required sec object (_billing)");
        //  }

        // String invoiceNoStr = request.getParameter("invoiceNo");
        // Integer invoiceNo = Integer.parseInt(invoiceNoStr);
        // Locale locale = request.getLocale();
        // String actionResult = "failure";

        // if (invoiceNo != null) {
        //     BillingONManager billingManager = (BillingONManager) SpringUtils.getBean(BillingONManager.class);
        //     billingManager.sendInvoiceEmailNotification(invoiceNo, locale);
        //     billingManager.addEmailedBillingComment(invoiceNo, locale); 
        //     actionResult = "success";
        // }

        // ActionRedirect redirect = new ActionRedirect(mapping.findForward(actionResult));
        // redirect.addParameter("billing_no", invoiceNo);
        // return redirect;
    }

    /*
     * The sendInvoiceEmailNotification method in BillingManager is no longer supported.
     * For more details, please refer to the sendInvoiceEmailNotification method.
     */
    @Deprecated
    public String sendListEmail() {
        throw new UnsupportedOperationException("This method is no longer supported.");
        //  if(!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_billing", "w", null)) {
        //  	throw new SecurityException("missing required sec object (_billing)");
        //  }

        // String actionResult = "failure";       
        // String[] invoiceNos = request.getParameterValues("invoiceAction");
        // Locale locale = request.getLocale();

        // if (invoiceNos != null) {
        //     for (String invoiceNoStr : invoiceNos) {
        //         Integer invoiceNo = Integer.parseInt(invoiceNoStr);
        //         BillingONManager billingManager = (BillingONManager) SpringUtils.getBean(BillingONManager.class);
        //         billingManager.sendInvoiceEmailNotification(invoiceNo, locale);
        //         billingManager.addEmailedBillingComment(invoiceNo, locale);               
        //     }
        //     actionResult = "listSuccess";
        // }

        // return mapping.findForward(actionResult);
    }

    private boolean isPost() {
        // HTTP methods are case-sensitive (RFC 9110): exact match, like the other POST-only actions.
        return "POST".equals(request.getMethod());
    }

    /**
     * Refuses a GET or HEAD print. Every print stamps a "Printed" comment on the bill, so a link,
     * prefetch or crawler must not reach it (#7154 F8).
     */
    private String refuseNonPost() throws IOException {
        response.setHeader("Allow", "POST");
        response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return NONE;
    }

    private boolean renderPrintPDF(Integer invoiceNo, Locale locale, OutputStream os) {

        boolean bResult = false;

        if (invoiceNo != null) {
            //Create PDF of the invoice
            PdfRecordPrinter printer = new PdfRecordPrinter(os);
            printer.printBillingInvoice(invoiceNo, locale);
            bResult = true;
        }

        return bResult;
    }

    /** Refuse inaccessible prints and distinguish a read-only print from a comment write. */
    private boolean authorizePrint(Integer invoiceNo) {
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        var header = SpringUtils.getBean(BillingONCHeader1Dao.class).find(invoiceNo);
        SpringUtils.getBean(BillingCorrectionAccessService.class).requireReadable(actor, header);
        Integer patient = header.getDemographicNo();
        return securityInfoManager.hasPrivilege(actor, "_billing", "w", null)
                && (patient == null || patient <= 0 || securityInfoManager.hasPrivilege(actor, "_billing", "w", patient.toString()));
    }

    private void addPrintedBillingComment(Integer invoiceNo, Locale locale) {
        BillingONManager billingManager = SpringUtils.getBean(BillingONManager.class);
        try {
            billingManager.addPrintedBillingComment(invoiceNo, locale);
        } catch (RuntimeException e) {
            // The PDF response is the user-visible result; a non-critical audit/comment failure
            // must not let Struts render an error JSP over the binary download. See issue #2064.
            MiscUtils.getLogger().error("Failed to record printed billing comment for invoiceNo {}", invoiceNo, e);
        }
    }

    private String failPdfResponse(String logMessage, Throwable e) throws IOException {
        String safeLogMessage = LogSafe.sanitize(logMessage);
        if (e == null) {
            MiscUtils.getLogger().error(safeLogMessage); // NOSONAR javasecurity:S5145 - wrapper message sanitized at helper boundary
        } else {
            MiscUtils.getLogger().error(safeLogMessage, e); // NOSONAR javasecurity:S5145 - wrapper message sanitized at helper boundary
        }
        if (!response.isCommitted()) {
            // Dedicated PDF actions own their error response too. Returning a named result here
            // lets Struts render errorpage.jsp with "CARLOS Error: 0" instead of a real status.
            // See PR #2043 and issue #2064.
            response.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, "Unable to generate billing invoice PDF");
        }
        return NONE;
    }

    private boolean isPdf(ByteArrayOutputStream pdfBuffer) {
        byte[] bytes = pdfBuffer.toByteArray();
        return bytes.length >= 4
                && bytes[0] == '%'
                && bytes[1] == 'P'
                && bytes[2] == 'D'
                && bytes[3] == 'F';
    }

}
