/**
 * Copyright (c) 2008-2012 Indivica Inc.
 * <p>
 * This software is made available under the terms of the
 * GNU General Public License, Version 2, 1991 (GPLv2).
 * License details are available via "indivica.ca/gplv2"
 * and "gnu.org/licenses/gpl-2.0.html".
 
 * <p>
 * Now maintained by the CARLOS EMR Project (2026+).
 * https://github.com/carlos-emr/carlos
 * CARLOS has no affiliation with OSCAR or McMaster University.
 */

package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.text.SimpleDateFormat;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Locale;
import java.util.ResourceBundle;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import io.github.carlos_emr.CarlosProperties;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.managers.NioFileManager;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.SpringUtils;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.context.support.WebApplicationContextUtils;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;

import org.apache.struts2.ActionSupport;
import org.apache.struts2.ServletActionContext;
import org.apache.struts2.action.UploadedFilesAware;
import org.apache.struts2.dispatcher.multipart.UploadedFile;
import org.apache.struts2.interceptor.parameter.StrutsParameter;

import java.util.List;
import io.github.carlos_emr.carlos.utility.LogSafe;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

public class DocumentUpload2Action extends ActionSupport implements UploadedFilesAware {
    HttpServletRequest request = ServletActionContext.getRequest();
    HttpServletResponse response = ServletActionContext.getResponse();

    private static Logger logger = MiscUtils.getLogger();
    private final transient SecurityInfoManager securityInfoManager;

    /**
     * Creates the action with Spring-managed collaborators for Struts instantiation.
     */
    public DocumentUpload2Action() {
        this(SpringUtils.getBean(SecurityInfoManager.class));
    }

    /**
     * Creates the action with explicit collaborators for dependency injection and testing.
     *
     * @param securityInfoManager SecurityInfoManager the injected collaborator
     */
    public DocumentUpload2Action(SecurityInfoManager securityInfoManager) {
        this.securityInfoManager = securityInfoManager;
    }

    
    private static final ObjectMapper objectMapper = new ObjectMapper();

