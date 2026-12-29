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
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.commn.dao.CtlDocumentDao;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.annotation.DocumentPatientLink;
import io.github.carlos_emr.carlos.managers.FaxManager;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * GET-only gate that sends an inbox document into the shared fax pipeline.
 *
 * <p>Validates that:
 * <ul>
 *   <li>The caller has {@code _edoc r} and {@code _fax r} privileges, and access to the
 *       linked patient record when the document is patient-linked.</li>
 *   <li>At least one active fax account is configured.</li>
 *   <li>The document exists on disk as a regular file inside the document store.</li>
 *   <li>The document is a PDF; only PDFs can be sent directly.</li>
 * </ul>
 *
 * <p>On success it renders a CSRF-protected POST handoff to {@code /fax/faxAction?method=prepareFax} rather than
 * forwarding to the cover page itself. That matters for security, not tidiness:
 * {@code prepareFax} stages its own copy of the file under the application temp root and
 * records a session claim which {@code queue()} consumes, so the path that is eventually
 * faxed is one the server chose. Forwarding to the cover page with a document-store path in
 * a form field would let a client substitute a path of its own.
 *
 * <p>Every refusal resolves to the {@code noFax} result with a user-visible reason in the
 * {@code message} request attribute.
 *
 * @since 2026-06
 */
@PageController
public class FaxDocumentController extends PageSupport {

    private static final Logger logger = MiscUtils.getLogger();

    /** Request attribute the {@code noFax} view renders. */
    private static final String MESSAGE_ATTRIBUTE = "message";

    /** Result name for every user-visible refusal on this gate. */
    private static final String NO_FAX = "noFax";

    private static final String INVALID_PATH_MESSAGE = "Invalid document path.";

