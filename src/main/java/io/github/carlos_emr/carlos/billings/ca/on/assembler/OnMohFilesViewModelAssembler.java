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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import io.github.carlos_emr.carlos.billings.ca.on.service.OnMohFileTransferService;
import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel.MohFileEntryDto;
import io.github.carlos_emr.carlos.util.zip;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import io.github.carlos_emr.carlos.utility.WebUtils;
import jakarta.servlet.http.HttpSession;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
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
import java.util.Optional;
import java.util.stream.Stream;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * View-model assembler for {@code /WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * <p>Optionally executes authorized POST archive extraction, snapshots regular non-symlink,
 * non-dot-prefixed files with a single {@code Files.readAttributes(..., NOFOLLOW_LINKS)} call per
 * entry before sorting newest-first, and atomically pops session flash messages into immutable
 * lists.</p>
 *
 * @since 2026-12-19
 */
@Service
public class OnMohFilesViewModelAssembler {

    /** Generic non-PHI notice displayed when archive extraction cannot be performed safely. */
    public static final String GENERIC_UNZIP_FAILURE_MESSAGE =
            "Unable to extract the selected Ontario MOH archive file.";

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private final OnMohFilenameValidator filenameValidator;

    /**
     * Constructs the assembler with the shared Ontario MOH filename validator.
     *
     * @param filenameValidator OnMohFilenameValidator shared pure-Java validator
     */
    @Autowired
    public OnMohFilesViewModelAssembler(OnMohFilenameValidator filenameValidator) {
        this.filenameValidator = filenameValidator;
    }

    /**
     * Assembles the immutable {@link OnMohFilesViewModel} for the selected folder, performing
     * validated archive extraction when requested via authorized POST and atomically popping
     * session flash messages.
     *
     * @param displayFolder OnEdtFolder folder to list (defaults to {@link OnEdtFolder#INBOX} if null)
     * @param unzipFileName String optional archive filename to extract
     * @param performUnzip boolean {@code true} only when an authorized POST requested extraction
     * @param locale Locale resolved message-bundle locale
     * @param session HttpSession current HTTP session for flash message retrieval (may be null)
     * @return OnMohFilesViewModel immutable view model for {@code viewMOHFiles.jsp}
     */
    public OnMohFilesViewModel assemble(
            OnEdtFolder displayFolder,
            String unzipFileName,
            boolean performUnzip,
            Locale locale,
            HttpSession session) {
        OnEdtFolder effectiveFolder = displayFolder != null ? displayFolder : OnEdtFolder.INBOX;
        Optional<String> configuredRoot = effectiveFolder.resolveConfiguredPath();
        String unzipMessage = "";

        if (configuredRoot.isEmpty()) {
            logger.warn("Ontario MOH EDT directory is not configured for {}", effectiveFolder.propertyKey());
            unzipMessage = failureMessageIfUnzipRequested(performUnzip, unzipFileName);
            return buildViewModel(effectiveFolder, Optional.empty(), unzipMessage, locale, session);
        }

        File configuredDir;
        try {
            configuredDir = PathValidationUtils.resolveConfiguredDirectory(
                    configuredRoot.get(), effectiveFolder.propertyKey());
        } catch (SecurityException e) {
            logger.error("Invalid Ontario MOH EDT directory configuration for {}: {}",
                    effectiveFolder.folderCode(), LogSafe.exceptionTrace(e));
            return buildViewModel(effectiveFolder, Optional.empty(),
                    failureMessageIfUnzipRequested(performUnzip, unzipFileName), locale, session);
        }

        if (performUnzip && unzipFileName != null && !unzipFileName.isBlank()) {
            unzipMessage = effectiveFolder.directAccessPermitted()
                    ? extractArchive(configuredDir, unzipFileName, locale, session)
                    : OnMohFileTransferService.formatLocalized(
                            locale, "billing.moveMohFiles.error.invalidFolder");
        }

        return buildViewModel(
                effectiveFolder, snapshotRegularFiles(effectiveFolder, configuredDir), unzipMessage, locale, session);
    }

    private static String failureMessageIfUnzipRequested(boolean performUnzip, String unzipFileName) {
        return (performUnzip && unzipFileName != null && !unzipFileName.isBlank())
                ? GENERIC_UNZIP_FAILURE_MESSAGE
                : "";
    }

    private String extractArchive(
            File configuredDir, String unzipFileName, Locale locale, HttpSession session) {
        if (!filenameValidator.isValidZipFilename(unzipFileName)) {
            logger.warn("Rejected invalid Ontario MOH unzip filename: {}",
                    LogSafe.sanitize(unzipFileName));
            return GENERIC_UNZIP_FAILURE_MESSAGE;
        }
        try {
            PathValidationUtils.validatePathComponent(unzipFileName, "unzipfile");
            File validatedZip = PathValidationUtils.validatePath(unzipFileName, configuredDir);
            if (!Files.isRegularFile(validatedZip.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                logger.warn("Rejected non-regular Ontario MOH unzip target: {}",
                        LogSafe.sanitize(unzipFileName));
                return GENERIC_UNZIP_FAILURE_MESSAGE;
            }
            boolean extracted = zip.unzipXML(configuredDir.getAbsolutePath(), unzipFileName);
            if (extracted) {
                if (session != null) {
                    WebUtils.addInfoMessage(
                            session,
                            OnMohFileTransferService.formatLocalized(
                                    locale, "billing.moveMohFiles.info.unzipped", unzipFileName));
                }
                return "";
            }
            logger.warn("Ontario MOH archive extraction returned false for {}",
                    LogSafe.sanitize(unzipFileName));
            return GENERIC_UNZIP_FAILURE_MESSAGE;
        } catch (SecurityException e) {
            logger.warn("Blocked unsafe Ontario MOH unzip request: {}",
                    LogSafe.exceptionTrace(e));
            return GENERIC_UNZIP_FAILURE_MESSAGE;
        }
    }

    /**
     * Lists the folder, or returns empty when it could not be read, which is not the same as a folder without files.
     */
    private Optional<List<MohFileEntryDto>> snapshotRegularFiles(OnEdtFolder folder, File configuredDir) {
        Path dirPath = configuredDir.toPath();
        if (Files.notExists(dirPath) && folder != OnEdtFolder.INBOX) {
            // The first archived, staged or sent file creates these folders. Nothing in CARLOS creates the inbox,
            // so a missing inbox is a moved or unmounted volume, and ministry reports may be waiting on it.
            logger.info("Ontario MOH EDT directory for {} does not exist yet", folder.propertyKey());
            return Optional.of(List.of());
        }
        if (!Files.isDirectory(dirPath)) {
            logger.error("Ontario MOH EDT directory for {} is missing or not a directory", folder.propertyKey());
            return Optional.empty();
        }
        List<FileSnapshot> snapshots = new ArrayList<>();
        try (Stream<Path> listing = Files.list(dirPath)) {
            listing.forEach(entry -> {
                Path fileNamePath = entry.getFileName();
                if (fileNamePath == null) {
                    return;
                }
                String name = fileNamePath.toString();
                if (name.startsWith(".") || name.toLowerCase(Locale.ROOT).endsWith(".sh")) {
                    return;
                }
                try {
                    BasicFileAttributes attrs = Files.readAttributes(
                            entry, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    if (attrs.isRegularFile() && !attrs.isSymbolicLink()) {
                        snapshots.add(new FileSnapshot(name, attrs.lastModifiedTime().toInstant()));
                    }
                } catch (IOException e) {
                    logger.debug("Skipped transient Ontario MOH entry during listing: {}",
                            LogSafe.exceptionTrace(e));
                }
            });
        } catch (IOException | UncheckedIOException e) {
            logger.error("Failed listing Ontario MOH EDT directory for {}: {}",
                    folder.propertyKey(), LogSafe.exceptionTrace(e));
            return Optional.empty();
        }

        snapshots.sort(Comparator.comparing(FileSnapshot::lastModified)
                .reversed()
                .thenComparing(FileSnapshot::name));

        ZoneId systemZone = ZoneId.systemDefault();
        List<MohFileEntryDto> results = new ArrayList<>(snapshots.size());
        for (FileSnapshot snapshot : snapshots) {
            String encoded = URLEncoder.encode(snapshot.name(), StandardCharsets.UTF_8);
            String formattedDate = DATE_FORMATTER.format(snapshot.lastModified().atZone(systemZone));
            results.add(new MohFileEntryDto(snapshot.name(), encoded, formattedDate));
        }
        return Optional.of(results);
    }

    private static OnMohFilesViewModel buildViewModel(
            OnEdtFolder folder,
            Optional<List<MohFileEntryDto>> listing,
            String unzipMessage,
            Locale locale,
            HttpSession session) {
        List<String> errorMessages = new ArrayList<>(popFlashMessages(session, WebUtils.ERROR_MESSAGE_SESSION_KEY));
        if (listing.isEmpty()) {
            errorMessages.add(OnMohFileTransferService.formatLocalized(
                    locale, "billing.moveMohFiles.error.folderUnreadable"));
        }
        List<String> infoMessages = popFlashMessages(session, WebUtils.INFO_MESSAGE_SESSION_KEY);
        return new OnMohFilesViewModel(
                folder.folderCode(),
                folder == OnEdtFolder.INBOX,
                folder == OnEdtFolder.ARCHIVE,
                folder == OnEdtFolder.OUTBOX,
                folder == OnEdtFolder.SENT,
                folder.directAccessPermitted(),
                listing.isPresent(),
                listing.orElse(List.of()),
                errorMessages,
                infoMessages,
                unzipMessage);
    }

    private static List<String> popFlashMessages(HttpSession session, String sessionKey) {
        if (session == null) {
            return List.of();
        }
        ArrayList<String> popped = WebUtils.popMessages(session, sessionKey);
        return popped == null ? List.of() : List.copyOf(popped);
    }

    private record FileSnapshot(String name, Instant lastModified) {
    }
}
