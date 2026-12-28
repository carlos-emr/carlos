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
package io.github.carlos_emr.carlos.documentManager;

import io.github.carlos_emr.carlos.commn.model.EFormData;
import io.github.carlos_emr.carlos.documentManager.data.AttachmentLabResultData;
import io.github.carlos_emr.carlos.commn.model.enumerator.DocumentType;
import io.github.carlos_emr.carlos.eform.EFormSubmissionGuard;
import io.github.carlos_emr.carlos.eform.util.EFormRenderApproval;
import io.github.carlos_emr.carlos.managers.EformDataManager;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.PDFGenerationException;

import io.github.carlos_emr.carlos.encounter.data.EctFormData;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.nio.file.Path;
import java.util.*;

/**
 * Manages document attachments within the OpenO EMR healthcare system.
 *
 * <p>This interface provides comprehensive functionality for managing medical document attachments
 * across various healthcare contexts including consultations, eForms, laboratory results, and
 * clinical encounters. It supports attachment operations, PDF generation, rendering, and
 * integration with external systems such as OceanMD.</p>
 *
 * <p>Key capabilities include:</p>
 * <ul>
 *   <li>Retrieving and managing attachments for consultations and eForms</li>
 *   <li>Handling laboratory results with version sorting for the attachment workflow</li>
 *   <li>PDF document concatenation and rendering for multiple document types</li>
 *   <li>Integration with e-referral systems (OceanMD) for automatic attachment synchronization</li>
 *   <li>Converting eForms to electronic documents (eDocs) for archival purposes</li>
 *   <li>Base64 encoding of PDFs for data transmission and storage</li>
 * </ul>
 *
 * <p>This interface is central to OpenO EMR's document management workflow and ensures
 * proper handling of patient health information (PHI) in compliance with HIPAA/PIPEDA
 * regulatory requirements.</p>
 *
 * @since 2026-01-24
 * @see DocumentType
 * @see LoggedInInfo
 * @see EFormData
 * @see AttachmentLabResultData
 * @see PDFGenerationException
 */
public interface DocumentAttachmentManager {

