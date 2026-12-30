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
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.upload;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.dao.UserPropertyDAO;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.FileValidationException;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Clean-room service handling multipart document intake (standard pending documents
 * and incoming-folder PDFs) and authenticated provider upload preference persistence.
 *
 * @since 2026-12-19
 */
@Service
public class DocumentUploadService {

    /** Exact allowlist of incoming document subfolders. */
    public static final Set<String> ALLOWED_INCOMING_FOLDERS = Set.of("Fax", "Mail", "File", "Refile");

    /** Exact allowlist of document upload destinations. */
    public static final Set<String> ALLOWED_DESTINATIONS =
            Set.of(UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS);

    private static final String PREFERRED_QUEUE_ATTR = "preferredQueue";
    private static final String PDF_SUFFIX = ".pdf";
    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final String LAB_TYPE_DOC = "DOC";
    private static final Pattern SIGNED_INTEGER_PATTERN = Pattern.compile("^-?\\d+$");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern DISALLOWED_INCOMING_CHARS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}._-]");

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProgramManager2 programManager2;

    /**
     * Creates the service with Spring-injected collaborators.
     *
     * @param securityInfoManager security privilege checker
     * @param userPropertyDao provider preference repository
     * @param providerInboxRoutingDao provider inbox routing repository
     * @param queueDocumentLinkDao queue-to-document link repository
     * @param programManager2 program domain manager
     */
    @Autowired
    public DocumentUploadService(
            SecurityInfoManager securityInfoManager,
            UserPropertyDAO userPropertyDao,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.userPropertyDao = userPropertyDao;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
    }

    /**
     * Persists the authenticated provider's upload destination when valid and changed.
     *
     * @param loggedInInfo authenticated session context
     * @param destination target destination value
     * @return {@code true} when accepted; {@code false} when destination or provider is invalid
     */
    public boolean saveUploadDestination(LoggedInInfo loggedInInfo, String destination) {
        if (loggedInInfo == null || destination == null || !ALLOWED_DESTINATIONS.contains(destination)) {
            return false;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        saveUserPropertyIfChanged(providerNo, UserProperty.UPLOAD_DOCUMENT_DESTINATION, destination);
        return true;
    }

    /**
     * Persists the authenticated provider's incoming document folder when valid and changed.
     *
     * @param loggedInInfo authenticated session context
     * @param destFolder target incoming folder name
     * @return {@code true} when accepted; {@code false} when folder or provider is invalid
     */
    public boolean saveIncomingDocumentFolder(LoggedInInfo loggedInInfo, String destFolder) {
        if (loggedInInfo == null || destFolder == null || !ALLOWED_INCOMING_FOLDERS.contains(destFolder)) {
            return false;
        }
        String providerNo = loggedInInfo.getLoggedInProviderNo();
        if (providerNo == null || providerNo.isBlank()) {
            return false;
        }
        saveUserPropertyIfChanged(providerNo, UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER, destFolder);
        return true;
    }

    /**
     * Processes a multipart document upload targeting either incoming docs or pending docs.
     *
     * @param command immutable upload request command
     * @return outcome serialized into a 1-element JSON array
     */
    public DocumentUploadOutcome storeUpload(DocumentUploadCommand command) {
        ResourceBundle bundle = resolveBundle(command.locale());
        if (command.uploadedFile() == null) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
        }

        File validatedTemp;
        try {
            validatedTemp = PathValidationUtils.validateUpload(command.uploadedFile());
        } catch (SecurityException ex) {
            logger.warn("Rejected upload temporary file outside approved location");
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
        }

        if (UserProperty.INCOMINGDOCS.equals(command.destination())) {
            return storeIncomingDocument(command, validatedTemp, bundle);
        }
        return storeStandardDocument(command, validatedTemp, bundle);
    }

    /**
     * Extracts and validates an incoming-document PDF basename using only JDK path/string primitives.
     *
     * @param rawFilename client-supplied original filename
     * @return validated safe filename component
     * @throws FileValidationException if blank, traversal-like, or invalid
     */
    public static String sanitizeIncomingFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            throw new FileValidationException("Invalid filename");
        }
        if (rawFilename.indexOf('\0') >= 0) {
            throw new FileValidationException("Invalid filename");
        }
        int lastSep = Math.max(rawFilename.lastIndexOf('/'), rawFilename.lastIndexOf('\\'));
        String base = lastSep >= 0 ? rawFilename.substring(lastSep + 1) : rawFilename;
        if (base.isBlank() || base.contains("/") || base.contains("\\") || base.contains("..")) {
            throw new FileValidationException("Invalid filename");
        }
        String normalized = WHITESPACE_PATTERN.matcher(base.trim()).replaceAll("_");
        normalized = DISALLOWED_INCOMING_CHARS.matcher(normalized).replaceAll("");
        if (normalized.isBlank() || normalized.contains("..")) {
            throw new FileValidationException("Invalid filename");
        }
        return PathValidationUtils.validatePathComponent(normalized, "incomingFilename");
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Target folder is resolved by IncomingDocUtil.getAndCreateIncomingDocumentFilePath "
                    + "against INCOMINGDOCUMENT_DIR and child filename is validated via PathValidationUtils")
    private DocumentUploadOutcome storeIncomingDocument(
            DocumentUploadCommand command, File validatedTemp, ResourceBundle bundle) {
        String cleanFilename;
        try {
            cleanFilename = sanitizeIncomingFilename(command.originalFilename());
        } catch (FileValidationException ex) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.invalidFilename"));
        }

        if (!cleanFilename.toLowerCase(Locale.ROOT).endsWith(PDF_SUFFIX)) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.documentUpload.onlyPdf"));
        }

        long fileSize;
        try {
            fileSize = Files.size(validatedTemp.toPath());
        } catch (IOException ex) {
            logger.error("Failed reading uploaded incoming file size: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }
        if (fileSize <= 0L) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        String trimmedQueue = command.queueId() == null ? "" : command.queueId().trim();
        try {
            IncomingDocumentCapacityResponse.requireQueueAccess(
                    securityInfoManager, command.loggedInInfo(), trimmedQueue);
        } catch (SecurityException ex) {
            logger.warn("Incoming document upload denied by queue authorization");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.error.queueAccessDenied"));
        }

        String destFolder = command.destFolder();
        if (destFolder == null || !ALLOWED_INCOMING_FOLDERS.contains(destFolder)) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
        }

        File incomingRoot;
        try {
            incomingRoot = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"), "INCOMINGDOCUMENT_DIR");
        } catch (SecurityException ex) {
            logger.error("Incoming document upload failed: INCOMINGDOCUMENT_DIR is missing or invalid");
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        File targetFile;
        try {
            String dirPath = IncomingDocUtil.getAndCreateIncomingDocumentFilePath(trimmedQueue, destFolder);
            File targetDir = PathValidationUtils.validateExistingPath(new File(dirPath), incomingRoot);
            targetFile = PathValidationUtils.validateGeneratedChildPath(cleanFilename, targetDir);
        } catch (SecurityException ex) {
            logger.warn("Incoming document target path denied");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.addDocument.errorNoWrite"));
        } catch (RuntimeException ex) {
            logger.error("Failed resolving incoming document directory: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        long bytesWritten;
        try {
            bytesWritten = writeExclusiveCopy(validatedTemp.toPath(), targetFile.toPath());
        } catch (FileAlreadyExistsException ex) {
            logger.warn("Incoming document upload rejected due to existing filename");
            return new DocumentUploadOutcome.Rejected(
                    cleanFilename + " " + bundle.getString("dms.documentUpload.alreadyExists"));
        } catch (IOException ex) {
            logger.error("Failed writing incoming document: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        updateSessionPreferredQueueIfPositive(command.session(), trimmedQueue);
        return new DocumentUploadOutcome.Uploaded(cleanFilename, bytesWritten);
    }

    private DocumentUploadOutcome storeStandardDocument(
            DocumentUploadCommand command, File validatedTemp, ResourceBundle bundle) {
        String validatedFileName;
        try {
            validatedFileName = PathValidationUtils.validateFileName(command.originalFilename());
        } catch (FileValidationException ex) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.invalidFilename"));
        }

        // Pre-write queue validation & authorization BEFORE writing any bytes to DOCUMENT_DIR.
        Integer validatedQueueId = null;
        String trimmedQueue = command.queueId() == null ? "" : command.queueId().trim();
        if (!trimmedQueue.isEmpty() && !"-1".equals(trimmedQueue) && SIGNED_INTEGER_PATTERN.matcher(trimmedQueue).matches()) {
            if (!IncomingDocumentCapacityResponse.positiveId(trimmedQueue)) {
                return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
            }
            try {
                IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, command.loggedInInfo(), trimmedQueue);
            } catch (SecurityException ex) {
                logger.warn("Standard document upload denied by queue authorization");
                return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.error.queueAccessDenied"));
            }
            validatedQueueId = Integer.valueOf(trimmedQueue);
        }

        long fileSize;
        try {
            fileSize = Files.size(validatedTemp.toPath());
        } catch (IOException ex) {
            logger.error("Failed reading uploaded file size: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }
        if (fileSize <= 0L) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        String providerUser = command.loggedInInfo().getLoggedInProviderNo();
        String safeSource = command.source() == null ? "" : command.source();
        EDoc newDoc = new EDoc(
                "",
                "",
                validatedFileName,
                "",
                providerUser,
                providerUser,
                safeSource,
                'A',
                LocalDate.now().toString(),
                "",
                "",
                "demographic",
                "-1",
                0);
        newDoc.setDocPublic("0");
        assignActiveProgram(newDoc, command.loggedInInfo());

        boolean isPdf = validatedFileName.toLowerCase(Locale.ROOT).endsWith(PDF_SUFFIX);
        if (isPdf) {
            newDoc.setContentType(PDF_CONTENT_TYPE);
        } else if (command.contentType() != null && !command.contentType().isBlank()) {
            newDoc.setContentType(command.contentType());
        }

        File documentDir;
        File targetFile;
        try {
            documentDir = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            targetFile = PathValidationUtils.validatePath(newDoc.getFileName(), documentDir);
        } catch (SecurityException ex) {
            logger.warn("Document storage path validation denied");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.addDocument.errorNoWrite"));
        } catch (RuntimeException ex) {
            logger.error("Failed validating document storage directory: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        long bytesWritten;
        try {
            bytesWritten = writeExclusiveCopy(validatedTemp.toPath(), targetFile.toPath());
        } catch (FileAlreadyExistsException ex) {
            // PHI-safe constant warning: never log filename, path, or exception message.
            logger.warn("Document upload rejected due to filename collision in document store");
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorDuplicate"));
        } catch (IOException ex) {
            logger.error("Failed writing uploaded document to store: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        if (isPdf) {
            newDoc.setContentType(PDF_CONTENT_TYPE);
            newDoc.setNumberOfPages(EDocUtil.getPDFPageCount(newDoc.getFileName()));
        }

        String docNo;
        try {
            docNo = EDocUtil.addDocumentSQL(newDoc);
        } catch (RuntimeException ex) {
            removeOrphanedFile(targetFile.toPath());
            logger.error("Failed persisting uploaded document metadata: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        if (docNo == null || docNo.isBlank()) {
            removeOrphanedFile(targetFile.toPath());
            logger.error("Document metadata persistence returned no document identifier");
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        if (!runPostSaveFollowUp(command, providerUser, docNo, validatedQueueId)) {
            // The document and its file are stored. "Not saved" would make the user upload a second copy.
            return new DocumentUploadOutcome.UploadedNotRouted(
                    validatedFileName, bytesWritten, bundle.getString("dms.addDocument.warningNotRouted"));
        }
        return new DocumentUploadOutcome.Uploaded(validatedFileName, bytesWritten);
    }

    private boolean runPostSaveFollowUp(
            DocumentUploadCommand command, String providerUser, String docNo, Integer validatedQueueId) {
        try {
            LogAction.addLog(providerUser, LogConst.ADD, LogConst.CON_DOCUMENT, docNo, command.remoteAddr());
        } catch (Exception auditEx) {
            logger.warn("Audit logging failed for uploaded document {}: {}", docNo, LogSafe.exceptionTrace(auditEx));
        }
        try {
            int numericDocNo = Integer.parseInt(docNo);
            if (command.providerNo() != null && !command.providerNo().isBlank() && providerInboxRoutingDao != null) {
                providerInboxRoutingDao.addToProviderInbox(command.providerNo().trim(), numericDocNo, LAB_TYPE_DOC);
            }
            if (validatedQueueId != null) {
                if (queueDocumentLinkDao != null) {
                    queueDocumentLinkDao.addActiveQueueDocumentLink(validatedQueueId, numericDocNo);
                }
                if (command.session() != null) {
                    command.session().setAttribute(PREFERRED_QUEUE_ATTR, String.valueOf(validatedQueueId));
                }
            } else if (command.session() != null) {
                command.session().removeAttribute(PREFERRED_QUEUE_ATTR);
            }
            return true;
        } catch (Exception routingEx) {
            logger.error("Post-save routing failed for document {}: {}", docNo, LogSafe.exceptionTrace(routingEx));
            return false;
        }
    }

    private void assignActiveProgram(EDoc newDoc, LoggedInInfo loggedInInfo) {
        if (programManager2 == null) {
            return;
        }
        ProgramProvider currentProgram = programManager2.getCurrentProgramInDomain(loggedInInfo);
        if (currentProgram != null && currentProgram.getProgramId() != null) {
            newDoc.setProgramId(currentProgram.getProgramId().intValue());
        }
    }

    private void saveUserPropertyIfChanged(String providerNo, String propertyName, String newValue) {
        UserProperty existing = userPropertyDao.getProp(providerNo, propertyName);
        if (existing == null) {
            UserProperty prop = new UserProperty();
            prop.setProviderNo(providerNo);
            prop.setName(propertyName);
            prop.setValue(newValue);
            userPropertyDao.saveProp(prop);
        } else if (!newValue.equals(existing.getValue())) {
            existing.setValue(newValue);
            userPropertyDao.saveProp(existing);
        }
    }

    private void updateSessionPreferredQueueIfPositive(HttpSession session, String trimmedQueue) {
        if (session == null) {
            return;
        }
        if (IncomingDocumentCapacityResponse.positiveId(trimmedQueue)) {
            session.setAttribute(PREFERRED_QUEUE_ATTR, trimmedQueue);
        } else {
            logger.warn("Skipped updating preferredQueue session attribute for non-positive queue parameter");
        }
    }

    private long writeExclusiveCopy(Path sourcePath, Path destinationPath) throws IOException {
        try (InputStream in = Files.newInputStream(sourcePath);
                OutputStream out = Files.newOutputStream(
                        destinationPath, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            return in.transferTo(out);
        }
    }

    private void removeOrphanedFile(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException cleanupEx) {
            logger.warn("Could not remove orphaned uploaded file after database failure");
        }
    }

    private ResourceBundle resolveBundle(Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        return ResourceBundle.getBundle("oscarResources", effectiveLocale);
    }
}
