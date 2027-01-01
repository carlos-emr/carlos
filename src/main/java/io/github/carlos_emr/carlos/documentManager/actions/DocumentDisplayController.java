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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.CtlDocument;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentPageCache;
import io.github.carlos_emr.carlos.documentManager.DocumentPagePictureService;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentResponse;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sends stored documents, whole or as a picture of one page. Each view is entered in the log, under the patient whose
 * document it is.
 *
 * @see StoredDocumentResponse
 * @since 2026-12-31
 */
@Controller
public class DocumentDisplayController {

    private final DocumentDao documents;
    private final CtlDocumentDao owners;
    private final DocumentPagePictureService pictures;
    private final SecurityInfoManager rights;

    public DocumentDisplayController(@Qualifier("documentDao") DocumentDao documents, CtlDocumentDao owners,
            DocumentPagePictureService pictures, SecurityInfoManager rights) {
        this.documents = documents;
        this.owners = owners;
        this.pictures = pictures;
        this.rights = rights;
    }

    /**
     * The document, at the address that {@code ConsultationWebService} gives to other programs. They may have kept it.
     *
     * @param method always {@code display}
     */
    @GetMapping("/documentManager/ManageDocument")
    @RequiresPrivilege("_edoc")
    public String displayForOtherPrograms(@RequestParam(required = false) String method) {
        if (!"display".equals(method)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return "forward:/documentManager/ManageDocumentDisplay";
    }

    /** The whole document as it is stored. */
    @GetMapping("/documentManager/ManageDocumentDisplay")
    @RequiresPrivilege("_edoc")
    public void display(@RequestParam("doc_no") int documentNo, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        send(find(documentNo, user, request, response), request, response);
    }

    /** A page of a PDF as a picture. A document of another kind has no pages and is sent as it is. */
    @GetMapping("/documentManager/ManageDocumentViewPage")
    @RequiresPrivilege("_edoc")
    public void viewPage(@RequestParam("doc_no") int documentNo, @RequestParam(defaultValue = "1") int curPage,
            LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) throws IOException {
        Document document = find(documentNo, user, request, response);
        if (!isPdf(document)) {
            send(document, request, response);
            return;
        }
        String filename = requireStoredFilename(document);
        byte[] picture = draw(document, curPage, DocumentPageCache.DEFAULT_RENDER_DPI);
        response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(
                filename + "_" + curPage + ".png", "document.png"));
        send(picture, response);
    }

    /**
     * A page of a PDF as a picture, in the size that the page asks for.
     *
     * @param dpi one of {@link DocumentPageCache#ALLOWED_RENDER_DPI}; with any other text the page gets the usual size
     */
    @GetMapping("/documentManager/ManageDocumentShowPage")
    @RequiresPrivilege("_edoc")
    public void showPage(@RequestParam("doc_no") int documentNo, @RequestParam int page,
            @RequestParam(required = false) String dpi, LoggedInInfo user, HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        Document document = find(documentNo, user, request, response);
        requireStoredFilename(document);
        send(draw(document, page, resolution(dpi)), response);
    }

    /** All places to draw a page are taken. The browser asks again by itself. */
    @ExceptionHandler
    public void askLater(BoundedPdfTask.BusyException busy, HttpServletResponse response) throws IOException {
        response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
        response.setHeader("Cache-Control", "no-store");
        response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, busy.getMessage());
    }

    private static int resolution(String dpi) {
        return DocumentPageCache.ALLOWED_RENDER_DPI.stream().filter(allowed -> allowed.toString().equals(dpi))
                .findFirst().orElse(DocumentPageCache.DEFAULT_RENDER_DPI);
    }

    private static boolean isPdf(Document document) {
        String filename = document.getDocfilename();
        return "application/pdf".equals(document.getContenttype())
                || (filename != null && filename.endsWith(".pdf"));
    }

    private static String requireStoredFilename(Document document) {
        String filename = document.getDocfilename();
        if (StringUtils.isBlank(filename)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return filename;
    }

    /** The document, if there is one and the user may read it. The view is in the log then. */
    private Document find(int documentNo, LoggedInInfo user, HttpServletRequest request, HttpServletResponse response) {
        response.setHeader("Cache-Control", "no-store");
        IncomingDocumentCapacityResponse.requireStoredDocumentReadAccess(rights, user, documentNo);
        String number = String.valueOf(documentNo);
        CtlDocument owner = owners.getCtrlDocument(documentNo);
        if (owner != null && owner.isDemographicDocument()) {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT, number,
                    request.getRemoteAddr(), String.valueOf(owner.getId().getModuleId()));
        } else {
            LogAction.addLog(user.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT, number,
                    request.getRemoteAddr());
        }
        Document document = documents.getDocument(number);
        if (document == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return document;
    }

    private byte[] draw(Document document, int page, int dpi) throws IOException {
        return pictures.ofStoredDocument(document, page, dpi)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // FindSecBugs PATH_TRAVERSAL_IN: the stored name is checked against the document directory before the file is read
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    private static void send(Document document, HttpServletRequest request, HttpServletResponse response)
            throws IOException {
        if (StringUtils.isBlank(document.getDocfilename())) {
            if (StoredDocumentResponse.hasTextOfItsOwn(document)) {
                StoredDocumentResponse.write(document, null, request, response);
                return;
            }
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        File directory = PathValidationUtils.resolveConfiguredDirectory(
                CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
        Path file = PathValidationUtils.validateExistingPath(new File(directory, document.getDocfilename()), directory)
                .toPath();
        byte[] content = null;
        if (Files.isRegularFile(file)) {
            content = Files.readAllBytes(file);
        } else if (!StoredDocumentResponse.hasTextOfItsOwn(document)) {
            throw new IllegalStateException("Local document file is missing");
        }
        StoredDocumentResponse.write(document, content, request, response);
    }

    private static void send(byte[] picture, HttpServletResponse response) throws IOException {
        response.setContentType("image/png");
        response.setContentLength(picture.length);
        response.getOutputStream().write(picture); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- a PNG picture drawn by the server
    }
}
