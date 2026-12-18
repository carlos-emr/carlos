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
package io.github.carlos_emr.carlos.documentManager.actions;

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
import java.util.MissingResourceException;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.CarlosProperties;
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
import io.github.carlos_emr.carlos.PMmodule.model.ProgramProvider;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * Handles document upload storage (both standard {@code DOCUMENT_DIR} uploads and
 * {@code incomingDocs} folder uploads) and authenticated upload preference persistence.
 *
 * @since 2026-12-18
 */
@Service
public class DocumentUploadStorageService {

    static final Set<String> ALLOWED_DESTINATIONS = Set.of(UserProperty.PENDINGDOCS, UserProperty.INCOMINGDOCS);
    static final Set<String> ALLOWED_INCOMING_FOLDERS = Set.of("Fax", "Mail", "File", "Refile");

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final String BUNDLE_BASE = "oscarResources";
    private static final Pattern SIGNED_INTEGER = Pattern.compile("^[+-]?[0-9]+$");
    private static final Pattern DISALLOWED_INCOMING_CHARS = Pattern.compile("[^\\p{L}\\p{M}\\p{N}._-]");
    private static final DateTimeFormatter ISO_DATE = DateTimeFormatter.ISO_LOCAL_DATE;

    private final SecurityInfoManager securityInfoManager;
    private final UserPropertyDAO userPropertyDao;
    private final ProviderInboxRoutingDao providerInboxRoutingDao;
    private final QueueDocumentLinkDao queueDocumentLinkDao;
    private final ProgramManager2 programManager2;

    /**
     * Outcome of a document upload attempt mapped to HTTP status and single-element JSON response.
     *
     * @param httpStatus HTTP status code ({@code 200} or {@code 403})
     * @param success    whether upload succeeded
     * @param name       uploaded filename on success
     * @param size       uploaded file byte size on success
     * @param error      localized or fixed error message on failure
     */
    public record UploadResult(int httpStatus, boolean success, String name, long size, String error) {

        static UploadResult ok(String name, long size) {
            return new UploadResult(HttpServletResponse.SC_OK, true, name, size, null);
        }

        static UploadResult error(int httpStatus, String message) {
            return new UploadResult(httpStatus, false, null, 0L, message);
        }
    }

    @Autowired
    public DocumentUploadStorageService(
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
     * Persists the authenticated provider's upload destination preference if changed.
     *
     * @return {@code true} if {@code destination} is valid and handled; {@code false} if invalid
     */
    public boolean saveUploadDestination(LoggedInInfo loggedInInfo, String destination) {
        if (destination == null || !ALLOWED_DESTINATIONS.contains(destination)) {
            return false;
        }
        savePreferenceIfChanged(
                loggedInInfo.getLoggedInProviderNo(),
                UserProperty.UPLOAD_DOCUMENT_DESTINATION,
                destination);
        return true;
    }

    /**
     * Persists the authenticated provider's incoming document folder preference if changed.
     *
     * @return {@code true} if {@code destFolder} is valid and handled; {@code false} if invalid
     */
    public boolean saveUploadIncomingFolder(LoggedInInfo loggedInInfo, String destFolder) {
        if (destFolder == null || !ALLOWED_INCOMING_FOLDERS.contains(destFolder)) {
            return false;
        }
        savePreferenceIfChanged(
                loggedInInfo.getLoggedInProviderNo(),
                UserProperty.UPLOAD_INCOMING_DOCUMENT_FOLDER,
                destFolder);
        return true;
    }

    /**
     * Stores an uploaded document into either {@code incomingDocs} or standard {@code DOCUMENT_DIR}.
     */
    public UploadResult storeUpload(
            LoggedInInfo loggedInInfo, HttpServletRequest request, DocumentUploadCommand command) {
        Locale locale = LocaleUtils.resolveBundleLocale(request);
        if (command.uploadedFile() == null) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to process uploaded document."));
        }
        if (UserProperty.INCOMINGDOCS.equals(command.destination())) {
            return storeIncomingUpload(loggedInInfo, request, command, locale);
        }
        return storeStandardUpload(loggedInInfo, request, command, locale);
    }

