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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * File transfer service handling secure Ontario MOH EDT downloads and non-overwriting archive
 * moves.
 *
 * @since 2026-12-19
 */
@Service
public class OnMohFileTransferService {

    /** Audit action name recorded when an MOH return file is downloaded. */
    public static final String DOWNLOAD_AUDIT_ACTION = "billing.moh.download";

    private static final Logger logger = MiscUtils.getLogger();

    private final OnMohFilenameValidator filenameValidator;

    /**
     * Constructs the service with the shared Ontario MOH filename validator.
     *
     * @param filenameValidator OnMohFilenameValidator shared pure-Java validator
     */
    @Autowired
    public OnMohFileTransferService(OnMohFilenameValidator filenameValidator) {
        this.filenameValidator = filenameValidator;
    }

    /**
     * Plain-text localized outcomes accumulated during an archive batch operation.
     *
     * @param infoMessages List&lt;String&gt; localized informational messages
     * @param errorMessages List&lt;String&gt; localized error messages
     * @since 2026-12-19
     */
    public record ArchiveOutcome(List<String> infoMessages, List<String> errorMessages) {

        /** Defensively snapshots message lists. */
        public ArchiveOutcome {
            infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
            errorMessages = errorMessages == null ? List.of() : List.copyOf(errorMessages);
        }
    }

    /**
     * Streams a validated regular MOH EDT file as an attachment, opening the file stream with
     * {@link LinkOption#NOFOLLOW_LINKS} BEFORE recording the synchronous audit log entry.
     *
     * @param folder OnEdtFolder resolved folder (must permit direct access: {@code INBOX} or {@code ARCHIVE})
     * @param downloadFileName String candidate filename from the {@code download} parameter
     * @param loggedInInfo LoggedInInfo authenticated user context for audit logging
     * @param response HttpServletResponse HTTP response receiving status or file bytes
     * @throws IOException if writing an HTTP error or streaming bytes fails
     */
    public void downloadFile(
            OnEdtFolder folder,
            String downloadFileName,
            LoggedInInfo loggedInInfo,
            HttpServletResponse response) throws IOException {
        if (folder == null
                || !folder.directAccessPermitted()
                || !filenameValidator.isValidFilename(downloadFileName)
                || isShellScriptFilename(downloadFileName)) {
            if (isShellScriptFilename(downloadFileName)) {
                logger.warn("Rejected shell script Ontario MOH download request for folder {}",
                        folder != null ? folder.folderCode() : "unknown");
            }
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid download request.");
            return;
        }

        Optional<String> configuredPath = folder.resolveConfiguredPath();
        if (configuredPath.isEmpty()) {
            logger.warn("Ontario MOH EDT directory is not configured for {}", folder.propertyKey());
            response.sendError(
                    HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                    "Ontario MOH file storage is not configured.");
            return;
        }

        Path targetPath;
        try {
            File baseDir = PathValidationUtils.resolveConfiguredDirectory(
                    configuredPath.get(), folder.propertyKey());
            String safeComponent = PathValidationUtils.validatePathComponent(downloadFileName, "download");
            Path logicalPath = baseDir.toPath().resolve(safeComponent);
            if (Files.isSymbolicLink(logicalPath)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Requested file was not found.");
                return;
            }
            File validated = PathValidationUtils.validatePath(safeComponent, baseDir);
            targetPath = validated.toPath();
        } catch (SecurityException e) {
            logger.warn("Rejected unsafe Ontario MOH download path for {}: {}",
                    folder.folderCode(), LogSafe.exceptionTrace(e));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid download request.");
            return;
        }

        if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Requested file was not found.");
            return;
        }

