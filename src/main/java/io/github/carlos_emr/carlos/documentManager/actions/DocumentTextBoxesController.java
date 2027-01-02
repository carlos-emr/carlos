/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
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
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.AnnotatedDocumentService;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentWordBoxes;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

import java.io.File;
import java.io.IOException;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Serves the word bounding boxes of one document page so the annotation viewer can snap a
 * highlight to text instead of to a hand-drawn rectangle.
 *
 * <p><strong>The text layer is optional.</strong> Inbound faxes reaching CARLOS usually
 * carry one applied upstream, so positioned glyphs are found even on scanned pages, but a
 * page may have none — never OCR'd, photographed, or image-only. That yields an empty list
 * and {@code hasTextLayer: false}, which is a normal answer rather than an error: the
 * viewer simply keeps the rectangle the provider drew. Highlighting, and every other tool,
 * works the same either way.
 *
 * <p>Boxes are returned in the same normalised, top-left, rotation-applied space the
 * annotation model uses, so the viewer can compare them against pointer coordinates
 * without knowing the render DPI. See {@code DocumentAnnotationDto} for that contract.
 *
 * <p>Read-scope gate: permits GET, refuses only unsupported verbs. Extraction is delegated
 * to {@link DocumentWordBoxes} and capped at {@value #MAX_WORDS_PER_PAGE} boxes, because
 * the source document is untrusted input.
 *
 * @since 2026-09
 */
@Controller
public class DocumentTextBoxesController {

    private static final Logger logger = MiscUtils.getLogger();

    /** Beyond this a highlight snap is not useful and the payload becomes the bottleneck. */
    private static final int MAX_WORDS_PER_PAGE = 5_000;

    /**
     * Hard deadline on text extraction. The source is an inbound fax, so it is untrusted: a
     * document crafted to make PDFBox work pathologically would otherwise hold a request thread
     * for as long as it liked, and this endpoint is called once per page.
     */
    private static final int EXTRACT_TIMEOUT_SECONDS = 15;

    private final transient SecurityInfoManager securityInfoManager;
    private final transient CtlDocumentDao ctlDocumentDao;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient DocumentDao documentDao;
    private final transient QueueDocumentLinkDao queueDocumentLinkDao;
    private final transient ProgramManager2 programManager2;
    private final transient ObjectMapper objectMapper = new ObjectMapper();

    public DocumentTextBoxesController(SecurityInfoManager securityInfoManager, CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao, DocumentDao documentDao,
            QueueDocumentLinkDao queueDocumentLinkDao, ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.documentDao = documentDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
    }

    // XSS_SERVLET: the body is an application/json document serialised by Jackson, never HTML,
    // and every value is a number or an application-authored message.
    // IMPROPER_UNICODE: case-insensitive comparison of the HTTP verb, an ASCII protocol constant.
    // String.equalsIgnoreCase is locale-independent, and the detector fires on the call shape
    // regardless of Locale, so it cannot be cleared in code.
    // PATH_TRAVERSAL_IN: the stored filename becomes a File only through
    // PathValidationUtils.validateExistingPath, which confines it to DOCUMENT_DIR.
    @GetMapping("/documentManager/DocumentTextBoxes")
    @RequiresPrivilege("_edoc")
    @SuppressFBWarnings(
            value = {"XSS_SERVLET", "IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"},
            justification = "application/json body serialised by Jackson with no caller-supplied content; "
                    + "case-insensitive comparison of an ASCII protocol constant is locale-independent; "
                    + "the path is confined to the document directory by PathValidationUtils before any read")
    public void execute(HttpServletRequest request, HttpServletResponse response) throws Exception {
        // Read-scope, so GET and HEAD only. This endpoint carries no CSRF token because it
        // mutates nothing; accepting POST would widen a token-free surface for no gain.
        String method = request.getMethod();

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        int docId;
        int page;
        try {
            docId = Integer.parseInt(StringUtils.defaultString(
                    StringUtils.trimToNull(request.getParameter("docId"))));
            page = Integer.parseInt(StringUtils.defaultString(
                    StringUtils.trimToNull(request.getParameter("page"))));
        } catch (NumberFormatException e) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return;
        }

        response.setHeader("Cache-Control", "no-store");
        try {
            DocumentPatientLink.requireAccess(loggedInInfo, docId, securityInfoManager, ctlDocumentDao,
                    patientLabRoutingDao, documentDao, queueDocumentLinkDao, programManager2);
        } catch (SecurityException denied) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            throw denied;
        }
        EDoc doc = EDocUtil.getDoc(String.valueOf(docId));
        if (doc == null) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        int linkedDemographicNo = DocumentPatientLink.demographicNoOf(doc);
        if (linkedDemographicNo > 0
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, linkedDemographicNo)) {
            throw new SecurityException("Unauthorized access to patient record");
        }

        if (StringUtils.isBlank(doc.getFileName())) {
            response.setStatus(HttpServletResponse.SC_NOT_FOUND);
            return;
        }

        // HEAD has the same access and document checks as GET, but no response body and no
        // PDF extraction. Sending JSON bytes on HEAD violates HTTP semantics and wastes a
        // bounded worker for every metadata probe.
        if ("HEAD".equalsIgnoreCase(method)) {
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("application/json");
            response.setCharacterEncoding(StandardCharsets.UTF_8.name());
            return;
        }

        ArrayNode words = objectMapper.createArrayNode();
        // Tracked separately from the box count. A page can carry a text layer and still yield
        // no usable boxes, and an extraction that fails or times out yields none either — none
        // of which is the same statement as "this page was never OCR'd". Conflating them told
        // the viewer something that was not true.
        boolean extractionSucceeded = false;
        boolean busy = false;
        try {
            File documentDir = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
            File pdf = PathValidationUtils.validateExistingPath(
                    new File(documentDir, doc.getFileName()), documentDir);
            // The save path enforces this ceiling in assertAnnotatable, but this endpoint is
            // reachable on its own and the viewer calls it once per visible page. Without the
            // same bound here, an oversized document turns every scroll into a full parse that
            // can only end at the deadline, and the deadline leaves the worker running.
            if (pdf.length() > AnnotatedDocumentService.MAX_ANNOTATABLE_BYTES) {
                logger.warn("Word boxes refused for document {}: file exceeds the annotation size limit", LogSafe.sanitizeObject(docId));
                throw new IOException("Document is too large to extract word boxes from.");
            }
            List<double[]> extracted = BoundedPdfTask.runWithin(
                    EXTRACT_TIMEOUT_SECONDS, "document-word-boxes",
                    () -> DocumentWordBoxes.extract(pdf, page, MAX_WORDS_PER_PAGE));
            extractionSucceeded = true;
            for (double[] box : extracted) {
                ObjectNode node = words.addObject();
                node.put("x", box[0]);
                node.put("y", box[1]);
                node.put("w", box[2]);
                node.put("h", box[3]);
            }
        } catch (SecurityException e) {
            throw e;
        } catch (BoundedPdfTask.BusyException e) {
            busy = true;
        } catch (IOException | RuntimeException e) {
            // A page whose text cannot be read is not a viewer failure: it simply has no snap
            // targets, exactly like a page that was never OCR'd. Log and answer with an empty
            // list so the client falls back to free-hand rectangles.
            logger.warn("Word boxes unavailable for document {} page {}", LogSafe.sanitizeObject(docId), LogSafe.sanitizeObject(page));
        }

        ObjectNode payload = objectMapper.createObjectNode();
        payload.put("page", page);
        // True only when extraction actually ran to completion AND found positioned text.
        // Either way highlighting still works; only snapping to text is unavailable.
        payload.put("hasTextLayer", extractionSucceeded && !words.isEmpty());
        // Distinguishes "the page has no text" from "we could not read it", which the first
        // field alone cannot express and which a caller deciding whether to retry needs.
        payload.put("textLayerRead", extractionSucceeded);
        payload.set("words", words);

        if (busy) {
            payload.put("retryable", true);
            response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
            response.setHeader("Cache-Control", "no-store");
        }
        response.setStatus(busy ? HttpServletResponse.SC_SERVICE_UNAVAILABLE : HttpServletResponse.SC_OK);
        response.setContentType("application/json");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        try (PrintWriter writer = response.getWriter()) {
            writer.write(objectMapper.writeValueAsString(payload));
        }
    }

}
