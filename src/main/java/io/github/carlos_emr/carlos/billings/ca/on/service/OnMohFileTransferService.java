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
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.carlos.log.LogAction;
import io.github.carlos_emr.carlos.utility.ContentDispositionHeader;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.LoggedInInfo;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Handles secure downloading and archival transfers for Ontario MOH EDT return files.
 *
 * @since 2026-12-18
 */
@Service
public class OnMohFileTransferService {

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Streams a regular file from an accessible Ontario MOH EDT folder ({@link OnEdtFolder#INBOX}
     * or {@link OnEdtFolder#ARCHIVE}) as a binary attachment.
     *
     * <p>Opens the underlying {@link InputStream} with {@link LinkOption#NOFOLLOW_LINKS} BEFORE
     * recording the synchronous audit entry so failed opens never create misleading audit rows.</p>
     *
     * @param loggedInInfo LoggedInInfo authenticated user context for audit logging
     * @param folderParam String requested EDT folder name
     * @param downloadParam String requested regular filename
     * @param response HttpServletResponse HTTP response target
     * @throws IOException if writing the response stream fails
     */
    public void streamDownload(
            LoggedInInfo loggedInInfo,
            String folderParam,
            String downloadParam,
            HttpServletResponse response) throws IOException {
        Optional<OnEdtFolder> folderOpt = OnEdtFolder.fromFolderParam(folderParam);
        if (folderOpt.isEmpty()
                || !folderOpt.get().providesAccessToFiles()
                || !OnMohFilenameValidator.isValidFilename(downloadParam)) {
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid MOH download request");
            return;
        }

        OnEdtFolder folder = folderOpt.get();
        String folderPath = folder.resolveConfiguredPath();
        if (folderPath == null || folderPath.isBlank()) {
            logger.error("Configured MOH EDT directory {} is not set", folder.getPropertyKey());
            response.sendError(HttpServletResponse.SC_SERVICE_UNAVAILABLE, "MOH folder is not configured");
            return;
        }

        String component;
        Path target;
        try {
            component = PathValidationUtils.validatePathComponent(downloadParam, "MOH report");
            File rootDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
            target = PathValidationUtils.validateGeneratedChildPath(component, rootDir).toPath();
        } catch (SecurityException e) {
            logger.warn("Rejected unsafe MOH download path in {}: {}", folder.name(), LogSafe.exceptionTrace(e));
            response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid MOH download request");
            return;
        }

        if (!Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "MOH file not found");
            return;
        }

        try (InputStream in = Files.newInputStream(target, LinkOption.NOFOLLOW_LINKS)) {
            LogAction.addLogSynchronous(loggedInInfo, "MOH file download", folder.name());
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("X-Content-Type-Options", "nosniff");
            response.setHeader("Content-Disposition", ContentDispositionHeader.attachment(component, "report"));
            response.setContentType("application/octet-stream");
            in.transferTo(response.getOutputStream());
        } catch (NoSuchFileException e) {
            response.sendError(HttpServletResponse.SC_NOT_FOUND, "MOH file not found");
        }
    }

    /**
     * Archives selected Ontario MOH files from {@code folder} into {@code ONEDT_ARCHIVE}
     * without overwriting existing archived files.
     *
     * <p>Submitted names are treated as raw display names (never URL-decoded) and verified
     * against both {@link OnMohFilenameValidator} and {@link PathValidationUtils}.</p>
     *
     * @param folder OnEdtFolder validated source EDT folder
     * @param rawFileNames List&lt;String&gt; raw selected filenames from form submission
     * @param locale Locale negotiated request bundle locale
     * @param session HttpSession target session for plain-text flash messages
     */
    public void archiveFiles(
            OnEdtFolder folder,
            List<String> rawFileNames,
            Locale locale,
            HttpSession session) {
        String folderPath = folder.resolveConfiguredPath();
        if (folderPath == null || folderPath.isBlank()) {
            logger.error("Configured MOH EDT directory {} is not set", folder.getPropertyKey());
            WebUtils.addErrorMessage(session,
                    OnMohFilenameValidator.formatLocalizedMessage(locale, "billing.moveMohFiles.error.invalidFolder"));
            return;
        }

        String archivePath = OnEdtFolder.ARCHIVE.resolveConfiguredPath();
        if (archivePath == null || archivePath.isBlank()) {
            logger.error("Configured MOH EDT archive directory {} is not set", OnEdtFolder.ARCHIVE.getPropertyKey());
            for (String fileName : rawFileNames) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.archiveFailed", fileName));
            }
            return;
        }

        File folderDir;
        File archiveDir;
        try {
            folderDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
            archiveDir = PathValidationUtils.resolveConfiguredDirectory(archivePath, "MOH archive folder");
            Files.createDirectories(archiveDir.toPath());
        } catch (IOException | SecurityException e) {
            logger.error("Unable to initialize MOH archive directories: {}", LogSafe.exceptionTrace(e));
            for (String fileName : rawFileNames) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.archiveFailed", fileName));
            }
            return;
        }

        for (String fileName : rawFileNames) {
            if (!OnMohFilenameValidator.isValidFilename(fileName)) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.fileMissing", fileName));
                continue;
            }

            File candidateFile;
            try {
                candidateFile = PathValidationUtils.validatePath(fileName, folderDir);
            } catch (SecurityException e) {
                logger.warn("Rejected unsafe MOH archive candidate {}: {}", // NOSONAR javasecurity:S5145
                        LogSafe.sanitize(fileName), LogSafe.exceptionTrace(e));
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.fileMissing", fileName));
                continue;
            }

            if (!isContainedInAnyConfiguredEdtFolder(candidateFile)) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.invalidFileLocation", fileName));
                continue;
            }

            Path candidatePath = candidateFile.toPath();
            if (!Files.isRegularFile(candidatePath, LinkOption.NOFOLLOW_LINKS)) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.fileMissing", fileName));
                continue;
            }

            try {
                Path destination = PathValidationUtils.validatePath(candidateFile.getName(), archiveDir).toPath();
                Files.move(candidatePath, destination);
                WebUtils.addInfoMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.info.archived", fileName));
            } catch (IOException | SecurityException e) {
                logger.error("Unable to archive MOH file {}: {}", // NOSONAR javasecurity:S5145
                        LogSafe.sanitize(fileName), LogSafe.exceptionTrace(e));
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.archiveFailed", fileName));
            }
        }
    }

    boolean isContainedInAnyConfiguredEdtFolder(File file) {
        for (OnEdtFolder edtFolder : OnEdtFolder.values()) {
            String configured = edtFolder.resolveConfiguredPath();
            if (configured == null || configured.isBlank()) {
                continue;
            }
            try {
                File edtDir = PathValidationUtils.resolveConfiguredDirectory(configured, "MOH EDT folder");
                PathValidationUtils.validateExistingPath(file, edtDir);
                return true;
            } catch (SecurityException _) {
                // Continue checking the remaining configured EDT folders.
            }
        }
        return false;
    }
}