    /**
     * Retrieves all attachments associated with a specific consultation request.
     *
     * <p>This method returns a list of document identifiers that are currently attached to
     * a consultation request. The attachments can be of various types including eForms,
     * laboratory results, clinical documents, and other medical records.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param requestId Integer the unique identifier of the consultation request
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve
     * @param demographicNo Integer the patient's unique demographic identifier
     * @return List&lt;String&gt; list of document identifiers attached to the consultation
     * @throws SecurityException if the user lacks the required "_con" read privilege
     */
    public List<String> getConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, DocumentType documentType, Integer demographicNo);

    /** Compare the picker's original lab keys under the save transaction's locks before replacement. */
    void requireUnchangedEFormLabs(LoggedInInfo info, int fdid, int patient, Set<String> shown);

    /** The source contains a form link that the clinician could not review on this rendering. */
    final class UnresolvedFormLinksException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
    }

    /** A picker key cannot identify which of several historical links to copy or detach. */
    final class AmbiguousLabLinksException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;
        public static final String REVIEW_MESSAGE = "Multiple unresolved lab links share a number. "
                + "Review the original results with your lab team. Keep these links on the original form "
                + "and use a new form for individually verified results.";

        public AmbiguousLabLinksException() {
            super(REVIEW_MESSAGE);
        }
    }

    /** Ocean takes HL7 labs only: its queue keeps no lab source, and numbers repeat between sources. */
    final class OceanLabSourceException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        public OceanLabSourceException() {
            super("Ocean lab export supports HL7 attachments only");
        }
    }

    /**
     * Retrieves all attachments associated with a specific eForm.
     *
     * <p>This method returns a list of document identifiers that are currently attached to
     * an electronic form (eForm). The attachments can include various document types such as
     * clinical documents, laboratory results, imaging reports, and other medical records.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param fdid Integer the unique identifier of the eForm (form data ID)
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve
     * @param demographicNo Integer the patient's unique demographic identifier
     * @return List&lt;String&gt; list of document identifiers, empty for restricted labs
     */
    public List<String> getEFormAttachments(LoggedInInfo loggedInInfo, Integer fdid, DocumentType documentType, Integer demographicNo);

    /** A validated historical marker to retain on the new form in the same save transaction. */
    @FunctionalInterface
    interface RetainedLabMarker {
        void copyTo(int newFdid);
    }

    /** Lock the source, verify the displayed form and lab links and prepare only retained imported lab markers. */
    List<RetainedLabMarker> prepareLabCopy(LoggedInInfo info, EFormSubmissionGuard.CopySource source,
                                         Integer patient, Integer fid, String[] selected);

    /**
     * Retrieves clinical encounter forms that are attached to a specific eForm.
     *
     * <p>This method returns encounter forms (such as Rourke charts, BCAR forms, and other
     * clinical assessment forms) that have been attached to an electronic form. These forms
     * represent structured clinical data collected during patient encounters.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param fdid Integer the unique identifier of the eForm (form data ID)
     * <p>LAB identifiers are source-qualified (for example {@code HL7:123}); legacy rows
     * whose source cannot be inferred use {@code UNRESOLVED:123}. Other types use numeric IDs.</p>
     *
     * @param documentType DocumentType the type of documents to retrieve
     * @param demographicNo Integer the patient's unique demographic identifier
     * @return List&lt;EctFormData.PatientForm&gt; list of patient encounter forms attached to the eForm
     */
    public List<EctFormData.PatientForm> getFormsAttachedToEForms(LoggedInInfo loggedInInfo, Integer fdid, DocumentType documentType, Integer demographicNo);

    /**
     * This method is responsible for lab version sorting and is intended for use in the attachment window (attachDocument.jsp).
     * In other parts of the application, developers should utilize CommonLabResultData.populateLabResultsData() to access all available lab data.
     */
    public List<AttachmentLabResultData> getAllLabsSortedByVersions(LoggedInInfo loggedInInfo, String demographicNo);

    /**
     * This method is intended for use in the attachment window (attachDocument.jsp) and is designed to retrieve a list of eForms except one.
     * In other parts of the application, developers are encouraged to use EFormUtil.listPatientEformsCurrent() to access all available eForms.
     * The reason for this function is to ensure a user cannot attach an eForm to itself.
     */
    public List<EFormData> getAllEFormsExpectFdid(LoggedInInfo loggedInInfo, Integer demographicNo, Integer fdid);

    /**
     * Attaches documents to a consultation request.
     *
     * <p>This method associates one or more documents with a specific consultation request,
     * allowing healthcare providers to include relevant medical records, laboratory results,
     * imaging reports, and other clinical information as part of the referral process.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] array of document identifiers to attach to the consultation
     * @param providerNo String the provider number performing the attachment operation
     * @param requestId Integer the unique identifier of the consultation request
     * @param demographicNo Integer the patient's unique demographic identifier
     * @throws SecurityException if the user lacks the required "_con" write privilege, if any id is
     *                           submitted and the user may not access the patient's record, or if a
     *                           newly attached DOC/LAB/EFORM/HRM id does not belong to {@code demographicNo}
     */
    public void attachToConsult(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer requestId, Integer demographicNo);

    /**
     * Attaches documents to a consultation request with optional OceanMD integration.
     *
     * <p>This method provides enhanced functionality for attaching documents to consultation requests,
     * including automatic synchronization with OceanMD e-referral system when applicable. This allows
     * for seamless integration with external referral management platforms.</p>
     *
     * <p>When editOnOcean is set to false, this performs standard attach/detach operations on the
     * consultation request form. When editOnOcean is set to true, indicating the consultation was
     * created by OceanMD, the method performs two operations:</p>
     * <ol>
     *   <li>Attaches or detaches documents from the consultation request in OpenO EMR</li>
     *   <li>Adds new attachments to the 'EreferAttachment' table for automatic synchronization with OceanMD</li>
     * </ol>
     *
     * <p>This dual operation eliminates the need for manual attachment uploads to the e-referral system,
     * as attachments are automatically synchronized and made available to the receiving specialist.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] array of document identifiers to attach to the consultation
     * @param providerNo String the provider number performing the attachment operation
     * @param requestId Integer the unique identifier of the consultation request
     * @param demographicNo Integer the patient's unique demographic identifier
     * @param editOnOcean Boolean true if the consultation was created by OceanMD and requires automatic synchronization, false for standard attach/detach operations
     * @throws SecurityException if the user lacks the required "_con" write privilege, if any id is
     *                           submitted and the user may not access the patient's record, or if a
     *                           newly attached DOC/LAB/EFORM/HRM id does not belong to {@code demographicNo}
     */
    public void attachToConsult(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer requestId, Integer demographicNo, Boolean editOnOcean);

    /**
     * Checks, without writing anything, that every attachment a consultation save would newly add
     * belongs to the consultation's patient (issue #3867).
     *
     * <p>{@link #attachToConsult} enforces the same rule, but a caller that saves the consultation
     * and then several attachment types performs one write per call; calling this first lets it
     * reject a bad request before the consultation, or any attachment type, has been written.
     * Ids already attached to {@code requestId} are not re-checked here: {@code attachToConsult}
     * detaches those that no longer verify instead of failing the save.</p>
     *
     * @param loggedInInfo the current user's session information
     * @param requestId the consultation being edited, or {@code null} for one not yet saved
     * @param demographicNo the consultation's patient
     * @param attachmentsByType submitted attachment ids grouped by type; FORM entries are not checked
     * @throws SecurityException if the user lacks {@code _con} write for the patient, if any id is
     *                           submitted and the user may not access the patient's record, or if any newly
     *                           attached DOC/LAB/EFORM/HRM id is malformed, unknown or not the patient's
     * @since 2026-09-24
     */
    public void verifyConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, Integer demographicNo,
                                         Map<DocumentType, String[]> attachmentsByType);

    /**
     * The same check for {@link #attachToConsult(LoggedInInfo, DocumentType, String[], String, Integer, Integer, Boolean)}:
     * with {@code editOnOcean} it also applies what that call applies for Ocean, so that nothing is
     * refused there that passed here.
     *
     * @param loggedInInfo the current user's session information
     * @param requestId the consultation being edited, or {@code null} for one not yet saved
     * @param demographicNo the consultation's patient
     * @param attachmentsByType submitted attachment ids grouped by type
     * @param editOnOcean whether the attachments also go to Ocean
     * @throws SecurityException if the user may not attach these records to this consultation
     * @throws OceanLabSourceException if a lab for Ocean is not from HL7
     * @throws IllegalArgumentException if an id is malformed, unknown, ambiguous or not the patient's
     * @since 2026-12-25
     */
    void verifyConsultAttachments(LoggedInInfo loggedInInfo, Integer requestId, Integer demographicNo,
                                  Map<DocumentType, String[]> attachmentsByType, Boolean editOnOcean);

    /**
     * Attaches documents to an electronic form (eForm).
     *
     * <p>This method associates one or more documents with a specific eForm, allowing healthcare
     * providers to include supporting documentation, laboratory results, imaging reports, and
     * other relevant medical records alongside structured form data.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param documentType DocumentType the type of documents being attached
     * @param attachments String[] array of document identifiers to attach to the eForm
     * @param providerNo String the provider number performing the attachment operation
     * @param fdid Integer the unique identifier of the eForm (form data ID)
     * @param demographicNo Integer the patient's unique demographic identifier
     */
    public void attachToEForm(LoggedInInfo loggedInInfo, DocumentType documentType, String[] attachments, String providerNo, Integer fdid, Integer demographicNo);

    /**
     * Concatenates multiple PDF documents into a single PDF file.
     *
     * <p>This method combines a list of PDF document objects into a single consolidated PDF file.
     * This is commonly used when generating comprehensive patient records that include multiple
     * clinical documents, laboratory results, imaging reports, and other medical records.</p>
     *
     * @param pdfDocumentList ArrayList&lt;Object&gt; list of PDF document objects to concatenate
     * @return Path the file system path to the concatenated PDF document
     * @throws PDFGenerationException if an error occurs during the PDF concatenation process
     */
    public Path concatPDF(ArrayList<Object> pdfDocumentList) throws PDFGenerationException;

    /**
     * Concatenates multiple PDF documents specified by file paths into a single PDF file.
     *
     * <p>This method combines multiple PDF files, identified by their file system paths, into
     * a single consolidated PDF document. This is particularly useful for creating comprehensive
     * patient records that merge various clinical documents stored as separate PDF files.</p>
     *
     * @param pdfDocuments List&lt;Path&gt; list of file system paths to PDF documents to concatenate
     * @return Path the file system path to the concatenated PDF document
     * @throws PDFGenerationException if an error occurs during the PDF concatenation process
     */
    public Path concatPDF(List<Path> pdfDocuments) throws PDFGenerationException;

    /**
     * Renders a medical document to PDF format based on HTTP request parameters.
     *
     * <p>This method generates a PDF representation of a medical document by processing
     * HTTP request parameters to identify the document and its rendering requirements.
     * The rendered PDF is suitable for printing, archival, or transmission to external systems.</p>
     *
     * @param request HttpServletRequest the HTTP request containing document parameters
     * @param response HttpServletResponse the HTTP response for potential streaming operations
     * @param documentType DocumentType the type of document to render (eForm, lab result, clinical document, etc.)
     * @return Path the file system path to the rendered PDF document
     * @throws PDFGenerationException if an error occurs during the PDF rendering process
     */
    public Path renderDocument(HttpServletRequest request, HttpServletResponse response, DocumentType documentType) throws PDFGenerationException;

    /**
     * Renders a medical document to PDF format by document type and identifier.
     *
     * <p>This method generates a PDF representation of various healthcare document types including
     * electronic forms (eForms), clinical documents (Docs), hospital report manager records (HRMs),
     * and laboratory results (Labs). The rendered PDF is suitable for printing, archival, electronic
     * transmission, or attachment to other clinical documents.</p>
     *
     * <p>This method provides a streamlined interface for document rendering by directly accepting
     * the document identifier and type, without requiring HTTP request/response objects.</p>
     *
     * @param loggedInInfo LoggedInInfo the current user's session information for security and audit purposes
     * @param documentType DocumentType the type of document to render (eForm, Doc, HRM, or Lab)
     * @param documentId Integer the unique identifier of the document to render
     * @return Path the file system path to the rendered PDF document
     * @throws PDFGenerationException if an error occurs during the PDF rendering process
     */
    public Path renderDocument(LoggedInInfo loggedInInfo, DocumentType documentType, Integer documentId) throws PDFGenerationException;

    /**
     * eForm-aware overload of {@link #renderDocument(LoggedInInfo, DocumentType, Integer)} that
     * accepts a server-issued approval for an exact incomplete eForm render.
     *
     * @param approval exact, short-lived approval capability; ignored for non-eForm documents
     */
    public Path renderDocument(LoggedInInfo loggedInInfo, DocumentType documentType, Integer documentId, EFormRenderApproval approval) throws PDFGenerationException;

    /**
     * Renders an eForm and returns the observed completeness with the PDF, for callers that can
     * show the reader what the render reported.
     *
     * <p>eForm-only by design: completeness reporting is a property of the browser render surface,
     * and the other document types have no equivalent. Kept separate from the {@code renderDocument}
     * overloads so their many call sites are unaffected.</p>
     */
    public EformDataManager.EformPdfRender renderEform(
            LoggedInInfo loggedInInfo, Integer eFormId, EFormRenderApproval approval) throws PDFGenerationException;

    /**
     * Renders a consultation form along with all its associated attachments as a single PDF.
     *
     * <p>This method generates a comprehensive PDF document that includes the consultation request
     * form and all attached medical records, laboratory results, imaging reports, and other
     * supporting documentation. This consolidated PDF is suitable for specialist referrals,
     * e-referral system transmission, or archival purposes.</p>
     *
     * <p>The PDF can draw HL7 lab reports only. Attached CML, MDS and PathNet (BCP) labs, and lab
     * attachments with no confirmed source, are named instead on a page right after the
     * consultation letter (issue #4693). The same names, in the reader's language, are set as the
     * request attribute {@code ConsultationLabsNotIncluded.REQUEST_ATTRIBUTE} (an empty list when
     * every attached lab is drawn) for the caller's warning or confirmation page.</p>
     *
     * @param request HttpServletRequest the HTTP request containing consultation parameters
     * @param response HttpServletResponse the HTTP response for potential streaming operations
     * @return Path the file system path to the rendered PDF document containing the consultation form and attachments
     * @throws PDFGenerationException if an error occurs during the PDF rendering or concatenation process
     * @throws SecurityException if the {@code demographicId} attribute is missing or malformed, or the
     *                           user lacks {@code _con} read for that patient or access to the
     *                           patient's record, or the {@code reqId} consultation is missing, is
     *                           not that patient's, or conflicts with a {@code reqId} parameter
     */
    public Path renderConsultationFormWithAttachments(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException;

    /**
     * Renders an electronic form (eForm) along with all its associated attachments as a single PDF.
     *
     * <p>This method generates a comprehensive PDF document that includes the eForm data and all
     * attached medical records, laboratory results, clinical documents, and other supporting
     * documentation. This consolidated PDF is suitable for archival, printing, or conversion
     * to an electronic document (eDoc) for permanent storage.</p>
     *
     * @param request HttpServletRequest the HTTP request containing eForm parameters
     * @param response HttpServletResponse the HTTP response for potential streaming operations
     * @return Path the file system path to the rendered PDF document containing the eForm and attachments
     * @throws PDFGenerationException if an error occurs during the PDF rendering or concatenation process
     */
    public Path renderEFormWithAttachments(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException;

    /**
     * Overload of {@link #renderEFormWithAttachments(HttpServletRequest, HttpServletResponse)} that
     * accepts exact approvals collected for incomplete eForms in the composite document.
     *
     * @param approval short-lived capability bound to the approved eForm issue digests
     */
    public Path renderEFormWithAttachments(HttpServletRequest request, HttpServletResponse response, EFormRenderApproval approval) throws PDFGenerationException;

    /**
     * Renders the eForm packet and returns the merged completeness with it.
     *
     * <p>Advisory conditions no longer withhold a document, so without this the reader would receive
     * a possibly-truncated PDF with no indication anything was reported. Merged across the primary
     * form and every attached eForm, so an attachment's advisory is not silently dropped.</p>
     */
    public EformDataManager.EformPdfRender renderEFormPacketWithCompleteness(
            HttpServletRequest request, HttpServletResponse response, EFormRenderApproval approval)
            throws PDFGenerationException;

    /** Renders a temporary, non-deliverable fax preview. Only incomplete packets must be claimed through an approval ticket; complete packets proceed directly to the fax pipeline. */
    public EformDataManager.EformPdfRender stageEFormPacketForFaxPreview(
            HttpServletRequest request, HttpServletResponse response, EFormRenderApproval approval) throws PDFGenerationException;

    /**
     * Converts an electronic form (eForm) to an electronic document (eDoc) for permanent archival.
     *
     * <p>This method renders an eForm as a PDF and saves it as an electronic document in the
     * OpenO EMR document management system. This conversion creates a permanent, immutable record
     * of the eForm data and any attachments, which is essential for regulatory compliance and
     * long-term patient record retention.</p>
     *
     * <p>The resulting eDoc maintains all the clinical information from the original eForm while
     * providing a stable format for archival and retrieval purposes.</p>
     *
     * @param request HttpServletRequest the HTTP request containing eForm parameters
     * @param response HttpServletResponse the HTTP response for potential streaming operations
     * @return Integer the unique identifier of the newly created electronic document (eDoc)
     * @throws PDFGenerationException if an error occurs during the PDF rendering or document saving process
     */
    public Integer saveEFormAsEDoc(HttpServletRequest request, HttpServletResponse response) throws PDFGenerationException;

    /**
     * Archives the eForm packet as an eDoc using an exact approval for a refused render.
     */
    public Integer saveEFormAsEDoc(HttpServletRequest request, HttpServletResponse response,
            EFormRenderApproval approval) throws PDFGenerationException;

    /**
     * Converts a PDF document to Base64-encoded string representation.
     *
     * <p>This method reads a PDF document from the file system and encodes it as a Base64 string,
     * which is suitable for embedding in JSON/XML payloads, transmitting via web services, or
     * storing in text-based fields. This is commonly used for integration with external healthcare
     * systems such as e-referral platforms, laboratory information systems, and document exchange networks.</p>
     *
     * @param renderedDocument Path the file system path to the PDF document to encode
     * @return String the Base64-encoded representation of the PDF document
     * @throws PDFGenerationException if an error occurs during the file reading or encoding process
     */
    public String convertPDFToBase64(Path renderedDocument) throws PDFGenerationException;

    /**
     * Flattens interactive form fields in a PDF document to make them non-editable.
     *
     * <p>This method converts all interactive form fields (text fields, checkboxes, radio buttons, etc.)
     * in a PDF document into static content, effectively making the document non-editable. This process
     * is important for creating final, immutable versions of clinical documents for archival purposes,
     * preventing accidental modifications to patient health information.</p>
     *
     * <p>Flattening is commonly applied before transmitting documents to external systems or when
     * creating permanent records that must remain unchanged for regulatory compliance.</p>
     *
     * @param pdfPath Path the file system path to the PDF document to flatten
     * @throws PDFGenerationException if an error occurs during the PDF flattening process
     */
    public void flattenPDFFormFields(Path pdfPath) throws PDFGenerationException;
}

	