    public String execute() throws Exception {
        if (!"POST".equals(request.getMethod())) {
            response.setHeader("Allow", "POST");
            response.sendError(HttpServletResponse.SC_METHOD_NOT_ALLOWED);
            return NONE;
        }
        String operation = request.getParameter("method");
        if ("setUploadDestination".equals(operation)) return setUploadDestination();
        if ("setUploadIncomingDocumentFolder".equals(operation)) return setUploadIncomingDocumentFolder();
        if (operation != null && !operation.isBlank() && !"executeUpload".equals(operation)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        return executeUpload();
    }

    // FindSecBugs IMPROPER_UNICODE: case-fold in a trust path; locale-safe hardening tracked in #2496. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-fold in a trust path; locale-safe hardening tracked in #2496")
    public String executeUpload() throws Exception {
        if (!securityInfoManager.hasPrivilege(LoggedInInfo.getLoggedInInfoFromSession(request), "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }

        HashMap<String, Object> map = new HashMap<String, Object>();
        File docFile = this.getFiledata();
        String destination = request.getParameter("destination");
        ResourceBundle props = ResourceBundle.getBundle("oscarResources");
        if (docFile == null) {
            map.put("error", props.getString("dms.error.uploadError"));
        } else {
            // Validate uploaded file is from temp directory for all destinations
            try {
                docFile = PathValidationUtils.validateUpload(docFile);
            } catch (SecurityException e) {
                logger.error("Invalid upload source - potential path traversal");
                map.put("error", "Invalid file upload");
                docFile = null; // Treat as if no file was uploaded
            }
        }

        // try/finally so the validated temp upload is deleted on EVERY branch. The
        // per-branch cleanups below null docFile on the success paths; this guards the
        // error paths (invalid filename, non-PDF, zero-length, and the incomingDocs
        // filename-rejection early return) that previously leaked the temp file.
        try {
        if (docFile != null && destination != null && destination.equals("incomingDocs")) {
            String fileName = this.filedataFileName;
            String sanitizedFileName = sanitizeFileNameForIncomingDocs(fileName);
            if (sanitizedFileName == null) {
                map.put("error", props.getString("dms.error.invalidFilename"));
            } else if (!sanitizedFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                map.put("error", props.getString("dms.documentUpload.onlyPdf"));
            } else if (docFile.length() == 0) {
                // Respond through the JSON contract the uploader's JS reads (item.error). The old
                // map.put followed by a throw was dead code plus a raw 500: the throw escaped to
                // errorpage.jsp before writeUploadResponse could run, so the prepared error never
                // reached the user.
                map.put("error", props.getString("dms.addDocument.errorZeroSize"));
            } else {
                String queueId = request.getParameter("queue");
                String destFolder = request.getParameter("destFolder");
                io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, LoggedInInfo.getLoggedInInfoFromSession(request), queueId);

                // Answer an unusable destination through the uploader's JSON contract. Letting an
                // off-allowlist folder reach the path builders turned a bad request into an
                // errorpage.jsp 500 the XHR handler could only report as "(HTTP 500)"; letting a
                // MISSING one through was quieter and worse, filing the scan in the queue root
                // where no incoming-docs folder lists it.
                if (!IncomingDocUtil.isAllowedIncomingDocFolder(destFolder)) {
                    map.put("error", props.getString("dms.documentUpload.invalidFolder"));
                    logger.warn("Rejected incoming document upload destination folder: {}", LogSafe.sanitize(destFolder)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                } else {
                    File incomingDir = PathValidationUtils.resolveConfiguredDirectory(IncomingDocUtil.getAndCreateIncomingDocumentFilePath(queueId, destFolder), "incoming document directory");
                    File destinationFile = PathValidationUtils.validateGeneratedChildPath(sanitizedFileName, incomingDir);
                    WriteToIncomingDocsResult writeResult = writeToIncomingDocs(docFile, destinationFile);
                    if (writeResult == WriteToIncomingDocsResult.ALREADY_EXISTS) {
                        map.put("error", sanitizedFileName + " " + props.getString("dms.documentUpload.alreadyExists"));
                    } else if (writeResult == WriteToIncomingDocsResult.FAILED) {
                        map.put("error", "Failed to write file. Please contact administrator");
                        logger.error("Failed to write file to {}", LogSafe.sanitize(destFolder)); // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    } else {
                        map.put("name", sanitizedFileName);
                        map.put("size", docFile.length());
                    }
                }

                if (queueId != null) {
                    try {
                        request.getSession().setAttribute("preferredQueue", String.valueOf(Integer.parseInt(queueId.trim()))); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                    } catch (NumberFormatException e) {
                        // Do not store an invalid (non-integer) queue ID in the session (trust boundary protection)
                        logger.warn("Invalid queue ID format — skipping session attribute update");
                    }
                }
                if (docFile != null) {
                    deleteValidatedUploadTempFile(docFile);
                    docFile = null;
                }

            }
        } else if (docFile != null) {
            int numberOfPages = 0;
            String fileName;
            try {
                fileName = PathValidationUtils.validateFileName(this.filedataFileName);
            } catch (FileValidationException e) {
                logger.warn("Rejected invalid document upload filename");
                map.put("error", props.getString("dms.error.invalidFilename"));
                writeUploadResponse(map);
                return null;
            }
            String user = (String) request.getSession().getAttribute("user");
            SimpleDateFormat simpleDateFormat = new SimpleDateFormat("yyyy-MM-dd");
            EDoc newDoc = new EDoc("", "", fileName, "", user, user, this.getSource(), 'A',
                    simpleDateFormat.format(Calendar.getInstance().getTime()),
                    "", "", "demographic", "-1", 0);
            newDoc.setDocPublic("0");

            // if the document was added in the context of a program
            ProgramManager2 programManager = SpringUtils.getBean(ProgramManager2.class);
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromSession(request);
            ProgramProvider pp = programManager.getCurrentProgramInDomain(loggedInInfo, loggedInInfo.getLoggedInProviderNo());
            if (pp != null && pp.getProgramId() != null) {
                newDoc.setProgramId(pp.getProgramId().intValue());
            }

            fileName = newDoc.getFileName();
            String filePath = newDoc.getFilePath();
            // save local file;
            if (docFile.length() == 0) {
                // Same fix as the incomingDocs branch above: answer the JSON contract instead of
                // throwing past writeUploadResponse into errorpage.jsp as a raw 500.
                map.put("error", props.getString("dms.addDocument.errorZeroSize"));
            } else {
            // Guarded so a write or persistence failure answers the uploader's JSON contract
            // instead of escaping to errorpage.jsp as a raw HTML 500 the XHR handler can only
            // report as "(HTTP 500)". The reachable, user-recoverable case is the CREATE_NEW name
            // collision: the stored name carries a one-second timestamp prefix, so re-uploading
            // the same file inside a second collides in writeLocalFile — that is the user's
            // situation to resolve, not a server fault.
            // Only the write and the row insert decide success or failure. Everything
            // after them is a side effect on a document that is already filed, and must
            // not be reported as an upload failure: the user would re-upload, the stored
            // name carries a one-second timestamp prefix so the retry would not even
            // collide, and the chart would end up with two copies of the same scan.
            String doc_no = null;
            try {
                // write file to local dir
                writeLocalFile(docFile, fileName);
                newDoc.setContentType(this.filedataContentType);
                if (fileName.toLowerCase(java.util.Locale.ROOT).endsWith(".pdf")) {
                    newDoc.setContentType("application/pdf");
                    // get number of pages when document is a PDF
                    numberOfPages = countNumOfPages(filePath);
                }
                newDoc.setNumberOfPages(numberOfPages);
                doc_no = EDocUtil.addDocumentSQL(newDoc);
            } catch (FileAlreadyExistsException e) {
                recordDuplicateUploadError(map, props);
            } catch (Exception e) {
                // If the write succeeded and only the insert failed, the file is left in
                // the document store with no row pointing at it. That is litter rather
                // than a patient record, but it is why a retry inside the same second can
                // come back as a name collision.
                logger.error("Failed to store uploaded document: {}", LogSafe.exceptionTrace(e));
                map.put("error", props.getString("dms.addDocument.errorNoWrite"));
            }

            if (doc_no != null) {
                try {
                    LogAction.addLog(loggedInInfo.getLoggedInProviderNo(), LogConst.ADD, LogConst.CON_DOCUMENT, doc_no, request.getRemoteAddr());

                    // The uploader sends "Send to provider" as "provider" (documentUploader.jsp); "0" is unassigned.
                    String providerId = request.getParameter("provider");
                    if (providerId != null) {
                        WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
                        ProviderInboxRoutingDao providerInboxRoutingDao = (ProviderInboxRoutingDao) ctx.getBean(ProviderInboxRoutingDao.class);
                        providerInboxRoutingDao.addToProviderInbox(providerId, Integer.parseInt(doc_no), "DOC");
                    }

                    String queueId = request.getParameter("queue");
                    if (queueId != null && !queueId.equals("-1")) {
                        if (!queueId.trim().matches("\\d+")) {
                            logger.warn("Invalid queue ID format — skipping queue link");
                            request.getSession().removeAttribute("preferredQueue");
                        } else {
                            WebApplicationContext ctx = WebApplicationContextUtils.getRequiredWebApplicationContext(request.getSession().getServletContext());
                            QueueDocumentLinkDao queueDocumentLinkDAO = (QueueDocumentLinkDao) ctx.getBean(QueueDocumentLinkDao.class);
                            Integer qid = Integer.parseInt(queueId.trim());
                            Integer did = Integer.parseInt(doc_no.trim());
                            queueDocumentLinkDAO.addActiveQueueDocumentLink(qid, did);
                            request.getSession().setAttribute("preferredQueue", String.valueOf(qid)); // nosemgrep: tainted-session-from-http-request, tainted-session-from-http-request-deepsemgrep
                        }
                    }
                } catch (Exception e) {
                    // The document is filed and the user is told so. Routing or the audit
                    // entry failing is an operational problem to chase in the log, not a
                    // reason to send the clinician back to re-upload a scan that landed.
                    //
                    // Note what this trades away deliberately: LogAction.addLog is the
                    // PHI-access audit entry, so a failure here leaves a filed document whose
                    // creation is recorded only in this log line. That is the lesser harm --
                    // the alternative reported a committed document as failed, and the
                    // re-upload put a second copy of the scan in the patient's chart, which is
                    // both a clinical hazard and its own audit problem. An ERROR line naming
                    // the document number is the signal to reconcile from.
                    logger.error("Document {} was stored but a post-save step failed "
                            + "(audit/routing/queue); reconcile from this line", doc_no, e);
                }

                map.put("name", docFile.getName());
                map.put("size", docFile.length());
            }
            }

            if (docFile != null) {
                deleteValidatedUploadTempFile(docFile);
                docFile = null;
            }
        }
        } finally {
            if (docFile != null) {
                deleteValidatedUploadTempFile(docFile);
            }
        }
        writeUploadResponse(map);
        return null;
    }

    private void deleteValidatedUploadTempFile(File uploadFile) {
        try {
            File validatedUpload = PathValidationUtils.validateUpload(uploadFile);
            if (!SpringUtils.getBean(NioFileManager.class).deleteTempFile(validatedUpload.getPath())) { // codeql[java/path-injection] validateUpload canonicalizes and restricts uploads to approved temp dirs before delegated cleanup.
                logger.debug("Upload temp file cleanup did not delete a file");
            }
        } catch (SecurityException e) {
            logger.warn("Skipped cleanup for invalid upload temp file");
        }
    }

    private void writeUploadResponse(HashMap<String, Object> map) throws IOException {
        ArrayNode jsonArray = objectMapper.createArrayNode();
        ObjectNode jsonObject = objectMapper.valueToTree(map);
        jsonArray.add(jsonObject);

        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");

        objectMapper.writeValue(response.getOutputStream(), jsonArray);
    }

    /**
     * Counts the number of pages in a local pdf file.
     *
     * @param fileName the name of the file
     * @return the number of pages in the file
     */
    public int countNumOfPages(String fileName) {
        return EDocUtil.getPDFPageCount(fileName);
    }

    /**
     * Writes an uploaded file to disk with canonical path validation
     *
     * @param docFile  the uploaded file
     * @param fileName the name for the file on disk
     * @throws Exception when an error occurs
     */
    // FindSecBugs PATH_TRAVERSAL_IN: path validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "path validated for directory containment via PathValidationUtils before use")
    void writeLocalFile(File docFile, String fileName) throws Exception {
        String documentDir = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (!documentDir.endsWith(File.separator)) {
            documentDir += File.separator;
        }
        // Validate the destination path using PathValidationUtils. Resolved BEFORE the source is
        // opened so an invalid destination cannot leave an open input stream behind.
        File baseDir = new File(documentDir);
        File destinationFile = PathValidationUtils.validatePath(fileName, baseDir);

        // try-with-resources, not a finally chain: the previous `if (fis != null) fis.close();
        // if (fos != null) fos.close();` closed the streams in sequence with no protection, so a
        // throw from the FIRST close skipped the second entirely (leaking the output stream) and,
        // worse, REPLACED the exception being propagated. The exception most likely to be in flight
        // here is the FileAlreadyExistsException below, whose entire purpose is to be loud — a close
        // failure silently substituting for it would restore the cross-patient overwrite as a
        // confusing I/O error. Suppressed close exceptions now attach to the primary instead.
        //
        // CREATE_NEW (not truncate/overwrite): the upload filename carries only a one-second
        // timestamp prefix, so two same-named uploads in the same second previously resolved to
        // one path and the second silently overwrote the first — leaving a document row pointing
        // at another patient's bytes. Failing closed here turns that silent cross-patient
        // overwrite into a loud FileAlreadyExistsException the caller surfaces.
        // Both paths are sanitized cross-method, which CodeQL cannot follow, so each sink carries its
        // own trailing marker on the reported line — a marker on a preceding line is NOT honoured.
        // docFile: PathValidationUtils.validateUpload at :104 confines it to the allowed temp dirs.
        // destinationFile: PathValidationUtils.validatePath above sanitizes the name to
        // [a-zA-Z0-9._-], enforces the extension allowlist, and canonically validates containment.
        try (InputStream fis = Files.newInputStream(docFile.toPath()); // codeql[java/path-injection] -- validateUpload confined docFile to an allowed temp dir at :104
                OutputStream fos = Files.newOutputStream(destinationFile.toPath(), // codeql[java/path-injection] -- validatePath canonically confined destinationFile to baseDir
                        StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            byte[] buf = new byte[128 * 1024];
            int i = 0;
            while ((i = fis.read(buf)) != -1) {
                fos.write(buf, 0, i);
            }
        } catch (FileAlreadyExistsException e) {
            // FileAlreadyExistsException's message is the destination path. Uploaded scans are
            // routinely named after patients, so let the caller translate this recoverable
            // collision without attaching the exception to a log event.
            throw e;
        } catch (Exception e) {
            logger.error("Error writing local file: {}", LogSafe.exceptionTrace(e));
            throw e;
        }
    }

    void recordDuplicateUploadError(java.util.Map<String, Object> map, ResourceBundle props) {
        // Keep this message constant and do not attach the collision exception: its message is the
        // destination path, which ends in the uploader-supplied clinical document filename.
        logger.warn("Uploaded document name already taken; asking the user to retry");
        map.put("error", props.getString("dms.addDocument.errorDuplicate"));
    }

    private WriteToIncomingDocsResult writeToIncomingDocs(File docFile, File destinationFile) {
        if (docFile == null || destinationFile == null) {
            logger.error("Invalid parameters provided for writeToIncomingDocs");
            return WriteToIncomingDocsResult.FAILED;
        }

        try {
            // validateUpload throws SecurityException if the source escaped the allowed temp dir; keep it
            // inside the handled block so this returns FAILED rather than escaping as an unhandled 500.
            File validatedDocFile = PathValidationUtils.validateUpload(docFile);
            try (InputStream fis = Files.newInputStream(validatedDocFile.toPath());
                    OutputStream fos = Files.newOutputStream(destinationFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                fis.transferTo(fos);
            }
        } catch (FileAlreadyExistsException e) {
            return WriteToIncomingDocsResult.ALREADY_EXISTS;
        } catch (IOException | SecurityException e) {
            logger.error("Error writing file to incoming docs: {}", LogSafe.exceptionTrace(e));
            return WriteToIncomingDocsResult.FAILED;
        }

        return WriteToIncomingDocsResult.SUCCESS;
    }

    private enum WriteToIncomingDocsResult {
        SUCCESS,
        ALREADY_EXISTS,
        FAILED
    }

    /**
     * Sanitizes a filename for use in incoming documents to prevent path traversal and HTTP header
     * parameter injection. Preserves Unicode letters, marks, and numbers in the basename
     * and strips delimiters before validating the result as a single path component.
     *
     * @param fileName String the original uploaded filename
     * @return String sanitized filename safe for filesystem and header operations, or {@code null}
     *         when invalid
     */
    private String sanitizeFileNameForIncomingDocs(String fileName) {
        if (fileName == null || fileName.trim().isEmpty()) {
            return null;
        }
        String baseName;
        try {
            baseName = FilenameUtils.getName(fileName);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (baseName.contains("/") || baseName.contains("\\") || baseName.contains("..")) {
            return null;
        }
        try {
            String safeName = baseName.replaceAll("\\s+", "_")
                    .replaceAll("[^\\p{L}\\p{M}\\p{N}._-]", "");
            return PathValidationUtils.validatePathComponent(safeName, "incoming PDF filename");
        } catch (FileValidationException e) {
            return null;
        }
    }

    private String preferenceOwner() {
        var actor = LoggedInInfo.getLoggedInInfoFromSession(request);
        if (!"POST".equals(request.getMethod()) || actor == null || actor.getLoggedInProviderNo() == null
                || !securityInfoManager.hasPrivilege(actor, "_edoc", "w", null)) {
            throw new SecurityException("missing required sec object (_edoc)");
        }
        return actor.getLoggedInProviderNo();
    }

    public String setUploadDestination() {

        String user_no = preferenceOwner();
        String destination = request.getParameter("destination");
        if (!UserProperty.PENDINGDOCS.equals(destination) && !UserProperty.INCOMINGDOCS.equals(destination)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        UserPropertyDAO pref = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty up = pref.getProp(user_no, UserProperty.UPLOAD_DOCUMENT_DESTINATION);

        if (up == null) {
            up = new UserProperty();
            up.setName(UserProperty.UPLOAD_DOCUMENT_DESTINATION);
            up.setProviderNo(user_no);
        }

        if (up.getValue() == null || !(up.getValue().equals(destination))) {
            up.setValue(destination);
            pref.saveProp(up);
        }
        return null;
    }

    public String setUploadIncomingDocumentFolder() {


        String user_no = preferenceOwner();
        String destFolder = request.getParameter("destFolder");
        if (destFolder == null || !java.util.Set.of("Fax", "Mail", "File", "Refile").contains(destFolder)) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            return NONE;
        }
        UserPropertyDAO pref = (UserPropertyDAO) SpringUtils.getBean(UserPropertyDAO.class);
        UserProperty up = pref.getProp(user_no, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);

        if (up == null) {
            up = new UserProperty();
            up.setName(UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER);
            up.setProviderNo(user_no);
        }

        if (up.getValue() == null || !(up.getValue().equals(destFolder))) {
            up.setValue(destFolder);
            pref.saveProp(up);
        }
        return null;
    }

    private String function = "";
    private String functionId = "";
    private String docType = "";
    private String docDesc = "";
    private String docCreator = "";
    private String responsibleId = "";
    private String source = "";
    private File docFile;

    private File filedata;
    private String filedataFileName;
    private String filedataContentType;

    @Override
    public void withUploadedFiles(List<UploadedFile> uploadedFiles) {
        if (uploadedFiles != null) {
            for (UploadedFile uploaded : uploadedFiles) {
                String inputName = uploaded.getInputName();
                if ("filedata".equals(inputName)) {
                    // Validation runs during Struts binding (before execute()). On rejection leave the
                    // field null instead of throwing: executeUpload() already maps a null upload to a
                    // graceful error, so a raw SecurityException here would otherwise bypass it as an
                    // unhandled 500 to the AJAX uploader.
                    try {
                        this.filedata = PathValidationUtils.validateUploadContent(uploaded.getContent());
                    } catch (SecurityException e) {
                        logger.warn("Rejected invalid upload content for field filedata");
                        this.filedata = null;
                    }
                    this.filedataContentType = uploaded.getContentType();
                    this.filedataFileName = uploaded.getOriginalName();
                } else if ("docFile".equals(inputName)) {
                    try {
                        this.docFile = PathValidationUtils.validateUploadContent(uploaded.getContent());
                    } catch (SecurityException e) {
                        logger.warn("Rejected invalid upload content for field docFile");
                        this.docFile = null;
                    }
                }
            }
        }
    }

    private String docPublic = "";
    private String mode = "";
    private String observationDate = "";
    private String reviewerId = "";
    private String reviewDateTime = "";
    private boolean reviewDoc = false;
    private String html = "";

    public String getFunction() {
        return function;
    }

    @StrutsParameter
    public void setFunction(String function) {
        this.function = function;
    }

    public String getFunctionId() {
        return functionId;
    }

    @StrutsParameter
    public void setFunctionId(String functionId) {
        this.functionId = functionId;
    }

    public String getDocType() {
        return docType;
    }

    @StrutsParameter
    public void setDocType(String docType) {
        this.docType = docType;
    }

    public String getDocDesc() {
        return docDesc;
    }

    @StrutsParameter
    public void setDocDesc(String docDesc) {
        this.docDesc = docDesc;
    }


    public String getDocCreator() {
        return docCreator;
    }

    @StrutsParameter
    public void setDocCreator(String docCreator) {
        this.docCreator = docCreator;
    }

    public String getResponsibleId() {
        return responsibleId;
    }

    @StrutsParameter
    public void setResponsibleId(String responsibleId) {
        this.responsibleId = responsibleId;
    }

    public String getSource() {
        return source;
    }

    @StrutsParameter
    public void setSource(String source) {
        this.source = source;
    }

    public File getDocFile() {
        return docFile;
    }

    @StrutsParameter
    public void setDocFile(File docFile) {
        this.docFile = docFile;
    }

    public String getMode() {
        return mode;
    }

    @StrutsParameter
    public void setMode(String mode) {
        this.mode = mode;
    }

    public String getDocPublic() {
        return docPublic;
    }

    @StrutsParameter
    public void setDocPublic(String docPublic) {
        this.docPublic = docPublic;
    }

    public String getObservationDate() {
        return observationDate;
    }

    @StrutsParameter
    public void setObservationDate(String observationDate) {
        this.observationDate = observationDate;
    }

    public String getReviewerId() {
        return reviewerId;
    }

    @StrutsParameter
    public void setReviewerId(String reviewerId) {
        this.reviewerId = reviewerId;
    }

    public String getReviewDateTime() {
        return reviewDateTime;
    }

    @StrutsParameter
    public void setReviewDateTime(String reviewDateTime) {
        this.reviewDateTime = reviewDateTime;
    }

    public boolean getReviewDoc() {
        return reviewDoc;
    }

    @StrutsParameter
    public void setReviewDoc(boolean reviewDoc) {
        this.reviewDoc = reviewDoc;
    }

    public String getHtml() {
        return html;
    }

    @StrutsParameter
    public void setHtml(String html) {
        this.html = html;
    }

    public File getFiledata() {
        return filedata;
    }

    @StrutsParameter
    public void setFiledata(File Filedata) {
        this.filedata = Filedata;
    }

    public String getFiledataFileName() {
        return filedataFileName;
    }

    @StrutsParameter
    public void setFiledataFileName(String filedataFileName) {
        this.filedataFileName = filedataFileName;
    }

    public String getFiledataContentType() {
        return filedataContentType;
    }

    @StrutsParameter
    public void setFiledataContentType(String filedataContentType) {
        this.filedataContentType = filedataContentType;
    }
}
