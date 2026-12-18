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
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.util.zip;
import io.github.carlos_emr.carlos.utility.LocaleUtils;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Filesystem service for Ontario MOH EDT return-file validation, listing, archival, download
 * target resolution, and XML ZIP extraction.
 *
 * @since 2026-12-18
 */
@Service
public class OnMohFileTransferService {

    public static final String MSG_FOLDER_REQUIRED = "billing.moveMohFiles.error.folderRequired";
    public static final String MSG_FILE_REQUIRED = "billing.moveMohFiles.error.fileRequired";
    public static final String MSG_INVALID_FOLDER = "billing.moveMohFiles.error.invalidFolder";
    public static final String MSG_FILE_MISSING = "billing.moveMohFiles.error.fileMissing";
    public static final String MSG_INVALID_FILE_LOCATION = "billing.moveMohFiles.error.invalidFileLocation";
    public static final String MSG_ARCHIVED = "billing.moveMohFiles.info.archived";
    public static final String MSG_UNZIPPED = "billing.moveMohFiles.info.unzipped";
    public static final String MSG_ARCHIVE_FAILED = "billing.moveMohFiles.error.archiveFailed";

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Validated download target combining the safe filename component and resolved filesystem path.
     *
     * @param component validated single filename component
     * @param path resolved path inside the configured EDT directory
     */
    public record DownloadTarget(String component, Path path) {
    }

    /**
     * Plain-text operator messages collected during a batch archive operation.
     *
     * @param infoMessages localized informational messages
     * @param errorMessages localized error messages
     */
    public record ArchiveResult(List<String> infoMessages, List<String> errorMessages) {
        public ArchiveResult {
            infoMessages = infoMessages == null ? List.of() : List.copyOf(infoMessages);
            errorMessages = errorMessages == null ? List.of() : List.copyOf(errorMessages);
        }
    }

    /**
     * Outcome of an optional ZIP extraction attempt during folder view assembly.
     *
     * @param infoMessage optional localized info message when extraction succeeded
     * @param statusMessage optional status text shown next to the file when extraction failed or was blocked
     */
    public record UnzipResult(String infoMessage, String statusMessage) {
    }

    /**
     * Resolves and validates a downloadable file inside an accessible EDT folder.
     *
     * @param folder OnEdtFolder target folder (must allow direct file access)
     * @param configuredDir String configured directory path for {@code folder}
     * @param rawDownloadName String requested download filename
     * @return DownloadTarget validated filename component and child path
     * @throws SecurityException if the filename or resolved path violates containment rules
     */
    public DownloadTarget resolveDownloadTarget(OnEdtFolder folder, String configuredDir, String rawDownloadName) {
        if (folder == null || !folder.providesAccessToFiles()) {
            throw new SecurityException("Direct file access is not permitted for this folder");
        }
        String component = PathValidationUtils.validatePathComponent(rawDownloadName, "MOH report");
        File root = PathValidationUtils.resolveConfiguredDirectory(configuredDir, "MOH folder");
        File child = PathValidationUtils.validateGeneratedChildPath(component, root);
        return new DownloadTarget(component, child.toPath());
    }

