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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.channels.FileChannel;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;
import java.util.UUID;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.Logger;
import org.openpdf.text.pdf.PdfReader;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.LocalAddress;
import io.github.carlos_emr.carlos.app.mvc.PageMessages;
import io.github.carlos_emr.carlos.app.mvc.access.RequiresPrivilege;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadRefusedException;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.documentManager.DocumentReportViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.DocumentReviewService;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.EditDocumentViewModelAssembler;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.data.AddEditDocument2Form;
import io.github.carlos_emr.carlos.documentManager.upload.DocumentCreationService;
import io.github.carlos_emr.carlos.documentManager.upload.UploadedDocumentPersister;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.ScheduleNav;
import io.github.carlos_emr.carlos.utility.SessionConstants;

/**
 * Spring MVC controller for adding, uploading, and editing documents in the CARLOS EMR
 * document management system.
 *
 * <p>Exposes three POST-only endpoints protected by {@code _edoc} write privilege:
 * <ul>
 *   <li>{@code /documentManager/UploadInboxDocument} — HTML5 multi-file inbox uploader</li>
 *   <li>{@code /documentManager/addDocument} — standard document upload form</li>
 *   <li>{@code /documentManager/updateDocument} — metadata edit and optional file replacement</li>
 * </ul>
 *
 * <p>All database mutations run inside transactional services ({@link UploadedDocumentPersister},
 * {@link DocumentCreationService}, and {@link DocumentReviewService}), while file I/O remains
 * outside every database transaction. Newly published files are removed only after a confirmed
 * transaction rollback.</p>
 *
 * @see ManageDocumentController
 * @see EDocUtil
 * @see PathValidationUtils
 * @since 2006-07-27
 */
@Controller
public class AddEditDocumentController {
    private static final Logger logger = MiscUtils.getLogger();

    private static final int MAX_SAFE_EXTENSION_LENGTH = 10;
    private static final String PDF_EXTENSION = "pdf";
    private static final byte[] PDF_HEADER = new byte[] {'%', 'P', 'D', 'F', '-'};
    private static final List<String> ALLOWED_MODULES = List.of("demographic", "provider", "providers");
    private static final String UPLOAD_INBOX_PATH = "/documentManager/UploadInboxDocument";
    private static final String VIEW_DOCUMENT_REPORT = "documentManager/documentReport";
    private static final String VIEW_EDIT_DOCUMENT = "documentManager/editDocument";
    private static final String VIEW_CLOSE_WINDOW = "forward:/documentManager/closeWindow.html";
    private static final String VIEW_UPLOAD_INPUT = "documentManager/uploadInput";
    private static final String ERROR_NO_WRITE_KEY = "dms.addDocument.errorNoWrite";
    private static final String ERROR_INVALID_FILENAME_KEY = "dms.error.invalidFilename";
    private static final String ERROR_ZERO_SIZE_KEY = "dms.addDocument.errorZeroSize";
    private static final String ERROR_DUPLICATE_KEY = "dms.addDocument.errorDuplicate";
    private static final String ERROR_INVALID_ENTRY_KEY = "dms.addDocument.errorInvalidEntry";
    private static final String ERROR_DESCRIPTION_TOO_LONG = "desctoolong";
    private static final String ERROR_DESCRIPTION_TOO_LONG_KEY = "dms.error.descriptionTooLong";
    private static final String ATTR_DOC_ERRORS = "docerrors";
    private static final String ATTR_COMPLETED_FORM = "completedForm";
    private static final String ATTR_EDIT_DOCUMENT_NO = "editDocumentNo";
    private static final String PARAM_FUNCTION = "function";
    private static final String PARAM_FUNCTION_ID = "functionid";
    private static final String PARAM_CUR_USER = "curUser";
    private static final String PARAM_APPOINTMENT_NO = "appointmentNo";
    private static final String PARAM_PARENT_AJAX_ID = "parentAjaxId";

    private final SecurityInfoManager securityInfoManager;
    private final ProgramManager2 programManager2;
    private final ProviderDao providerDao;
    private final DocumentDao documentDao;
    private final DocumentReviewService documentReviewService;
    private final DocumentCreationService documentCreationService;
    private final UploadedDocumentPersister uploadedDocumentPersister;
    private final DocumentReportViewModelAssembler documentReportAssembler;
    private final EditDocumentViewModelAssembler editDocumentAssembler;

    /**
     * Constructs the controller with its required collaborators.
     *
     * @param securityInfoManager SecurityInfoManager role and patient access enforcement
     * @param programManager2 ProgramManager2 active program lookup for uploads
     * @param providerDao ProviderDao provider existence lookup for inbox routing
     * @param documentDao DocumentDao stored document lookup before replacement file staging
     * @param documentReviewService DocumentReviewService transactional edit and review persistence
     * @param documentCreationService DocumentCreationService transactional creation and DB binary storage
     * @param uploadedDocumentPersister UploadedDocumentPersister two-phase inbox upload persistence
     * @param documentReportAssembler DocumentReportViewModelAssembler building {@code documentReport.jsp} on refusal
     * @param editDocumentAssembler EditDocumentViewModelAssembler building {@code editDocument.jsp} on refusal
     */
    public AddEditDocumentController(SecurityInfoManager securityInfoManager,
            ProgramManager2 programManager2,
            ProviderDao providerDao,
            @Qualifier("documentDao") DocumentDao documentDao,
            DocumentReviewService documentReviewService,
            DocumentCreationService documentCreationService,
            UploadedDocumentPersister uploadedDocumentPersister,
            DocumentReportViewModelAssembler documentReportAssembler,
            EditDocumentViewModelAssembler editDocumentAssembler) {
        this.securityInfoManager = securityInfoManager;
        this.programManager2 = programManager2;
        this.providerDao = providerDao;
        this.documentDao = documentDao;
        this.documentReviewService = documentReviewService;
        this.documentCreationService = documentCreationService;
        this.uploadedDocumentPersister = uploadedDocumentPersister;
        this.documentReportAssembler = documentReportAssembler;
        this.editDocumentAssembler = editDocumentAssembler;
    }

    /**
     * Validated per-request upload metadata extracted from a {@link MultipartFile} without storing
     * any request state on the controller instance.
     */
    record ValidatedUpload(MultipartFile source, File fileBacked, String sanitizedFileName, String contentType) {
    }

