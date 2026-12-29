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
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Date;
import java.util.Hashtable;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.CarlosProperties;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import io.github.carlos_emr.carlos.PMmodule.dao.ProviderDao;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.app.mvc.CurrentRequest;
import io.github.carlos_emr.carlos.app.mvc.Outcome;
import io.github.carlos_emr.carlos.app.mvc.PageController;
import io.github.carlos_emr.carlos.app.mvc.PageSupport;
import io.github.carlos_emr.carlos.app.mvc.form.FormField;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadReceiver;
import io.github.carlos_emr.carlos.app.mvc.upload.UploadedFile;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNote;
import io.github.carlos_emr.carlos.casemgmt.model.CaseManagementNoteLink;
import io.github.carlos_emr.carlos.casemgmt.service.CaseManagementManager;
import io.github.carlos_emr.carlos.commn.dao.DocumentDao;
import io.github.carlos_emr.carlos.commn.dao.DocumentStorageDao;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.SecRoleDao;
import io.github.carlos_emr.carlos.commn.model.Document;
import io.github.carlos_emr.carlos.commn.model.DocumentStorage;
import io.github.carlos_emr.carlos.commn.model.Provider;
import io.github.carlos_emr.carlos.commn.model.SecRole;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.lab.ca.on.CommonLabResultData;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SafeEncode;
import io.github.carlos_emr.carlos.utility.ScheduleNav;
import io.github.carlos_emr.carlos.utility.SessionConstants;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.MyDateFormat;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.encounter.data.EctProgram;
import io.github.carlos_emr.carlos.util.UtilDateUtilities;

import org.openpdf.text.pdf.PdfReader;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Struts2 action for adding and editing documents in the CARLOS EMR document management system.
 *
 * <p>Handles document upload, metadata editing, file persistence, and page count extraction.
 * Supports both standard form-based uploads and HTML5 multi-file uploads. When a document
 * is added under a patient demographic, a case management note is automatically created
 * to record the event.
 *
 * <p>Security: All operations require the {@code _edoc} write privilege, enforced via
 * {@link SecurityInfoManager}. File paths are validated using {@link PathValidationUtils}
 * to prevent path traversal attacks. Filenames are sanitized before storage.
 *
 * <p>PDF page counting uses OpenPDF {@link PdfReader} to determine the number of pages
 * in uploaded PDF documents.
 *
 * @see ManageDocumentController
 * @see EDocUtil
 * @see PathValidationUtils
 * @since 2006-07-27
 */
@PageController
public class AddEditDocumentController extends PageSupport implements UploadReceiver {
    private static final int MAX_SAFE_EXTENSION_LENGTH = 10;
    private static final String PDF_EXTENSION = "pdf";
    private static final byte[] PDF_HEADER = new byte[] {'%', 'P', 'D', 'F', '-'};
    private static final String ERROR_NO_WRITE_KEY = "dms.addDocument.errorNoWrite";
    private static final String ERROR_ZERO_SIZE_KEY = "dms.addDocument.errorZeroSize";
    private static final String ERROR_DUPLICATE_KEY = "dms.addDocument.errorDuplicate";
    private static final String ERROR_DESCRIPTION_TOO_LONG = "desctoolong";
    private static final String ERROR_DESCRIPTION_TOO_LONG_KEY = "dms.error.descriptionTooLong";
    private static final String PARAM_FUNCTION = "function";
    private static final String PARAM_FUNCTION_ID = "functionid";
    private static final String PARAM_CUR_USER = "curUser";
    private static final String PARAM_APPOINTMENT_NO = "appointmentNo";
    private static final String PARAM_PARENT_AJAX_ID = "parentAjaxId";