    /**
     * Archives selected MOH files from {@code sourceFolder} into {@code ONEDT_ARCHIVE}.
     *
     * @param sourceFolder OnEdtFolder source folder
     * @param selectedFileNames List of raw (possibly URL-encoded) filenames submitted by the operator
     * @param locale Locale for operator messages
     * @return ArchiveResult localized plain-text info and error messages
     */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "Every source and destination path is validated through PathValidationUtils")
    public ArchiveResult archiveFiles(OnEdtFolder sourceFolder, List<String> selectedFileNames, Locale locale) {
        List<String> infos = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        String folderPath = sourceFolder != null ? sourceFolder.resolveConfiguredPath() : null;
        if (folderPath == null || folderPath.isBlank()) {
            errors.add(formatMessage(locale, MSG_INVALID_FOLDER));
            return new ArchiveResult(infos, errors);
        }

        File folderDir;
        try {
            folderDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
        } catch (SecurityException e) {
            logger.warn("Configured MOH source folder failed validation: {}", LogSafe.sanitize(e.getMessage()));
            errors.add(formatMessage(locale, MSG_INVALID_FOLDER));
            return new ArchiveResult(infos, errors);
        }

        for (String rawName : selectedFileNames) {
            File candidate = resolveArchiveCandidate(rawName, folderDir);
            if (candidate == null) {
                errors.add(formatMessage(locale, MSG_FILE_MISSING, rawName));
                continue;
            }
            if (!isInConfiguredEdtFolder(candidate)) {
                errors.add(formatMessage(locale, MSG_INVALID_FILE_LOCATION, candidate.getName()));
                continue;
            }
            if (!Files.exists(candidate.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                errors.add(formatMessage(locale, MSG_FILE_MISSING, candidate.getName()));
                continue;
            }
            if (!Files.isRegularFile(candidate.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                errors.add(formatMessage(locale, MSG_INVALID_FILE_LOCATION, candidate.getName()));
                continue;
            }
            moveToArchive(candidate, locale, infos, errors);
        }

        return new ArchiveResult(infos, errors);
    }

    /**
     * Verifies that {@code file} resides inside at least one configured Ontario EDT folder.
     *
     * <p>Only {@link SecurityException} is treated as non-containment; unexpected runtime
     * failures propagate immediately.</p>
     *
     * @param file File candidate to check
     * @return boolean {@code true} if contained in any configured EDT folder
     */
    public boolean isInConfiguredEdtFolder(File file) {
        if (file == null) {
            throw new NullPointerException("MOH file must not be null");
        }
        for (OnEdtFolder edtFolder : OnEdtFolder.values()) {
            String configured = edtFolder.resolveConfiguredPath();
            if (configured == null || configured.isBlank()) {
                continue;
            }
            try {
                File edtDir = PathValidationUtils.resolveConfiguredDirectory(configured, "MOH folder");
                PathValidationUtils.validateExistingPath(file, edtDir);
                return true;
            } catch (SecurityException _) {
                // Not contained in this EDT folder; try remaining folders.
            }
        }
        return false;
    }

    /**
     * Lists visible regular files in {@code folderPath}, sorted newest-first by last-modified time.
     * Excludes subdirectories, dot-files, and {@code .sh} scripts.
     *
     * @param folderPath String configured directory path
     * @return List of visible files sorted newest-first
     */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "Configured folder path is validated through PathValidationUtils before listing")
    public List<File> listFolderFiles(String folderPath) {
        if (folderPath == null || folderPath.isBlank()) {
            return List.of();
        }
        File dir;
        try {
            dir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
        } catch (SecurityException e) {
            logger.error("Configured MOH folder is invalid: {}", LogSafe.sanitize(e.getMessage()));
            return List.of();
        }
        if (!dir.exists() || !dir.isDirectory()) {
            return List.of();
        }
        File[] rawEntries = dir.listFiles();
        if (rawEntries == null) {
            return List.of();
        }
        List<File> visible = new ArrayList<>();
        for (File entry : rawEntries) {
            String name = entry.getName();
            if (entry.isDirectory()
                    || name.startsWith(".")
                    || name.endsWith(".sh")) {
                continue;
            }
            visible.add(entry);
        }
        visible.sort(Comparator.comparingLong(File::lastModified).reversed()
                .thenComparing(File::getName));
        return List.copyOf(visible);
    }

    /**
     * Safely validates and extracts a ZIP archive inside {@code folderPath} via {@link zip#unzipXML}.
     *
     * @param folderPath String configured folder directory path
     * @param rawZipFileName String candidate ZIP filename
     * @param locale Locale for operator info message
     * @return UnzipResult carrying either the localized info message or a fixed status message
     */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "ZIP path is validated against configured folder using PathValidationUtils")
    public UnzipResult unzipArchive(String folderPath, String rawZipFileName, Locale locale) {
        try {
            File folderDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
            if (rawZipFileName.indexOf('\0') >= 0
                    || rawZipFileName.contains("/")
                    || rawZipFileName.contains("\\")
                    || rawZipFileName.contains("..")
                    || !FilenameUtils.getName(rawZipFileName).equals(rawZipFileName)) {
                throw new SecurityException("Invalid unzip filename");
            }
            File safeZipFile = PathValidationUtils.validatePath(rawZipFileName, folderDir);
            boolean extracted = zip.unzipXML(folderPath, safeZipFile.getName());
            if (extracted) {
                return new UnzipResult(formatMessage(locale, MSG_UNZIPPED, safeZipFile.getName()), "");
            }
            return new UnzipResult(null, "(Cannot unzip)");
        } catch (SecurityException e) {
            logger.warn("Blocked MOH unzip path: {}", LogSafe.sanitize(e.getMessage()));
            return new UnzipResult(null, "(Blocked: invalid file path)");
        } catch (Exception e) {
            logger.error("Failed to unzip MOH file: {}", LogSafe.exceptionTrace(e));
            return new UnzipResult(null, "(Cannot unzip \u2014 see server logs)");
        }
    }

    /**
     * Formats a localized {@code oscarResources} pattern with {@link MessageFormat}, escaping
     * single unescaped apostrophes while preserving already-doubled {@code ''} pairs so French
     * contractions do not suppress {@code {0}} argument substitution.
     *
     * @param locale Locale target locale
     * @param key String resource bundle key
     * @param args Object... optional format arguments
     * @return String formatted localized plain-text message
     */
    public String formatMessage(Locale locale, String key, Object... args) {
        Locale effectiveLocale = locale != null ? locale : Locale.ENGLISH;
        String pattern = LocaleUtils.getMessage(effectiveLocale, key);
        if (args == null || args.length == 0) {
            return pattern;
        }
        return formatPattern(pattern, effectiveLocale, args);
    }

    /**
     * Formats a raw message pattern with single-apostrophe escaping.
     *
     * @param pattern String raw resource pattern
     * @param locale Locale formatting locale
     * @param args Object... substitution arguments
     * @return String formatted message
     */
    public static String formatPattern(String pattern, Locale locale, Object... args) {
        if (pattern == null) {
            return "";
        }
        String escaped = escapeSingleApostrophes(pattern);
        MessageFormat fmt = new MessageFormat(escaped, locale != null ? locale : Locale.ENGLISH);
        return fmt.format(args);
    }

    private static String escapeSingleApostrophes(String pattern) {
        StringBuilder out = new StringBuilder(pattern.length() + 4);
        int i = 0;
        int len = pattern.length();
        while (i < len) {
            char ch = pattern.charAt(i);
            if (ch == '\'') {
                if (i + 1 < len && pattern.charAt(i + 1) == '\'') {
                    out.append("''");
                    i += 2;
                } else {
                    out.append("''");
                    i++;
                }
            } else {
                out.append(ch);
                i++;
            }
        }
        return out.toString();
    }

    private File resolveArchiveCandidate(String rawName, File folderDir) {
        if (rawName == null || rawName.isBlank()) {
            return null;
        }
        String decoded;
        try {
            decoded = URLDecoder.decode(rawName, StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            logger.warn("Rejected malformed URL-encoded MOH filename during archive");
            return null;
        }
        if (decoded.isBlank()
                || decoded.indexOf('\0') >= 0
                || decoded.contains("/")
                || decoded.contains("\\")
                || decoded.contains("..")) {
            return null;
        }
        String bareName;
        try {
            bareName = FilenameUtils.getName(decoded);
        } catch (IllegalArgumentException e) {
            return null;
        }
        if (!decoded.equals(bareName)) {
            return null;
        }
        try {
            return PathValidationUtils.validatePath(bareName, folderDir);
        } catch (SecurityException e) {
            logger.warn("Rejected invalid MOH archive path: {}", LogSafe.sanitize(e.getMessage()));
            return null;
        }
    }

    private void moveToArchive(File sourceFile, Locale locale, List<String> infos, List<String> errors) {
        String archivePath = OnEdtFolder.ARCHIVE.resolveConfiguredPath();
        if (archivePath == null || archivePath.isBlank()) {
            errors.add(formatMessage(locale, MSG_ARCHIVE_FAILED, sourceFile.getName()));
            return;
        }
        try {
            File archiveDir = PathValidationUtils.resolveConfiguredDirectory(archivePath, "MOH archive folder");
            Files.createDirectories(archiveDir.toPath());
            File destination = PathValidationUtils.validateGeneratedChildPath(sourceFile.getName(), archiveDir);
            Files.move(sourceFile.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
            infos.add(formatMessage(locale, MSG_ARCHIVED, sourceFile.getName()));
        } catch (IOException | SecurityException e) {
            logger.error("Unable to archive MOH file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                    LogSafe.sanitize(sourceFile.getName()), LogSafe.exceptionTrace(e));
            errors.add(formatMessage(locale, MSG_ARCHIVE_FAILED, sourceFile.getName()));
        }
    }
}