    /**
     * Handles HTML5 multi-file inbox uploads. Checks queue authorization before reading the file,
     * writes the file outside any database transaction, persists the document and its module link
     * in one transaction, and routes it to the inbox and queue in a separate transaction.
     *
     * @param docFile MultipartFile primary upload part (takes precedence over {@code filedata})
     * @param filedata MultipartFile legacy HTML5 upload part
     * @param form AddEditDocumentForm bound non-file request fields
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response carrying {@code oscar_error*} headers on refusal
     * @throws IOException if writing the HTTP error response fails
     */
    @PostMapping(UPLOAD_INBOX_PATH)
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    public void uploadInboxDocument(
            @RequestParam(required = false) MultipartFile docFile,
            @RequestParam(required = false) MultipartFile filedata,
            @ModelAttribute AddEditDocumentForm form,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        ResourceBundle props = ResourceBundle.getBundle("oscarResources", LocaleUtils.resolveBundleLocale(request));
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String queueId = request.getParameter("queue");
        Integer parsedQueueId = null;
        if (queueId != null && !"-1".equals(queueId)) {
            if (!IncomingDocumentCapacityResponse.mayUseQueue(securityInfoManager, loggedInInfo, queueId)) {
                sendHtml5UploadError(response, props, HttpServletResponse.SC_FORBIDDEN, "dms.error.queueAccessDenied");
                return;
            }
            parsedQueueId = parseQueueId(queueId);
            if (parsedQueueId == null) {
                sendHtml5UploadError(response, props, HttpServletResponse.SC_BAD_REQUEST, ERROR_INVALID_ENTRY_KEY);
                return;
            }
        }

        Integer appointmentNo = parseAppointmentNo(form.getAppointmentNo());
        if (appointmentNo == null) {
            sendHtml5UploadError(response, props, HttpServletResponse.SC_BAD_REQUEST, ERROR_INVALID_ENTRY_KEY);
            return;
        }

        MultipartFile selected = selectUpload(docFile, filedata);
        if (selected == null) {
            sendHtml5UploadError(response, props, HttpServletResponse.SC_BAD_REQUEST, ERROR_ZERO_SIZE_KEY);
            return;
        }

        ValidatedUpload upload;
        try {
            upload = validateUpload(selected);
        } catch (FileValidationException e) {
            sendHtml5UploadError(response, props, HttpServletResponse.SC_BAD_REQUEST, ERROR_INVALID_FILENAME_KEY);
            return;
        } catch (SecurityException e) {
            logger.error("Invalid uploaded document file: {}", LogSafe.exceptionTrace(e));
            sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
            return;
        }

        long expectedFileSize;
        try {
            expectedFileSize = uploadSize(upload);
        } catch (IOException | SecurityException e) {
            logger.error("Failed to determine uploaded document file size: {}", LogSafe.exceptionTrace(e));
            sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
            return;
        }
        if (expectedFileSize == 0) {
            sendHtml5UploadError(response, props, HttpServletResponse.SC_BAD_REQUEST, ERROR_ZERO_SIZE_KEY);
            return;
        }

        String user = loggedInInfo.getLoggedInProviderNo();
        EDoc newDoc = new EDoc("", "", upload.sanitizedFileName(), "", user, user, nullToEmpty(form.getSource()), 'A',
                UtilDateUtilities.getToday("yyyy-MM-dd"), "", "", "demographic", "-1", 0);
        String storedFileName = newDoc.getFileName();
        newDoc.setDocPublic("0");
        newDoc.setAppointmentNo(appointmentNo);

        ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, user);
        if (pp != null && pp.getProgramId() != null) {
            newDoc.setProgramId(pp.getProgramId().intValue());
        }

        File file;
        try {
            file = writeValidatedUpload(upload, storedFileName, false);
        } catch (FileAlreadyExistsException e) {
            // Logged without the exception: its message contains the destination path and original filename.
            logger.warn("Uploaded document name already taken; asking the user to retry");
            sendHtml5UploadError(response, props, HttpServletResponse.SC_CONFLICT, ERROR_DUPLICATE_KEY);
            return;
        } catch (IOException | RuntimeException e) {
            logger.error("Failed to write uploaded document file: {}", LogSafe.exceptionTrace(e));
            sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
            return;
        }

        if (!isWrittenUploadComplete(file, expectedFileSize)) {
            deleteIncompleteWrittenUpload(file);
            sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
            return;
        }

        int numberOfPages = 0;
        if (storedFileName != null && storedFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            newDoc.setContentType("application/pdf");
            numberOfPages = countNumOfPages(storedFileName);
        }
        newDoc.setNumberOfPages(numberOfPages);

        int docId;
        try {
            // Transaction 1: document + module link. File is not deleted on unconfirmed failure because
            // UploadedDocumentPersister.store does not expose rollback confirmation.
            docId = uploadedDocumentPersister.store(newDoc);
        } catch (RuntimeException e) {
            logger.error("Failed to persist uploaded document record: {}", LogSafe.exceptionTrace(e));
            sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
            return;
        }

        LogAction.addLog(user, LogConst.ADD, LogConst.CON_DOCUMENT, String.valueOf(docId), request.getRemoteAddr());