    HttpServletRequest request = CurrentRequest.getRequest();
    HttpServletResponse response = CurrentRequest.getResponse();


    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public AddEditDocumentController() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public AddEditDocumentController(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    /**
     * Handles HTML5 multi-file document uploads. Validates file size, saves the file
     * locally, counts PDF pages using OpenPDF, persists the document record, and routes
     * it to the specified provider inbox and queue.
     *
     * @return String null (response is sent directly via HTTP headers)
     * @throws Exception if file write or document persistence fails
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    public String html5MultiUpload() throws Exception {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        if (rejectNonPost()) return NONE;
        String queueId = request.getParameter("queue");
        if (queueId != null && !"-1".equals(queueId)) {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager,
                    LoggedInInfo.getLoggedInInfoFromSession(request), queueId);
        }
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");

        File uploadedDocFile = this.getDocFile();
        if (uploadedDocFile == null) {
            if ("filenameinvalid".equals(docFileBindErrorKey)) {
                response.setHeader("oscar_error", props.getString("dms.error.invalidFilename"));
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, props.getString("dms.error.invalidFilename"));
                return NONE;
            }
            sendHtml5UploadError(props, HttpServletResponse.SC_BAD_REQUEST, ERROR_ZERO_SIZE_KEY);
            return NONE;
        }

        int numberOfPages = 0;
        File validatedSource;
        try {
            validatedSource = PathValidationUtils.validateUpload(uploadedDocFile);
        } catch (SecurityException e) {
            MiscUtils.getLogger().error("Invalid uploaded document file ({})", e.getClass().getSimpleName());
            sendHtml5UploadError(props, ERROR_NO_WRITE_KEY);
            return NONE;
        }

        String fileName;
        try {
            fileName = resolveSanitizedUploadedFileName(validatedSource, this.docFileFileName);
        } catch (FileValidationException e) {
            response.setHeader("oscar_error", props.getString("dms.error.invalidFilename"));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, props.getString("dms.error.invalidFilename"));
            return NONE;
        }
        LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
        String user = loggedInInfo.getLoggedInProviderNo();
        EDoc newDoc = new EDoc("", "", fileName, "", user, user, this.getSource(), 'A', UtilDateUtilities.getToday("yyyy-MM-dd"), "", "", "demographic", "-1", 0);
        String storedFileName = newDoc.getFileName();
        newDoc.setDocPublic("0");
        newDoc.setAppointmentNo(Integer.parseInt(this.getAppointmentNo()));

        // if the document was added in the context of a program
        ProgramManager2 programManager = SpringUtils.getBean(ProgramManager2.class);
        ProgramProvider pp = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
        if (pp != null && pp.getProgramId() != null) {
            newDoc.setProgramId(pp.getProgramId().intValue());
        }

        long expectedFileSize;
        try {
            expectedFileSize = validatedUploadSize(validatedSource);
        } catch (IOException e) {
            MiscUtils.getLogger().error("Failed to determine uploaded document file size ({})", e.getClass().getSimpleName());
            sendHtml5UploadError(props, ERROR_NO_WRITE_KEY);
            return NONE;
        }
        // save local file;
        if (expectedFileSize == 0) {
            sendHtml5UploadError(props, HttpServletResponse.SC_BAD_REQUEST, ERROR_ZERO_SIZE_KEY);
            return NONE;
        }
        // The upload source was validated above; keep all subsequent file I/O scoped to the
        // validated temp file reference and use try-with-resources for explicit stream cleanup.
        File file;
        try {
            file = writeValidatedUpload(validatedSource, storedFileName, false);
        } catch (FileAlreadyExistsException e) {
            // The stored name is the upload's own name prefixed with yyyyMMddHHmmss, so its
            // resolution is one second: two uploads of the same file inside the same second --
            // a double-clicked button, a browser retry -- collide. That is the user's situation
            // to resolve, not a server fault, so it gets 409 and a message that says what to do
            // instead of the generic "File could not be saved" behind a 500.
            //
            // Logged WITHOUT the exception: its message is the destination path, which ends in
            // the uploader's own filename, and scanned clinical documents are routinely named
            // after the patient. A collision is a user-recoverable condition with a single
            // possible cause, so the stack trace adds nothing that would justify writing a
            // potential patient name into the log.
            MiscUtils.getLogger().warn("Uploaded document name already taken; asking the user to retry");
            sendHtml5UploadError(props, HttpServletResponse.SC_CONFLICT, ERROR_DUPLICATE_KEY);
            return NONE;
        } catch (IOException | RuntimeException e) {
            // RuntimeException belongs here too, now that writeValidatedUpload rethrows
            // unwrapped instead of laundering everything into IOException. Without it a
            // FileValidationException -- which extends SecurityException -- escapes to the
            // global securityError mapping, and securityError.jsp sets no status. The XHR
            // client treats anything under 400 as success, so a rejected upload would be
            // reported to the user as "Upload complete".
            MiscUtils.getLogger().error("Failed to write uploaded document file ({})", e.getClass().getSimpleName());
            sendHtml5UploadError(props, ERROR_NO_WRITE_KEY);
            return NONE;
        }

        if (!isWrittenUploadComplete(file, expectedFileSize)) {
            deleteIncompleteWrittenUpload(file);
            sendHtml5UploadError(props, ERROR_NO_WRITE_KEY);
            return NONE;
        }

        if (storedFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            newDoc.setContentType("application/pdf");
            // get number of pages when document is pdf;
            numberOfPages = countNumOfPages(storedFileName);
        }
        newDoc.setNumberOfPages(numberOfPages);
        String doc_no = EDocUtil.addDocumentSQL(newDoc);
        LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT, doc_no, request.getRemoteAddr());
        String providerId = request.getParameter("providers");

        if (providerId != null) { // TODO: THIS NEEDS TO RUN THRU THE lab forwarding rules!
            WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
            ProviderInboxRoutingDao providerInboxRoutingDao = (ProviderInboxRoutingDao) ctx.getBean(ProviderInboxRoutingDao.class);
            providerInboxRoutingDao.addToProviderInbox(existingProviderOrUnassigned(providerId), Integer.parseInt(doc_no), "DOC");
        }
        // add to queuelinkdocument

        if (queueId != null && !queueId.equals("-1")) {
            WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
            QueueDocumentLinkDao queueDocumentLinkDAO = (QueueDocumentLinkDao) ctx.getBean(QueueDocumentLinkDao.class);
            Integer qid = Integer.parseInt(queueId.trim());
            Integer did = Integer.parseInt(doc_no.trim());
            queueDocumentLinkDAO.addActiveQueueDocumentLink(qid, did);
            // nosemgrep: tainted-session-from-http-request -- queueId validated via Integer.parseInt and canonicalized to numeric string; stored after successful DAO operation
            request.getSession().setAttribute("preferredQueue", String.valueOf(qid)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep -- FP (CWE-501): qid is Integer.parseInt-validated queue ID
        }

        return NONE;

    }

    /**
     * The provider whose inbox receives an upload. A document routed to a provider that does not exist would be
     * in nobody's inbox and not among the unassigned documents either, so it is filed as unassigned instead.
     */
    private static String existingProviderOrUnassigned(String providerNo) {
        if (CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO.equals(providerNo)
                || SpringUtils.getBean(ProviderDao.class).getProvider(providerNo) != null) {
            return providerNo;
        }
        MiscUtils.getLogger().warn("Uploaded document names a provider that does not exist; filing it as unassigned");
        return CommonLabResultData.NOT_ASSIGNED_PROVIDER_NO;
    }

    /**
     * Counts the number of pages in a local PDF file using OpenPDF PdfReader.
     * The file is located in the configured DOCUMENT_DIR.
     *
     * @param fileName String the PDF filename (relative to DOCUMENT_DIR)
     * @return int the number of pages, or 0 if the file cannot be read
     */
    public static int countNumOfPages(String fileName) {

        int numOfPage = 0;
        File documentDir = new File(CarlosProperties.getInstance().getDocumentDirectory());
        File validatedFile;
        try {
            validatedFile = PathValidationUtils.validatePath(fileName, documentDir);
        } catch (SecurityException e) {
            MiscUtils.getLogger().error("Invalid PDF page count file path ({})", e.getClass().getSimpleName());
            return numOfPage;
        }

        Path filePath = validatedFile.toPath().normalize().toAbsolutePath();
        if (!Files.isRegularFile(filePath)) {
            return numOfPage;
        }

        try (PdfReader reader = new PdfReader(filePath.toString())) {
            numOfPage = reader.getNumberOfPages();
        } catch (IOException e) {
            MiscUtils.getLogger().error("Failed to count document pages ({})", e.getClass().getSimpleName());
        }
        return numOfPage;
    }

    /**
     * Main Struts2 entry point. Dispatches to {@link #html5MultiUpload()} if the
     * request method parameter is "html5MultiUpload", otherwise delegates to
     * {@link #execute2()} for standard add/edit operations.
     *
     * @return String the Struts2 result name
     * @throws Exception if document processing fails
     */
    @RequestMapping(path = "/documentManager/addEditDocument", method = {RequestMethod.GET, RequestMethod.POST})
    @Outcome(name = "input", view = "/WEB-INF/jsp/documentManager/uploadInput.jsp")
    @Outcome(name = "failAdd", view = "/WEB-INF/jsp/documentManager/documentReport.jsp")
    @Outcome(name = "failEdit", view = "/WEB-INF/jsp/documentManager/editDocument.jsp")
    @Outcome(name = "successEdit", view = "/documentManager/closeWindow.html")
    public String execute() throws Exception {
        if ("html5MultiUpload".equals(request.getParameter("method"))) {
            return html5MultiUpload();
        }
        return execute2();
    }

    /**
     * Handles the standard add/edit document workflow. Routes to add mode, edit mode,
     * or returns a file-size error based on the current mode and function parameters.
     *
     * @return String the Struts2 result name ("failEdit", "failAdd", "successEdit", or NONE)
     * @throws SecurityException if the user lacks _edoc write privilege
     */
    // FindSecBugs UNVALIDATED_REDIRECT: redirect target is a same-origin application path or validated internal path, not an attacker-controlled external URL.
    @SuppressFBWarnings(value = {"UNVALIDATED_REDIRECT", "IMPROPER_UNICODE"}, justification = "Redirects are same-origin application paths; Locale.ROOT module folding uses a closed ASCII allowlist and rejects all non-matching tokens")
    public String execute2() {
        if (rejectNonPost()) return NONE;
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        if (this.getMode().equals("") && this.getFunction().equals("") && this.getFunctionId().equals("")) {
            // file size exceeds the upload limit
            Hashtable errors = new Hashtable();
            errors.put("uploaderror", "dms.error.uploadError");
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", "");
            return "failEdit";
        } else if (this.getMode().equals("add")) {
            // Match the report's closed module allowlist, preventing database
            // collation aliases from bypassing the demographic authorization branch.
            String module = this.getFunction() == null ? "" : this.getFunction().trim().toLowerCase(Locale.ROOT);
            if (!List.of("demographic", "provider", "providers").contains(module)) {
                throw new SecurityException("Invalid document target module");
            }
            this.setFunction(module);
            if ("demographic".equals(module)) {
                IncomingDocumentCapacityResponse.requirePatientDocumentWriteAccess(securityInfoManager,
                        LoggedInInfo.getLoggedInInfoFromSession(request), this.getFunctionId() == null ? null : this.getFunctionId().trim());
            }
            // if add/edit success then send redirect, if failed send a forward (need the formdata and errors hashtables while trying to avoid POSTDATA messages)
            if (addDocument(request)) { // if success
                try {
                    response.sendRedirect(buildAddSuccessRedirect());
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                return NONE;
            } else {
                request.setAttribute(PARAM_FUNCTION, this.getFunction());
                request.setAttribute(PARAM_FUNCTION_ID, this.getFunctionId());
                request.setAttribute(PARAM_PARENT_AJAX_ID, this.getParentAjaxId());
                request.setAttribute(PARAM_CUR_USER, this.getCurUser());
                request.setAttribute(PARAM_APPOINTMENT_NO, this.getAppointmentNo());
                return "failAdd";
            }
        } else {
            return editDocument(request);
        }
    }

    /**
     * Builds the post-add redirect back to the document report.
     *
     * <p>Extracted from {@link #execute2()} to keep that method's cognitive complexity within the
     * project's limit; the query it assembles is unchanged. Every value goes through
     * {@link #appendQueryParameter} so it is URI-component encoded.
     *
     * @return an application-relative redirect target
     */
    private String buildAddSuccessRedirect() {
        StringBuilder redirect = new StringBuilder(
                request.getContextPath() + "/documentManager/ViewDocumentReport");
        redirect.append("?docerrors=docerrors"); // Allows the JSP to check if the document was just submitted
        appendQueryParameter(redirect, PARAM_FUNCTION, this.getFunction());
        appendQueryParameter(redirect, PARAM_FUNCTION_ID, this.getFunctionId());
        appendQueryParameter(redirect, PARAM_APPOINTMENT_NO, this.getAppointmentNo());
        // if we're called with parent ajax id inform jsp that parent needs to be updated
        if (filled(this.getParentAjaxId())) {
            appendQueryParameter(redirect, PARAM_PARENT_AJAX_ID, this.getParentAjaxId());
            appendQueryParameter(redirect, "updateParent", "true");
        }
        // A redirect starts a new request, so the schedule-shell flag the add form posted is gone
        // unless it is re-appended here. Without it the provider lands back on the document list
        // with the navigation header tabs missing.
        if (ScheduleNav.isActive(request)) {
            appendQueryParameter(redirect, ScheduleNav.PARAM, ScheduleNav.ENABLED);
        }
        return redirect.toString();
    }

    /**
     * Adds a new document: validates required fields, saves the uploaded file locally,
     * persists the EDoc record, creates audit log entries, and generates a case management
     * note when the document is linked to a patient demographic.
     *
     * @param request HttpServletRequest the current request for session and parameter access
     * @return boolean true if the document was added successfully, false on validation or I/O error
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private boolean addDocument(HttpServletRequest request) {

        Hashtable errors = new Hashtable();
        try {
            if ((this.getDocDesc().length() == 0) || (this.getDocDesc().equals("Enter Title"))) {
                errors.put("descmissing", "dms.error.descriptionInvalid");
                throw new Exception();
            }
            if (!descriptionFits()) {
                errors.put(ERROR_DESCRIPTION_TOO_LONG, ERROR_DESCRIPTION_TOO_LONG_KEY);
                throw new Exception();
            }
            if (this.getDocType().length() == 0) {
                errors.put("typemissing", "dms.error.typeMissing");
                throw new Exception();
            }
            File docFile = this.getDocFile();
            if (docFile == null) {
                if ("filenameinvalid".equals(docFileBindErrorKey)) {
                    errors.put("filenameinvalid", "dms.error.invalidFilename");
                    throw new FileValidationException("dms.error.invalidFilename");
                }
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException();
            }
            File validatedDocFile = PathValidationUtils.validateUpload(docFile);
            long expectedFileSize = validatedDocFile.length();
            if (expectedFileSize == 0) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException();
            }
            // sanitize the original file name first
            String fileName1;
            try {
                fileName1 = resolveSanitizedUploadedFileName(validatedDocFile, this.docFileFileName);
            } catch (FileValidationException e) {
                errors.put("filenameinvalid", "dms.error.invalidFilename");
                throw e;
            }

            EDoc newDoc = new EDoc(this.getDocDesc(), this.getDocType(), fileName1, "", this.getDocCreator(), this.getResponsibleId(), this.getSource(), 'A', this.getObservationDate(), "", "", this.getFunction(), this.getFunctionId());
            newDoc.setDocPublic(this.getDocPublic());

            newDoc.setAppointmentNo(Integer.parseInt(this.getAppointmentNo()));
            newDoc.setDocClass(this.getDocClass());
            newDoc.setDocSubClass(this.getDocSubClass());
            // get the filename with timestamp prefix from EDoc (after preliminary processing)
            String fileName2 = newDoc.getFileName();

            // save local file
            File writtenFile;
            try {
                writtenFile = writeValidatedUpload(validatedDocFile, fileName2, false);
            } catch (IOException | RuntimeException e) {
                // RuntimeException too, not just IOException: writeValidatedUpload now rethrows
                // RuntimeException (e.g. a SecurityException from the path validator) unwrapped
                // rather than laundering it into IOException, so without this the form path would
                // land in the trailing catch(Exception) with an EMPTY errors map and render
                // failAdd with no message. This method converts every failure to failAdd anyway.
                errors.put("uploaderror", "dms.error.uploadError");
                addActionError(getText("dms.error.uploadError"));
                throw e;
            }
            if (!isWrittenUploadComplete(writtenFile, expectedFileSize)) {
                deleteIncompleteWrittenUpload(writtenFile);
                errors.put("uploaderror", "dms.error.uploadError");
                addActionError(getText("dms.error.uploadError"));
                throw new IOException("Failed to write uploaded document");
            }
            newDoc.setContentType(this.docFileContentType);

            if (fileName2 != null && fileName2.regionMatches(true, fileName2.length() - 4, ".pdf", 0, 4)) {
                newDoc.setContentType("application/pdf");
                int numberOfPages = countNumOfPages(fileName2);
                newDoc.setNumberOfPages(numberOfPages);
            }


            // if the document was added in the context of a program
            ProgramManager2 programManager = SpringUtils.getBean(ProgramManager2.class);
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            ProgramProvider pp = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                newDoc.setProgramId(pp.getProgramId().intValue());
            }

            String restrictToProgramStr = request.getParameter("restrictToProgram");
            newDoc.setRestrictToProgram("on".equals(restrictToProgramStr));

            // if the document was added in the context of an appointment
            if (this.getAppointmentNo() != null && this.getAppointmentNo().length() > 0) {
                newDoc.setAppointmentNo(Integer.parseInt(this.getAppointmentNo()));
            }

            // If a new document type is added, include it in the database to create filters
            if (!EDocUtil.getDoctypes(this.getFunction()).contains(this.getDocType())) {
                EDocUtil.addDocTypeSQL(this.getDocType(), this.getFunction());
            }


            // ---
            String doc_no = EDocUtil.addDocumentSQL(newDoc);
            // add note if document is added under a patient
            String module = this.getFunction().trim();
            String moduleId = this.getFunctionId().trim();
            if (module.equals("demographic")) {
                // Filed onto a chart: the audit row names the patient, so the upload can be found from it.
                LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT, doc_no, request.getRemoteAddr(), moduleId);
            } else {
                LogAction.addLog(LoggedInInfo.getLoggedInInfoFromSession(request).getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT, doc_no, request.getRemoteAddr());
            }
            if (module.equals("demographic")) {// doc is uploaded under a patient, moduleId become demo no.

                Date now = EDocUtil.getDmsDateTimeAsDate();

                // The note names and links the document saved above, not the clinic's newest one:
                // the newest belongs to whoever uploaded last, so two uploads at once put each
                // note on the other patient's document (#6927).
                String savedDescription = newDoc.getDescription();

                CaseManagementNote cmn = new CaseManagementNote();
                cmn.setUpdate_date(now);
                java.sql.Date od1 = MyDateFormat.getSysDate(newDoc.getObservationDate());
                cmn.setObservation_date(od1);
                cmn.setDemographic_no(moduleId);
                HttpSession se = request.getSession();
                String user_no = (String) se.getAttribute("user");
                String prog_no = new EctProgram(se).getProgram(user_no);
                WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(se.getServletContext());
                CaseManagementManager cmm = (CaseManagementManager) ctx.getBean(CaseManagementManager.class);
                cmn.setProviderNo("-1"); // set the providers no to be -1 so the editor appear as 'System'.

                Provider provider = EDocUtil.getProvider(this.getDocCreator());
                String provFirstName = "";
                String provLastName = "";
                if (provider != null) {
                    provFirstName = provider.getFirstName();
                    provLastName = provider.getLastName();
                }

                String strNote = "Document" + " " + savedDescription + " " + "created at " + now + " by " + provFirstName + " " + provLastName + ".";

                cmn.setNote(strNote);
                cmn.setSigned(true);
                cmn.setSigning_provider_no("-1");
                cmn.setProgram_no(prog_no);

                SecRoleDao secRoleDao = (SecRoleDao) SpringUtils.getBean(SecRoleDao.class);
                SecRole doctorRole = secRoleDao.findByName("doctor");
                cmn.setReporter_caisi_role(doctorRole.getId().toString());

                cmn.setReporter_program_team("0");
                cmn.setLocked(false);
                cmn.setHistory(strNote);
                cmn.setPosition(0);

                Long note_id = cmm.saveNoteSimpleReturnID(cmn);

                // Add a noteLink to casemgmt_note_link
                CaseManagementNoteLink cmnl = new CaseManagementNoteLink();
                cmnl.setTableName(CaseManagementNoteLink.DOCUMENT);
                cmnl.setTableId(Long.parseLong(doc_no));
                cmnl.setNoteId(note_id);

                EDocUtil.addCaseMgmtNoteLink(cmnl);
            }

        } catch (FileValidationException e) {
            request.setAttribute("docerrors", errors);
            return false;
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to add uploaded document ({})", e.getClass().getSimpleName());
            // ActionRedirect redirect = new ActionRedirect(mapping.findForward("failAdd"));
            request.setAttribute("docerrors", errors);
            return false;
        }

        return true;
    }

    /**
     * Whether the posted description fits {@code document.docdesc} as it is stored ({@link EDoc}
     * trims it). The packaged database cuts a longer one off without an error, so add and edit
     * refuse it with a {@code docerrors} message before anything is written; the page's
     * {@code maxlength} and its submit check are only the visible half.
     */
    private boolean descriptionFits() {
        return Document.descriptionFits(this.getDocDesc().trim());
    }

    /**
     * Edits an existing document's metadata and optionally replaces its file content.
     * Handles reviewer assignment, extra reviewer tracking, and document type updates.
     *
     * @param request HttpServletRequest the current request for session and parameter access
     * @return String the Struts2 result name ("successEdit" or "failEdit")
     */
    // FindSecBugs IMPROPER_UNICODE: case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive comparison of an internal/domain value (status/flag/enum/MIME/code); not a security or authorization decision")
    private String editDocument(HttpServletRequest request) {
        Hashtable errors = new Hashtable();
        io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.Lease sourceLease = null;
        File publishedReplacement = null;
        boolean attemptedSave = false;
        boolean rollbackConfirmed = false;

        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        // Outside the form-error catch: a denied source must never render its edit
        // JSP or reach content, reviewer, audit or metadata mutations.
        IncomingDocumentCapacityResponse.requireStoredDocumentWriteAccess(securityInfoManager,
                LoggedInInfo.getLoggedInInfoFromSession(request), this.getMode());

        try {
            if (this.getDocDesc().length() == 0) {
                errors.put("descmissing", "dms.error.descriptionInvalid");
                throw new Exception();
            }
            if (!descriptionFits()) {
                errors.put(ERROR_DESCRIPTION_TOO_LONG, ERROR_DESCRIPTION_TOO_LONG_KEY);
                throw new Exception();
            }
            if (this.getDocType().length() == 0) {
                errors.put("typemissing", "dms.error.typeMissing");
                throw new Exception();
            }
            String fileName = "";
            boolean updateFileContent = false;
            File validatedDocFile = null;
            // Refuse a document that is gone before any replacement content is written. The
            // locked save below checks again, because the row can still vanish after this read.
            var storedBeforeUpload = SpringUtils.getBean(DocumentDao.class).find(Integer.parseInt(this.getMode()));
            if (storedBeforeUpload == null || storedBeforeUpload.getStatus() == 'D') {
                throw new io.github.carlos_emr.carlos.documentManager.DocumentReviewService.MissingDocument();
            }

            if (CarlosProperties.getInstance().getBooleanProperty("ALLOW_UPDATE_DOCUMENT_CONTENT", "true"))
            {
                if ("filenameinvalid".equals(docFileBindErrorKey)) {
                    errors.put("filenameinvalid", "dms.error.invalidFilename");
                    throw new FileValidationException("dms.error.invalidFilename");
                }
                File docFile = this.getDocFile();
                if (docFile != null && docFile.exists()) {
                    validatedDocFile = PathValidationUtils.validateUpload(docFile);
                    try {
                        fileName = resolveSanitizedUploadedFileName(validatedDocFile, this.docFileFileName);
                    } catch (FileValidationException e) {
                        errors.put("filenameinvalid", "dms.error.invalidFilename");
                        throw e;
                    }
                    updateFileContent = true; // set update to true
                }
            }

            if (updateFileContent && validatedDocFile.length() == 0) {
                errors.put("uploaderror", "dms.error.uploadError");
                throw new FileNotFoundException("Uploaded document is empty");
            }
            boolean reviewIntent = this.getReviewDoc() || this.isExtraReviewDoc();
            if (reviewIntent || updateFileContent) {
                if (!io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.valid(request.getParameter("contentRevision"))) {
                    throw new io.github.carlos_emr.carlos.documentManager.DocumentReviewService.Conflict();
                }
                if (storedBeforeUpload.getStatus() != 'H') {
                    try {
                        File directory = PathValidationUtils.validateConfiguredDirectory(
                                CarlosProperties.getInstance().getDocumentDirectory(), "DOCUMENT_DIR");
                        sourceLease = io.github.carlos_emr.carlos.documentManager.IncomingDocumentMutationLock.acquire(
                                io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision.resolveStoredChild(
                                        directory, storedBeforeUpload.getDocfilename()), directory);
                    } catch (IOException | SecurityException unavailable) {
                        errors.put("sourceunavailable", "documentMutation.sourceUnavailable");
                        throw new FileNotFoundException("Stored document source is unavailable");
                    }
                }
                SpringUtils.getBean(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class)
                        .requireContent(storedBeforeUpload, request.getParameter("contentRevision"));
            }

            // The posted reviewer fields describe the page as it was loaded and are never stored:
            // saveStoredEdit sets the reviewer from the stored row and the signed-in provider.
            String reviewerId = filled(this.getReviewerId()) ? this.getReviewerId() : "";
            String reviewDateTime = filled(this.getReviewDateTime()) ? this.getReviewDateTime() : "";
            // Either flag asks for a review by the signed-in provider. Whether it is the first or an
            // additional review is decided from the stored document, not from which flag the page set.
            boolean reviewRequested = this.getReviewDoc() || this.isExtraReviewDoc();

            EDoc newDoc = new EDoc(this.getDocDesc(), this.getDocType(), fileName, "", this.getDocCreator(), this.getResponsibleId(),
this.getSource(), 'A', this.getObservationDate(), reviewerId, reviewDateTime, this.getFunction(), this.getFunctionId());
            newDoc.setSourceFacility(this.getSourceFacility());
            newDoc.setDocId(this.getMode());
            newDoc.setDocPublic(this.getDocPublic());
            newDoc.setAppointmentNo(Integer.parseInt(this.getAppointmentNo()));
            newDoc.setDocClass(this.getDocClass());
            newDoc.setDocSubClass(this.getDocSubClass());
            newDoc.setAbnormal(this.getAbnormal());
            newDoc.setReceivedDate(this.getReceivedDate());
            String programIdStr = (String) request.getSession().getAttribute(SessionConstants.CURRENT_PROGRAM_ID);
            if (programIdStr != null) newDoc.setProgramId(Integer.valueOf(programIdStr));

            // if the update behavior is true, get the file name
            if (updateFileContent) {
                File uploadForUpdate = Objects.requireNonNull(validatedDocFile, "validatedDocFile");
                long expectedFileSize = uploadForUpdate.length();
                if (expectedFileSize == 0) {
                    errors.put("uploaderror", "dms.error.uploadError");
                    throw new FileNotFoundException("Uploaded document is empty");
                }
                try {
                    fileName = replacementFileName(newDoc.getFileName());
                    newDoc.setFileName(fileName);
                } catch (FileValidationException e) {
                    errors.put("filenameinvalid", "dms.error.invalidFilename");
                    throw e;
                }
                // save local file
                File writtenFile;
                try {
                    writtenFile = writeValidatedUpload(uploadForUpdate, fileName, false);
                    publishedReplacement = writtenFile;
                } catch (IOException | RuntimeException e) {
                    // See addDocument: RuntimeException must set the error before it reaches the
                    // trailing catch(Exception), or the edit form re-renders with no message.
                    errors.put("uploaderror", "dms.error.uploadError");
                    addActionError(getText("dms.error.uploadError"));
                    throw e;
                }
                if (!isWrittenUploadComplete(writtenFile, expectedFileSize)) {
                    deleteIncompleteWrittenUpload(writtenFile);
                    errors.put("uploaderror", "dms.error.uploadError");
                    addActionError(getText("dms.error.uploadError"));
                    throw new IOException("Failed to write uploaded document");
                }
                newDoc.setContentType(this.docFileContentType);
                if (fileName != null && fileName.regionMatches(true, fileName.length() - 4, ".pdf", 0, 4)) {
                    newDoc.setContentType("application/pdf");
                    int numberOfPages = countNumOfPages(fileName);
                    newDoc.setNumberOfPages(numberOfPages);
                }
            }

            attemptedSave = true;
            SpringUtils.getBean(io.github.carlos_emr.carlos.documentManager.DocumentReviewService.class).edit(
                    LoggedInInfo.getLoggedInInfoFromSession(request), newDoc, reviewRequested, updateFileContent, false,
                    request.getParameter("contentRevision"), request.getParameter("metadataRevision"));
            publishedReplacement = null; // Now owned by the committed document.

        } catch (io.github.carlos_emr.carlos.documentManager.DocumentReviewService.SaveFailure failure) {
            rollbackConfirmed = failure.rollbackConfirmed();
            Throwable cause = failure.getCause();
            if (cause instanceof SecurityException denied) throw denied;
            errors.put(cause instanceof io.github.carlos_emr.carlos.documentManager.DocumentReviewService.MissingDocument
                    ? "documentmissing" : "savefailure", cause instanceof io.github.carlos_emr.carlos.documentManager.DocumentReviewService.MissingDocument
                    ? "dms.error.documentMissing" : cause instanceof io.github.carlos_emr.carlos.documentManager.DocumentReviewService.Conflict
                    ? "dms.error.documentChanged" : rollbackConfirmed ? "dms.error.saveFailed" : "dms.error.saveUnconfirmed");
            MiscUtils.getLogger().error("Document save failed ({})", cause.getClass().getSimpleName());
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            return "failEdit";
        } catch (io.github.carlos_emr.carlos.documentManager.DocumentReviewService.Conflict _) {
            errors.put("sourcechanged", "dms.error.documentChanged");
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            return "failEdit";
        } catch (io.github.carlos_emr.carlos.documentManager.DocumentReviewService.MissingDocument _) {
            // The document was removed by someone else; say so rather than re-render a silent form.
            errors.put("documentmissing", "dms.error.documentMissing");
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            return "failEdit";
        } catch (FileValidationException e) {
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            return "failEdit";
        } catch (FileNotFoundException e) {
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            return "failEdit";
        } catch (SecurityException denied) {
            throw denied;
        } catch (Exception e) {
            if (errors.isEmpty()) errors.put("savefailure", "dms.error.saveFailed");
            request.setAttribute("docerrors", errors);
            request.setAttribute("editDocumentNo", this.getMode());
            MiscUtils.getLogger().error("Failed to edit document ({})", e.getClass().getSimpleName());
            return "failEdit";
        } finally {
            if (publishedReplacement != null && (!attemptedSave || rollbackConfirmed)) {
                deleteIncompleteWrittenUpload(publishedReplacement);
            }
            if (sourceLease != null) sourceLease.close();
        }
        return "successEdit";
    }

    private boolean rejectNonPost() {
        if ("POST".equals(request.getMethod())) return false;
        response.setHeader("Allow", "POST");
        response.setStatus(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
        return true;
    }

    /** ASCII upload names must fit both the filesystem component and docfilename VARCHAR(255). */
    static String replacementFileName(String original) {
        String name = PathValidationUtils.validateGeneratedFileName(original);
        // Refile readers remove the historic fourteen-digit upload timestamp.
        // Keep it first, with the unique component in the retained portion.
        String datePrefix = name.matches("[0-9]{14}.+") ? name.substring(0, 14) : "";
        if (!datePrefix.isEmpty()) name = name.substring(14);
        String prefix = datePrefix + java.util.UUID.randomUUID() + "-";
        int remaining = 255 - prefix.length();
        if (name.length() > remaining) {
            int extensionStart = name.lastIndexOf('.');
            String suffix = extensionStart >= 0 && extensionStart < name.length() - 1
                    ? name.substring(extensionStart) : "";
            if (suffix.length() >= remaining) throw new FileValidationException(PathValidationUtils.INVALID_FILENAME_MESSAGE);
            name = name.substring(0, remaining - suffix.length()) + suffix;
        }
        return PathValidationUtils.validateGeneratedFileName(prefix + name);
    }


    /**
     * Writes an uploaded file to the local document storage directory. The destination
     * path is validated using {@link PathValidationUtils} to prevent path traversal.
     *
     * @param is InputStream the input stream of the file content to write
     * @param fileName String the target filename (relative to DOCUMENT_DIR)
     * @return File the written file
     * @throws Exception if validation or writing fails
     */
    public static File writeLocalFile(InputStream is, String fileName) throws Exception {
        return writeLocalFile(is, fileName, true);
    }

    /**
     * Writes an uploaded file to the local document storage directory, optionally
     * replacing an existing destination file. Upload contents are staged in a temporary
     * sibling file and atomically published only after the staged file is fully written
     * and synced.
     *
     * @param is InputStream the input stream of the file content to write
     * @param fileName String the target filename (relative to DOCUMENT_DIR)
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

    private static void writeUploadContents(InputStream is, Path tempPath) throws IOException {
        try (FileOutputStream fos = new FileOutputStream(tempPath.toFile())) {
            byte[] buf = new byte[128 * 1024];
            int i = 0;
            while ((i = is.read(buf)) != -1) {
                fos.write(buf, 0, i);
            }
            fos.getFD().sync();
        }
    }

    private static void moveUploadedFile(Path tempPath, Path savePath, boolean replaceExisting) throws IOException {
        if (replaceExisting) {
            Files.move(tempPath, savePath, StandardCopyOption.ATOMIC_MOVE);
            return;
        }
        // Sibling staging and final names are on the same filesystem. Creating a link is an
        // atomic no-clobber publication, including when another writer wins after an existence check.
        Files.createLink(savePath, tempPath);
        try {
            try (var directory = java.nio.channels.FileChannel.open(savePath.getParent(), java.nio.file.StandardOpenOption.READ)) {
                directory.force(true);
            }
            Files.delete(tempPath);
        } catch (IOException failure) {
            try { Files.delete(savePath); }
            catch (IOException cleanup) { failure.addSuppressed(cleanup); }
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

    /**
     * Stores the binary contents of a document file in the database as a {@link DocumentStorage}
     * record. This provides an alternative to file-system-only storage.
     *
     * @param file File the document file to store
     * @param documentNo Integer the document number to associate the storage record with
     * @return int the generated storage record ID, or 0 if an error occurred
     */
    public static int storeDocumentInDatabase(File file, Integer documentNo) {
        Integer ret = 0;
        FileInputStream fin = null;
        try {
            fin = new FileInputStream(file);
            // One read(byte[]) may return fewer bytes than the file holds, which stored a
            // truncated, zero-padded document (#3027); readAllBytes reads to end of file.
            byte[] fileContents = fin.readAllBytes();
            DocumentStorage docStor = new DocumentStorage();
            docStor.setFileContents(fileContents);
            docStor.setDocumentNo(documentNo);
            docStor.setUploadDate(new Date());
            DocumentStorageDao documentStorageDao = (DocumentStorageDao) SpringUtils.getBean(DocumentStorageDao.class);
            documentStorageDao.persist(docStor);
            ret = docStor.getId();
        } catch (Exception e) {
            MiscUtils.getLogger().error("Failed to store document file in database ({})", e.getClass().getSimpleName());
        } finally {
            IOUtils.closeQuietly(fin);
        }
        return ret;
    }

    /**
     * Binds Struts 7 {@link UploadedFile} instances to this action. The {@code docFile}
     * input takes precedence over {@code filedata}; once a {@code docFile} entry has been
     * bound, any subsequent entries (including additional {@code filedata} entries) are
     * ignored to ensure deterministic selection regardless of list ordering.
     * Each selected upload is validated immediately so the action only retains temp
     * files from approved locations; business methods then re-validate at point of use
     * before any file I/O as defense in depth.
     *
     * @param uploadedFiles List&lt;UploadedFile&gt; the uploads provided by the Struts file
     *                      upload interceptor, or {@code null} if none were posted
     */
    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles == null) {
            return;
        }

        UploadedFile selected = null;
        for (UploadedFile uploaded : uploadedFiles) {
            if (uploaded != null) {
                String inputName = uploaded.getInputName();
                if ("docFile".equals(inputName)) {
                    selected = uploaded;
                    break;
                }
                if (selected == null && "filedata".equals(inputName)) {
                    selected = uploaded;
                }
            }
        }

        if (selected != null) {
            // Validate once when binding the Struts 7 upload so the action only stores
            // temp files from approved locations. Business methods re-validate again
            // immediately before file I/O for defense in depth and static-analysis visibility.
            try {
                File validatedUpload = PathValidationUtils.validateUpload(resolveUploadedContentFile(selected));
                String sanitizedFileName = resolveSanitizedUploadedFileName(validatedUpload, selected.getOriginalName());
                // All validation passed; commit all fields atomically so no partial state is stored.
                this.docFile = validatedUpload;
                this.docFileFileName = sanitizedFileName;
                this.docFileContentType = selected.getContentType();
            } catch (FileValidationException e) {
                // Filename rejected at bind time. Store the error key so execute methods can
                // surface a user-friendly form error rather than leaving docFile null silently.
                MiscUtils.getLogger().warn("Rejected upload binding: invalid filename ({})", e.getClass().getSimpleName());
                this.docFileBindErrorKey = "filenameinvalid";
            }
            // SecurityException from validateUpload is intentionally not caught — a source file
            // outside allowed temp roots is a security violation, not a recoverable user error.
        }
    }

    /**
     * Resolves the safest filename to associate with an uploaded temp file.
     * Extracts only the basename from the supplied original name to discard any
     * path components, sanitizes it, and falls back to the validated temp file
     * name when the original value is null, blank, path-only, or sanitizes to
     * blank. The fallback preserves a safe extension where possible so PDF
     * handling is not bypassed solely because Struts omitted the original name.
     * When the fallback path is taken and no extension can be derived from the
     * original name, the temp file's first bytes are read to detect a PDF header —
     * this is a deliberate I/O side effect during bind to avoid misclassifying PDFs.
     *
     * @param uploadedFile File the validated temporary upload file
     * @param originalName String the original client-supplied filename, if any
     * @return String the normalized and sanitized filename to use for storage
     */
    private String resolveSanitizedUploadedFileName(File uploadedFile, String originalName) {
        String candidate;
        try {
            candidate = filled(originalName) ? FilenameUtils.getName(originalName) : null;
        } catch (IllegalArgumentException e) {
            throw new FileValidationException(PathValidationUtils.INVALID_FILENAME_MESSAGE, e);
        }
        if (filled(candidate)) {
            return PathValidationUtils.validateFileName(candidate);
        }

        return PathValidationUtils.validateFileName(resolveFallbackUploadFileName(uploadedFile, originalName));
    }

    private String resolveFallbackUploadFileName(File uploadedFile, String originalName) {
        String fallbackName = MiscUtils.sanitizeFileName(uploadedFile.getName());
        String safeExtension = safeExtension(originalName);
        if (!filled(safeExtension) && isPdfUpload(uploadedFile)) {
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

    private boolean isPdfUpload(File uploadedFile) {
        try (InputStream inputStream = PathValidationUtils.openValidatedUploadInputStream(uploadedFile)) {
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
            MiscUtils.getLogger().warn("Failed to read validated upload for PDF header check ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * Resolves the filesystem-backed content from Struts' upload abstraction.
     * CARLOS requires file-backed Struts uploads here so {@link PathValidationUtils}
     * can canonicalize the temp file and enforce allowed upload-source directories
     * before any file content is read.
     *
     * @param uploadedFile UploadedFile the selected Struts upload
     * @return File the upload content file to validate
     */
    private File resolveUploadedContentFile(UploadedFile uploadedFile) {
        Object content = uploadedFile.getContent();
        if (content instanceof File uploadFile) {
            return uploadFile;
        }

        throw new SecurityException("Selected document upload content must be file-backed");
    }

    private File writeValidatedUpload(File validatedUpload, String fileName) throws IOException {
        return writeValidatedUpload(validatedUpload, fileName, true);
    }

    /**
     * Writes the validated upload into the document store.
     *
     * <p>writeLocalFile is declared {@code throws Exception}, so something has to narrow it here.
     * This used to be a blanket {@code catch (Exception)} that rewrapped everything as
     * {@code IOException("Failed to write uploaded document")}, which erased the distinction
     * between a name collision, a permissions problem and a missing directory — every one of them
     * reached the browser as the same opaque 500 and the same "File could not be saved" text, so a
     * report could only ever say "upload gives a 500". The specific types are now preserved for the
     * caller to act on: {@link java.nio.file.FileAlreadyExistsException} in particular is a
     * user-recoverable condition, not a server fault.</p>
     */
    private File writeValidatedUpload(File validatedUpload, String fileName, boolean replaceExisting) throws IOException {
        try (InputStream inputStream = PathValidationUtils.openValidatedUploadInputStream(validatedUpload)) {
            return writeLocalFile(inputStream, fileName, replaceExisting);
        } catch (IOException | RuntimeException e) {
            // IOException subtypes (FileAlreadyExistsException, AccessDeniedException,
            // NoSuchFileException) carry the diagnosis; SecurityException from the path validator
            // is a security violation the caller must not see as a write failure. Both pass
            // through untouched.
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to write uploaded document", e);
        }
    }

    private long validatedUploadSize(File validatedUpload) throws IOException {
        File uploadForSize;
        try {
            uploadForSize = PathValidationUtils.validateUpload(validatedUpload);
        } catch (SecurityException e) {
            throw new IOException("Invalid upload file", e);
        }
        return Files.size(uploadForSize.toPath()); // codeql[java/path-injection] -- validateUpload restricts to allowed temp dirs immediately before this size read.
    }

    /**
     * Verifies that an upload write produced a regular file with exactly the expected size.
     *
     * @param writtenFile File the destination returned by {@link #writeLocalFile(InputStream, String)}
     * @param expectedFileSize long the validated source upload size in bytes
     * @return boolean true when the destination file exists, is a regular file, and matches the source size
     */
    private boolean isWrittenUploadComplete(File writtenFile, long expectedFileSize) {
        try {
            Path writtenPath = resolveWrittenDocumentPath(writtenFile);
            return Files.isRegularFile(writtenPath) && Files.size(writtenPath) == expectedFileSize;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Deletes an incomplete destination file produced by a failed upload write.
     *
     * @param writtenFile File the destination returned by {@link #writeLocalFile(InputStream, String)}
     */
    private void deleteIncompleteWrittenUpload(File writtenFile) {
        if (writtenFile == null) {
            return;
        }

        try {
            Path writtenPath = resolveWrittenDocumentPath(writtenFile);
            Files.deleteIfExists(writtenPath); // codeql[java/path-injection] -- writtenPath is constrained to DOCUMENT_DIR by PathValidationUtils.validateExistingPath
        } catch (Exception e) {
            MiscUtils.getLogger().warn("Failed to delete incomplete uploaded document file");
        }
    }

    private void appendQueryParameter(StringBuilder redirect, String name, String value) {
        redirect.append('&')
                .append(name)
                .append('=')
                .append(SafeEncode.forUriComponent(value));
    }

    private void sendHtml5UploadError(ResourceBundle props, String errorKey) throws IOException {
        sendHtml5UploadError(props, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, errorKey);
    }

    private void sendHtml5UploadError(ResourceBundle props, int statusCode, String errorKey) throws IOException {
        String message = props.getString(errorKey);
        // Servlet response headers are ISO-8859-1, so a localized message reaches the browser
        // mangled the moment it leaves Latin-1 -- the Polish and Portuguese bundles do. Strip the
        // header copy to printable ASCII (which also removes CR/LF, so nothing in the message can
        // inject a header) and leave the body, which the client shows, intact.
        response.setHeader("oscar_error", message.replaceAll("[^\\x20-\\x7E]", "?"));
        response.sendError(statusCode, message);
    }

    /**
     * Resolves a file returned from document storage into a normalized path that
     * remains inside the configured document directory before any status check or
     * cleanup operation uses it.
     *
     * @param writtenFile File the destination returned by {@link #writeLocalFile(InputStream, String)}
     * @return Path the validated, normalized destination path under {@code DOCUMENT_DIR}
     * @throws IOException when the destination is missing or cannot be resolved safely
     * @throws SecurityException when the destination does not resolve inside {@code DOCUMENT_DIR}
     */
    private Path resolveWrittenDocumentPath(File writtenFile) throws IOException {
        if (writtenFile == null) {
            throw new IOException("Written upload file is missing");
        }

        File documentDir = new File(CarlosProperties.getInstance().getDocumentDirectory());
        File validatedWrittenFile = PathValidationUtils.validateExistingPath(writtenFile, documentDir);
        return validatedWrittenFile.toPath().normalize().toAbsolutePath();
    }

    private boolean filled(String s) {
        return (s != null && s.trim().length() > 0);
    }

    @FormField
    private String function = "";
    @FormField
    private String functionId = "";
    @FormField
    private String docType = "";
    @FormField
    private String docClass = "";
    @FormField
    private String docSubClass = "";
    @FormField
    private String docDesc = "";
    @FormField
    private String docCreator = "";
    @FormField
    private String responsibleId = "";
    @FormField
    private String source = "";
    @FormField
    private String sourceFacility = "";
    private File docFile;


    @FormField
    private String docPublic = "";
    @FormField
    private String mode = "";
    @FormField
    private String observationDate = "";
    @FormField
    private String reviewerId = "";
    @FormField
    private String reviewDateTime = "";
    @FormField
    private String contentDateTime = "";
    @FormField
    private boolean reviewDoc = false;
    @FormField
    private String html = "";

    @FormField
    private String appointmentNo = "0";

    @FormField
    private String curUser = "";
    @FormField
    private String parentAjaxId = "";

    @FormField
    private boolean restrictToProgram = false;
    @FormField
    private String receivedDate = "";
    @FormField
    private String abnormal = "";

    @FormField
    private String extraReviewerId = "";
    @FormField
    private boolean extraReviewDoc = false;

    public String getFunction() {
        return function;
    }

    public void setFunction(String function) {
        this.function = function;
    }

    public String getFunctionId() {
        return functionId;
    }

    public void setFunctionId(String functionId) {
        this.functionId = functionId;
    }

    /**
     * Lowercase binding alias for {@code functionid}, and it is load-bearing — without it the
     * eDocs upload silently loses the patient.
     *
     * <p>addDocument.jsp posts BOTH {@code functionId} and {@code functionid} (a long-standing
     * duplication), and Struts 7's {@code HttpParameters} keys parameters case-insensitively, so
     * the two collapse into a single entry whose surviving key is the lowercase spelling. The
     * {@code @StrutsParameter} annotation lookup is case-sensitive, found no member named
     * {@code functionid}, and dropped the value — verified live on a packaged install:
     * "No matching annotated method found for property [functionid]". The document then saved
     * with {@code module_id=0} (attached to no patient, invisible in every chart) and the
     * post-save redirect carried an empty {@code functionid}, which the ViewDocumentReport gate
     * rejects with 400. The operator sees an error page, the chart shows nothing, and the
     * document exists orphaned.</p>
     */
    public void setFunctionid(@FormField String functionId) {
        setFunctionId(functionId);
    }

    public String getDocType() {
        return docType;
    }

    public void setDocType(String docType) {
        this.docType = docType;
    }

    public String getDocClass() {
        return docClass;
    }

    public void setDocClass(String docClass) {
        this.docClass = docClass;
    }

    public String getDocSubClass() {
        return docSubClass;
    }

    public void setDocSubClass(String docSubClass) {
        this.docSubClass = docSubClass;
    }

    public String getDocDesc() {
        return docDesc;
    }

    public void setDocDesc(String docDesc) {
        this.docDesc = docDesc;
    }

    public String getDocCreator() {
        return docCreator;
    }

    public void setDocCreator(String docCreator) {
        this.docCreator = docCreator;
    }

    public String getResponsibleId() {
        return responsibleId;
    }

    public void setResponsibleId(String responsibleId) {
        this.responsibleId = responsibleId;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public String getSourceFacility() {
        return sourceFacility;
    }

    public void setSourceFacility(String sourceFacility) {
        this.sourceFacility = sourceFacility;
    }

    public File getDocFile() {
        return docFile;
    }

    public String getMode() {
        return mode;
    }

    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getDocPublic() {
        return docPublic;
    }

    public void setDocPublic(String docPublic) {
        this.docPublic = docPublic;
    }

    public String getObservationDate() {
        return observationDate;
    }

    public void setObservationDate(String observationDate) {
        this.observationDate = observationDate;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getReviewDateTime() {
        return reviewDateTime;
    }

    public void setReviewDateTime(String reviewDateTime) {
        this.reviewDateTime = reviewDateTime;
    }

    public String getContentDateTime() {
        return contentDateTime;
    }

    public void setContentDateTime(String contentDateTime) {
        this.contentDateTime = contentDateTime;
    }

    public boolean getReviewDoc() {
        return reviewDoc;
    }

    public void setReviewDoc(boolean reviewDoc) {
        this.reviewDoc = reviewDoc;
    }

    public String getHtml() {
        return html;
    }

    public void setHtml(String html) {
        this.html = html;
    }

    public String getAppointmentNo() {
        return appointmentNo;
    }

    public void setAppointmentNo(String appointment) {
        this.appointmentNo = appointment;
    }

    /**
     * Gets the current user.
     * @return String the current user identifier
     */
    public String getCurUser() {
        return curUser;
    }

    /**
     * Sets the current user.
     * @param curUser String the current user identifier to set
     */
    public void setCurUser(String curUser) {
        this.curUser = curUser;
    }

    /**
     * Gets the parent AJAX ID.
     * @return String the parent AJAX ID
     */
    public String getParentAjaxId() {
        return parentAjaxId;
    }

    /**
     * Sets the parent AJAX ID.
     * @param parentAjaxId String the parent AJAX ID to set
     */
    public void setParentAjaxId(String parentAjaxId) {
        this.parentAjaxId = parentAjaxId;
    }

    public boolean isRestrictToProgram() {
        return restrictToProgram;
    }

    public void setRestrictToProgram(boolean restrictToProgram) {
        this.restrictToProgram = restrictToProgram;
    }

    public String getReceivedDate() {
        return receivedDate;
    }

    public void setReceivedDate(String receivedDate) {
        this.receivedDate = receivedDate;
    }

    public String getAbnormal() {
        return abnormal;
    }

    public void setAbnormal(String abnormal) {
        this.abnormal = abnormal;
    }

    public String getExtraReviewerId() {
        return extraReviewerId;
    }

    public void setExtraReviewerId(String extraReviewerId) {
        this.extraReviewerId = extraReviewerId;
    }

    public boolean isExtraReviewDoc() {
        return extraReviewDoc;
    }

    public void setExtraReviewDoc(boolean extraReviewDoc) {
        this.extraReviewDoc = extraReviewDoc;
    }

    private String docFileFileName;
    private String docFileContentType;
    /** Error hashtable key set when filename validation fails during bind; checked by execute methods. */
    private String docFileBindErrorKey;

    public String getDocFileFileName() {
        return docFileFileName;
    }

    public void setDocFileFileName(String docFileFileName) {
        this.docFileFileName = docFileFileName;
    }

    public String getDocFileContentType() {
        return docFileContentType;
    }

    public void setDocFileContentType(String docFileContentType) {
        this.docFileContentType = docFileContentType;
    }
}
