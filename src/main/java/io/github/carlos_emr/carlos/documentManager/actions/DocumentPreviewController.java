/**
 * SPDX-License-Identifier: GPL-3.0-or-later
 * Copyright (c) 2023. Magenta Health. All Rights Reserved.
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
 * This software was written for
 * Magenta Health
 * Toronto, Ontario, Canada
 */
package io.github.carlos_emr.carlos.documentManager.actions;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.app.mvc.GetOrPostMapping;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresSignIn;
import io.github.carlos_emr.carlos.eform.EFormUtil;
import io.github.carlos_emr.carlos.encounter.data.EctFormData;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApprovalService;
import io.github.carlos_emr.carlos.eform.util.EFormRenderMessage;
import io.github.carlos_emr.carlos.eform.util.EFormRenderCompletenessReport;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.dao.EFormDataDao;
import io.github.carlos_emr.carlos.commn.dao.PatientLabRoutingDao;
import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.commn.model.PatientLabRouting;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.documentManager.DocumentAttachmentManager;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.PdfPreviewCapabilityService;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.form.engine.history.HistoryUnavailable;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMUtil;
import io.github.carlos_emr.carlos.hospitalReportManager.dao.HRMDocumentToDemographicDao;
import io.github.carlos_emr.carlos.hospitalReportManager.model.HRMDocumentToDemographic;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.managers.FormsManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.EformContentUnavailableException;
import io.github.carlos_emr.carlos.utility.EformTextOverflowException;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import io.github.carlos_emr.carlos.util.StringUtils;

import jakarta.servlet.ServletOutputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action for previewing and rendering medical documents as PDFs in the OpenO EMR system.
 *
 * This action handles the preview and rendering of various healthcare document types including
 * electronic documents (EDocs), electronic forms (EForms), hospital report manager documents (HRM),
 * laboratory results, encounter forms, and consultation documents. It provides secure PDF generation
 * and delivery for clinical documentation while enforcing path traversal protection to maintain
 * PHI (Patient Health Information) security.
 *
 * The action supports method-based routing via the "method" request parameter to handle different
 * document rendering operations and document retrieval workflows.
 *
 * @since 2026-01-24
 * @see DocumentAttachmentManager
 * @see DocumentType
 */
@PageController
public class DocumentPreviewController extends PageSupport {
    private static final String FETCH_CONSULT_DOCUMENTS = "fetchConsultDocuments";
    private static final String DEMOGRAPHIC_NO_PARAMETER = "demographicNo";
    private static final String EFORM_SECURITY_OBJECT = "_eform";
    private static final String TICKLER_SECURITY_OBJECT = "_tickler";

    private enum PreviewError {
        INVALID_REQUEST("invalid_request", "Invalid preview request."),
        EDOC_RENDER_FAILED("edoc_render_failed", "Failed to render document PDF."),
        // The eForm render messages come from the resource bundle, in the page's language (#6162).
        EFORM_TEXT_OVERFLOW("eform_text_overflow", EFormRenderMessage.TEXT_OVERFLOW),
        EFORM_RENDER_FAILED("eform_render_failed", EFormRenderMessage.PREVIEW_RENDER_FAILED),
        EFORM_RENDER_BUSY("eform_render_busy", EFormRenderMessage.PREVIEW_RENDER_BUSY),
        EFORM_APPROVAL_INVALID("eform_approval_invalid", EFormRenderMessage.PREVIEW_APPROVAL_INVALID),
        EFORM_MISSING_CONTENT("eform_missing_content", EFormRenderMessage.PREVIEW_MISSING_CONTENT),
        HRM_RENDER_FAILED("hrm_render_failed", "Failed to render HRM PDF."),
        LAB_RENDER_FAILED("lab_render_failed", "Failed to render lab PDF."),
        LAB_SOURCE_UNSUPPORTED("lab_source_unsupported",
                "PDF preview is unavailable for this laboratory source. Open the original lab report."),
        FORM_RENDER_FAILED("form_render_failed", "Failed to render form PDF.");

        private final String code;
        private final String message;
        private final EFormRenderMessage translated;

        PreviewError(String code, String message) {
            this.code = code;
            this.message = message;
            this.translated = null;
        }

        PreviewError(String code, EFormRenderMessage translated) {
            this.code = code;
            this.message = translated.english();
            this.translated = translated;
        }

        /** The message in the request's language where it has a bundle key, otherwise the fixed English. */
        String message(HttpServletRequest request) {
            return translated == null ? message : translated.text(request);
        }
    }

    private final transient SecurityInfoManager securityInfoManager;

