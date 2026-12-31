/**
 * Copyright (c) 2001-2002. Department of Family Medicine, McMaster University. All Rights Reserved.
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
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
 *
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 * Derived from ManageDocument2Action.java.
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.Optional;

import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.DocumentPagePictureService;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends documents that wait in a queue to be filed: whole, or one page as a PDF or as a picture. The page that files them
 * shows the answers in a frame, so a refusal is a sentence for the user.
 *
 * @since 2026-12-31
 */
@Controller
public class IncomingDocumentPreviewController {

    private static final Logger LOGGER = LogManager.getLogger(IncomingDocumentPreviewController.class);
    private static final String NO_FILE = "This document is not available.";

    private final DocumentPagePictureService pictures;
    private final SecurityInfoManager rights;

    public IncomingDocumentPreviewController(DocumentPagePictureService pictures, SecurityInfoManager rights) {
        this.pictures = pictures;
        this.rights = rights;
    }

    /** The whole PDF. */
    @GetMapping("/documentManager/ManageDocumentDisplayIncoming")
    @RequiresPrivilege("_edoc")
    public void display(@RequestParam String queueId, @RequestParam String pdfDir, @RequestParam String pdfName,
            LoggedInInfo user, HttpServletResponse response) throws IOException {
        File pdf = find(queueId, pdfDir, pdfName, user);
        response.setHeader("Cache-Control", "no-store");
        if (!isPdf(pdf)) {
            refuseType(response);
        } else if (!pdf.isFile()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, NO_FILE);
        } else {
            send(pdf, "application/pdf", response);
        }
    }

    /** One page as a PDF of its own. */
    @GetMapping("/documentManager/ManageDocumentViewIncomingPagePdf")
    @RequiresPrivilege("_edoc")
    public void viewPageAsPdf(@RequestParam String queueId, @RequestParam String pdfDir, @RequestParam String pdfName,
            @RequestParam(defaultValue = "1") int curPage, LoggedInInfo user, Locale language,
            HttpServletResponse response) throws IOException {
        File pdf = find(queueId, pdfDir, pdfName, user);
        response.setHeader("Cache-Control", "no-store");
        if (!isPdf(pdf)) {
            refuseType(response);
            return;
        }
        if (!pdf.isFile()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, NO_FILE);
            return;
        }
        Optional<byte[]> page;
        try {
            page = BoundedPdfTask.runWithin(30, "incoming-document-page-extract", () -> extract(pdf, curPage));
        } catch (BoundedPdfTask.BusyException busy) {
            throw busy;
        } catch (IOException | RuntimeException failure) {
            LOGGER.error("Could not take page {} out of an incoming document: {}", curPage,
                    LogSafe.exceptionTrace(failure));
            explain(HttpServletResponse.SC_INTERNAL_SERVER_ERROR, pdf,
                    LocaleUtils.getMessage(language, "dms.incomingDocs.PDFCouldBeCorrupted"), language, response);
            return;
        }
        if (page.isEmpty()) {
            explain(HttpServletResponse.SC_NOT_FOUND, pdf, "Invalid page number", language, response);
            return;
        }
        String saved = pdf.getName() + UtilDateUtilities.getToday("yyyy-MM-dd.hh.mm.ss") + ".pdf";
        send(page.get(), "application/pdf", saved, response);
    }

    /** One page of a PDF as a picture. A document that is a picture itself, such as an X-ray, is sent as it is. */
    @GetMapping("/documentManager/ManageDocumentViewIncomingPageImage")
    @RequiresPrivilege("_edoc")
    public void viewPageAsImage(@RequestParam String queueId, @RequestParam String pdfDir, @RequestParam String pdfName,
            @RequestParam(defaultValue = "1") int curPage, LoggedInInfo user, HttpServletResponse response)
            throws IOException {
        File document = find(queueId, pdfDir, pdfName, user);
        response.setHeader("Cache-Control", "no-store");
        String picture = pictureType(document);
        if (picture == null && !isPdf(document)) {
            refuseType(response);
        } else if (!document.isFile()) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, NO_FILE);
        } else if (picture != null) {
            send(document, picture, response);
        } else {
            Optional<byte[]> page = pictures.ofIncomingDocument(document, curPage);
            if (page.isPresent()) {
                send(page.get(), "image/png", document.getName(), response);
            } else {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "This document page is not available.");
            }
        }
    }

    /** All places to read a PDF are taken. The script in the answer loads the frame again after a while. */
    // FindSecBugs XSS_SERVLET: the text and the address of the script are encoded
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the text and the address of the script are encoded")
    @ExceptionHandler
    public void askLater(BoundedPdfTask.BusyException busy, HttpServletRequest request, HttpServletResponse response,
            Locale language) throws IOException {
        LOGGER.debug("No place to read an incoming document: {}", busy.getClass().getSimpleName());
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().print("<!DOCTYPE html><html><body><p id=\"incomingDocumentCapacityWait\" role=\"status\">"
                + SafeEncode.forHtmlContent(LocaleUtils.getMessage(language, "faxAnnotateViewer.status.documentServerBusy"))
                + "</p><script src=\""
                + SafeEncode.forHtmlAttribute(request.getContextPath() + "/js/incomingDocumentCapacityWait.js")
                + "\"></script></body></html>");
    }

    /**
     * The file of a document, which may be gone: somebody else has filed it meanwhile.
     *
     * @throws SecurityException if the user may not use the queue, or if the names lead out of it
     */
    // FindSecBugs PATH_TRAVERSAL_IN: queue, folder and name are single path components, and the path is checked again
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private File find(String queueId, String pdfDir, String pdfName, LoggedInInfo user) {
        IncomingDocumentCapacityResponse.requireQueueAccess(rights, user, queueId);
        // Without a folder the document lies in the queue itself.
        if (!pdfDir.isEmpty() && !IncomingDocUtil.isFolder(pdfDir)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        String name = PathValidationUtils.validatePathComponent(pdfName, "pdfName");
        File queues = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"), "INCOMINGDOCUMENT_DIR");
        return PathValidationUtils.validateExistingPath(
                new File(IncomingDocUtil.getIncomingDocumentFilePath(queueId, pdfDir), name), queues);
    }

    private static Optional<byte[]> extract(File pdf, int number) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf, IOUtils.createTempFileOnlyStreamCache());
                PDDocument single = new PDDocument(IOUtils.createTempFileOnlyStreamCache());
                ByteArrayOutputStream content = new ByteArrayOutputStream()) {
            if (number < 1 || number > document.getNumberOfPages()) {
                return Optional.empty();
            }
            PDPage page = document.getPage(number - 1);
            // The page may have fonts and pictures from the page tree, which stays behind.
            single.importPage(page).setResources(page.getResources());
            single.save(content);
            return Optional.of(content.toByteArray());
        }
    }

    private static boolean isPdf(File document) {
        return "pdf".equals(extension(document));
    }

    /** @return null for a file that is no picture */
    private static String pictureType(File document) {
        return switch (extension(document)) {
            case "png" -> "image/png";
            case "gif" -> "image/gif";
            case "jpg", "jpeg" -> "image/jpeg";
            default -> null;
        };
    }

    // FindSecBugs IMPROPER_UNICODE: Locale.ROOT; compared with a closed ASCII list, and any other extension is refused
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "Locale.ROOT; compared with a closed ASCII list, and any other extension is refused")
    private static String extension(File document) {
        return FilenameUtils.getExtension(document.getName()).toLowerCase(Locale.ROOT);
    }

    private static void refuseType(HttpServletResponse response) throws IOException {
        response.sendError(HttpServletResponse.SC_UNSUPPORTED_MEDIA_TYPE,
                "This document cannot be previewed (only PDF and image files are supported).");
    }

    // FindSecBugs XSS_SERVLET: the name of the file and the reason are encoded
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "the name of the file and the reason are encoded")
    private static void explain(int status, File document, String reason, Locale language, HttpServletResponse response)
            throws IOException {
        response.setStatus(status);
        response.setContentType("text/html;charset=UTF-8");
        response.getWriter().print(
                SafeEncode.forHtmlContent(LocaleUtils.getMessage(language, "dms.incomingDocs.errorInOpening"))
                        + SafeEncode.forHtmlContent(document.getName()) + "<br>" + SafeEncode.forHtmlContent(reason));
    }

    private static void send(File document, String type, HttpServletResponse response) throws IOException {
        setHeaders(type, document.getName(), document.length(), response);
        Files.copy(document.toPath(), response.getOutputStream());
    }

    private static void send(byte[] page, String type, String name, HttpServletResponse response) throws IOException {
        setHeaders(type, name, page.length, response);
        response.getOutputStream().write(page); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- a PDF or a PNG picture that the server has made
    }

    private static void setHeaders(String type, String name, long length, HttpServletResponse response) {
        response.setContentType(type);
        response.setContentLengthLong(length);
        response.setHeader("Content-Disposition", ContentDispositionHeader.inline(name, "document"));
    }
}