    private final transient SecurityInfoManager securityInfoManager;
    private final transient FaxManager faxManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public FaxDocumentController() {
        this(SpringUtils.getBean(SecurityInfoManager.class), SpringUtils.getBean(FaxManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     * @param faxManager FaxManager the injected collaborator
     */
    public FaxDocumentController(SecurityInfoManager securityInfoManager, FaxManager faxManager) {
        this.securityInfoManager = securityInfoManager;
        this.faxManager = faxManager;
    }

    @RequestMapping(path = "/documentManager/FaxDocument", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "noFax", view = "/WEB-INF/jsp/documentManager/faxNotAvailable.jsp")
    @Outcome(name = "prepareFax", view = "/WEB-INF/jsp/eform/EFormFaxPreparation.jsp")
    public String execute() {
        HttpServletRequest request = CurrentRequest.getRequest();
        HttpServletResponse response = CurrentRequest.getResponse();

        if (!"GET".equals(request.getMethod())) {
            // RFC 9110 requires Allow on a 405; without it a client cannot tell what to retry with.
            response.setHeader("Allow", "GET");
            response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_edoc", "r", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        if (!securityInfoManager.hasPrivilege(loggedInInfo, "_fax", "r", null)) {
            throw new SecurityException("missing required sec object (_fax)");
        }

        Integer docId = parseDocId(request.getParameter("docId"));
        if (docId == null) {
            return refuse(request, "A valid document ID is required.");
        }

        // Checked before the document is loaded: with no account configured there is nothing
        // this screen could do with it.
        if (faxManager.getFaxGatewayAccounts(loggedInInfo).isEmpty()) {
            return refuse(request,
                    "No active fax accounts are configured. Contact your system administrator.");
        }

        response.setHeader("Cache-Control", "no-store");
        try {
            DocumentPatientLink.requireAccess(loggedInInfo, docId, securityInfoManager,
                    SpringUtils.getBean(CtlDocumentDao.class));
        } catch (SecurityException e) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            throw e;
        }
        EDoc doc = EDocUtil.getDoc(String.valueOf(docId));
        // EDocUtil.getDoc allocates an empty EDoc even for an unknown ID. Check the linked
        // patient's access before the filename, then use the filename to distinguish an
        // unresolved document without disclosing its file state to an unauthorized caller.
        if (doc == null) {
            return refuse(request, "Document not found.");
        }

        int demographicNo = resolveDemographicNo(doc, docId);
        if (demographicNo > 0
                && !securityInfoManager.isAllowedAccessToPatientRecord(loggedInInfo, demographicNo)) {
            throw new SecurityException("Unauthorized access to patient record");
        }

        if (StringUtils.isBlank(doc.getFileName())) {
            return refuse(request, "Document not found.");
        }

        String problem = faxabilityProblem(doc, docId);
        if (problem != null) {
            return refuse(request, problem);
        }

        return prepareFaxHandoff(request, response, docId, demographicNo);
    }

    private static Integer parseDocId(String raw) {
        String trimmed = StringUtils.trimToNull(raw);
        if (trimmed == null) {
            return null;
        }
        try {
            return Integer.valueOf(trimmed);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * @return a user-visible reason this document cannot be faxed, or {@code null} when it can.
     *         Reasons are deliberately generic: the caller is authorised for {@code _edoc}, but a
     *         stored path is still infrastructure detail that does not belong in the browser.
     */
    // Sonar S2629: error level is always enabled here, and LogSafe.sanitize is a cheap CRLF/length
    // guard. Gating it behind isErrorEnabled() adds a branch that is never false and makes a
    // security control conditional.
    @SuppressWarnings("java:S2629") // error level is always enabled; LogSafe.sanitize is required, not optional
    // IMPROPER_UNICODE: case-insensitive comparison of the stored content type against the ASCII
    // constant "application/pdf". String.equalsIgnoreCase is locale-independent, and the detector
    // fires on the call shape regardless of Locale, so it cannot be cleared in code.
    // PATH_TRAVERSAL_IN: the stored filename becomes a path only after
    // PathValidationUtils.validateExistingPath confines it to DOCUMENT_DIR; a traversal attempt is
    // rejected there and this method returns before any read.
    @SuppressFBWarnings(
            value = {"IMPROPER_UNICODE", "PATH_TRAVERSAL_IN"},
            justification = "case-insensitive comparison of an ASCII protocol constant is locale-independent; "
                    + "the path is confined to the document directory by PathValidationUtils before it is read")
    private static String faxabilityProblem(EDoc doc, int docId) {
        // Exact match, not contains("pdf"): "application/pdfx" is a different format, and the
        // staging path this gate redirects into requires application/pdf exactly — so a
        // substring test only moved the refusal to a later, less explicable error.
        String contentType = StringUtils.trimToEmpty(doc.getContentType());
        if (!"application/pdf".equalsIgnoreCase(contentType)) {
            // A document row with no stored content type is common enough for legacy imports;
            // without the default the sentence read "This document is a  file."
            return "Only PDF documents can be faxed directly. This document is a "
                    + StringUtils.defaultIfBlank(contentType, "unknown")
                    + " file. Please convert it to PDF before faxing.";
        }

        String filePath = doc.getFilePath();
        if (StringUtils.isBlank(filePath)) {
            return "Document file path is not available.";
        }

        java.io.File documentDir = new java.io.File(
                CarlosProperties.getInstance().getProperty("DOCUMENT_DIR", "/var/lib/OscarDocument/"));
        Path docPath;
        try {
            docPath = Paths.get(filePath);
            PathValidationUtils.validateExistingPath(docPath.toFile(), documentDir);
        } catch (java.nio.file.InvalidPathException | SecurityException e) {
            logger.error("Document path rejected for docId={}", docId);
            return INVALID_PATH_MESSAGE;
        }

        if (!Files.exists(docPath) || !Files.isRegularFile(docPath)) {
            logger.error("Document file not found on disk for docId={}", docId);
            return "Document file is not available on the server.";
        }

        return null;
    }

    /** @return the linked demographic number, or 0 when the document is not patient-linked. */
    private static int resolveDemographicNo(EDoc doc, int docId) {
        int demographicNo = DocumentPatientLink.demographicNoOf(doc);
        if (demographicNo == 0) {
            logger.debug("Document {} is not linked to a patient; faxing it as unfiled", docId);
        }
        return demographicNo;
    }

    /**
     * Hands off to the shared fax pipeline rather than forwarding to the cover page with this
     * document's stored path. {@code prepareFax} stages its own copy under the application temp
     * root and records a session claim that {@code queue()} must consume, so a client can never
     * name a document-store path of its own choosing on the cover-page form. Mirrors
     * {@code AddEFormController.redirectToPreparedFax}.
     */
    // UNVALIDATED_REDIRECT: the target is this application's own context path plus a literal
    // route; the only interpolated values are two ints already parsed from the request and
    // URL-encoded here, so no caller-supplied string reaches the Location header.
    @SuppressFBWarnings(value = "UNVALIDATED_REDIRECT", justification = "same-application relative redirect; only URL-encoded numeric parameters are interpolated")
    private String prepareFaxHandoff(HttpServletRequest request, HttpServletResponse response,
                                         int docId, int demographicNo) {
        String target = request.getContextPath()
                + "/fax/faxAction?method=prepareFax"
                + "&transactionType="
                + URLEncoder.encode(FaxManager.TransactionType.DOCUMENT.name(), StandardCharsets.UTF_8)
                + "&transactionId="
                + URLEncoder.encode(String.valueOf(docId), StandardCharsets.UTF_8)
                + "&demographicNo="
                + URLEncoder.encode(String.valueOf(demographicNo), StandardCharsets.UTF_8);
        request.setAttribute("preparedFaxTarget", target);
        response.setHeader("Cache-Control", "no-store");
        return "prepareFax";
    }

    private String refuse(HttpServletRequest request, String reason) {
        request.setAttribute(MESSAGE_ATTRIBUTE, reason);
        return NO_FAX;
    }
}
