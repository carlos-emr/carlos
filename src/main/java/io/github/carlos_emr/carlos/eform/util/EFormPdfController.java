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
package io.github.carlos_emr.carlos.eform.util;

import io.github.carlos_emr.carlos.app.mvc.BarePage;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.eform.EFormNotice;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.ConcatPDF;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.PatientRecordAccess;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;

/**
 * Spring MVC controller mapped to {@code /eform/createpdf} that generates PDF documents from
 * electronic form (e-form) templates and streams them inline to the caller.
 *
 * <p>Replaces the legacy {@code EFormPDFServlet} while preserving direct URL reachability,
 * patient-record authorization via {@link PatientRecordAccess#requireCanonicalOrGeneral},
 * multi-page concatenation via {@link ConcatPDF}, exact error statuses and notices, and
 * non-cacheable PDF response headers.</p>
 *
 * @see EFormPdfRenderer
 * @since 2013-07-26
 */
@Controller
public final class EFormPdfController {

    private static final Logger log = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;

    /**
     * Constructs a new {@link EFormPdfController}.
     *
     * @param securityInfoManager SecurityInfoManager used to authorize patient and {@code _eform} read access
     */
    public EFormPdfController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Generates one or more e-form PDFs and streams the result to the HTTP response.
     *
     * <p>If the {@code multiple} parameter is present, generates multiple PDFs and
     * concatenates them via {@link ConcatPDF}. Otherwise generates a single PDF.
     * The response is set to {@code application/pdf} with inline content disposition.</p>
     *
     * @param req HttpServletRequest containing e-form field values and configuration parameters
     * @param res HttpServletResponse to write the generated PDF to
     * @throws ServletException if a servlet error occurs
     * @throws IOException if an I/O error occurs
     */
    @BarePage
    @GetOrPostMapping("/eform/createpdf")
    @RequiresSignIn("checks _eform r for the patient of demographic_no via PatientRecordAccess.requireCanonicalOrGeneral")
    public void createPdf(HttpServletRequest req, HttpServletResponse res)
            throws ServletException, IOException {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(req);
        renderPdf(req, res, loggedInInfo, EFormPdfRenderer::generatePDFDocumentBytes);
    }

