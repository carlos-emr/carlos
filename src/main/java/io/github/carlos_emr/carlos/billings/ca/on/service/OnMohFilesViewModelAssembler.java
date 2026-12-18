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
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import jakarta.servlet.http.HttpSession;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFileEntryDto;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.util.zip;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Assembles the immutable {@link OnMohFilesViewModel} for Ontario MOH return-file management,
 * including optional safe ZIP extraction, atomic filesystem snapshotting prior to sorting,
 * and atomic session flash-message retrieval.
 *
 * @since 2026-12-18
 */
@Service
public class OnMohFilesViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter DISPLAY_DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private record FileSnapshot(String name, Instant lastModified) {
    }

    /**
     * Builds the page view model for {@code viewMOHFiles.jsp}.
     *
     * @param resolvedFolder OnEdtFolder resolved EDT folder, or {@code null} to fall back to {@link OnEdtFolder#INBOX}
     * @param folderParam String raw folder parameter from the request
     * @param recordInvalidGetFolder boolean whether to add an invalid-folder flash message when {@code folderParam} was unknown
     * @param allowUnzip boolean {@code true} only for authorized POST requests with unzip intent
     * @param unzipFileParam String optional archive filename to extract
     * @param locale Locale negotiated request bundle locale
     * @param session HttpSession active session for flash messages (may be null)
     * @return OnMohFilesViewModel immutable view model snapshot
     */
    public OnMohFilesViewModel assemble(
            OnEdtFolder resolvedFolder,
            String folderParam,
            boolean recordInvalidGetFolder,
            boolean allowUnzip,
            String unzipFileParam,
            Locale locale,
            HttpSession session) {
        OnEdtFolder effectiveFolder = resolvedFolder != null ? resolvedFolder : OnEdtFolder.INBOX;
        if (resolvedFolder == null && recordInvalidGetFolder && folderParam != null && !folderParam.isBlank()) {
            if (session != null) {
                WebUtils.addErrorMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                        locale, "billing.moveMohFiles.error.invalidFolder"));
            }
        }

        String projectHome = CarlosProperties.getInstance().getProperty("project_home", "");
        String folderPath = effectiveFolder.resolveConfiguredPath();
        String unzipMessage = "";
        List<OnMohFileEntryDto> files = List.of();

        if (folderPath == null || folderPath.isBlank()) {
            logger.error("Configured MOH EDT directory {} is not set", effectiveFolder.getPropertyKey());
        } else {
            if (allowUnzip && unzipFileParam != null && !unzipFileParam.isBlank()) {
                unzipMessage = performUnzip(folderPath, unzipFileParam, locale, session);
            }
            files = listRegularFiles(folderPath);
        }

        List<String> errorMessages = popSessionMessages(session, WebUtils.ERROR_MESSAGE_SESSION_KEY);
        List<String> infoMessages = popSessionMessages(session, WebUtils.INFO_MESSAGE_SESSION_KEY);

        return new OnMohFilesViewModel(
                effectiveFolder.name(),
                effectiveFolder == OnEdtFolder.INBOX,
                effectiveFolder == OnEdtFolder.ARCHIVE,
                effectiveFolder == OnEdtFolder.OUTBOX,
                effectiveFolder == OnEdtFolder.SENT,
                effectiveFolder.providesAccessToFiles(),
                files,
                errorMessages,
                infoMessages,
                projectHome,
                unzipMessage);
    }

    private String performUnzip(String folderPath, String unzipFileParam, Locale locale, HttpSession session) {
        if (!OnMohFilenameValidator.isValidZipFilename(unzipFileParam)) {
            logger.warn("Blocked unsafe or non-zip MOH unzip candidate {}", // NOSONAR javasecurity:S5145
                    LogSafe.sanitize(unzipFileParam));
            return "Unzip blocked: only valid .zip files in the selected MOH folder may be extracted.";
        }
        try {
            File rootDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
            File safeZipFile = PathValidationUtils.validatePath(unzipFileParam, rootDir);
            if (!Files.isRegularFile(safeZipFile.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                return "Unable to unzip file: archive not found.";
            }
            boolean extracted = zip.unzipXML(folderPath, safeZipFile.getName());
            if (extracted) {
                if (session != null) {
                    WebUtils.addInfoMessage(session, OnMohFilenameValidator.formatLocalizedMessage(
                            locale, "billing.moveMohFiles.info.unzipped", safeZipFile.getName()));
                }
                return "";
            }
            return "Unable to extract the selected ZIP archive.";
        } catch (SecurityException e) {
            logger.warn("Blocked MOH unzip due to path validation failure: {}", LogSafe.exceptionTrace(e));
            return "Unzip blocked due to invalid file path.";
        } catch (Exception e) {
            logger.error("Failed to extract MOH ZIP archive: {}", LogSafe.exceptionTrace(e));
            return "Unable to extract the selected ZIP archive.";
        }
    }

    private List<OnMohFileEntryDto> listRegularFiles(String folderPath) {
        File rootDir;
        try {
            rootDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
        } catch (SecurityException e) {
            logger.error("Configured MOH folder failed validation: {}", LogSafe.exceptionTrace(e));
            return List.of();
        }

        Path dirPath = rootDir.toPath();
        if (!Files.isDirectory(dirPath)) {
            return List.of();
        }

        List<FileSnapshot> snapshots = new ArrayList<>();
        try (Stream<Path> stream = Files.list(dirPath)) {
            for (Path entry : stream.toList()) {
                Path fileNamePath = entry.getFileName();
                if (fileNamePath == null) {
                    continue;
                }
                String name = fileNamePath.toString();
                if (name.startsWith(".") || name.toLowerCase(Locale.ROOT).endsWith(".sh")) {
                    continue;
                }
                try {
                    BasicFileAttributes attrs = Files.readAttributes(
                            entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (!attrs.isRegularFile()) {
                        continue;
                    }
                    snapshots.add(new FileSnapshot(name, attrs.lastModifiedTime().toInstant()));
                } catch (IOException e) {
                    logger.warn("Skipping unreadable MOH directory entry {}: {}", // NOSONAR javasecurity:S5145
                            LogSafe.sanitize(name), LogSafe.exceptionTrace(e));
                }
            }
        } catch (IOException e) {
            logger.error("Failed to list MOH directory entries: {}", LogSafe.exceptionTrace(e));
            return List.of();
        }

        snapshots.sort(Comparator.comparing(FileSnapshot::lastModified).reversed()
                .thenComparing(FileSnapshot::name));

        ZoneId zone = ZoneId.systemDefault();
        List<OnMohFileEntryDto> entries = new ArrayList<>(snapshots.size());
        for (FileSnapshot snapshot : snapshots) {
            String formattedDate = DISPLAY_DATE_FORMATTER.format(snapshot.lastModified().atZone(zone).toLocalDate());
            String encodedName = URLEncoder.encode(snapshot.name(), StandardCharsets.UTF_8);
            entries.add(new OnMohFileEntryDto(snapshot.name(), encodedName, formattedDate, ""));
        }
        return List.copyOf(entries);
    }

    private static List<String> popSessionMessages(HttpSession session, String sessionKey) {
        if (session == null) {
            return List.of();
        }
        List<String> popped = WebUtils.popMessages(session, sessionKey);
        return popped == null ? List.of() : List.copyOf(popped);
    }
}
