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

package io.github.carlos_emr.carlos.webserv;

import org.apache.logging.log4j.Logger;
import io.github.carlos_emr.carlos.commn.model.enumerator.LabType;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.springframework.stereotype.Component;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.commn.dao.FileUploadCheckDao;
import io.github.carlos_emr.carlos.integration.hl7.handlers.PhsStarHandlerFactory;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.lab.ca.all.upload.HandlerClassFactory;
import io.github.carlos_emr.carlos.lab.ca.all.upload.MessageUploader;
import io.github.carlos_emr.carlos.lab.ca.all.upload.RepeatedLabReport;
import io.github.carlos_emr.carlos.lab.ca.all.upload.handlers.MessageHandler;
import io.github.carlos_emr.carlos.lab.ca.all.util.Utilities;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import jakarta.jws.WebParam;
import jakarta.jws.WebService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.text.ParseException;
import java.util.Date;
import java.util.concurrent.atomic.AtomicBoolean;
import jakarta.jws.WebMethod;
import java.util.Objects;
import io.github.carlos_emr.carlos.utility.LogSafe;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;


/**
 * SOAP intake for externally-pushed lab result files.
 *
 * <p><b>RBAC.</b> Every upload method requires {@code _lab w} on the <em>calling</em> account. The
 * {@code oscar_provider_no} parameter names the provider the lab is filed against, not the caller,
 * so it is not an authorization input. The check sits before each method's try block so a denial
 * propagates as a SOAP fault rather than being flattened into a benign <code>success:0</code> JSON
 * body, which a sending lab system would read as a routine per-file rejection and not retry.</p>
 *
 * <p><b>Upgrade impact.</b> Both province migration sets grant {@code _lab} to the {@code doctor}
 * role only. A dedicated lab-uploader service account on a minimal custom role will start faulting,
 * and from the EMR side lab intake simply stops - the failure is visible only to the sender. Grant
 * {@code _lab w} to those roles before deploying; see the upgrade checklist in
 * {@code docs/soap-rbac-hardening.md}.</p>
 */
@WebService(targetNamespace = "http://ws.oscarehr.org/")
@Component
public class LabUploadWs extends AbstractWs {

    private static final Logger logger = MiscUtils.getLogger();

    private PlatformTransactionManager transactionManager;
    private FileUploadCheckDao fileUploadCheckDao;
    private MessageUploader messageUploader;
    private RepeatedLabReport repeatedLabReport;
    private PhsStarHandlerFactory phsStarHandlerFactory;