    /**
     * Renders and streams one or more PDF pages using the supplied page generator.
     *
     * @param req HttpServletRequest containing e-form field values and template parameters
     * @param res HttpServletResponse to write the generated PDF to
     * @param loggedInInfo LoggedInInfo for the authenticated caller
     * @param pageGenerator PageGenerator strategy producing each component PDF byte stream
     * @throws ServletException if a servlet error occurs
     * @throws IOException if an I/O error occurs
     */
    void renderPdf(HttpServletRequest req, HttpServletResponse res, LoggedInInfo loggedInInfo,
            PageGenerator pageGenerator) throws ServletException, IOException {

        // This endpoint is mapped at /eform/createpdf independently of PrintPDFController — the only
        // route that forwards here. LoginFilter covers authentication, not the right to this patient,
        // so that is checked here before entering the error-converting try block so SecurityException
        // escapes to PageExceptionResolver.
        PatientRecordAccess.requireCanonicalOrGeneral(
                securityInfoManager, loggedInInfo, req.getParameter("demographic_no"), "_eform", "r");

        ByteArrayOutputStream baosPDF = null;
        FileInputStream fis = null;
        File tmpFile = null;
        ArrayList<File> intermediateFiles = new ArrayList<File>();

        try {

            if (req.getParameter("multiple") != null) {
                ArrayList<Object> files = new ArrayList<Object>();
                for (int x = 0; x < Integer.parseInt(req.getParameter("multiple")); x++) {
                    baosPDF = pageGenerator.generate(req, req.getServletContext(), x);
                    tmpFile = PathValidationUtils.createSecureTempFile(PathValidationUtils.validateGeneratedFileName("formpdf"), ".pdf");
                    try (FileOutputStream fos = new FileOutputStream(PathValidationUtils.resolveTrustedPath(tmpFile))) {
                        baosPDF.writeTo(fos);
                    }
                    files.add(tmpFile.getAbsolutePath());
                    intermediateFiles.add(tmpFile);
                }
                tmpFile = PathValidationUtils.createSecureTempFile(PathValidationUtils.validateGeneratedFileName("formpdf"), ".pdf");
                ConcatPDF.concatRequired(files, tmpFile.getAbsolutePath());
                for (File intermediateFile : intermediateFiles) {
                    if (!intermediateFile.delete()) {
                        intermediateFile.deleteOnExit();
                    }
                }
                intermediateFiles.clear();
            } else {
                baosPDF = pageGenerator.generate(req, req.getServletContext(), 0);
                tmpFile = PathValidationUtils.createSecureTempFile(PathValidationUtils.validateGeneratedFileName("formpdf"), ".pdf");
                try (FileOutputStream fos = new FileOutputStream(PathValidationUtils.resolveTrustedPath(tmpFile))) {
                    baosPDF.writeTo(fos);
                }
            }
            String filename = "filename_.pdf";

            // The PDF is patient data, so no browser or intermediary may store it. This is the
            // value ResponseDefaultsFilter gives an extensionless route; it is set here as well
            // because that default depends on the request path. The max-age=0 it replaces let a
            // browser write the PDF to its disk cache.
            res.setHeader("Cache-Control", "no-store, no-cache, must-revalidate");
            res.setDateHeader("Expires", 0);
            res.setContentType("application/pdf");

            res.setHeader("Content-disposition", "inline; filename=\"" + filename + "\"");
            res.setContentLength((int) tmpFile.length());

            ServletOutputStream sout = res.getOutputStream();
            fis = new FileInputStream(tmpFile);
            byte[] buffer = new byte[64000];
            int bytesRead = 0;

            while (true) {
                bytesRead = fis.read(buffer);
                if (bytesRead == -1) {
                    break;
                }

                sout.write(buffer, 0, bytesRead);
            }

        } catch (ServletException | IOException e) {
            throw e;
        } catch (InvalidGraphLayoutNameException _) {
            // A __cfgGraphicFile value that leaves no usable file name. Reported as the layout it
            // is, not as the PDF template the next clause names; the value is not logged or echoed.
            log.warn("Rejected an invalid eForm growth graph layout name");
            if (!res.isCommitted()) {
                try {
                    res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid growth graph layout.");
                } catch (IOException ioe) {
                    log.warn("Unable to send 400 for an invalid eForm growth graph layout: {}",
                            LogSafe.exceptionTrace(ioe));
                }
            }
        } catch (FileValidationException _) {
            // A missing or rejected __template value is a bad request, not a server fault; the value
            // itself is not logged or echoed. The sendError IOException is handled here so it never
            // escapes the handler (Sonar S1989), as in FrmPDFServlet.
            log.warn("Rejected an invalid eForm PDF template name");
            if (!res.isCommitted()) {
                try {
                    res.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid PDF template.");
                } catch (IOException ioe) {
                    log.warn("Unable to send 400 for an invalid eForm PDF template: {}", LogSafe.exceptionTrace(ioe));
                }
            }
        } catch (EFormPdfFileMissingException missing) {
            // The files are the clinic's own, uploaded with the form, so this is a set-up gap an
            // administrator can close: say which file, instead of the 500 this used to end in.
            // The response is still untouched: this controller writes nothing until every PDF of
            // the request has been generated, and the exception is raised before a document opens.
            log.warn("An eForm PDF was not produced: a file it needs is not in the eForm image directory");
            try {
                EFormNotice.forward(req, res, HttpServletResponse.SC_NOT_FOUND, EFormPdfRenderer.NOTICE_TITLE_KEY,
                        missing.getMessageKey(), missing.getFileName(), EFormPdfRenderer.UPLOAD_ADVICE_KEY);
            } catch (ServletException | IOException noticeFailure) {
                // Handled here so it never escapes the handler (Sonar S1989). The 404 was set before
                // the forward, so the browser still learns that no PDF was produced.
                log.warn("Unable to show the missing eForm PDF file notice: {}",
                        LogSafe.exceptionTrace(noticeFailure));
            }
        } catch (Exception e) {
            log.error("Error generating eForm PDF: {}", LogSafe.exceptionTrace(e));
            if (!res.isCommitted()) {
                res.sendError(HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                        "An internal error occurred. Please try again or contact your system administrator.");
            }
        } finally {
            if (baosPDF != null) {
                baosPDF.close();
            }
            if (fis != null) {
                fis.close();
            }
            for (File intermediateFile : intermediateFiles) {
                if (!intermediateFile.delete()) {
                    intermediateFile.deleteOnExit();
                }
            }
            if (tmpFile != null && !tmpFile.delete()) {
                tmpFile.deleteOnExit();
            }
        }
    }

    /**
     * Generates one PDF component stream for a request page index.
     */
    @FunctionalInterface
    interface PageGenerator {

        /**
         * Generates the PDF bytes for the specified page index.
         *
         * @param req HttpServletRequest containing e-form field values and template parameters
         * @param ctx ServletContext for resource resolution
         * @param multiple int zero-based page index
         * @return ByteArrayOutputStream containing the generated PDF bytes
         * @throws Exception if rendering fails
         */
        ByteArrayOutputStream generate(HttpServletRequest req, ServletContext ctx, int multiple) throws Exception;
    }
}