    private static final Logger logger = MiscUtils.getLogger();
    private final transient DocumentAttachmentManager documentAttachmentManager;
    private final transient EFormRenderApprovalService renderApprovalService;
    private final transient PdfPreviewCapabilityService pdfPreviewCapabilityService;
    private final transient FormsManager formsManager;
    private final transient EFormDataDao eFormDataDao;
    private final transient PatientLabRoutingDao patientLabRoutingDao;
    private final transient HRMDocumentToDemographicDao hrmDocumentToDemographicDao;
    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager authorization manager
     * @param documentAttachmentManager DocumentAttachmentManager document attachment service
     * @param renderApprovalService EFormRenderApprovalService eForm render approval service
     * @param pdfPreviewCapabilityService PdfPreviewCapabilityService PDF preview capability service
     * @param formsManager FormsManager forms manager
     * @param eFormDataDao EFormDataDao eForm data DAO
     * @param patientLabRoutingDao PatientLabRoutingDao patient lab routing DAO
     * @param hrmDocumentToDemographicDao HRMDocumentToDemographicDao HRM-to-demographic DAO
     */
    // Constructor injection of action collaborators (#3043)
    @SuppressWarnings("java:S107")
    public DocumentPreviewController(SecurityInfoManager securityInfoManager,
            DocumentAttachmentManager documentAttachmentManager,
            EFormRenderApprovalService renderApprovalService,
            PdfPreviewCapabilityService pdfPreviewCapabilityService,
            FormsManager formsManager,
            EFormDataDao eFormDataDao,
            PatientLabRoutingDao patientLabRoutingDao,
            HRMDocumentToDemographicDao hrmDocumentToDemographicDao) {
        this.securityInfoManager = securityInfoManager;
        this.documentAttachmentManager = documentAttachmentManager;
        this.renderApprovalService = renderApprovalService;
        this.pdfPreviewCapabilityService = pdfPreviewCapabilityService;
        this.formsManager = formsManager;
        this.eFormDataDao = eFormDataDao;
        this.patientLabRoutingDao = patientLabRoutingDao;
        this.hrmDocumentToDemographicDao = hrmDocumentToDemographicDao;
    }

