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

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.AnnotatedDocumentService;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.LogSafe;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import java.io.IOException;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Read-scope gate for the document annotation viewer.
 *
 * <p>Loads the document's metadata, refuses anything the viewer cannot handle, and
 * forwards to {@code annotateDocument.jsp}. The viewer itself never receives PDF bytes;
 * it requests server-rendered page images from {@link DocumentDisplayController}, so this
 * action only needs to hand it a document number, a page count and a title.
 *
 * <p>The gate requires {@code _edoc} write even though it renders a page, because
 * reaching the viewer is the first step of authoring a new clinical document. A provider
 * who may only read documents has no reason to open it.
 *
 * <p>Permits GET: it is a view, and mutation happens in
 * {@link SaveAnnotatedDocumentController}. Registered accordingly in the mutator contract
 * test's non-mutator list.
 *
 * @since 2026-09
 */
@Controller
public class AnnotateDocumentController {

    private static final Logger logger = MiscUtils.getLogger();

    private final transient SecurityInfoManager securityInfoManager;
    private final transient CtlDocumentDao ctlDocumentDao;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient DocumentDao documentDao;
    private final transient QueueDocumentLinkDao queueDocumentLinkDao;
    private final transient ProgramManager2 programManager2;

    public AnnotateDocumentController(SecurityInfoManager securityInfoManager, CtlDocumentDao ctlDocumentDao,
            PatientLabRoutingDao patientLabRoutingDao, DocumentDao documentDao,
            QueueDocumentLinkDao queueDocumentLinkDao, ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.ctlDocumentDao = ctlDocumentDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.documentDao = documentDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
    }

    @GetOrPostMapping("/documentManager/AnnotateDocument")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    // IMPROPER_UNICODE: case-insensitive comparison of the stored content type against "application/pdf", an ASCII protocol/domain
    // constant. String.equalsIgnoreCase is locale-independent, and the detector fires on the
    // call shape regardless of Locale, so it cannot be cleared in code.
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an ASCII protocol/domain constant; equalsIgnoreCase is locale-independent")
    public String execute(HttpServletRequest request, HttpServletResponse response, Model model) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        String raw = StringUtils.trimToNull(request.getParameter("docId"));
        if (raw == null) {
            return unavailable(model, "A document must be selected before it can be annotated.");
        }
        int docId;
        try {
            docId = Integer.parseInt(raw);
        } catch (NumberFormatException e) {
            return unavailable(model, "That document could not be opened for annotation.");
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
            return unavailable(model, "The document could not be found.");
        }

        // module_id is only a demographic number when module is "demographic"; on a
        // provider-scoped document it is a provider number, and treating it as a patient would
        // check and audit-log against an unrelated chart.
        int demographicNo = DocumentPatientLink.demographicNoOf(doc);
        if (demographicNo > 0
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Unauthorized access to patient record");
        }

        if (StringUtils.isBlank(doc.getFileName())) {
            return unavailable(model, "The document could not be found.");
        }

        if (!"application/pdf".equalsIgnoreCase(StringUtils.trimToEmpty(doc.getContentType()))) {
            return unavailable(model, "Only PDF documents can be annotated.");
        }

        // The stored count is metadata: legacy rows carry zero and a row can drift from the file
        // it names. Defaulting a zero to 1 rendered a single page of a multi-page document and,
        // worse, let a document past the page ceiling that the save path then had to refuse. The
        // count is read from the file instead, under a deadline because it is untrusted input.
        String sourceDigest;
        int pageCount;
        try {
            sourceDigest = AnnotatedDocumentService.sourceDigest(doc);
            pageCount = AnnotatedDocumentService.pageCountOf(doc);
        } catch (BoundedPdfTask.BusyException e) {
            request.setAttribute("documentCapacityBusy", true);
            response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
            response.setHeader("Retry-After", String.valueOf(BoundedPdfTask.RETRY_AFTER_SECONDS));
            response.setHeader("Cache-Control", "no-store");
            return unavailable(model, e.getMessage());
        } catch (IOException | RuntimeException e) {
            logger.warn("Could not read the page count for document {}", LogSafe.sanitizeObject(docId));
            return unavailable(model, "This document could not be opened for annotation. "
                    + "It can still be faxed as it is.");
        }
        if (pageCount < 1) {
            return unavailable(model, "This document has no pages to annotate. "
                    + "It can still be faxed as it is.");
        }
        if (pageCount > AnnotatedDocumentService.MAX_ANNOTATABLE_PAGES) {
            return unavailable(model, "Documents longer than "
                    + AnnotatedDocumentService.MAX_ANNOTATABLE_PAGES
                    + " pages cannot be annotated. It can still be faxed as it is.");
        }

        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.READ, LogConst.CON_DOCUMENT,
                String.valueOf(docId), request.getRemoteAddr(),
                demographicNo > 0 ? String.valueOf(demographicNo) : null);

        response.setHeader("Content-Security-Policy",
                "default-src 'self'; img-src 'self' data: blob:; script-src 'self'; style-src 'self'; "
                        + "object-src 'none'; base-uri 'none'; form-action 'self'; frame-ancestors 'self'");
        model.addAttribute("docId", docId);
        model.addAttribute("pageCount", pageCount);
        model.addAttribute("sourceDigest", sourceDigest);
        model.addAttribute("documentTitle", StringUtils.defaultIfBlank(doc.getDescription(), "Document"));
        model.addAttribute("demographicNo", demographicNo);
        return "documentManager/annotateDocument";
    }

    private String unavailable(Model model, String reason) {
        model.addAttribute("message", reason);
        return "documentManager/faxNotAvailable";
    }
}