    /** Keeps the framework's public no-argument endpoint lifecycle while injecting transactions. */
    @Autowired
    @WebMethod(exclude = true)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        this.transactionManager = Objects.requireNonNull(transactionManager);
    }

    /** Injects the upload checksum DAO without exposing a SOAP operation. */
    @Autowired
    @WebMethod(exclude = true)
    public void setFileUploadCheckDao(FileUploadCheckDao fileUploadCheckDao) {
        this.fileUploadCheckDao = Objects.requireNonNull(fileUploadCheckDao);
    }

    /** Injects the report uploader without exposing a SOAP operation. */
    @Autowired
    @WebMethod(exclude = true)
    public void setMessageUploader(MessageUploader messageUploader) {
        this.messageUploader = Objects.requireNonNull(messageUploader);
    }

    /** Injects the duplicate detector without exposing a SOAP operation. */
    @Autowired
    @WebMethod(exclude = true)
    public void setRepeatedLabReport(RepeatedLabReport repeatedLabReport) {
        this.repeatedLabReport = Objects.requireNonNull(repeatedLabReport);
    }

    /** Injects the PHS/STAR handler factory without exposing a SOAP operation. */
    @Autowired
    @WebMethod(exclude = true)
    public void setPhsStarHandlerFactory(PhsStarHandlerFactory phsStarHandlerFactory) {
        this.phsStarHandlerFactory = Objects.requireNonNull(phsStarHandlerFactory);
    }

    public String uploadCLS(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.CLS, oscarProviderNo);

        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadCML(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.CML, oscarProviderNo);

        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadLifelabs(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.MDS, oscarProviderNo);
        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadExcelleris(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        // Excelleris files have one reader for Ontario and one, PATHL7, for the other provinces.
        LabType labType = CarlosProperties.getInstance().isOntarioBillingRegion()
                ? LabType.ExcellerisON : LabType.PATHL7;

        try {
            audit = importLab(fileName, contents, labType, oscarProviderNo);
        } catch (ParseException rejected) {
            return com.fasterxml.jackson.databind.node.JsonNodeFactory.instance.objectNode().put("success", 0)
                    .put("message", rejected.getMessage()).put("audit", "").toString();
        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }
        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadIHA(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.IHAPOI, oscarProviderNo);
        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadGammaDynacare(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.GDML, oscarProviderNo);
        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadCDL(
            @WebParam(name = "file_name") String fileName,
            @WebParam(name = "contents") String contents,
            @WebParam(name = "oscar_provider_no") String oscarProviderNo
    ) {
        requirePrivilege("_lab", "w");
        String returnMessage, audit;

        try {
            audit = importLab(fileName, contents, LabType.CDL, oscarProviderNo);
        } catch (Exception e) {
            logger.error("Lab upload failed: {}", LogSafe.exceptionTrace(e));
            returnMessage = "{\"success\":0,\"message\":\"Lab upload failed\", \"audit\":\"\"}";
            return returnMessage;
        }

        returnMessage = "{\"success\":1,\"message\":\"\", \"audit\":\"" + audit + "\"}";
        return returnMessage;
    }

    public String uploadPDF(@WebParam(name = "file_name") String fileName,
                            @WebParam(name = "contents") byte[] contents,
                            @WebParam(name = "oscar_provider_no") String oscarProviderNo) {
        requirePrivilege("_lab", "w");
        requirePrivilege("_edoc", "w");
        String returnMessageHandler = "{\"success\":0,\"message\":\"\"}";

        try (ByteArrayInputStream is = new ByteArrayInputStream(contents)) {
            String filePath = Utilities.savePdfFile(is, fileName);
            if (filePath == null) {
                // savePdfFile returns null on an invalid destination, a name collision or a failed
                // write. Passing that to the handler returned null from this method instead of the
                // initialized failure JSON.
                logger.error("PDF save returned no path; aborting upload");
                return returnMessageHandler;
            }
            HttpServletRequest request = getHttpServletRequest();
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromRequest(request);

            String parsed = parseDocument(loggedInInfo, "PDFDOC", oscarProviderNo, filePath, request.getRemoteAddr());
            if (parsed != null) returnMessageHandler = parsed;
        } catch (Exception e) {
            logger.error("Document upload failed: {}", LogSafe.exceptionTrace(e));
        }
        return returnMessageHandler;
    }

    public String uploadDocumentReference(@WebParam(name = "file_name") String fileName,
                                          @WebParam(name = "contents") byte[] contents,
                                          @WebParam(name = "oscar_provider_no") String oscarProviderNo) {
        requirePrivilege("_lab", "w");
        requirePrivilege("_edoc", "w");
        String returnMessageHandler = "{\"success\":0,\"message\":\"\"}";
        try (ByteArrayInputStream is = new ByteArrayInputStream(contents)) {
            String filePath = Utilities.saveFile(is, fileName);
            if (filePath == null) {
                // Utilities.saveFile returns null when the write failed and the partial file was removed.
                logger.error("Document reference save returned no path; aborting upload");
                return returnMessageHandler;
            }
            HttpServletRequest request = getHttpServletRequest();
            LoggedInInfo loggedInInfo = LoggedInInfo.getLoggedInInfoFromRequest(request);

            String parsed = parseDocument(loggedInInfo, "FHIR_COMMUNICATION_REQUEST", oscarProviderNo, filePath, request.getRemoteAddr());
            if (parsed != null) returnMessageHandler = parsed;
        } catch (Exception e) {
            logger.error("Document upload failed: {}", LogSafe.exceptionTrace(e));
        }
        return returnMessageHandler;
    }

    /**
     * Commits document metadata and routing together for the SOAP document endpoints. A rejected
     * parse rolls everything back and activates the FHIR handler's generated-PDF cleanup.
     * Preserves the existing document endpoints' response and duplicate-delivery semantics.
     *
     * <p>The file the endpoint saved is removed whenever no committed row can reference it: an
     * unknown handler, a transaction that never ran the parse, or a confirmed rollback. A commit,
     * or a commit whose outcome is unknown, keeps it.</p>
     */
    private String parseDocument(LoggedInInfo info, String type, String provider, String filePath, String ipAddr)
            throws IOException {
        File documentDir = PathValidationUtils.getRequiredDocumentDirectory();
        File saved = PathValidationUtils.validateExistingPath(filePath, documentDir);
        MessageHandler handler = HandlerClassFactory.getHandler(type);
        if (handler == null) {
            FileUploadCheck.discardUnreferenced(saved, documentDir);
            return null;
        }
        TransactionTemplate transaction = new TransactionTemplate(Objects.requireNonNull(transactionManager));
        transaction.setIsolationLevel(TransactionDefinition.ISOLATION_READ_COMMITTED);
        transaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        AtomicBoolean parseRan = new AtomicBoolean();
        try {
            return transaction.execute(status -> {
                parseRan.set(true);
                FileUploadCheck.discardOnRollback(saved, documentDir);
                String parsed = handler.parse(info, provider, filePath, 0, ipAddr,
                        messageUploader, repeatedLabReport, phsStarHandlerFactory);
                if (parsed == null) status.setRollbackOnly();
                return parsed;
            });
        } finally {
            // The transaction never ran the parse (it could not start), so nothing references the file.
            if (!parseRan.get()) {
                FileUploadCheck.discardUnreferenced(saved, documentDir);
            }
        }
    }

    /**
     * Writes the SOAP lab's local copy with CREATE_NEW, like the other lab savers: the generated
     * name is only millisecond-unique, and this upload may later delete the file, so it must never
     * be another upload's. Uses the default charset, as FileUtils.writeStringToFile(File, String)
     * wrote it before.
     *
     * @throws IOException if the name is already in use (the file is left untouched) or the write fails
     */
    private static void writeNewLabFile(File labFile, String labContent, File labFolder) throws IOException {
        if (labContent == null) {
            throw new IllegalArgumentException("Lab content cannot be null");
        }
        try {
            Files.writeString(labFile.toPath(), labContent, Charset.defaultCharset(),
                    StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        } catch (FileAlreadyExistsException _) {
            // The file belongs to a concurrent upload; leave it untouched.
            throw new IOException("Generated lab upload name is already in use");
        } catch (IOException | RuntimeException writeFailure) {
            FileUploadCheck.discardUnreferenced(labFile, labFolder);
            throw writeFailure;
        }
    }

    // FindSecBugs PATH_TRAVERSAL_IN: request filename is validated for directory containment via PathValidationUtils before use
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "request filename is validated for directory containment via PathValidationUtils before use")
    private String importLab(String fileName, String labContent, LabType labType, String oscarProviderNo)
            throws Exception {
        HttpServletRequest request = getHttpServletRequest();

        CarlosProperties props = CarlosProperties.getInstance();
        String labFolderPath = props.getProperty("DOCUMENT_DIR") + "labs";
        String retVal = "";

        LoggedInInfo loggedInInfo =
                LoggedInInfo.getLoggedInInfoFromRequest(request);
        String ipAddr = request.getRemoteAddr();


        // Validate filename before any processing
        if (fileName == null || fileName.isEmpty()) {
            throw new IllegalArgumentException("Invalid filename: filename cannot be null or empty");
        }
        
        // Check for path traversal sequences early
        if (fileName.contains("..") || fileName.contains("/") || fileName.contains("\\")) {
            throw new IllegalArgumentException("Invalid filename: contains path traversal characters");
        }
        
        // Canonicalize the lab folder path to establish safe base directory
        File labFolder = new File(labFolderPath).getCanonicalFile();

        if (!labFolder.exists()) {
            if (!labFolder.mkdir()) {
                throw new IOException("Failed to create lab upload folder! " + labFolderPath);
            }
        }

        // Sanitize the filename - remove any remaining dangerous characters
        // Use same naming convention as manually uploaded labs
        String sanitizedFileName = "LabUpload." + fileName.replaceAll("\\.enc$", "") + "." + (new Date()).getTime();

        // Use PathValidationUtils to validate and get safe file path
        File labFile;
        try {
            labFile = PathValidationUtils.validatePath(sanitizedFileName, labFolder);
        } catch (FileValidationException e) {
            throw new SecurityException("Invalid file path", e);
        }

        // Save a copy of the lab locally. This is done to mimic the manual lab
        // upload process.
        writeNewLabFile(labFile, labContent, labFolder);

        // The checksum must commit with all parser writes, including document routing.
        MessageHandler msgHandler = HandlerClassFactory.getHandler(labType.name());
        if (msgHandler == null) {
            FileUploadCheck.discardUnreferenced(labFile, labFolder);
            throw new ParseException("Unsupported lab type", 0);
        }
        // The saved copy is removed for a duplicate, a failed lookup or a rolled-back store, so a
        // sender's retries do not each leave an orphan in the labs folder.
        java.util.concurrent.atomic.AtomicReference<String> audit = new java.util.concurrent.atomic.AtomicReference<>();
        FileUploadCheck.StoreOutcome outcome = FileUploadCheck.storeSavedFileIfNew(labFile, labFolder,
                sanitizedFileName, oscarProviderNo, fileUploadCheckDao, transactionManager, checksumId -> {
                    audit.set(msgHandler.parse(loggedInInfo, getClass().getSimpleName(),
                            labFile.getPath(), checksumId, ipAddr,
                            messageUploader, repeatedLabReport, phsStarHandlerFactory));
                    if (audit.get() == null) {
                        return false;
                    }
                    LogAction.addLogSynchronous(loggedInInfo, "LabUploadWs.importLab",
                            "fileUploadCheckId=" + checksumId);
                    return true;
                });
        if (outcome == FileUploadCheck.StoreOutcome.ALREADY_RECORDED) {
            throw new SQLException("Lab has already been uploaded");
        }
        if (outcome != FileUploadCheck.StoreOutcome.STORED) {
            throw new ParseException(java.util.Objects.requireNonNullElse(msgHandler.getRejectionReason(), "Failed to parse lab"), 0);
        }
        // This contains one line; preserve the SOAP response format.
        retVal = audit.get().replace("\n", "").replace("\r", "");

        return retVal;
    }
}