        try (InputStream stream = Files.newInputStream(targetPath, LinkOption.NOFOLLOW_LINKS)) {
            LogAction.addLogSynchronous(
                    loggedInInfo,
                    DOWNLOAD_AUDIT_ACTION,
                    "folder=" + folder.folderCode());

            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setContentType("application/octet-stream");
            response.setHeader(
                    "Content-Disposition",
                    ContentDispositionHeader.attachment(downloadFileName, "moh-file"));
            stream.transferTo(response.getOutputStream());
        } catch (NoSuchFileException _) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "Requested file was not found.");
        } catch (FileSystemException e) {
            if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                response.sendError(HttpServletResponse.SC_NOT_FOUND, "Requested file was not found.");
                return;
            }
            throw e;
        }
    }

    /**
     * Moves selected raw MOH filenames from {@code sourceFolder} into {@code ONEDT_ARCHIVE}
     * without overwriting existing archived files.
     *
     * <p>Submitted names are treated strictly as raw filenames (never passed through
     * {@code URLDecoder.decode}). Unexpected programming exceptions are allowed to propagate.</p>
     *
     * @param sourceFolder OnEdtFolder validated source EDT folder
     * @param rawFileNames List&lt;String&gt; raw filenames submitted for archiving
     * @param locale Locale resolved message-bundle locale
     * @return ArchiveOutcome plain-text localized info and error messages
     */
    public ArchiveOutcome archiveFiles(
            OnEdtFolder sourceFolder, List<String> rawFileNames, Locale locale) {
        List<String> infos = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        if (sourceFolder != OnEdtFolder.INBOX) {
            errors.add(formatLocalized(locale, "billing.moveMohFiles.error.invalidFolder"));
            return new ArchiveOutcome(infos, errors);
        }

        Optional<String> sourceConfigured = sourceFolder.resolveConfiguredPath();
        Optional<String> archiveConfigured = OnEdtFolder.ARCHIVE.resolveConfiguredPath();
        if (sourceConfigured.isEmpty() || archiveConfigured.isEmpty()) {
            logger.warn("Ontario MOH EDT archive configuration missing (source={}, archiveConfigured={})",
                    sourceFolder.propertyKey(), archiveConfigured.isPresent());
            errors.add(formatLocalized(locale, "billing.moveMohFiles.error.invalidFolder"));
            return new ArchiveOutcome(infos, errors);
        }

        File sourceDir;
        File archiveDir;
        try {
            sourceDir = PathValidationUtils.resolveConfiguredDirectory(
                    sourceConfigured.get(), sourceFolder.propertyKey());
            archiveDir = PathValidationUtils.resolveConfiguredDirectory(
                    archiveConfigured.get(), OnEdtFolder.ARCHIVE.propertyKey());
            Files.createDirectories(archiveDir.toPath());
        } catch (IOException | SecurityException e) {
            logger.error("Unable to prepare Ontario MOH archive directories: {}",
                    LogSafe.exceptionTrace(e));
            errors.add(formatLocalized(locale, "billing.moveMohFiles.error.invalidFolder"));
            return new ArchiveOutcome(infos, errors);
        }

        for (String rawFileName : rawFileNames) {
            if (!filenameValidator.isValidFilename(rawFileName)) {
                logger.warn("Rejected invalid Ontario MOH filename for archive: {}",
                        LogSafe.sanitize(rawFileName));
                errors.add(formatLocalized(
                        locale, "billing.moveMohFiles.error.invalidFileLocation", rawFileName));
                continue;
            }

            try {
                PathValidationUtils.validatePathComponent(rawFileName, "mohFile");
                File validatedSource = PathValidationUtils.validatePath(rawFileName, sourceDir);
                File validatedTarget = PathValidationUtils.validatePath(rawFileName, archiveDir);
                Path sourcePath = validatedSource.toPath();
                Path targetPath = validatedTarget.toPath();

                if (!Files.exists(sourcePath, LinkOption.NOFOLLOW_LINKS)) {
                    errors.add(formatLocalized(
                            locale, "billing.moveMohFiles.error.fileMissing", rawFileName));
                    continue;
                }
                if (!Files.isRegularFile(sourcePath, LinkOption.NOFOLLOW_LINKS)) {
                    logger.warn("Rejected non-regular Ontario MOH archive source: {}",
                            LogSafe.sanitize(rawFileName));
                    errors.add(formatLocalized(
                            locale, "billing.moveMohFiles.error.invalidFileLocation", rawFileName));
                    continue;
                }

                // Move without StandardCopyOption.REPLACE_EXISTING so archive collisions fail safely.
                Files.move(sourcePath, targetPath);
                infos.add(formatLocalized(
                        locale, "billing.moveMohFiles.info.archived", rawFileName));
            } catch (SecurityException e) {
                logger.warn("Blocked Ontario MOH archive location violation: {}",
                        LogSafe.exceptionTrace(e));
                errors.add(formatLocalized(
                        locale, "billing.moveMohFiles.error.invalidFileLocation", rawFileName));
            } catch (FileAlreadyExistsException e) {
                logger.warn("Refused overwriting existing archived Ontario MOH file: {}",
                        LogSafe.sanitize(rawFileName));
                errors.add(formatLocalized(
                        locale, "billing.moveMohFiles.error.archiveFailed", rawFileName));
            } catch (IOException e) {
                logger.error("Failed archiving Ontario MOH file from {}: {}",
                        sourceFolder.folderCode(), LogSafe.exceptionTrace(e));
                errors.add(formatLocalized(
                        locale, "billing.moveMohFiles.error.archiveFailed", rawFileName));
            }
        }

        return new ArchiveOutcome(infos, errors);
    }

    /**
     * Resolves a localized pattern from {@code oscarResources} and formats it with
     * {@link MessageFormat}, safely escaping single unescaped apostrophes while preserving
     * already-doubled apostrophes ({@code ''}).
     *
     * @param locale Locale target message-bundle locale
     * @param key String resource bundle key
     * @param args Object... format arguments
     * @return String formatted plain-text localized message
     */
    public static String formatLocalized(Locale locale, String key, Object... args) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        String pattern = LocaleUtils.getMessage(effectiveLocale, key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        String escapedPattern = escapeMessageFormatApostrophes(pattern);
        return new MessageFormat(escapedPattern, effectiveLocale).format(args);
    }

    /**
     * Doubles single unescaped apostrophes for {@link MessageFormat} while preserving existing
     * doubled apostrophe sequences ({@code ''}).
     *
     * @param pattern String raw message pattern
     * @return String apostrophe-safe {@link MessageFormat} pattern
     */
    public static String escapeMessageFormatApostrophes(String pattern) {
        if (pattern == null) {
            return "";
        }
        if (pattern.indexOf('\'') < 0) {
            return pattern;
        }
        StringBuilder builder = new StringBuilder(pattern.length() + 4);
        int length = pattern.length();
        for (int i = 0; i < length; i++) {
            char ch = pattern.charAt(i);
            if (ch == '\'') {
                builder.append("''");
                if (i + 1 < length && pattern.charAt(i + 1) == '\'') {
                    i++;
                }
            } else {
                builder.append(ch);
            }
        }
        return builder.toString();
    }

    private static boolean isShellScriptFilename(String filename) {
        return filename != null && filename.trim().toLowerCase(Locale.ROOT).endsWith(".sh");
    }
}
