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
package io.github.carlos_emr.carlos.billings.ca.on.assembler;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.billings.ca.on.service.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohReportViewModel;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.logging.log4j.Logger;
import org.springframework.stereotype.Service;

/**
 * Read-only assembler for the Ontario MOH "L"-report view model.
 *
 * <p>Validates the requested report filename, resolves the XSL stylesheet ({@code OU} vs {@code ES}),
 * and reads the report contents from the configured Ontario EDT folder using {@link PathValidationUtils}.</p>
 *
 * @since 2026-12-18
 */
@Service
public class OnMohReportViewModelAssembler {

    public static final String READ_ERROR_MESSAGE = "Could not read selected MOH response file.";
    public static final String DEFAULT_XSL = "ES";
    public static final String OUTSIDE_USE_XSL = "OU";

    private static final Logger logger = MiscUtils.getLogger();

    /**
     * Assembly outcome pairing the view model with an optional fixed operator read-error message.
     *
     * @param viewModel immutable report view model
     * @param readError optional fixed operator message when file reading failed, or {@code null}
     */
    public record AssemblyResult(OnMohReportViewModel viewModel, String readError) {
    }

    /**
     * Checks whether a raw report filename is a bare filename component without path traversal markers.
     *
     * @param rawFilename String candidate filename (empty string is allowed for blank view)
     * @return boolean {@code true} when empty or a safe bare filename
     */
    public boolean isValidReportFilename(String rawFilename) {
        if (rawFilename == null || rawFilename.isEmpty()) {
            return true;
        }
        if (rawFilename.indexOf('\0') >= 0
                || rawFilename.contains("/")
                || rawFilename.contains("\\")
                || rawFilename.contains("..")) {
            return false;
        }
        try {
            return FilenameUtils.getName(rawFilename).equals(rawFilename);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Resolves the XSL stylesheet name for an Ontario MOH L-report filename.
     *
     * @param filename String report filename
     * @return String {@code "OU"} when characters 2..4 equal {@code "OU"}, otherwise {@code "ES"}
     */
    public String resolveXslName(String filename) {
        if (filename != null && filename.length() >= 4 && OUTSIDE_USE_XSL.equals(filename.substring(2, 4))) {
            return OUTSIDE_USE_XSL;
        }
        return DEFAULT_XSL;
    }

    /**
     * Loads and assembles the report view model for the specified bare filename and folder.
     *
     * @param filename String validated bare filename (may be empty)
     * @param folder OnEdtFolder resolved EDT folder (defaults to {@link OnEdtFolder#INBOX} if null)
     * @return AssemblyResult containing the non-null view model and optional read error
     */
    @SuppressFBWarnings(value = "PATH_TRAVERSAL_IN", justification = "Configured folder and bare filename are validated via PathValidationUtils before reading")
    public AssemblyResult assemble(String filename, OnEdtFolder folder) {
        String safeFilename = filename == null ? "" : filename;
        String xslName = resolveXslName(safeFilename);
        OnEdtFolder effectiveFolder = folder != null ? folder : OnEdtFolder.INBOX;
        String fileContents = "";
        String readError = null;

        String folderPath = effectiveFolder.resolveConfiguredPath();
        if (!safeFilename.isEmpty() && folderPath != null && !folderPath.isBlank()) {
            try {
                File folderDir = PathValidationUtils.resolveConfiguredDirectory(folderPath, "MOH folder");
                File validatedFile = PathValidationUtils.validatePath(safeFilename, folderDir);
                Path target = validatedFile.toPath();
                if (Files.isRegularFile(target, LinkOption.NOFOLLOW_LINKS)) {
                    fileContents = Files.readString(target, StandardCharsets.UTF_8);
                } else if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) {
                    logger.error("Selected MOH response file {} is not a regular file", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                            LogSafe.sanitize(safeFilename));
                    readError = READ_ERROR_MESSAGE;
                }
            } catch (IOException | SecurityException e) {
                logger.error("Failed to read MOH response file {}: {}", // NOSONAR javasecurity:S5145 - sanitized with LogSafe
                        LogSafe.sanitize(safeFilename), LogSafe.exceptionTrace(e));
                readError = READ_ERROR_MESSAGE;
            }
        }

        return new AssemblyResult(new OnMohReportViewModel(safeFilename, xslName, fileContents), readError);
    }
}