    /**
     * Main execution entry point for the DocumentPreviewController.
     *
     * Routes requests to appropriate document handling methods based on the "method" request parameter.
     * Supports the following methods:
     * - fetchEFormDocuments: Retrieves electronic forms for document selection
     * - renderEDocPDF: Renders electronic documents as PDF
     * - renderEFormPDF: Renders electronic forms as PDF
     * - renderHrmPDF: Renders hospital report manager documents as PDF
     * - renderLabPDF: Renders laboratory results as PDF
     * - renderFormPDF: Renders encounter forms as PDF
     * - renderPDF: Renders arbitrary PDF files with security validation
     * - fetchTicklerDocuments: Retrieves documents for the tickler attachment picker
     * - fetchConsultDocuments: Retrieves consultation-related documents (default)
     *
     * @return String result name for Struts2 result mapping, or null for direct response rendering
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @GetOrPostMapping("/previewDocs")
    @RequiresSignIn("checks _eform, _edoc, _hrm, _demographic, _lab, _form, _con and _tickler, for the patient when the request names one")
    @Outcome(name = "fetchDocuments", view = "/WEB-INF/jsp/documentManager/attachDocument.jsp")
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String execute(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String requestMethod = request.getParameter("method");
        String method = StringUtils.isNullOrEmpty(requestMethod)
                ? FETCH_CONSULT_DOCUMENTS
                : requestMethod;

        switch (method.toLowerCase(Locale.ROOT)) {
            case "fetcheformdocuments":
                return fetchEFormDocuments(request, response);
            case "renderedocpdf":
                renderEDocPDF(request, response);
                return NONE;
            case "rendereformpdf":
                renderEFormPDF(request, response);
                return NONE;
            case "renderhrmpdf":
                renderHrmPDF(request, response);
                return NONE;
            case "renderlabpdf":
                renderLabPDF(request, response);
                return NONE;
            case "renderformpdf":
                renderFormPDF(request, response);
                return NONE;
            case "renderpdf":
                renderPDF(request, response);
                return NONE;
            case "fetchconsultdocuments":
                return fetchConsultDocuments(request, response);
            case "fetchticklerdocuments":
                return fetchTicklerDocuments(request, response);
            default:
                logger.warn("Unsupported previewDocs method requested.");
                response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
                return NONE;
        }
    }

    private void requirePrivilege(LoggedInInfo loggedInInfo, String securityObjectName, String privilege) {
        requirePrivilege(loggedInInfo, securityObjectName, privilege, null);
    }

    private void requirePrivilege(LoggedInInfo loggedInInfo, String securityObjectName, String privilege, String target) {
        if (!hasPrivilege(loggedInInfo, securityObjectName, privilege, target)) {
            throw new SecurityException("missing required sec object (" + securityObjectName + ")");
        }
    }

    /**
     * Renders an electronic document (EDoc) as a PDF and returns it as base64-encoded JSON.
     *
     * Retrieves the specified EDoc by ID and generates a PDF representation using the
     * DocumentAttachmentManager. The resulting PDF is converted to base64 and returned
     * in a JSON response. This method writes directly to the HTTP response and returns
     * null to prevent additional view rendering.
     *
     * Expected request parameters:
     * - eDocId: String the unique identifier of the electronic document to render
     *
     * Response format: JSON object with "base64Data" field containing the PDF data,
     * or "errorMessage" field if PDF generation fails.
     */
    public void renderEDocPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer eDocId = parseIntegerParameterOrRespondBadRequest(request, response,
                request.getParameter("eDocId"), "eDocId");
        if (eDocId == null) {
            return;
        }
        String demographicNo = parseDemographicNoOrRespondBadRequest(request, response);
        if (demographicNo == null) {
            return;
        }
        requirePrivilege(loggedInInfo, "_edoc", SecurityInfoManager.READ, demographicNo);
        String storedPatient = resolveEDocDemographicNoOrDeny(eDocId, demographicNo);
        requirePatientRecordAccess(loggedInInfo, Integer.valueOf(storedPatient));
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse
                .requireStoredDocumentReadAccess(securityInfoManager, loggedInInfo, eDocId);
        try {
            Path docPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.DOC, eDocId);
            generateResponse(response, docPDFPath);
        } catch (PDFGenerationException e) {
            logger.error("Error occurred while rendering eDoc {}: {}", LogSafe.sanitizeObject(eDocId), LogSafe.exceptionTrace(e));
            generateResponse(request, response, PreviewError.EDOC_RENDER_FAILED);
        }
    }

    /**
     * Renders an electronic form (EForm) as a PDF and returns it as base64-encoded JSON.
     *
     * Retrieves the specified EForm by ID and generates a PDF representation using the
     * DocumentAttachmentManager. Electronic forms are structured clinical data entry forms
     * used throughout the OpenO EMR system. The resulting PDF is converted to base64 and
     * returned in a JSON response.
     *
     * Expected request parameters:
     * - eFormId: String the unique identifier of the electronic form to render
     *
     * Response format: JSON object with "base64Data" field containing the PDF data,
     * or "errorMessage" field if PDF generation fails.
     */
    public void renderEFormPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer eFormId = parseIntegerParameterOrRespondBadRequest(request, response,
                request.getParameter("eFormId"), "eFormId");
        if (eFormId == null) {
            return;
        }
        String demographicNo = parseDemographicNoOrRespondBadRequest(request, response);
        if (demographicNo == null) {
            return;
        }
        requirePrivilege(loggedInInfo, EFORM_SECURITY_OBJECT, SecurityInfoManager.READ, demographicNo);
        String storedPatient = resolveEFormDemographicNoOrDeny(eFormId, demographicNo);
        requirePatientRecordAccess(loggedInInfo, Integer.valueOf(storedPatient));
        String approvalToken = request.getParameter("renderApproval");
        EFormRenderApproval approval = renderApprovalService.consume(
                request, loggedInInfo, eFormId, demographicNo,
                EFormRenderApprovalService.Operation.PREVIEW, approvalToken);
        if (approvalToken != null && approval == null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            generateResponse(request, response, PreviewError.EFORM_APPROVAL_INVALID);
            return;
        }
        try {
            EformDataManager.EformPdfRender rendered =
                    documentAttachmentManager.renderEform(loggedInInfo, eFormId, approval);
            generateResponse(response, rendered.path(), rendered.completeness());
        } catch (EformContentUnavailableException e) {
            // Return sanitized issue categories so the clinician can make an informed decision.
            logger.warn("eForm preview incomplete: offering exact-issue approval (issues={})",
                    e.getIssueCount());
            String token = renderApprovalService.issue(
                    request, loggedInInfo, eFormId, demographicNo,
                    EFormRenderApprovalService.Operation.PREVIEW, e.getReport(),
                    approval, e.getFdid());
            generateMissingContentResponse(
                    request, response, PreviewError.EFORM_MISSING_CONTENT, token, e.getReport(),
                    e.getSevereConsoleDetails());
        } catch (PDFGenerationException e) {
            if (e.isRetryable()) {
                String retryApproval = renderApprovalService.reissueAfterCapacity(
                        request, loggedInInfo, eFormId, demographicNo,
                        EFormRenderApprovalService.Operation.PREVIEW, approval);
                generateRenderBusyResponse(request, response, retryApproval);
                return;
            }
            // The renderer writes this message for the administrator, without patient data.
            logger.error("Error occurred while rendering eForm {}. {} {}", LogSafe.sanitizeObject(eFormId),
                    LogSafe.sanitize(e.getMessage(), 500), LogSafe.exceptionTrace(e));
            generateResponse(request, response, e instanceof EformTextOverflowException
                    ? PreviewError.EFORM_TEXT_OVERFLOW : PreviewError.EFORM_RENDER_FAILED);
        }
    }

    /** Only emitted when the renderer reports that admission failed before any render started. */
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "JSON encodes fixed text and a server-issued opaque token")
    private void generateRenderBusyResponse(HttpServletRequest request, HttpServletResponse response,
            String retryApproval) {
        ObjectNode json = objectMapper.createObjectNode();
        json.put("errorCode", PreviewError.EFORM_RENDER_BUSY.code);
        json.put("errorMessage", PreviewError.EFORM_RENDER_BUSY.message(request));
        json.put("retryable", true);
        json.put("retryAfterSeconds", 2);
        json.put("renderApproval", retryApproval);
        response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
        response.setHeader("Retry-After", "2");
        response.setHeader("Cache-Control", "no-store");
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.warn("Could not write eForm render capacity response: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Renders a Hospital Report Manager (HRM) document as a PDF and returns it as base64-encoded JSON.
     *
     * Retrieves the specified HRM document by ID and generates a PDF representation. HRM documents
     * contain reports from hospitals and external healthcare facilities, typically including lab
     * results, diagnostic imaging reports, and consultation notes from specialists. The resulting
     * PDF is converted to base64 and returned in a JSON response.
     *
     * Expected request parameters:
     * - hrmId: String the unique identifier of the HRM document to render
     *
     * Response format: JSON object with "base64Data" field containing the PDF data,
     * or "errorMessage" field if PDF generation fails.
     */
    public void renderHrmPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer hrmId = parseIntegerParameterOrRespondBadRequest(request, response,
                request.getParameter("hrmId"), "hrmId");
        if (hrmId == null) {
            return;
        }
        String demographicNo = parseDemographicNoOrRespondBadRequest(request, response);
        if (demographicNo == null) {
            return;
        }
        requirePrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, demographicNo);
        resolveHrmDemographicNoOrDeny(loggedInInfo, hrmId, demographicNo);
        try {
            Path hrmPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.HRM, hrmId);
            generateResponse(response, hrmPDFPath);
        } catch (PDFGenerationException e) {
            logger.error("Error occurred while rendering HRM report {}: {}", LogSafe.sanitizeObject(hrmId), LogSafe.exceptionTrace(e));
            generateResponse(request, response, PreviewError.HRM_RENDER_FAILED);
        }
    }

    /**
     * Renders a laboratory result document as a PDF and returns it as base64-encoded JSON.
     *
     * Retrieves the specified lab result by segment ID and generates a PDF representation.
     * Laboratory results include HL7-formatted lab reports from integrated laboratory
     * information systems. The resulting PDF is converted to base64 and returned in a JSON response.
     *
     * Expected request parameters:
     * - segmentId: String the unique segment identifier of the laboratory result to render
     *
     * Response format: JSON object with "base64Data" field containing the PDF data,
     * or "errorMessage" field if PDF generation fails.
     */
    public void renderLabPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer segmentId = parseIntegerParameterOrRespondBadRequest(request, response,
                request.getParameter("segmentId"), "segmentId");
        if (segmentId == null) {
            return;
        }
        String demographicNo = parseDemographicNoOrRespondBadRequest(request, response);
        if (demographicNo == null) {
            return;
        }
        requirePrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, demographicNo);
        // This renderer accepts HL7 segments only. Older clients omitted the source because
        // this endpoint historically rendered HL7; an explicit other source must never fall back.
        String labType = request.getParameter("labType");
        if (labType != null && !"HL7".equals(labType)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            generateResponse(request, response, PreviewError.LAB_SOURCE_UNSUPPORTED);
            return;
        }
        String storedPatient = resolveLabDemographicNoOrDeny(segmentId, demographicNo);
        requirePatientRecordAccess(loggedInInfo, Integer.valueOf(storedPatient));
        io.github.carlos_emr.carlos.lab.service.LabPatientAccess.requireLab(
                securityInfoManager, patientLabRoutingDao, loggedInInfo, segmentId, "HL7");
        try {
            Path labPDFPath = documentAttachmentManager.renderDocument(loggedInInfo, DocumentType.LAB, segmentId);
            generateResponse(response, labPDFPath);
        } catch (PDFGenerationException e) {
            logger.error("Error occurred while rendering Lab {}: {}", LogSafe.sanitizeObject(segmentId), LogSafe.exceptionTrace(e));
            generateResponse(request, response, PreviewError.LAB_RENDER_FAILED);
        }
    }

    /**
     * Renders an encounter form as a PDF and returns it as base64-encoded JSON.
     *
     * Retrieves and generates a PDF representation of an encounter form (classic form data).
     * Encounter forms include various clinical assessment forms such as Rourke growth charts,
     * BCAR (British Columbia Antenatal Record), mental health assessments, and other
     * province-specific medical forms. The resulting PDF is converted to base64 and returned
     * in a JSON response.
     *
     * Response format: JSON object with "base64Data" field containing the PDF data,
     * or "errorMessage" field if PDF generation fails.
     */
    public void renderFormPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Integer formId = parseIntegerParameterOrRespondBadRequest(request, response,
                request.getParameter("formId"), "formId");
        if (formId == null) {
            return;
        }
        String formName = parseRequiredParameterOrRespondBadRequest(request, response,
                request.getParameter("formName"), "formName");
        if (formName == null) {
            return;
        }
        Integer demographicId = parseIntegerParameterOrRespondBadRequest(
                request, response, request.getParameter(DEMOGRAPHIC_NO_PARAMETER), DEMOGRAPHIC_NO_PARAMETER);
        if (demographicId == null) {
            return;
        }
        String demographicNo = String.valueOf(demographicId);
        requirePrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, demographicNo);
        requirePatientRecordAccess(loggedInInfo, demographicId);
        requireFormBelongsToDemographic(loggedInInfo, formId, formName, demographicId);
        try {
            Path formPDFPath = documentAttachmentManager.renderDocument(request, response, DocumentType.FORM);
            generateResponse(response, formPDFPath);
        } catch (PDFGenerationException e) {
            logger.error("Error occurred while rendering Form {}: {}", LogSafe.sanitizeObject(formId), LogSafe.exceptionTrace(e));
            generateResponse(request, response, PreviewError.FORM_RENDER_FAILED);
        }
    }

    /**
     * Streams the generated PDF identified by a short-lived capability. Raw filesystem paths are
     * never accepted from the browser; the capability is bound to the exact canonical temp file,
     * authenticated provider, and HTTP session that prepared the email attachment.
     */
    public void renderPDF(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        Path pdfPath = pdfPreviewCapabilityService.resolve(
                request, loggedInInfo, request.getParameter("previewToken"));
        if (pdfPath == null) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            return;
        }

        try {
            response.setContentType("application/pdf");
            // resolve enforces opaque-token provider/session/expiry binding and canonical application-temp containment.
            // nosemgrep: semgrep.carlos.httpservlet-path-traversal -- pdfPath is the exact server-issued file returned by that capability check, never a client path
            try (InputStream inputStream = Files.newInputStream(pdfPath);
                 BufferedInputStream bfis = new BufferedInputStream(inputStream);
                 ServletOutputStream outs = response.getOutputStream()) {

                int data;
                while ((data = bfis.read()) != -1) {
                    outs.write(data); // nosemgrep: java.lang.security.audit.xss.no-direct-response-writer.no-direct-response-writer -- application/pdf binary document preview
                }

                outs.flush();
            }
        } catch (IOException e) {
            logger.error("Error processing authorized PDF preview: {}", LogSafe.exceptionTrace(e));
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    /**
     * Fetches all consultation-related documents for a specified patient.
     *
     * Retrieves comprehensive medical documentation for consultation workflows including
     * electronic documents, hospital reports, laboratory results sorted by versions,
     * encounter forms, and current electronic forms. The documents are populated as
     * request attributes for rendering in the consultation document selection interface.
     *
     * Expected request parameters:
     * - demographicNo: String the patient's demographic number (defaults to "0" if not provided)
     *
     * Request attributes set:
     * - allDocuments: List&lt;EDoc&gt; all electronic documents for the patient
     * - allHRMDocuments: ArrayList&lt;HashMap&lt;String, ? extends Object&gt;&gt; all HRM documents
     * - allLabsSortedByVersions: List&lt;AttachmentLabResultData&gt; lab results sorted by versions
     * - allForms: List&lt;EctFormData.PatientForm&gt; all encounter forms
     * - allEForms: List&lt;EFormData&gt; all current electronic forms
     *
     * @return String "fetchDocuments" result name for Struts2 result mapping
     */
    public String fetchConsultDocuments(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicId = parsePickerPatientOrRespondBadRequest(request, response, false);
        if (demographicId == null) return NONE;
        if (demographicId == 0) return emptyAttachmentPicker(request, loggedInInfo, "_con", "0");
        String sanitizedDemographicNo = String.valueOf(demographicId);

        requirePatientRecordAccess(loggedInInfo, demographicId);
        requirePrivilege(loggedInInfo, "_con", SecurityInfoManager.READ, sanitizedDemographicNo);
        request.setAttribute(DEMOGRAPHIC_NO_PARAMETER, sanitizedDemographicNo);
        request.setAttribute("attachmentSecurityObject", "_con");
        request.setAttribute("canManageAttachments", hasPrivilege(loggedInInfo, "_con", SecurityInfoManager.WRITE, sanitizedDemographicNo));
        populateCommonDocs(request, loggedInInfo, sanitizedDemographicNo, demographicId);
		List<EFormData> allEForms = hasPrivilege(loggedInInfo, EFORM_SECURITY_OBJECT, SecurityInfoManager.READ, sanitizedDemographicNo)
                ? EFormUtil.listPatientEformsCurrent(demographicId, true)
                : new ArrayList<>();
        request.setAttribute("allEForms", allEForms);

        return "fetchDocuments";
    }

    /**
     * Fetches electronic form documents for a specified patient, excluding a specific form.
     *
     * Retrieves comprehensive medical documentation similar to fetchConsultDocuments, but
     * filters out a specific electronic form by form data ID (fdid). This is typically used
     * when attaching documents to an existing eForm to prevent self-reference. The documents
     * are populated as request attributes for rendering in the document selection interface.
     *
     * Expected request parameters:
     * - demographicNo: String the patient's demographic number (defaults to "0" if not provided)
     * - fdid: String the form data ID to exclude from the eForm list (defaults to "0" if not provided)
     *
     * Request attributes set:
     * - allDocuments: List&lt;EDoc&gt; all electronic documents for the patient
     * - allHRMDocuments: ArrayList&lt;HashMap&lt;String, ? extends Object&gt;&gt; all HRM documents
     * - allLabsSortedByVersions: List&lt;AttachmentLabResultData&gt; lab results sorted by versions
     * - allForms: List&lt;EctFormData.PatientForm&gt; all encounter forms
     * - allEForms: List&lt;EFormData&gt; all electronic forms excluding the specified fdid
     *
     * @return String "fetchDocuments" result name for Struts2 result mapping
     */
    public String fetchEFormDocuments(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicId = parsePickerPatientOrRespondBadRequest(request, response, true);
        if (demographicId == null) return NONE;
        if (demographicId <= 0) return emptyAttachmentPicker(request,
                loggedInInfo, EFORM_SECURITY_OBJECT, demographicId.toString());
        String fdid = StringUtils.isNullOrEmpty(request.getParameter("fdid")) ? "0" : request.getParameter("fdid");
        String sanitizedDemographicNo = String.valueOf(demographicId);
        Integer fdidInt = parseIntegerParameterOrDefault(fdid, "fdid", 0);

        requirePatientRecordAccess(loggedInInfo, demographicId);
        requirePrivilege(loggedInInfo, EFORM_SECURITY_OBJECT, SecurityInfoManager.READ, sanitizedDemographicNo);
        request.setAttribute(DEMOGRAPHIC_NO_PARAMETER, sanitizedDemographicNo);
        request.setAttribute("attachmentSecurityObject", EFORM_SECURITY_OBJECT);
        request.setAttribute("canManageAttachments", hasPrivilege(loggedInInfo, EFORM_SECURITY_OBJECT, SecurityInfoManager.WRITE, sanitizedDemographicNo));
        populateCommonDocs(request, loggedInInfo, sanitizedDemographicNo, demographicId);
		List<EFormData> allEForms = documentAttachmentManager.getAllEFormsExpectFdid(loggedInInfo, demographicId, fdidInt);
		request.setAttribute("allEForms", allEForms);

        return "fetchDocuments";
    }

    /**
     * Fetches the documents available for attaching to a tickler.
     *
     * <p>Tickler counterpart of {@link #fetchConsultDocuments}, gated by the tickler security
     * object rather than the consultation one so a user who works ticklers but not consults can
     * still use the picker. {@code demographicNo} must be a positive integer: a tickler always
     * belongs to a patient, and a bad or missing value is a 400 rather than a fall-through to
     * demographic 0. Each section of the picker is still gated by that type's own read right in
     * {@link #populateCommonDocs}, and selection is enabled only with {@code _tickler} write.</p>
     *
     * Expected request parameters:
     * - demographicNo: String the patient's demographic number (required, positive integer)
     *
     * @return String "fetchDocuments" result name for Struts2 result mapping, or {@link #NONE}
     *         after a 400 for an invalid demographic number
     * @throws SecurityException if the user lacks the required "_tickler" read privilege
     */
    public String fetchTicklerDocuments(HttpServletRequest request, HttpServletResponse response) {
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);

        Integer demographicId = parseIntegerParameterOrRespondBadRequest(
                request, response, request.getParameter(DEMOGRAPHIC_NO_PARAMETER), DEMOGRAPHIC_NO_PARAMETER);
        if (demographicId == null) {
            return NONE;
        }
        if (demographicId <= 0) {
            logger.warn("Invalid {} received: not a positive integer", DEMOGRAPHIC_NO_PARAMETER);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            generateResponse(request, response, PreviewError.INVALID_REQUEST);
            return NONE;
        }
        String sanitizedDemographicNo = String.valueOf(demographicId);

        requirePatientRecordAccess(loggedInInfo, demographicId);
        requirePrivilege(loggedInInfo, TICKLER_SECURITY_OBJECT, SecurityInfoManager.READ, sanitizedDemographicNo);
        request.setAttribute(DEMOGRAPHIC_NO_PARAMETER, sanitizedDemographicNo);
        request.setAttribute("attachmentSecurityObject", TICKLER_SECURITY_OBJECT);
        request.setAttribute("canManageAttachments",
                hasPrivilege(loggedInInfo, TICKLER_SECURITY_OBJECT, SecurityInfoManager.WRITE, sanitizedDemographicNo));
        populateCommonDocs(request, loggedInInfo, sanitizedDemographicNo, demographicId);
        // A tickler is not itself an eForm, so unlike fetchEFormDocuments nothing is excluded.
        List<EFormData> allEForms = hasPrivilege(loggedInInfo, EFORM_SECURITY_OBJECT, SecurityInfoManager.READ, sanitizedDemographicNo)
                ? EFormUtil.listPatientEformsCurrent(demographicId, true)
                : new ArrayList<>();
        request.setAttribute("allEForms", allEForms);

        return "fetchDocuments";
    }

    /**
     * Generates a JSON response containing a base64-encoded PDF document.
     *
     * Converts the PDF file at the specified path to base64 encoding and wraps it in a JSON
     * object for transmission to the client. This method is used by the various renderXXXPDF
     * methods to return PDF data in a format suitable for JavaScript-based document viewers.
     *
     * @param response HttpServletResponse the HTTP response object to write to
     * @param pdfPath Path the file system path to the PDF file to encode
     * @throws PDFGenerationException if an error occurs during base64 conversion or writing the response
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void generateResponse(HttpServletResponse response, Path pdfPath) throws PDFGenerationException {
        generateResponse(response, pdfPath, null);
    }

    /**
     * Writes the PDF response, attaching any non-blocking advisory conditions the render reported.
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void generateResponse(HttpServletResponse response, Path pdfPath,
            EFormRenderCompletenessReport completeness) throws PDFGenerationException {
        ObjectNode json = objectMapper.createObjectNode();
        String base64Data = documentAttachmentManager.convertPDFToBase64(pdfPath);
        json.put("base64Data", base64Data);
        if (completeness != null && completeness.advisoryIssueCount() > 0) {
            json.put("advisoryIssues", completeness.advisoryIssueCount());
        }
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            throw new PDFGenerationException("An error occurred while writing JSON response to the output stream", e);
        }
    }

    /**
     * Generates a JSON error response for PDF generation failures.
     *
     * Creates a JSON object containing the error message and writes it to the HTTP response.
     * This method provides consistent error reporting for PDF generation failures across
     * all document rendering methods.
     *
     * @param response HttpServletResponse the HTTP response object to write to
     * @param error fixed public error code and message
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void generateResponse(HttpServletRequest request, HttpServletResponse response, PreviewError error) {
        ObjectNode json = objectMapper.createObjectNode();
        json.put("errorCode", error.code);
        json.put("errorMessage", error.message(request));
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("An error occurred while writing JSON response to the output stream: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Generates the sanitized issue report and exact approval token for an incomplete render.
     *
     * @param response HttpServletResponse the HTTP response object to write to
     * @param error fixed clinician-facing error (no PHI; no asset names)
     */
    // FindSecBugs XSS_SERVLET: response is JSON/encoded/static/binary/text content, not an HTML XSS sink.
    @SuppressFBWarnings(value = "XSS_SERVLET", justification = "response is JSON/encoded/static/binary/text content, not an HTML XSS sink")
    private void generateMissingContentResponse(HttpServletRequest request,
            HttpServletResponse response, PreviewError error,
            String approvalToken, EFormRenderCompletenessReport report,
            List<String> severeConsoleErrorDetails) {
        ObjectNode json = objectMapper.createObjectNode();
        json.put("errorCode", error.code);
        json.put("errorMessage", error.message(request));
        json.put("missingContent", true);
        json.put("renderApproval", approvalToken);
        json.put("failedContentResources", report.failedContentResources());
        json.put("excludedContentElements", report.excludedContentElements());
        json.put("signatureMissing", report.signatureMissing());
        json.put("providerStampMissing", report.providerStampMissing());
        json.put("timerCompatibilityFailure", report.timerCompatibilityFailure());
        // Keep in step with EFormRenderCompletenessReport: an omitted category would let the caller
        // present an incomplete issue set for an approval whose digest covers all of them.
        json.put("severeConsoleErrors", report.severeConsoleErrors());
        // Display-only, PHI-safe per-error descriptions (type + source location) that let the
        // clinician judge the script errors before overriding. Never part of the approval digest.
        ArrayNode severeConsoleErrorDetailsNode = json.putArray("severeConsoleErrorDetails");
        if (severeConsoleErrorDetails != null) {
            for (String detail : severeConsoleErrorDetails) {
                severeConsoleErrorDetailsNode.add(detail);
            }
        }
        json.put("containedInteractions", report.containedInteractions());
        json.put("decorativeExcludedElements", report.decorativeExcludedElements());
        json.put("stabilizationCapped", report.stabilizationCapped());
        json.put("labDecisionSupportStubbed", report.labDecisionSupportStubbed());
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        try {
            response.getWriter().write(json.toString());
        } catch (IOException e) {
            logger.error("An error occurred while writing JSON response to the output stream: {}", LogSafe.exceptionTrace(e));
        }
    }

    /**
     * Populate common documents like EDocs, Labs, Forms, HRM documents
     * @param loggedInInfo Information about the logged-in user
     * @param demographicNo Demographic number of the patient
     */
    private void populateCommonDocs(HttpServletRequest request,
            LoggedInInfo loggedInInfo, String demographicNo, Integer demographicId) {
        List<EDoc> allDocuments = hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.READ, demographicNo)
                && hasPrivilege(loggedInInfo, "_edoc", SecurityInfoManager.READ, null)
                ? io.github.carlos_emr.carlos.documentManager.DocumentListAccess.readableDocuments(
                        loggedInInfo, securityInfoManager,
                        EDocUtil.listDocs(loggedInInfo, "demographic", demographicNo, null, EDocUtil.PRIVATE, EDocUtil.EDocSort.OBSERVATIONDATE))
                : new ArrayList<>();
        ArrayList<HashMap<String, ? extends Object>> allHRMDocuments = hasPrivilege(loggedInInfo, "_hrm", SecurityInfoManager.READ, demographicNo)
                ? HRMUtil.listHRMDocuments(loggedInInfo, "report_date", false, demographicNo, true)
                : new ArrayList<>();
        // The picker needs the lab read decision even when no results remain to offer.
        boolean canReadLabs = hasPrivilege(loggedInInfo, "_lab", SecurityInfoManager.READ, demographicNo);
        request.setAttribute("canReadLabs", canReadLabs);
        List<AttachmentLabResultData> allLabsSortedByVersions = canReadLabs
                ? documentAttachmentManager.getAllLabsSortedByVersions(loggedInInfo, demographicNo)
                : new ArrayList<>();
        List<EctFormData.PatientForm> allForms = new ArrayList<>();
        String formsUnavailableWarning = null;
        if (hasPrivilege(loggedInInfo, "_form", SecurityInfoManager.READ, demographicNo)) {
            try {
                List<EctFormData.PatientForm> loadedForms = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicId, false, true);
                if (loadedForms != null) {
                    for (EctFormData.PatientForm form : loadedForms) {
                        if (form.problem != null) {
                            if (formsUnavailableWarning == null) {
                                formsUnavailableWarning = form.problem;
                            }
                            continue;
                        }
                        allForms.add(form);
                    }
                }
            } catch (HistoryUnavailable unavailable) {
                logger.warn("Encounter forms unavailable for attachment picker (state={})", unavailable.problem().state());
                formsUnavailableWarning = unavailable.problem().clinical();
            }
        }

        request.setAttribute("allDocuments", allDocuments);
        request.setAttribute("allHRMDocuments", allHRMDocuments);
        request.setAttribute("allLabsSortedByVersions", allLabsSortedByVersions);
        request.setAttribute("allForms", allForms);
        if (formsUnavailableWarning != null && !formsUnavailableWarning.isBlank()) {
            request.setAttribute("formsUnavailableWarning", formsUnavailableWarning);
        }
    }

    private void requirePatientRecordAccess(LoggedInInfo info, Integer patient) {
        if (info == null || patient == null || patient <= 0
                || !securityInfoManager.isAllowedAccessToPatientRecord(info, patient)) {
            throw new SecurityException("Patient record access denied");
        }
    }

    private boolean hasPrivilege(LoggedInInfo loggedInInfo, String securityObjectName, String privilege, String target) {
        return securityInfoManager.hasPrivilege(loggedInInfo, securityObjectName, privilege, target);
    }

    private String resolveEFormDemographicNoOrDeny(Integer eFormId, String requestedDemographicNo) {
        EFormData eFormData = eFormDataDao.find(eFormId.intValue());
        Integer demographicNo = eFormData == null ? null : eFormData.getDemographicId();
        return requireMatchingDemographicNo(demographicNo, requestedDemographicNo, "eForm");
    }

    private String resolveEDocDemographicNoOrDeny(Integer eDocId, String requestedDemographicNo) {
        EDoc eDoc = EDocUtil.getEDocFromDocId(String.valueOf(eDocId));
        if (eDoc == null || !"demographic".equals(eDoc.getModule())) {
            throw new SecurityException("document does not match demographic");
        }

        return requireMatchingDemographicNo(parseIntegerValue(eDoc.getModuleId()), requestedDemographicNo, "document");
    }

    private String resolveHrmDemographicNoOrDeny(LoggedInInfo info, Integer hrmId, String requestedDemographicNo) {
        List<HRMDocumentToDemographic> linkedDemographics = hrmDocumentToDemographicDao.findByHrmDocumentId(hrmId);
        boolean matches = false;
        if (linkedDemographics != null) {
            for (HRMDocumentToDemographic linkedDemographic : linkedDemographics) {
                if (linkedDemographic == null) throw new SecurityException("HRM document ownership could not be resolved");
                Integer patient = linkedDemographic.getDemographicNo();
                if (patient != null && patient > 0) requirePatientRecordAccess(info, patient);
                if (requestedDemographicNo.equals(String.valueOf(patient))) matches = true;
            }
        }
        if (matches) return requestedDemographicNo;
        throw new SecurityException("HRM document does not match demographic");
    }

    private String resolveLabDemographicNoOrDeny(Integer segmentId, String requestedDemographicNo) {
        for (PatientLabRouting routing : patientLabRoutingDao.findByLabNoAndLabType(segmentId, "HL7")) {
            if (requestedDemographicNo.equals(String.valueOf(routing.getDemographicNo()))) {
                return requestedDemographicNo;
            }
        }
        throw new SecurityException("lab does not match demographic");
    }

    private void requireFormBelongsToDemographic(LoggedInInfo loggedInInfo, Integer formId, String formName, Integer demographicNo) {
        List<EctFormData.PatientForm> forms = formsManager.getEncounterFormsbyDemographicNumber(loggedInInfo, demographicNo, true, true);
        if (forms != null) {
            String requestedFormId = String.valueOf(formId);
            for (EctFormData.PatientForm form : forms) {
                if (form != null
                        && requestedFormId.equals(form.getFormId())
                        && demographicNo.equals(form.demographicId)
                        && formName.equals(form.getFormName())) {
                    return;
                }
            }
        }

        throw new SecurityException("form does not match demographic");
    }

    private String requireMatchingDemographicNo(Integer resolvedDemographicNo, String requestedDemographicNo, String resourceName) {
        if (resolvedDemographicNo == null) {
            throw new SecurityException(resourceName + " does not match demographic");
        }

        String resolvedDemographicNoString = String.valueOf(resolvedDemographicNo);
        if (!resolvedDemographicNoString.equals(requestedDemographicNo)) {
            throw new SecurityException(resourceName + " does not match demographic");
        }

        return resolvedDemographicNoString;
    }

    private String parseDemographicNoOrRespondBadRequest(HttpServletRequest request, HttpServletResponse response) {
        Integer demographicId = parseIntegerParameterOrRespondBadRequest(
                request, response, request.getParameter(DEMOGRAPHIC_NO_PARAMETER), DEMOGRAPHIC_NO_PARAMETER);
        return demographicId == null ? null : String.valueOf(demographicId);
    }

    /** Unbound consult shells and the eForm manager's -1 preview have no patient data to list. */
    private String emptyAttachmentPicker(HttpServletRequest request,
            LoggedInInfo info, String containerObject, String patient) {
        if (info == null) throw new SecurityException("Attachment picker access denied");
        requirePrivilege(info, containerObject, SecurityInfoManager.READ);
        request.setAttribute(DEMOGRAPHIC_NO_PARAMETER, patient);
        request.setAttribute("attachmentSecurityObject", containerObject);
        request.setAttribute("canManageAttachments", false);
        request.setAttribute("allDocuments", new ArrayList<>());
        request.setAttribute("allHRMDocuments", new ArrayList<>());
        request.setAttribute("canReadLabs", false);
        request.setAttribute("allLabsSortedByVersions", new ArrayList<>());
        request.setAttribute("allForms", new ArrayList<>());
        request.setAttribute("allEForms", new ArrayList<>());
        return "fetchDocuments";
    }

    private Integer parsePickerPatientOrRespondBadRequest(HttpServletRequest request, HttpServletResponse response,
            boolean allowAdminPreview) {
        String value = request.getParameter(DEMOGRAPHIC_NO_PARAMETER);
        if (StringUtils.isNullOrEmpty(value)) return 0;
        Integer patient = parseIntegerParameterOrRespondBadRequest(request, response, value, DEMOGRAPHIC_NO_PARAMETER);
        if (patient != null && patient < 0 && !(allowAdminPreview && patient == -1)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            generateResponse(request, response, PreviewError.INVALID_REQUEST);
            return null;
        }
        return patient;
    }

    private String parseRequiredParameterOrRespondBadRequest(HttpServletRequest request, HttpServletResponse response,
            String value, String parameterName) {
        if (StringUtils.isNullOrEmpty(value)) {
            logger.warn("Invalid {} received: empty value", parameterName);
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            generateResponse(request, response, PreviewError.INVALID_REQUEST);
            return null;
        }

        return value;
    }

    private Integer parseIntegerParameterOrDefault(String value, String parameterName, Integer defaultValue) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            logger.warn("Invalid {} received: {}. Falling back to {}.", parameterName, LogSafe.sanitize(value), defaultValue);
            return defaultValue;
        }
    }

    private Integer parseIntegerParameterOrRespondBadRequest(HttpServletRequest request, HttpServletResponse response,
            String value, String parameterName) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            logger.warn("Invalid {} received: {}", parameterName, LogSafe.sanitize(value));
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            generateResponse(request, response, PreviewError.INVALID_REQUEST);
            return null;
        }
    }

    private Integer parseIntegerValue(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
