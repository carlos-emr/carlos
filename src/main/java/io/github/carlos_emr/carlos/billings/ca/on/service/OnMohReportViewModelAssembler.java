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
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohReportViewModel;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;

import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Assembles the immutable {@link OnMohReportViewModel} for Ontario MOH "L"-report viewing.
 *
 * @since 2026-12-18
 */
@Service
public class OnMohReportViewModelAssembler {

    public static final String READ_ERROR_MESSAGE = "Unable to read the requested MOH report file.";

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Validates folder and filename inputs, loads the regular MOH XML file with UTF-8 to
     * ISO-8859-1 fallback, and returns an immutable {@link OnMohReportLoadResult}.
     *
     * @param rawFilename String requested report filename (may be null or empty)
     * @param rawFolder String optional folder parameter (null/blank defaults to {@link OnEdtFolder#INBOX})
     * @return OnMohReportLoadResult validation outcome, view model, and optional read error
     */
    public OnMohReportLoadResult assemble(String rawFilename, String rawFolder) {
        OnEdtFolder folder;
        if (rawFolder == null || rawFolder.isBlank()) {
            folder = OnEdtFolder.INBOX;
        } else {
            Optional<OnEdtFolder> resolved = OnEdtFolder.fromFolderParam(rawFolder);
            if (resolved.isEmpty() || !resolved.get().providesAccessToFiles()) {
                return OnMohReportLoadResult.invalid();
            }
            folder = resolved.get();
        }

        String filename = rawFilename == null ? "" : rawFilename;
        if (!filename.isEmpty() && !OnMohFilenameValidator.isValidFilename(filename)) {
            return OnMohReportLoadResult.invalid();
        }

        String xslName = OnMohFilenameValidator.selectXslStylesheet(filename);
        if (filename.isEmpty()) {
            return OnMohReportLoadResult.of(new OnMohReportViewModel("", xslName, ""), null);
        }

        String configuredRoot = folder.resolveConfiguredPath();
        if (configuredRoot == null || configuredRoot.isBlank()) {
            logger.error("Configured MOH EDT directory {} is not set", folder.getPropertyKey());
            return OnMohReportLoadResult.of(new OnMohReportViewModel(filename, xslName, ""), null);
        }

        try {
            File rootDir = PathValidationUtils.resolveConfiguredDirectory(configuredRoot, "MOH folder");
            File validatedFile = PathValidationUtils.validatePath(filename, rootDir);
            Path path = validatedFile.toPath();
            if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) {
                return OnMohReportLoadResult.of(new OnMohReportViewModel(filename, xslName, ""), null);
            }
            if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) {
                logger.error("Refused non-regular MOH report target {} in {}", // NOSONAR javasecurity:S5145
                        LogSafe.sanitize(filename), folder.name());
                return OnMohReportLoadResult.of(new OnMohReportViewModel(filename, xslName, ""), READ_ERROR_MESSAGE);
            }
            String contents = readWithFallbackCharset(path);
            return OnMohReportLoadResult.of(new OnMohReportViewModel(filename, xslName, contents), null);
        } catch (IOException | SecurityException e) {
            logger.error("Failed to read MOH report {} from {}: {}", // NOSONAR javasecurity:S5145
                    LogSafe.sanitize(filename), folder.name(), LogSafe.exceptionTrace(e));
            return OnMohReportLoadResult.of(new OnMohReportViewModel(filename, xslName, ""), READ_ERROR_MESSAGE);
        }
    }

    private static String readWithFallbackCharset(Path path) throws IOException {
        try {
            return Files.readString(path, StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return Files.readString(path, StandardCharsets.ISO_8859_1);
        }
    }
}
