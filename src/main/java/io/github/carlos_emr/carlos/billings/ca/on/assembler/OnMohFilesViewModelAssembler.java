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
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohFilesViewModel.MohFileEntryDto;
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
import org.springframework.stereotype.Service;

/**
 * View-model assembler for {@code /WEB-INF/jsp/billing/CA/ON/viewMOHFiles.jsp}.
 *
 * <p>Snapshots regular non-symlink, non-dot-prefixed files with a single
 * {@code Files.readAttributes(..., NOFOLLOW_LINKS)} call per entry before sorting newest-first, and
 * atomically pops session flash messages into immutable lists.</p>
 *
 * @since 2026-12-19
 */
@Service
public class OnMohFilesViewModelAssembler {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    /**
     * Assembles the immutable {@link OnMohFilesViewModel} for the selected folder, atomically
     * popping session flash messages.
     *
     * @param folder OnEdtFolder folder to list
     * @param locale Locale resolved message-bundle locale
     * @param session HttpSession current HTTP session for flash message retrieval
     * @return OnMohFilesViewModel immutable view model for {@code viewMOHFiles.jsp}
     */
    public OnMohFilesViewModel assemble(OnEdtFolder folder, Locale locale, HttpSession session) {
        Optional<String> configuredRoot = folder.resolveConfiguredPath();
        if (configuredRoot.isEmpty()) {
            logger.warn("Ontario MOH EDT directory is not configured for {}", folder.propertyKey());
            return buildViewModel(folder, Optional.empty(), locale, session);
        }

        File configuredDir;
        try {
            configuredDir = PathValidationUtils.resolveConfiguredDirectory(configuredRoot.get(), folder.propertyKey());
        } catch (SecurityException e) {
            logger.error("Invalid Ontario MOH EDT directory configuration for {}: {}",
                    folder.folderCode(), LogSafe.exceptionTrace(e));
            return buildViewModel(folder, Optional.empty(), locale, session);
        }
        return buildViewModel(folder, snapshotRegularFiles(folder, configuredDir), locale, session);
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
                infoMessages);
    }

    private static List<String> popFlashMessages(HttpSession session, String sessionKey) {
        ArrayList<String> popped = WebUtils.popMessages(session, sessionKey);
        return popped == null ? List.of() : List.copyOf(popped);
    }

    private record FileSnapshot(String name, Instant lastModified) {
    }
}