    private UploadResult storeIncomingUpload(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            DocumentUploadCommand command,
            Locale locale) {
        String sanitizedName;
        try {
            sanitizedName = sanitizeIncomingFilename(command.originalFileName());
        } catch (IllegalArgumentException | SecurityException ex) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.error.invalidFilename", "Invalid filename."));
        }

        if (!sanitizedName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.documentUpload.onlyPdf", "Only PDF files are accepted."));
        }

        File validatedUpload;
        try {
            validatedUpload = PathValidationUtils.validateUpload(command.uploadedFile());
        } catch (SecurityException ex) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to read uploaded document."));
        }

        long fileSize = validatedUpload.length();
        if (fileSize <= 0L) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorZeroSize", "Uploaded file is empty."));
        }

        String queueId = command.queue() == null ? "" : command.queue().trim();
        String destFolder = command.destFolder() == null ? "" : command.destFolder().trim();
        if (!ALLOWED_INCOMING_FOLDERS.contains(destFolder)) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Invalid destination folder."));
        }

        try {
            IncomingDocumentCapacityResponse.requireQueueAccess(securityInfoManager, loggedInInfo, queueId);
        } catch (SecurityException ex) {
            return UploadResult.error(
                    HttpServletResponse.SC_FORBIDDEN,
                    "You do not have access to this document queue.");
        }

        File destinationFile;
        try {
            String targetDirPath = IncomingDocUtil.getAndCreateIncomingDocumentFilePath(queueId, destFolder);
            File targetDir = PathValidationUtils.validateConfiguredDirectory(targetDirPath, "incoming document folder");
            destinationFile = PathValidationUtils.validateGeneratedChildPath(sanitizedName, targetDir);
        } catch (RuntimeException ex) {
            LOGGER.error("Failed to resolve incoming document folder ({})", ex.getClass().getName());
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to store incoming document."));
        }

        try (InputStream in = PathValidationUtils.openValidatedUploadInputStream(validatedUpload);
             OutputStream out = Files.newOutputStream(
                     destinationFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
            in.transferTo(out);
        } catch (FileAlreadyExistsException ex) {
            LOGGER.warn("Incoming document upload rejected: target file already exists");
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    sanitizedName + " " + msg(locale, "dms.documentUpload.alreadyExists", "already exists."));
        } catch (IOException ex) {
            LOGGER.error("Incoming document write failed ({}): {}", ex.getClass().getName(), LogSafe.exceptionTrace(ex));
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to write uploaded file."));
        }

        storePreferredQueueIfPositive(request.getSession(false), queueId);
        return UploadResult.ok(sanitizedName, fileSize);
    }

    private UploadResult storeStandardUpload(
            LoggedInInfo loggedInInfo,
            HttpServletRequest request,
            DocumentUploadCommand command,
            Locale locale) {
        String safeFileName;
        try {
            safeFileName = PathValidationUtils.validateFileName(command.originalFileName());
        } catch (SecurityException ex) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.error.invalidFilename", "Invalid filename."));
        }

        // Pre-write queue validation & authorization BEFORE writing any bytes to DOCUMENT_DIR.
        Integer validatedQueueId = null;
        String rawQueue = command.queue() == null ? null : command.queue().trim();
        if (rawQueue != null && !rawQueue.isEmpty() && !"-1".equals(rawQueue)
                && SIGNED_INTEGER.matcher(rawQueue).matches()) {
            try {
                int parsed = Integer.parseInt(rawQueue);
                if (parsed <= 0) {
                    return UploadResult.error(
                            HttpServletResponse.SC_OK,
                            msg(locale, "dms.addDocument.errorNoWrite", "Invalid document queue."));
                }
                IncomingDocumentCapacityResponse.requireQueueAccess(
                        securityInfoManager, loggedInInfo, Integer.toString(parsed));
                validatedQueueId = parsed;
            } catch (NumberFormatException ex) {
                return UploadResult.error(
                        HttpServletResponse.SC_OK,
                        msg(locale, "dms.addDocument.errorNoWrite", "Invalid document queue."));
            } catch (SecurityException ex) {
                return UploadResult.error(
                        HttpServletResponse.SC_FORBIDDEN,
                        "You do not have access to this document queue.");
            }
        }

        File validatedUpload;
        try {
            validatedUpload = PathValidationUtils.validateUpload(command.uploadedFile());
        } catch (SecurityException ex) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to read uploaded file."));
        }

        long fileSize = validatedUpload.length();
        if (fileSize <= 0L) {
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorZeroSize", "Uploaded file is empty."));
        }

        HttpSession session = request.getSession(false);
        String actingUser = session != null && session.getAttribute("user") != null
                ? String.valueOf(session.getAttribute("user"))
                : loggedInInfo.getLoggedInProviderNo();

        EDoc newDoc = new EDoc(
                "",
                "",
                safeFileName,
                "",
                actingUser,
                actingUser,
                command.source() == null ? "" : command.source(),
                'A',
                LocalDate.now().format(ISO_DATE),
                "",
                "",
                "demographic",
                "-1");
        newDoc.setDocPublic("0");
        if (programManager2 != null) {
            ProgramProvider currentProgram = programManager2.getCurrentProgramInDomain(loggedInInfo, actingUser);
            if (currentProgram != null && currentProgram.getProgramId() != null) {
                newDoc.setProgramId(currentProgram.getProgramId().intValue());
            }
        }

        String storedFileName = newDoc.getFileName();
        File baseDir;
        File destinationFile;
        try {
            baseDir = PathValidationUtils.resolveConfiguredDirectory(
                    CarlosProperties.getInstance().getProperty("DOCUMENT_DIR"), "DOCUMENT_DIR");
            destinationFile = PathValidationUtils.validatePath(storedFileName, baseDir);
        } catch (RuntimeException ex) {
            LOGGER.error("Failed to resolve DOCUMENT_DIR destination ({})", ex.getClass().getName());
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to write uploaded file."));
        }

        boolean fileWritten = false;
        String docNo;
        try {
            try (InputStream in = PathValidationUtils.openValidatedUploadInputStream(validatedUpload);
                 OutputStream out = Files.newOutputStream(
                         destinationFile.toPath(), StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)) {
                in.transferTo(out);
                fileWritten = true;
            }

            if (storedFileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                newDoc.setContentType("application/pdf");
                int pages = EDocUtil.getPDFPageCount(destinationFile.getAbsolutePath());
                newDoc.setNumberOfPages(pages);
            } else if (command.contentType() != null && !command.contentType().isBlank()) {
                newDoc.setContentType(command.contentType());
            }

            docNo = EDocUtil.addDocumentSQL(newDoc);
            if (docNo == null || docNo.isBlank()) {
                deleteQuietly(destinationFile.toPath());
                return UploadResult.error(
                        HttpServletResponse.SC_OK,
                        msg(locale, "dms.addDocument.errorNoWrite", "Unable to record uploaded document."));
            }
        } catch (FileAlreadyExistsException ex) {
            // PHI-safe: log constant warning ONLY (no filename, no exception message containing path).
            LOGGER.warn("Document upload rejected due to duplicate filename collision in DOCUMENT_DIR");
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorDuplicate", "A document with this name already exists."));
        } catch (IOException | RuntimeException ex) {
            if (fileWritten) {
                deleteQuietly(destinationFile.toPath());
            }
            LOGGER.error("Document upload write or SQL persistence failed: {}", LogSafe.exceptionTrace(ex));
            return UploadResult.error(
                    HttpServletResponse.SC_OK,
                    msg(locale, "dms.addDocument.errorNoWrite", "Unable to write uploaded file."));
        }

        // Post-save side effects isolated so failures NEVER flip a committed document into an error.
        runPostSaveSideEffects(loggedInInfo, session, actingUser, docNo, command.provider(), validatedQueueId);
        return UploadResult.ok(safeFileName, fileSize);
    }

    private void runPostSaveSideEffects(
            LoggedInInfo loggedInInfo,
            HttpSession session,
            String actingUser,
            String docNo,
            String targetProvider,
            Integer validatedQueueId) {
        try {
            LogAction.addLog(actingUser, LogConst.ADD, LogConst.CON_DOCUMENT, docNo, loggedInInfo.getIp());
            int parsedDocNo = Integer.parseInt(docNo.trim());
            if (targetProvider != null && !targetProvider.isBlank() && providerInboxRoutingDao != null) {
                providerInboxRoutingDao.addToProviderInbox(targetProvider.trim(), parsedDocNo, "DOC");
            }
            if (validatedQueueId != null) {
                if (queueDocumentLinkDao != null) {
                    queueDocumentLinkDao.addActiveQueueDocumentLink(validatedQueueId, parsedDocNo);
                }
                if (session != null) {
                    session.setAttribute("preferredQueue", Integer.toString(validatedQueueId));
                }
            } else if (session != null) {
                session.removeAttribute("preferredQueue");
            }
        } catch (Exception ex) {
            LOGGER.error("Post-save side effect failed for persisted document doc_no={} ({})",
                    LogSafe.sanitize(docNo), ex.getClass().getName());
        }
    }

    private void savePreferenceIfChanged(String providerNo, String propName, String value) {
        UserProperty existing = userPropertyDao.getProp(providerNo, propName);
        if (existing != null && value.equals(existing.getValue())) {
            return;
        }
        userPropertyDao.saveProp(providerNo, propName, value);
    }

    static String sanitizeIncomingFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isBlank()) {
            throw new IllegalArgumentException("Empty filename");
        }
        String trimmed = rawFilename.trim();
        if (trimmed.contains("/") || trimmed.contains("\\") || trimmed.contains("..")) {
            throw new SecurityException("Path separator or traversal rejected");
        }
        Path fileNamePath = Path.of(trimmed).getFileName();
        if (fileNamePath == null) {
            throw new IllegalArgumentException("Missing filename component");
        }
        String normalized = fileNamePath.toString().replaceAll("\\s+", "_");
        String cleaned = DISALLOWED_INCOMING_CHARS.matcher(normalized).replaceAll("");
        if (cleaned.isEmpty() || ".".equals(cleaned) || "..".equals(cleaned)) {
            throw new IllegalArgumentException("Sanitized filename is empty");
        }
        return PathValidationUtils.validatePathComponent(cleaned, "incoming document filename");
    }

    private static void storePreferredQueueIfPositive(HttpSession session, String queueId) {
        if (session == null || queueId == null || queueId.isBlank()) {
            return;
        }
        try {
            int parsed = Integer.parseInt(queueId.trim());
            if (parsed > 0) {
                session.setAttribute("preferredQueue", Integer.toString(parsed));
            } else {
                LOGGER.warn("Ignoring non-positive preferredQueue value");
            }
        } catch (NumberFormatException ex) {
            LOGGER.warn("Ignoring non-numeric preferredQueue value");
        }
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            LOGGER.warn("Failed to clean up orphaned document file after SQL error ({})", ex.getClass().getName());
        }
    }

    private static String msg(Locale locale, String key, String fallback) {
        try {
            return ResourceBundle.getBundle(BUNDLE_BASE, locale).getString(key);
        } catch (MissingResourceException ex) {
            return fallback;
        }
    }
}
