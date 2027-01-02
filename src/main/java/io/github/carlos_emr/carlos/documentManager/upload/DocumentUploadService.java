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
import java.util.Arrays;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.commons.lang3.StringUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

/**
 * Clean-room service handling multipart document intake (standard pending documents
 * and incoming-folder PDFs).
 *
 * @since 2026-12-19
 */
@Service
public class DocumentUploadService {

    /** In the session: number of the queue that took the last upload. The document uploader opens with it. */
    public static final String PREFERRED_QUEUE = "preferredQueue";

    private static final String PDF_SUFFIX = ".pdf";
    private static final String PDF_CONTENT_TYPE = "application/pdf";
    private static final String DEFAULT_CONTENT_TYPE = "application/octet-stream";
    private static final byte[] PDF_HEADER = {'%', 'P', 'D', 'F', '-'};
    private static final int MAX_SOURCE_LENGTH = 60;
    private static final int MAX_CONTENT_TYPE_LENGTH = 255;
    private static final Pattern SIGNED_INTEGER_PATTERN = Pattern.compile("^-?\\d+$");
    private static final Pattern SAFE_CONTENT_TYPE = Pattern.compile(
            "^[a-z0-9][a-z0-9!#$&^_.+-]*/[a-z0-9][a-z0-9!#$&^_.+-]*$");
    private static final Set<String> DANGEROUS_CONTENT_TYPES = Set.of(
            "text/html",
            "application/xhtml+xml",
            "image/svg+xml",
            "text/xml",
            "application/xml",
            "text/javascript",
            "application/javascript",
            "application/x-javascript",
            "application/ecmascript",
            "text/ecmascript");
    private static final Pattern WHITESPACE_PATTERN = Pattern.compile("\\s+");
    private static final Pattern DISALLOWED_INCOMING_CHARS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}._-]");

    private static final Logger logger = MiscUtils.getLogger();

    private final SecurityInfoManager securityInfoManager;
    private final UploadedDocumentPersister documents;
    private final ProgramManager2 programManager2;

    public DocumentUploadService(SecurityInfoManager securityInfoManager, UploadedDocumentPersister documents,
            ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.documents = documents;
        this.programManager2 = programManager2;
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

        if (UserProperty.INCOMINGDOCS.equals(command.destination())) {
            return storeIncomingDocument(command, bundle);
        }
        return storeStandardDocument(command, bundle);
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
            DocumentUploadCommand command, ResourceBundle bundle) {
        String cleanFilename;
        try {
            cleanFilename = sanitizeIncomingFilename(command.uploadedFile().getOriginalFilename());
        } catch (FileValidationException _) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.invalidFilename"));
        }

        if (!cleanFilename.toLowerCase(Locale.ROOT).endsWith(PDF_SUFFIX)) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.documentUpload.onlyPdf"));
        }

        if (command.uploadedFile().isEmpty()) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        String trimmedQueue = command.queueId() == null ? "" : command.queueId().trim();
        try {
            IncomingDocumentCapacityResponse.requireQueueAccess(
                    securityInfoManager, command.loggedInInfo(), trimmedQueue);
        } catch (SecurityException _) {
            logger.warn("Incoming document upload denied by queue authorization");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.error.queueAccessDenied"));
        }

        String destFolder = command.destFolder();
        if (!DocumentUploadPreferencesService.isIncomingFolder(destFolder)) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
        }

        if (!hasPdfHeader(command.uploadedFile())) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.documentUpload.onlyPdf"));
        }

        File incomingRoot;
        try {
            incomingRoot = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("INCOMINGDOCUMENT_DIR"), "INCOMINGDOCUMENT_DIR");
        } catch (SecurityException _) {
            logger.error("Incoming document upload failed: INCOMINGDOCUMENT_DIR is missing or invalid");
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        File targetFile;
        try {
            String dirPath = IncomingDocUtil.getAndCreateIncomingDocumentFilePath(trimmedQueue, destFolder);
            File targetDir = PathValidationUtils.validateExistingPath(new File(dirPath), incomingRoot);
            targetFile = PathValidationUtils.validateGeneratedChildPath(cleanFilename, targetDir);
        } catch (SecurityException _) {
            logger.warn("Incoming document target path denied");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.addDocument.errorNoWrite"));
        } catch (RuntimeException ex) {
            logger.error("Failed resolving incoming document directory: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        long bytesWritten;
        try {
            bytesWritten = writeNewFile(command.uploadedFile(), targetFile.toPath());
        } catch (FileAlreadyExistsException _) {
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
            DocumentUploadCommand command, ResourceBundle bundle) {
        String validatedFileName;
        try {
            validatedFileName = PathValidationUtils.validateFileName(command.uploadedFile().getOriginalFilename());
        } catch (FileValidationException _) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.invalidFilename"));
        }

        // Pre-write queue validation & authorization BEFORE writing any bytes to DOCUMENT_DIR.
        Integer validatedQueueId = null;
        String trimmedQueue = command.queueId() == null ? "" : command.queueId().trim();
        if (!trimmedQueue.isEmpty() && !"-1".equals(trimmedQueue)) {
            if (!SIGNED_INTEGER_PATTERN.matcher(trimmedQueue).matches()
                    || !IncomingDocumentCapacityResponse.positiveId(trimmedQueue)) {
                return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
            }
            try {
                IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, command.loggedInInfo(), trimmedQueue);
            } catch (SecurityException _) {
                logger.warn("Standard document upload denied by queue authorization");
                return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.error.queueAccessDenied"));
            }
            validatedQueueId = Integer.valueOf(trimmedQueue);
        }

        if (command.uploadedFile().isEmpty()) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        boolean isPdf = validatedFileName.toLowerCase(Locale.ROOT).endsWith(PDF_SUFFIX);
        String normalizedContentType = isPdf
                ? PDF_CONTENT_TYPE
                : normalizeContentType(command.uploadedFile().getContentType());
        if (isPdf && !hasPdfHeader(command.uploadedFile())) {
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.error.uploadError"));
        }
        if (!isPdf && PDF_CONTENT_TYPE.equals(normalizedContentType) && !hasPdfHeader(command.uploadedFile())) {
            normalizedContentType = DEFAULT_CONTENT_TYPE;
        }

        String providerUser = command.loggedInInfo().getLoggedInProviderNo();
        String safeSource = boundSource(command.source());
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

        newDoc.setContentType(normalizedContentType);

        File documentDir;
        File targetFile;
        try {
            documentDir = PathValidationUtils.validateConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            targetFile = PathValidationUtils.validatePath(newDoc.getFileName(), documentDir);
        } catch (SecurityException _) {
            logger.warn("Document storage path validation denied");
            return new DocumentUploadOutcome.Forbidden(bundle.getString("dms.addDocument.errorNoWrite"));
        } catch (RuntimeException ex) {
            logger.error("Failed validating document storage directory: {}", LogSafe.exceptionTrace(ex));
            return new DocumentUploadOutcome.Rejected(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        long bytesWritten;
        try {
            bytesWritten = writeNewFile(command.uploadedFile(), targetFile.toPath());
        } catch (FileAlreadyExistsException _) {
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

        int docNo;
        try {
            docNo = documents.store(newDoc);
        } catch (RuntimeException ex) {
            removeOrphanedFile(targetFile.toPath());
            logger.error("Failed persisting uploaded document metadata: {}", LogSafe.exceptionTrace(ex));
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
            DocumentUploadCommand command, String providerUser, int docNo, Integer validatedQueueId) {
        try {
            LogAction.addLog(providerUser, LogConst.ADD, LogConst.CON_DOCUMENT, String.valueOf(docNo), command.remoteAddr());
        } catch (Exception auditEx) {
            logger.warn("Audit logging failed for uploaded document {}: {}", docNo, LogSafe.exceptionTrace(auditEx));
        }
        try {
            documents.route(docNo, StringUtils.trimToNull(command.providerNo()), validatedQueueId);
        } catch (RuntimeException routingEx) {
            logger.error("Post-save routing failed for document {}: {}", docNo, LogSafe.exceptionTrace(routingEx));
            return false;
        }
        rememberQueue(command.session(), validatedQueueId);
        return true;
    }

    private static void rememberQueue(HttpSession session, Integer queueId) {
        if (session == null) {
            return;
        }
        if (queueId == null) {
            session.removeAttribute(PREFERRED_QUEUE);
        } else {
            session.setAttribute(PREFERRED_QUEUE, String.valueOf(queueId));
        }
    }

    private void assignActiveProgram(EDoc newDoc, LoggedInInfo loggedInInfo) {
        ProgramProvider currentProgram = programManager2.getCurrentProgramInDomain(loggedInInfo);
        if (currentProgram != null && currentProgram.getProgramId() != null) {
            newDoc.setProgramId(currentProgram.getProgramId().intValue());
        }
    }

    private void updateSessionPreferredQueueIfPositive(HttpSession session, String trimmedQueue) {
        if (session == null) {
            return;
        }
        if (IncomingDocumentCapacityResponse.positiveId(trimmedQueue)) {
            session.setAttribute(PREFERRED_QUEUE, trimmedQueue);
        } else {
            logger.warn("Skipped updating preferredQueue session attribute for non-positive queue parameter");
        }
    }

    /**
     * Never overwrites a file. After a failure the part that was written is gone: in the folder of incoming documents
     * it would look like a document, and the next attempt would find the name taken.
     */
    private long writeNewFile(MultipartFile source, Path target) throws IOException {
        try (InputStream in = source.getInputStream()) {
            OutputStream out = Files.newOutputStream(target, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
            try (out) {
                return in.transferTo(out);
            } catch (IOException failure) {
                removeOrphanedFile(target);
                throw failure;
            }
        }
    }

    private void removeOrphanedFile(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException cleanupEx) {
            logger.warn("Could not remove the file of a failed upload: {}", LogSafe.exceptionTrace(cleanupEx));
        }
    }

    private static boolean hasPdfHeader(MultipartFile file) {
        try (InputStream in = file.getInputStream()) {
            byte[] header = in.readNBytes(PDF_HEADER.length);
            return Arrays.equals(header, PDF_HEADER);
        } catch (IOException ex) {
            logger.warn("Failed reading uploaded file header for PDF validation: {}", LogSafe.exceptionTrace(ex));
            return false;
        }
    }

    private static String boundSource(String rawSource) {
        if (rawSource == null) {
            return "";
        }
        String trimmed = rawSource.trim();
        if (trimmed.codePointCount(0, trimmed.length()) <= MAX_SOURCE_LENGTH) {
            return trimmed;
        }
        return trimmed.substring(0, trimmed.offsetByCodePoints(0, MAX_SOURCE_LENGTH));
    }

    private static String normalizeContentType(String rawContentType) {
        if (rawContentType == null || rawContentType.isBlank()) {
            return DEFAULT_CONTENT_TYPE;
        }
        String trimmed = rawContentType.trim();
        if (trimmed.indexOf('\r') >= 0 || trimmed.indexOf('\n') >= 0) {
            return DEFAULT_CONTENT_TYPE;
        }
        int semicolon = trimmed.indexOf(';');
        String mediaType = (semicolon >= 0 ? trimmed.substring(0, semicolon) : trimmed)
                .trim().toLowerCase(Locale.ROOT);
        if (mediaType.length() > MAX_CONTENT_TYPE_LENGTH
                || !SAFE_CONTENT_TYPE.matcher(mediaType).matches()
                || DANGEROUS_CONTENT_TYPES.contains(mediaType)
                || mediaType.endsWith("+xml")) {
            return DEFAULT_CONTENT_TYPE;
        }
        return mediaType;
    }

    private ResourceBundle resolveBundle(Locale locale) {
        Locale effectiveLocale = locale != null ? locale : Locale.getDefault();
        return ResourceBundle.getBundle("oscarResources", effectiveLocale);
    }
}