        String providerId = request.getParameter("providers");
        String routedProvider = providerId != null ? existingProviderOrUnassigned(providerId) : null;
        if (routedProvider != null || parsedQueueId != null) {
            try {
                // Transaction 2: inbox routing (strict) + queue link.
                uploadedDocumentPersister.route(docId, routedProvider, parsedQueueId);
            } catch (RuntimeException e) {
                logger.error("Failed to route uploaded document {}: {}", docId, LogSafe.exceptionTrace(e));
                sendHtml5UploadError(response, props, ERROR_NO_WRITE_KEY);
                return;
            }
        }
        if (parsedQueueId != null) {
            // nosemgrep: tainted-session-from-http-request -- queueId validated via Integer.parseInt and canonicalized to numeric string; stored after successful DAO operation
            request.getSession().setAttribute("preferredQueue", String.valueOf(parsedQueueId)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): parsedQueueId is Integer-validated queue ID
        }
    }

    /**
     * Handles standard document uploads from {@code addDocument.jsp}. Redirects back to
     * {@code ViewDocumentReport} on success or re-renders the report with {@code docerrors}
     * and {@code completedForm} on refusal.
     *
     * @param docFile MultipartFile primary upload part (takes precedence over {@code filedata})
     * @param filedata MultipartFile secondary upload part
     * @param form AddEditDocumentForm bound non-file request fields
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response for post-add redirect
     * @return String logical view name on refusal, or {@code null} after redirect
     * @throws IOException if sending the redirect fails
     */
    @PostMapping("/documentManager/addDocument")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    @SuppressFBWarnings(value = {"UNVALIDATED_REDIRECT", "IMPROPER_UNICODE"},
            justification = "Redirects are same-origin application paths; Locale.ROOT module folding uses a closed ASCII allowlist and rejects all non-matching tokens")
    public String addDocument(
            @RequestParam(required = false) MultipartFile docFile,
            @RequestParam(required = false) MultipartFile filedata,
            @ModelAttribute AddEditDocumentForm form,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (isEmptyPost(form, docFile, filedata)) {
            return emptyTooLargeResult(request);
        }

        // Match the report's closed module allowlist, preventing database collation aliases
        // from bypassing the demographic authorization branch.
        String module = nullToEmpty(form.getFunction()).trim().toLowerCase(Locale.ROOT);
        if (!ALLOWED_MODULES.contains(module)) {
            throw new SecurityException("Invalid document target module");
        }
        form.setFunction(module);
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        if ("demographic".equals(module)) {
            IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(securityInfoManager,
                    loggedInInfo, form.getFunctionId() == null ? null : form.getFunctionId().trim());
        }

        if (persistNewDocument(docFile, filedata, form, module, loggedInInfo, request)) {
            response.sendRedirect(buildAddSuccessRedirect(request, form, module));
            return null;
        }
        AddEditDocument2Form retry = submittedForm(form);
        request.setAttribute(ATTR_COMPLETED_FORM, retry);
        request.setAttribute(PARAM_FUNCTION, module);
        request.setAttribute(PARAM_FUNCTION_ID, nullToEmpty(form.getFunctionId()));
        request.setAttribute(PARAM_PARENT_AJAX_ID, nullToEmpty(form.getParentAjaxId()));
        request.setAttribute(PARAM_CUR_USER, nullToEmpty(form.getCurUser()));
        request.setAttribute(PARAM_APPOINTMENT_NO, nullToEmpty(form.getAppointmentNo()));
        @SuppressWarnings("unchecked")
        Hashtable<String, String> docErrors = request.getAttribute(ATTR_DOC_ERRORS) instanceof Hashtable<?, ?> map
                ? (Hashtable<String, String>) map : null;
        DocumentReportViewModelAssembler.Criteria criteria = new DocumentReportViewModelAssembler.Criteria(
                request.getContextPath(),
                module,
                nullToEmpty(form.getFunctionId()),
                request.getParameter("view"),
                request.getParameter("viewstatus"),
                nullToEmpty(form.getAppointmentNo()),
                "add",
                request.getParameter("defaultDocType"),
                nullToEmpty(form.getParentAjaxId()),
                request.getParameter("updateParent"),
                ScheduleNav.isActive(request),
                retry,
                docErrors,
                null);
        request.setAttribute("page", documentReportAssembler.assemble(
                loggedInInfo, LocaleUtils.resolveBundleLocale(request), criteria));
        return VIEW_DOCUMENT_REPORT;
    }

    /**
     * Handles metadata updates and optional file replacement from {@code editDocument.jsp}.
     * Deletes a newly written replacement file only when transaction rollback is confirmed.
     *
     * @param docFile MultipartFile optional replacement upload part (takes precedence over {@code filedata})
     * @param filedata MultipartFile optional legacy replacement upload part
     * @param form AddEditDocumentForm bound non-file request fields including {@code documentNo}
     * @param request HttpServletRequest the current request
     * @param response HttpServletResponse the response for 400 error on invalid {@code documentNo}
     * @return String logical view name, or {@code null} after sending 400
     * @throws IOException if sending the 400 response fails
     */
    @PostMapping("/documentManager/updateDocument")
    @RequiresPrivilege(value = "_edoc", level = SecurityInfoManager.WRITE)
    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    public String updateDocument(
            @RequestParam(required = false) MultipartFile docFile,
            @RequestParam(required = false) MultipartFile filedata,
            @ModelAttribute AddEditDocumentForm form,
            HttpServletRequest request,
            HttpServletResponse response) throws IOException {
        if (isEmptyPost(form, docFile, filedata)) {
            return emptyTooLargeResult(request);
        }

        String documentNo = nullToEmpty(form.getDocumentNo()).trim();
        if (!IncomingDocumentCapacityResponse.positiveId(documentNo)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "invalid documentNo");
            return null;
        }

        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        // Outside the form-error catch: a denied source must never render its edit JSP or reach
        // content, reviewer, audit or metadata mutations.
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager, loggedInInfo, documentNo);

        Hashtable<String, String> errors = new Hashtable<>();
        IncomingDocumentMutationLock.Lease sourceLease = null;
        File publishedReplacement = null;
        boolean attemptedSave = false;
        boolean rollbackConfirmed = false;

        try {
            String docDesc = nullToEmpty(form.getDocDesc());
            String docType = nullToEmpty(form.getDocType());
            if (docDesc.isEmpty()) {
                errors.put("descmissing", "dms.error.descriptionInvalid");
                throw new FormRejectedException();
            }
            if (!descriptionFits(docDesc)) {
                errors.put(ERROR_DESCRIPTION_TOO_LONG, ERROR_DESCRIPTION_TOO_LONG_KEY);
                throw new FormRejectedException();
            }
            if (docType.isEmpty()) {
                errors.put("typemissing", "dms.error.typeMissing");
                throw new FormRejectedException();
            }

            Document storedBeforeUpload = documentDao.find(Integer.parseInt(documentNo));
            if (storedBeforeUpload == null || storedBeforeUpload.getStatus() == 'D') {
                throw new DocumentReviewService.MissingDocument();
            }

            String fileName = "";
            boolean updateFileContent = false;
            ValidatedUpload validatedUpload = null;
            if (CarlosProperties.getInstance().getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true")) {
                MultipartFile selected = selectUpload(docFile, filedata);
                if (hasUploadCandidate(selected)) {
                    try {
                        validatedUpload = validateUpload(selected);
                    } catch (FileValidationException e) {
                        errors.put("filenameinvalid", ERROR_INVALID_FILENAME_KEY);
                        throw e;
                    }
                    fileName = validatedUpload.sanitizedFileName();
                    updateFileContent = true;
                }
            }

            if (updateFileContent && uploadSize(validatedUpload) == 0) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException("Uploaded document is empty");
            }

            boolean reviewRequested = form.getReviewDoc() || form.isExtraReviewDoc();
            if (reviewRequested || updateFileContent) {
                if (!StoredDocumentRevision.valid(request.getParameter("contentRevision"))) {
                    throw new DocumentReviewService.Conflict();
                }
                if (storedBeforeUpload.getStatus() != 'H') {
                    try {
                        File directory = PathValidationUtils.validateConfiguredDirectory(
                                CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
                        sourceLease = IncomingDocumentMutationLock.acquire(
                                StoredDocumentRevision.resolveStoredChild(directory, storedBeforeUpload.getDocfilename()),
                                directory);
                    } catch (IOException | SecurityException unavailable) {
                        errors.put("sourceunavailable", "documentMutation.sourceUnavailable");
                        throw new FileNotFoundException("Stored document source is unavailable");
                    }
                }
                documentReviewService.requireContent(storedBeforeUpload, request.getParameter("contentRevision"));
            }

            // Posted reviewer fields describe the page as loaded and are never stored:
            // DocumentReviewService derives the reviewer from the locked row and session actor.
            String reviewerId = filled(form.getReviewerId()) ? form.getReviewerId() : "";
            String reviewDateTime = filled(form.getReviewDateTime()) ? form.getReviewDateTime() : "";

            EDoc newDoc = new EDoc(docDesc, docType, fileName, "", nullToEmpty(form.getDocCreator()),
                    nullToEmpty(form.getResponsibleId()), nullToEmpty(form.getSource()), 'A',
                    nullToEmpty(form.getObservationDate()), reviewerId, reviewDateTime,
                    nullToEmpty(form.getFunction()), nullToEmpty(form.getFunctionId()));
            newDoc.setSourceFacility(nullToEmpty(form.getSourceFacility()));
            newDoc.setDocId(documentNo);
            newDoc.setDocPublic(nullToEmpty(form.getDocPublic()));
            Integer appointmentNo = parseAppointmentNo(form.getAppointmentNo());
            if (appointmentNo == null) {
                errors.put("savefailure", "dms.error.saveFailed");
                throw new FormRejectedException();
            }
            newDoc.setAppointmentNo(appointmentNo);
            newDoc.setDocClass(nullToEmpty(form.getDocClass()));
            newDoc.setDocSubClass(nullToEmpty(form.getDocSubClass()));
            newDoc.setAbnormal(nullToEmpty(form.getAbnormal()));
            newDoc.setReceivedDate(nullToEmpty(form.getReceivedDate()));
            String programIdStr = (String) request.getSession().getAttribute(SessionConstants.CURRENT_PROGRAM_ID);
            if (programIdStr != null) {
                newDoc.setProgramId(Integer.valueOf(programIdStr));
            }

            if (updateFileContent) {
                ValidatedUpload uploadForUpdate = Objects.requireNonNull(validatedUpload, "validatedUpload");
                long expectedFileSize = uploadSize(uploadForUpdate);
                if (expectedFileSize == 0) {
                    errors.put("uploaderror", "dms.error.uploadError");
                    throw new FileNotFoundException("Uploaded document is empty");
                }
                try {
                    fileName = replacementFileName(newDoc.getFileName());
                    newDoc.setFileName(fileName);
                } catch (FileValidationException e) {
                    errors.put("filenameinvalid", ERROR_INVALID_FILENAME_KEY);
                    throw e;
                }
                File writtenFile;
                try {
                    writtenFile = writeValidatedUpload(uploadForUpdate, fileName, false);
                    publishedReplacement = writtenFile;
                } catch (IOException | RuntimeException e) {
                    errors.put("uploaderror", "dms.error.uploadError");
                    throw e;
                }
                if (!isWrittenUploadComplete(writtenFile, expectedFileSize)) {
                    deleteIncompleteWrittenUpload(writtenFile);
                    publishedReplacement = null;
                    errors.put("uploaderror", "dms.error.uploadError");
                    throw new IOException("Failed to write uploaded document");
                }
                newDoc.setContentType(uploadForUpdate.contentType());
                if (fileName != null && fileName.regionMatches(true, fileName.length() - 4, ".pdf", 0, 4)) {
                    newDoc.setContentType("application/pdf");
                    newDoc.setNumberOfPages(countNumOfPages(fileName));
                }
            }

            attemptedSave = true;
            documentReviewService.edit(
                    loggedInInfo, newDoc, reviewRequested, updateFileContent, false,
                    request.getParameter("contentRevision"), request.getParameter("metadataRevision"));
            publishedReplacement = null;
            return VIEW_CLOSE_WINDOW;
        } catch (DocumentReviewService.SaveFailure failure) {
            rollbackConfirmed = failure.rollbackConfirmed();
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException denied) {
                throw denied;
            }
            errors.put(cause instanceof DocumentReviewService.MissingDocument ? "documentmissing" : "savefailure",
                    cause instanceof DocumentReviewService.MissingDocument
                            ? "dms.error.documentMissing"
                            : cause instanceof DocumentReviewService.Conflict
                                    ? "dms.error.documentChanged"
                                    : rollbackConfirmed ? "dms.error.saveFailed" : "dms.error.saveUnconfirmed");
            logger.error("Document save failed: {}", LogSafe.exceptionTrace(cause));
            return editFailureResult(request, form, documentNo, errors);
        } catch (DocumentReviewService.Conflict _) {
            errors.put("sourcechanged", "dms.error.documentChanged");
            return editFailureResult(request, form, documentNo, errors);
        } catch (DocumentReviewService.MissingDocument _) {
            errors.put("documentmissing", "dms.error.documentMissing");
            return editFailureResult(request, form, documentNo, errors);
        } catch (FileValidationException | FileNotFoundException | FormRejectedException _) {
            return editFailureResult(request, form, documentNo, errors);
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception e) {
            if (errors.isEmpty()) {
                errors.put("savefailure", "dms.error.saveFailed");
            }
            logger.error("Failed to edit document: {}", LogSafe.exceptionTrace(e));
            return editFailureResult(request, form, documentNo, errors);
        } finally {
            if (publishedReplacement != null && (!attemptedSave || rollbackConfirmed)) {
                deleteIncompleteWrittenUpload(publishedReplacement);
            }
            if (sourceLease != null) {
                sourceLease.close();
            }
        }
    }

    /**
     * Answers multipart refusals raised before a handler runs. The HTML5 inbox uploader reads
     * {@code oscar_error*} headers on status &gt;= 400; browser forms render {@code uploadInput.jsp}.
     *
     * @param refused UploadRefusedException refusal details from the multipart parser
     * @param messages PageMessages localized message collector
     * @param request HttpServletRequest the refused request
     * @param response HttpServletResponse the response
     * @return String {@code documentManager/uploadInput} for browser forms, or {@code null} for HTML5 uploads
     * @throws IOException if sending the error response fails
     */
    @ExceptionHandler(UploadRefusedException.class)
    public String handleUploadRefused(UploadRefusedException refused, PageMessages messages,
            HttpServletRequest request, HttpServletResponse response) throws IOException {
        messages.addErrors(refused);
        if (isHtml5UploadRequest(request)) {
            String message = String.join(" ", messages.errors());
            sendHtml5UploadErrorMessage(response, HttpServletResponse.SC_BAD_REQUEST, message);
            return null;
        }
        return VIEW_UPLOAD_INPUT;
    }

    /**
     * Counts the number of pages in a local PDF file using OpenPDF {@link PdfReader}.
     * The file is located in the configured {@code DOCUMENT_DIR}.
     *
     * @param fileName String the PDF filename (relative to {@code DOCUMENT_DIR})
     * @return int the number of pages, or 0 if the file cannot be read
     */
    public static int countNumOfPages(String fileName) {
        int numOfPage = 0;
        File documentDir = new File(CarlosProperties.getInstance().getDocumentDirectory());
        File validatedFile;
        try {
            validatedFile = PathValidationUtils.validatePath(fileName, documentDir);
        } catch (SecurityException e) {
            logger.error("Invalid PDF page count file path: {}", LogSafe.exceptionTrace(e));
            return numOfPage;
        }

        Path filePath = validatedFile.toPath().normalize().toAbsolutePath();
        if (!Files.isRegularFile(filePath)) {
            return numOfPage;
        }

        try (PdfReader reader = new PdfReader(filePath.toString())) {
            numOfPage = reader.getNumberOfPages();
        } catch (IOException e) {
            logger.error("Failed to count document pages: {}", LogSafe.exceptionTrace(e));
        }
        return numOfPage;
    }

    /**
     * ASCII upload names must fit both the filesystem component and {@code docfilename VARCHAR(255)}.
     *
     * @param original String the initial generated filename
     * @return String a unique, validated replacement filename fitting within 255 characters
     */
    static String replacementFileName(String original) {
        String name = PathValidationUtils.validateGeneratedFileName(original);
        // Refile readers remove the historic fourteen-digit upload timestamp.
        // Keep it first, with the unique component in the retained portion.
        String datePrefix = name.matches("[0-9]{14}.+") ? name.substring(0, 14) : "";
        if (!datePrefix.isEmpty()) {
            name = name.substring(14);
        }
        String prefix = datePrefix + UUID.randomUUID() + "-";
        int remaining = 255 - prefix.length();
        if (name.length() > remaining) {
            int extensionStart = name.lastIndexOf('.');
            String suffix = extensionStart >= 0 && extensionStart < name.length() - 1
                    ? name.substring(extensionStart) : "";
            if (suffix.length() >= remaining) {
                throw new FileValidationException(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            }
            name = name.substring(0, remaining - suffix.length()) + suffix;
        }
        return PathValidationUtils.validateGeneratedFileName(prefix + name);
    }

    /**
     * Writes an uploaded file to the local document storage directory, replacing any existing
     * destination atomically.
     *
     * @param is InputStream the input stream of the file content to write
     * @param fileName String the target filename (relative to {@code DOCUMENT_DIR})
     * @return File the written file
     * @throws Exception if validation or writing fails
     */
    public static File writeLocalFile(InputStream is, String fileName) throws Exception {
        return writeLocalFile(is, fileName, true);
    }

    /**
     * Writes an uploaded file to the local document storage directory, optionally replacing an
     * existing destination file. Contents are staged in a sibling temp file, synced, and
     * published atomically.
     *
     * @param is InputStream the input stream of the file content to write
     * @param fileName String the target filename (relative to {@code DOCUMENT_DIR})
     * @param replaceExisting boolean true when an existing destination may be replaced
     * @return File the written file
     * @throws Exception if validation, staging, syncing, or atomic publication fails
     */
    public static File writeLocalFile(InputStream is, String fileName, boolean replaceExisting) throws Exception {
        String docDir = CarlosProperties.getInstance().getDocumentDirectory();
        File baseDirFile = new File(docDir);
        File validatedFile = PathValidationUtils.validatePath(fileName, baseDirFile);
        Path savePath = validatedFile.toPath().normalize().toAbsolutePath();
        Path saveParent = savePath.getParent();
        if (saveParent == null) {
            throw new IOException("Document destination parent is missing");
        }

        Files.createDirectories(saveParent);
        if (!replaceExisting && Files.exists(savePath)) {
            throw new FileAlreadyExistsException(savePath.toString());
        }

        Path tempPath = null;
        try {
            tempPath = Files.createTempFile(saveParent, "document-upload-", ".tmp");
            writeUploadContents(is, tempPath);
            moveUploadedFile(tempPath, savePath, replaceExisting);
        } catch (Exception e) {
            if (tempPath != null) {
                deleteTempFile(tempPath, e);
            }
            throw e;
        }

        return savePath.toFile();
    }

    /**
     * Stores the binary contents of a document file in the database via
     * {@link DocumentCreationService#storeDocumentInDatabase(byte[], int)}. File bytes are read
     * outside the database transaction.
     *
     * @param file File the document file to store
     * @param documentNo Integer the document number to associate the storage record with
     * @return int the generated storage record ID, or 0 if an error occurred
     */
    public int storeDocumentInDatabase(File file, Integer documentNo) {
        try {
            byte[] fileContents = Files.readAllBytes(file.toPath());
            return documentCreationService.storeDocumentInDatabase(fileContents, documentNo);
        } catch (Exception e) {
            logger.error("Failed to store document file in database: {}", LogSafe.exceptionTrace(e));
            return 0;
        }
    }

    /**
     * Selects {@code docFile} over {@code filedata} when both are supplied.
     *
     * @param docFile MultipartFile primary upload part
     * @param filedata MultipartFile secondary upload part
     * @return MultipartFile the selected upload, or {@code null} if neither was supplied
     */
    static MultipartFile selectUpload(MultipartFile docFile, MultipartFile filedata) {
        return docFile != null ? docFile : filedata;
    }

    /**
     * Validates an uploaded file and resolves its sanitized storage filename without keeping
     * any state on the controller.
     *
     * @param upload MultipartFile the selected upload part
     * @return ValidatedUpload validated upload metadata
     */
    ValidatedUpload validateUpload(MultipartFile upload) {
        File validatedFile = null;
        if (upload instanceof UploadedFile fileBacked) {
            validatedFile = PathValidationUtils.validateUpload(resolveUploadedContentFile(fileBacked));
        }
        String sanitizedFileName = resolveSanitizedUploadedFileName(upload, validatedFile, upload.getOriginalFilename());
        return new ValidatedUpload(upload, validatedFile, sanitizedFileName, upload.getContentType());
    }

    /**
     * Copies all submitted non-file fields into an {@link AddEditDocument2Form} for re-rendering
     * {@code addDocument.jsp} or {@code editDocument.jsp} after a refused POST.
     *
     * @param form AddEditDocumentForm the submitted form
     * @return AddEditDocument2Form populated retry bean with null strings coalesced to empty
     */
    AddEditDocument2Form submittedForm(AddEditDocumentForm form) {
        AddEditDocument2Form retry = new AddEditDocument2Form();
        retry.setFunction(nullToEmpty(form.getFunction()));
        retry.setFunctionId(nullToEmpty(form.getFunctionId()));
        retry.setDocType(nullToEmpty(form.getDocType()));
        retry.setDocClass(nullToEmpty(form.getDocClass()));
        retry.setDocSubClass(nullToEmpty(form.getDocSubClass()));
        retry.setDocDesc(nullToEmpty(form.getDocDesc()));
        retry.setDocCreator(nullToEmpty(form.getDocCreator()));
        retry.setResponsibleId(nullToEmpty(form.getResponsibleId()));
        retry.setSource(nullToEmpty(form.getSource()));
        retry.setSourceFacility(nullToEmpty(form.getSourceFacility()));
        retry.setAppointmentNo(nullToEmpty(form.getAppointmentNo()));
        retry.setObservationDate(nullToEmpty(form.getObservationDate()));
        retry.setContentDateTime(nullToEmpty(form.getContentDateTime()));
        retry.setDocPublic(nullToEmpty(form.getDocPublic()));
        retry.setReviewerId(nullToEmpty(form.getReviewerId()));
        retry.setReviewDateTime(nullToEmpty(form.getReviewDateTime()));
        retry.setHtml(nullToEmpty(form.getHtml()));
        retry.setRestrictToProgram(form.isRestrictToProgram());
        retry.setReceivedDate(nullToEmpty(form.getReceivedDate()));
        retry.setAbnormal(nullToEmpty(form.getAbnormal()));
        retry.setExtraReviewerId(nullToEmpty(form.getExtraReviewerId()));
        retry.setExtraReviewDoc(form.isExtraReviewDoc());
        return retry;
    }

    @SuppressFBWarnings(value = "IMPROPER_UNICODE",
            justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean persistNewDocument(MultipartFile docFile, MultipartFile filedata, AddEditDocumentForm form,
            String module, LoggedInInfo loggedInInfo, HttpServletRequest request) {
        Hashtable<String, String> errors = new Hashtable<>();
        File writtenFile = null;
        boolean creationAttempted = false;
        boolean rollbackConfirmed = false;
        try {
            String docDesc = nullToEmpty(form.getDocDesc());
            String docType = nullToEmpty(form.getDocType());
            if (docDesc.isEmpty() || "Enter Title".equals(docDesc)) {
                errors.put("descmissing", "dms.error.descriptionInvalid");
                throw new FormRejectedException();
            }
            if (!descriptionFits(docDesc)) {
                errors.put(ERROR_DESCRIPTION_TOO_LONG, ERROR_DESCRIPTION_TOO_LONG_KEY);
                throw new FormRejectedException();
            }
            if (docType.isEmpty()) {
                errors.put("typemissing", "dms.error.typeMissing");
                throw new FormRejectedException();
            }
            Integer appointmentNo = parseAppointmentNo(form.getAppointmentNo());
            if (appointmentNo == null) {
                errors.put("appointmentinvalid", ERROR_INVALID_ENTRY_KEY);
                throw new FormRejectedException();
            }

            MultipartFile selected = selectUpload(docFile, filedata);
            if (selected == null) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException();
            }

            ValidatedUpload upload;
            try {
                upload = validateUpload(selected);
            } catch (FileValidationException e) {
                errors.put("filenameinvalid", ERROR_INVALID_FILENAME_KEY);
                throw e;
            }

            long expectedFileSize = uploadSize(upload);
            if (expectedFileSize == 0) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException();
            }

            String moduleId = nullToEmpty(form.getFunctionId()).trim();
            String docCreator = nullToEmpty(form.getDocCreator());
            EDoc newDoc = new EDoc(docDesc, docType, upload.sanitizedFileName(), "", docCreator,
                    nullToEmpty(form.getResponsibleId()), nullToEmpty(form.getSource()), 'A',
                    nullToEmpty(form.getObservationDate()), "", "", module, nullToEmpty(form.getFunctionId()));
            newDoc.setDocPublic(nullToEmpty(form.getDocPublic()));
            newDoc.setAppointmentNo(appointmentNo);
            newDoc.setDocClass(nullToEmpty(form.getDocClass()));
            newDoc.setDocSubClass(nullToEmpty(form.getDocSubClass()));

            String storedFileName = newDoc.getFileName();
            try {
                writtenFile = writeValidatedUpload(upload, storedFileName, false);
            } catch (IOException | RuntimeException e) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw e;
            }
            if (!isWrittenUploadComplete(writtenFile, expectedFileSize)) {
                deleteIncompleteWrittenUpload(writtenFile);
                writtenFile = null;
                errors.put("uploaderror", "dms.error.uploadError");
                throw new IOException("Failed to write uploaded document");
            }

            newDoc.setContentType(upload.contentType());
            if (storedFileName != null && storedFileName.regionMatches(true, storedFileName.length() - 4, ".pdf", 0, 4)) {
                newDoc.setContentType("application/pdf");
                newDoc.setNumberOfPages(countNumOfPages(storedFileName));
            }

            ProgramProvider pp = programManager2.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                newDoc.setProgramId(pp.getProgramId().intValue());
            }

            newDoc.setRestrictToProgram(form.isRestrictToProgram() || "on".equals(request.getParameter("restrictToProgram")));
            newDoc.setAppointmentNo(appointmentNo);

            DocumentCreationService.ChartNoteRequest chartNote = null;
            if ("demographic".equals(module)) {
                HttpSession session = request.getSession();
                String userNo = (String) session.getAttribute("user");
                String programNo = new EctProgram(session).getProgram(userNo);
                Date now = EDocUtil.getDmsDateTimeAsDate();
                chartNote = new DocumentCreationService.ChartNoteRequest(
                        moduleId, programNo, docCreator, now, newDoc.getObservationDate(), newDoc.getDescription());
            }

            creationAttempted = true;
            String docNo = documentCreationService.createDocument(newDoc, module, docType, chartNote);
            writtenFile = null;

            if ("demographic".equals(module)) {
                LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT,
                        docNo, request.getRemoteAddr(), moduleId);
            } else {
                LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT,
                        docNo, request.getRemoteAddr());
            }
            return true;
        } catch (DocumentCreationService.CreationFailure failure) {
            rollbackConfirmed = failure.rollbackConfirmed();
            errors.put("savefailure", rollbackConfirmed ? "dms.error.saveFailed" : "dms.error.saveUnconfirmed");
            logger.error("Failed to add uploaded document: {}", LogSafe.exceptionTrace(failure.getCause()));
            request.setAttribute(ATTR_DOC_ERRORS, errors);
            return false;
        } catch (FileValidationException | FileNotFoundException | FormRejectedException _) {
            request.setAttribute(ATTR_DOC_ERRORS, errors);
            return false;
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception e) {
            if (errors.isEmpty()) {
                errors.put("savefailure", "dms.error.saveFailed");
            }
            logger.error("Failed to add uploaded document: {}", LogSafe.exceptionTrace(e));
            request.setAttribute(ATTR_DOC_ERRORS, errors);
            return false;
        } finally {
            if (writtenFile != null && (!creationAttempted || rollbackConfirmed)) {
                deleteIncompleteWrittenUpload(writtenFile);
            }
        }
    }

    private String emptyTooLargeResult(HttpServletRequest request) {
        Hashtable<String, String> errors = new Hashtable<>();
        errors.put("uploaderror", "dms.error.uploadError");
        request.setAttribute(ATTR_DOC_ERRORS, errors);
        request.setAttribute(ATTR_EDIT_DOCUMENT_NO, "");
        request.setAttribute("page", editDocumentAssembler.assemble(
                LoggedInInfo.getLoggedInInfoFromSession(request), "", "", "", null, errors, null, "", ""));
        return VIEW_EDIT_DOCUMENT;
    }

    private String editFailureResult(HttpServletRequest request, AddEditDocumentForm form,
            String documentNo, Hashtable<String, String> errors) {
        AddEditDocument2Form retry = submittedForm(form);
        request.setAttribute(ATTR_DOC_ERRORS, errors);
        request.setAttribute(ATTR_EDIT_DOCUMENT_NO, documentNo);
        request.setAttribute(ATTR_COMPLETED_FORM, retry);
        request.setAttribute("page", editDocumentAssembler.assemble(
                LoggedInInfo.getLoggedInInfoFromSession(request),
                documentNo,
                nullToEmpty(form.getFunction()),
                nullToEmpty(form.getFunctionId()),
                retry,
                errors,
                null,
                request.getParameter("contentRevision"),
                request.getParameter("metadataRevision")));
        return VIEW_EDIT_DOCUMENT;
    }

    private String buildAddSuccessRedirect(HttpServletRequest request, AddEditDocumentForm form, String module) {
        LocalAddress redirect = LocalAddress.of("/documentManager/ViewDocumentReport")
                .with("docerrors", "docerrors")
                .with(PARAM_FUNCTION, module)
                .with(PARAM_FUNCTION_ID, nullToEmpty(form.getFunctionId()))
                .with(PARAM_APPOINTMENT_NO, nullToEmpty(form.getAppointmentNo()));
        if (filled(form.getParentAjaxId())) {
            redirect.with(PARAM_PARENT_AJAX_ID, form.getParentAjaxId())
                    .with("updateParent", "true");
        }
        if (ScheduleNav.isActive(request)) {
            redirect.with(ScheduleNav.PARAM, ScheduleNav.ENABLED);
        }
        return request.getContextPath() + redirect;
    }

    private String existingProviderOrUnassigned(String providerNo) {
        if (CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO.equals(providerNo)
                || providerDao.getProvider(providerNo) != null) {
            return providerNo;
        }
        logger.warn("Uploaded document names a provider that does not exist; filing it as unassigned");
        return CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO;
    }

    private static boolean isEmptyPost(AddEditDocumentForm form, MultipartFile docFile, MultipartFile filedata) {
        return !filled(form.getDocumentNo())
                && !filled(form.getFunction())
                && !filled(form.getFunctionId())
                && !filled(form.getDocDesc())
                && !filled(form.getDocType())
                && docFile == null
                && filedata == null;
    }

    private static boolean hasUploadCandidate(MultipartFile selected) {
        if (selected == null) {
            return false;
        }
        if (selected instanceof UploadedFile fileBacked) {
            Object content = fileBacked.getContent();
            return !(content instanceof File file) || file.exists();
        }
        return true;
    }

    private static boolean descriptionFits(String docDesc) {
        return Document.descriptionFits(nullToEmpty(docDesc).trim());
    }

    private static Integer parseQueueId(String queueId) {
        try {
            return Integer.parseInt(queueId.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Integer parseAppointmentNo(String appointmentNo) {
        if (appointmentNo == null || appointmentNo.trim().isEmpty()) {
            return 0;
        }
        try {
            int parsed = Integer.parseInt(appointmentNo.trim());
            return parsed >= 0 ? parsed : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static void writeUploadContents(InputStream is, Path tempPath) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(tempPath.toFile())) {
            byte[] buf = new byte[128 * 1024];
            int bytesRead;
            while ((bytesRead = is.read(buf)) != -1) {
                fos.write(buf, 0, bytesRead);
            }
            fos.getFD().sync();
        }
    }

    private static void moveUploadedFile(Path tempPath, Path savePath, boolean replaceExisting) throws IOException {
        if (replaceExisting) {
            Files.move(tempPath, savePath, StandardCopyOption.ATOMIC_MOVE);
            return;
        }
        // Sibling staging and final names share a filesystem. Creating a link is an atomic
        // no-clobber publication even when another writer wins after an existence check.
        Files.createLink(savePath, tempPath);
        try {
            try (FileChannel directory = FileChannel.open(savePath.getParent(), StandardOpenOption.READ)) {
                directory.force(true);
            }
            Files.delete(tempPath);
        } catch (IOException failure) {
            try {
                Files.delete(savePath);
            } catch (IOException cleanup) {
                failure.addSuppressed(cleanup);
            }
            throw failure;
        }
    }

    private static void deleteTempFile(Path tempPath, Exception originalError) {
        try {
            Files.deleteIfExists(tempPath);
        } catch (IOException deleteError) {
            originalError.addSuppressed(deleteError);
        }
    }

    private String resolveSanitizedUploadedFileName(MultipartFile upload, File fileBacked, String originalName) {
        String candidate;
        try {
            candidate = filled(originalName) ? FilenameUtils.getName(originalName) : null;
        } catch (IllegalArgumentException e) {
            throw new FileValidationException(PathValidationUtils.INVALID_FILENAME_MESSAGE, e);
        }
        if (filled(candidate)) {
            return PathValidationUtils.validateFileName(candidate);
        }
        return PathValidationUtils.validateFileName(resolveFallbackUploadFileName(upload, fileBacked, originalName));
    }

    private String resolveFallbackUploadFileName(MultipartFile upload, File fileBacked, String originalName) {
        String fallbackName = MiscUtils.sanitizeFileName(fileBacked != null ? fileBacked.getName() : "upload");
        String safeExtension = safeExtension(originalName);
        if (!filled(safeExtension) && isPdfUpload(upload, fileBacked)) {
            safeExtension = PDF_EXTENSION;
        }
        if (!filled(safeExtension)) {
            return fallbackName;
        }

        String currentExtension = FilenameUtils.getExtension(fallbackName);
        if (safeExtension.equalsIgnoreCase(currentExtension)) {
            return fallbackName;
        }

        String baseName = FilenameUtils.removeExtension(fallbackName);
        String resolvedBaseName = filled(baseName) ? baseName : fallbackName;
        return resolvedBaseName + "." + safeExtension.toLowerCase(Locale.ROOT);
    }

    private String safeExtension(String fileName) {
        if (!filled(fileName)) {
            return "";
        }
        String extension = FilenameUtils.getExtension(FilenameUtils.getName(fileName));
        if (!filled(extension) || extension.length() > MAX_SAFE_EXTENSION_LENGTH) {
            return "";
        }
        return extension.matches("[A-Za-z0-9]+") ? extension : "";
    }

    private boolean isPdfUpload(MultipartFile upload, File fileBacked) {
        try (InputStream inputStream = openUploadStream(upload, fileBacked)) {
            byte[] header = inputStream.readNBytes(PDF_HEADER.length);
            if (header.length != PDF_HEADER.length) {
                return false;
            }
            for (int i = 0; i < PDF_HEADER.length; i++) {
                if (header[i] != PDF_HEADER[i]) {
                    return false;
                }
            }
            return true;
        } catch (IOException e) {
            logger.warn("Failed to read validated upload for PDF header check: {}", LogSafe.exceptionTrace(e));
            return false;
        }
    }

    private static File resolveUploadedContentFile(UploadedFile uploadedFile) {
        Object content = uploadedFile.getContent();
        if (content instanceof File uploadFile) {
            return uploadFile;
        }
        throw new SecurityException("Selected document upload content must be file-backed");
    }

    private File writeValidatedUpload(ValidatedUpload upload, String fileName, boolean replaceExisting)
            throws IOException {
        try (InputStream inputStream = openUploadStream(upload.source(), upload.fileBacked())) {
            return writeLocalFile(inputStream, fileName, replaceExisting);
        } catch (IOException | RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to write uploaded document", e);
        }
    }

    private static InputStream openUploadStream(MultipartFile upload, File fileBacked) throws IOException {
        if (fileBacked != null) {
            return PathValidationUtils.openValidatedUploadInputStream(fileBacked);
        }
        return upload.getInputStream();
    }

    private static long uploadSize(ValidatedUpload upload) throws IOException {
        if (upload.fileBacked() != null) {
            File uploadForSize = PathValidationUtils.validateUpload(upload.fileBacked());
            return Files.size(uploadForSize.toPath()); // codeql[java/path-injection] -- validateUpload restricts to allowed temp dirs immediately before this size read.
        }
        return upload.source().getSize();
    }

    private boolean isWrittenUploadComplete(File writtenFile, long expectedFileSize) {
        try {
            Path writtenPath = resolveWrittenDocumentPath(writtenFile);
            return Files.isRegularFile(writtenPath) && Files.size(writtenPath) == expectedFileSize;
        } catch (Exception e) {
            return false;
        }
    }

    private void deleteIncompleteWrittenUpload(File writtenFile) {
        if (writtenFile == null) {
            return;
        }
        try {
            Path writtenPath = resolveWrittenDocumentPath(writtenFile);
            Files.deleteIfExists(writtenPath); // codeql[java/path-injection] -- writtenPath is constrained to DOCUMENT_DIR by PathValidationUtils.validateExistingPath
        } catch (Exception e) {
            logger.warn("Failed to delete incomplete uploaded document file");
        }
    }

    private Path resolveWrittenDocumentPath(File writtenFile) throws IOException {
        if (writtenFile == null) {
            throw new IOException("Written upload file is missing");
        }
        File documentDir = new File(CarlosProperties.getInstance().getDocumentDirectory());
        File validatedWrittenFile = PathValidationUtils.validateExistingPath(writtenFile, documentDir);
        return validatedWrittenFile.toPath().normalize().toAbsolutePath();
    }

    private static boolean isHtml5UploadRequest(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri != null && uri.endsWith(UPLOAD_INBOX_PATH);
    }

    private void sendHtml5UploadError(HttpServletResponse response,
            ResourceBundle props, String errorKey) throws IOException {
        sendHtml5UploadError(response, props, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, errorKey);
    }

    private void sendHtml5UploadError(HttpServletResponse response,
            ResourceBundle props, int statusCode, String errorKey) throws IOException {
        String message = Objects.requireNonNull(props.getString(errorKey), errorKey);
        sendHtml5UploadErrorMessage(response, statusCode, message);
    }

    private static void sendHtml5UploadErrorMessage(HttpServletResponse response,
            int statusCode, String message) throws IOException {
        // noswfupload reads headers because sendError may render an HTML body. Percent-encoding
        // preserves localized text; keep the printable ASCII fallback for older clients.
        response.setHeader("oscar_error_utf8", SafeEncode.forUriComponent(message));
        response.setHeader("oscar_error", message.replaceAll("[^\\x20-\\x7E]", "?"));
        response.sendError(statusCode, message);
    }

    private static boolean filled(String s) {
        return s != null && !s.trim().isEmpty();
    }

    private static String nullToEmpty(String s) {
        return s == null ? "" : s;
    }

    private static final class FormRejectedException extends RuntimeException {
        private static final long serialVersionUID = 1L;
    }
}
