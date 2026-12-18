/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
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
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.documentManager.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.regex.Pattern;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.commn.dao.ProviderInboxRoutingDao;
import io.github.carlos_emr.carlos.commn.dao.QueueDocumentLinkDao;
import io.github.carlos_emr.carlos.commn.model.UserProperty;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.documentManager.EDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocUtil;
import io.github.carlos_emr.carlos.documentManager.IncomingDocumentCapacityResponse;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.log.LogConst;
import io.github.carlos_emr.carlos.managers.ProgramManager2;
import io.github.carlos_emr.carlos.managers.SecurityInfoManager;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;

/**
 * Clean-room storage service executing incoming-queue PDF uploads and standard clinical document
 * uploads with collision-safe {@link StandardOpenOption#CREATE_NEW} writes, PHI-safe logging,
 * and post-save side-effect error isolation.
 *
 * @since 2026-12-18
 */
public class DocumentUploadStorageService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");
    private static final Pattern DISALLOWED_INCOMING_CHARS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}._-]");
    private static final Pattern DIGITS_ONLY = Pattern.compile("^\\d+$");

    private final SecurityInfoManager securityInfoManager;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProgramManager2 programManager2;

    public DocumentUploadStorageService(
            SecurityInfoManager securityInfoManager,
            ProviderInboxRoutingDao providerInboxRoutingDao,
            QueueDocumentLinkDao queueDocumentLinkDao,
            ProgramManager2 programManager2) {
        this.securityInfoManager = securityInfoManager;
        this.providerInboxRoutingDao = providerInboxRoutingDao;
        this.queueDocumentLinkDao = queueDocumentLinkDao;
        this.programManager2 = programManager2;
    }

    /**
     * Outcome of a single uploaded file transfer.
     *
     * @param success true if persisted cleanly
     * @param name display filename when successful
     * @param size byte length when successful
     * @param error localized error message when unsuccessful
     */
    public record UploadOutcome(boolean success, String name, long size, String error) {
        public static UploadOutcome ok(String name, long size) {
            return new UploadOutcome(true, name, size, null);
        }

        public static UploadOutcome fail(String error) {
            return new UploadOutcome(false, null, 0L, error);
        }
    }

    /**
     * Captures upload metadata supplied by the Struts request.
     */
    public record UploadRequest(
            File tempFile,
            String originalFileName,
            String contentType,
            String destination,
            String queue,
            String destFolder,
            String provider,
            String source,
            String docDesc,
            String docType,
            String observationDate,
            String html) {
    }

    public UploadOutcome store(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            UploadRequest upload) {
        ResourceBundle bundle = ResourceBundle.getBundle(
                "oscarResources", request.getLocale() == null ? Locale.ENGLISH : request.getLocale());

        if (upload.tempFile() == null || upload.originalFileName() == null || upload.originalFileName().isBlank()) {
            return UploadOutcome.fail(bundle.getString("dms.error.uploadError"));
        }

        if (UserProperty.INCOMINGDOCS.equals(upload.destination())) {
            return storeIncomingPdf(loggedInInfo, request, upload, bundle);
        }
        return storeStandardDocument(loggedInInfo, request, upload, bundle);
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Source upload validated via PathValidationUtils.validateUpload; destination validated via resolveConfiguredDirectory and validateGeneratedChildPath")
    private UploadOutcome storeIncomingPdf(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            UploadRequest upload,
            ResourceBundle bundle) {
        String safeName;
        try {
            safeName = sanitizeIncomingFilename(upload.originalFileName());
            PathValidationUtils.validatePathComponent(safeName, "incoming PDF filename");
        } catch (IllegalArgumentException | SecurityException e) {
            return UploadOutcome.fail(bundle.getString("dms.error.invalidFilename"));
        }

        if (!safeName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return UploadOutcome.fail(bundle.getString("dms.documentUpload.onlyPdf"));
        }

        File validatedTemp;
        try {
            validatedTemp = PathValidationUtils.validateUpload(upload.tempFile());
        } catch (SecurityException e) {
            return UploadOutcome.fail(bundle.getString("dms.error.uploadError"));
        }

        long fileSize;
        try {
            fileSize = Files.size(validatedTemp.toPath());
        } catch (IOException e) {
            logger.error("Unable to inspect uploaded incoming PDF size ({})", e.getClass().getSimpleName());
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }
        if (fileSize <= 0L) {
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        String queueId = upload.queue();
        try {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, queueId);
        } catch (SecurityException denied) {
            return UploadOutcome.fail(denied.getMessage() == null ? "Access denied" : denied.getMessage());
        }

        File targetDir;
        File destinationFile;
        try {
            String dirPath = IncomingDocUtil.getIncomingDocumentFilePath(queueId, upload.destFolder());
            targetDir = PathValidationUtils.resolveConfiguredDirectory(dirPath, "incoming document directory");
            destinationFile = PathValidationUtils.validateGeneratedChildPath(safeName, targetDir);
        } catch (IllegalArgumentException | IllegalStateException | SecurityException e) {
            logger.warn("Incoming document destination validation failed ({})", e.getClass().getSimpleName());
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        try {
            Files.createDirectories(targetDir.toPath());
            try (InputStream in = Files.newInputStream(validatedTemp.toPath());
                 OutputStream out = Files.newOutputStream(
                         destinationFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                in.transferTo(out);
            }
        } catch (FileAlreadyExistsException exists) {
            logger.warn("Incoming PDF upload collided with an existing file");
            return UploadOutcome.fail(safeName + " " + bundle.getString("dms.documentUpload.alreadyExists"));
        } catch (IOException e) {
            logger.error("Failed writing incoming PDF upload: {}", LogSafe.exceptionTrace(e));
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        HttpSession session = request.getSession(false);
        if (session != null && queueId != null && !queueId.isBlank()) {
            try {
                int parsedQueue = Integer.parseInt(queueId.trim());
                session.setAttribute("preferredQueue", parsedQueue);
            } catch (NumberFormatException e) {
                logger.warn("Skipping preferredQueue session update due to non-numeric queue identifier");
            }
        }
        return UploadOutcome.ok(safeName, fileSize);
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "Source upload validated via PathValidationUtils.validateUpload; destination validated via PathValidationUtils.validatePath inside DOCUMENT_DIR")
    private UploadOutcome storeStandardDocument(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            UploadRequest upload,
            ResourceBundle bundle) {
        String validatedOriginalName;
        try {
            validatedOriginalName = PathValidationUtils.validateFileName(upload.originalFileName());
        } catch (IllegalArgumentException | SecurityException e) {
            return UploadOutcome.fail(bundle.getString("dms.error.invalidFilename"));
        }

        File validatedTemp;
        try {
            validatedTemp = PathValidationUtils.validateUpload(upload.tempFile());
        } catch (SecurityException e) {
            return UploadOutcome.fail(bundle.getString("dms.error.uploadError"));
        }

        long fileSize;
        try {
            fileSize = Files.size(validatedTemp.toPath());
        } catch (IOException e) {
            logger.error("Unable to inspect uploaded file size ({})", e.getClass().getSimpleName());
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }
        if (fileSize <= 0L) {
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorZeroSize"));
        }

        HttpSession session = request.getSession(false);
        String actingUser = session == null ? null : (String) session.getAttribute("user");
        if (actingUser == null || actingUser.isBlank()) {
            actingUser = loggedInInfo.getLoggedInProviderNo();
        }

        String obsDate = (upload.observationDate() != null && !upload.observationDate().isBlank())
                ? upload.observationDate().trim()
                : ISO_DATE.format(LocalDate.now());
        String desc = upload.docDesc() == null ? "" : upload.docDesc();
        String docType = upload.docType() == null ? "" : upload.docType();
        String html = upload.html() == null ? "" : upload.html();
        String source = upload.source() == null ? "" : upload.source();

        EDoc newDoc = new EDoc(
                desc,
                docType,
                validatedOriginalName,
                html,
                actingUser,
                actingUser,
                source,
                'A',
                obsDate,
                "",
                "",
                "demographic",
                "-1");
        newDoc.setDocPublic("0");
        if (upload.contentType() != null && !upload.contentType().isBlank()) {
            newDoc.setContentType(upload.contentType());
        }

        ProgramProvider activeProgram = programManager2.getCurrentProgramInDomain(loggedInInfo, actingUser);
        if (activeProgram != null && activeProgram.getProgramId() != null) {
            newDoc.setProgramId(activeProgram.getProgramId().intValue());
        }

        String documentDirProp = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (documentDirProp == null || documentDirProp.isBlank()) {
            logger.error("DOCUMENT_DIR is not configured");
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        File destinationFile;
        try {
            File baseDir = new File(documentDirProp);
            destinationFile = PathValidationUtils.validatePath(newDoc.getFileName(), baseDir);
        } catch (SecurityException | IllegalArgumentException e) {
            logger.error("Standard upload destination path rejected ({})", e.getClass().getSimpleName());
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        String docNo;
        try {
            try (InputStream in = Files.newInputStream(validatedTemp.toPath());
                 OutputStream out = Files.newOutputStream(
                         destinationFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                in.transferTo(out);
            }
            if (validatedOriginalName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                newDoc.setContentType("application/pdf");
                newDoc.setNumberOfPages(EDocUtil.getPDFPageCount(destinationFile.getAbsolutePath()));
            }
            docNo = EDocUtil.addDocumentSQL(newDoc);
        } catch (FileAlreadyExistsException exists) {
            // PHI-safe: log constant warning with NO filename and NO exception object.
            logger.warn("Document upload rejected due to same-second destination filename collision");
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorDuplicate"));
        } catch (Exception e) {
            logger.error("Document upload write or SQL insert failed: {}", LogSafe.exceptionTrace(e));
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        if (docNo == null || docNo.isBlank()) {
            logger.error("Document upload SQL persistence returned empty document identifier");
            return UploadOutcome.fail(bundle.getString("dms.addDocument.errorNoWrite"));
        }

        // Post-save side effects MUST be isolated so failures never convert a saved document into an error.
        try {
            LogAction.addLog(actingUser, LogConst.ADD, LogConst.CON_DOCUMENT, docNo, request.getRemoteAddr());
            int parsedDocNo = Integer.parseInt(docNo.trim());

            if (upload.provider() != null && !upload.provider().isBlank()) {
                providerInboxRoutingDao.addToProviderInbox(upload.provider().trim(), parsedDocNo, "DOC");
            }

            String queueParam = upload.queue();
            if (queueParam != null && !"-1".equals(queueParam.trim())) {
                String trimmedQueue = queueParam.trim();
                if (DIGITS_ONLY.matcher(trimmedQueue).matches()) {
                    int parsedQueueId = Integer.parseInt(trimmedQueue);
                    queueDocumentLinkDao.addActiveQueueDocumentLink(parsedQueueId, parsedDocNo);
                    if (session != null) {
                        session.setAttribute("preferredQueue", parsedQueueId);
                    }
                } else if (session != null) {
                    session.removeAttribute("preferredQueue");
                }
            }
        } catch (Exception postSaveFailure) {
            logger.error("Post-save side effects failed for persisted document doc_no={}: {}",
                    LogSafe.sanitize(docNo), LogSafe.exceptionTrace(postSaveFailure));
        }

        return UploadOutcome.ok(validatedOriginalName, fileSize);
    }

    /**
     * Sanitizes an incoming-queue filename without Apache Commons {@code FilenameUtils}.
     */
    public static String sanitizeIncomingFilename(String rawName) {
        if (rawName == null || rawName.isBlank()) {
            throw new IllegalArgumentException("Filename is blank");
        }
        String trimmed = rawName.trim();
        if (trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw new IllegalArgumentException("Filename contains disallowed path characters");
        }
        Path fileNamePath = Path.of(trimmed).getFileName();
        if (fileNamePath == null) {
            throw new IllegalArgumentException("Filename has no file component");
        }
        String base = fileNamePath.toString();
        String normalized = WHITESPACE.matcher(base).replaceAll("_");
        String cleaned = DISALLOWED_INCOMING_CHARS.matcher(normalized).replaceAll("");
        if (cleaned.isBlank() || cleaned.startsWith(".") || cleaned.contains("..")) {
            throw new IllegalArgumentException("Sanitized filename is invalid");
        }
        return cleaned;
    }
}
