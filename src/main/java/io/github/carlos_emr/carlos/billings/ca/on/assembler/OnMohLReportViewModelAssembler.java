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

import io.github.carlos_emr.carlos.billings.ca.on.support.OnEdtFolder;
import io.github.carlos_emr.carlos.billings.ca.on.validator.OnMohFilenameValidator;
import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.OnMohLReportViewModel;
import io.github.carlos_emr.carlos.utility.LogSafe;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.Optional;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Read-only view-model assembler for Ontario MOH "L"-report rendering ({@code billingLreport.jsp}).
 *
 * @since 2026-12-19
 */
@Service
public class OnMohLReportViewModelAssembler {

    /** Generic non-PHI error displayed when an existing report candidate cannot be read safely. */
    public static final String GENERIC_READ_ERROR_MESSAGE =
            "Unable to read the requested Ontario MOH report file.";

    private static final Logger logger = MiscUtils.getLogger();

    private final OnMohFilenameValidator filenameValidator;

    /**
     * Constructs the assembler with the shared Ontario MOH filename validator.
     *
     * @param filenameValidator OnMohFilenameValidator shared pure-Java validator
     */
    @Autowired
    public OnMohLReportViewModelAssembler(OnMohFilenameValidator filenameValidator) {
        this.filenameValidator = filenameValidator;
    }

    /**
     * Outcome pairing the assembled view model with an optional fixed non-PHI read error message.
     *
     * @param viewModel OnMohLReportViewModel assembled immutable view model
     * @param readErrorMessage String fixed generic error message, or {@code null} when no read error occurred
     * @since 2026-12-19
     */
    public record AssemblyResult(OnMohLReportViewModel viewModel, String readErrorMessage) {
    }

    /**
     * Selects the XSLT stylesheet base name from the Ontario MOH report filename.
     *
     * <p>Returns {@code "OU"} when {@code fileName} has at least 4 characters and indices {@code 2..4}
     * equal {@code "OU"}; otherwise returns {@code "ES"}.</p>
     *
     * @param fileName String report filename
     * @return String {@code "OU"} or {@code "ES"}
     */
    public String selectStylesheetName(String fileName) {
        if (fileName != null && fileName.length() >= 4 && "OU".equals(fileName.substring(2, 4))) {
            return "OU";
        }
        return "ES";
    }

    /**
     * Reads and assembles the Ontario MOH "L"-report view model for a validated folder and filename.
     *
     * @param folder OnEdtFolder directly accessible EDT folder ({@code INBOX} or {@code ARCHIVE})
     * @param fileName String empty string or validated filename
     * @return AssemblyResult immutable view model plus optional generic non-PHI error message
     */
    public AssemblyResult assemble(OnEdtFolder folder, String fileName) {
        String safeFileName = fileName == null ? "" : fileName;
        String stylesheet = selectStylesheetName(safeFileName);
        if (safeFileName.isEmpty()) {
            return new AssemblyResult(new OnMohLReportViewModel("", stylesheet, ""), null);
        }

        if (folder == null || !folder.directAccessPermitted() || !filenameValidator.isValidLReportFilename(safeFileName)) {
            logger.error("Rejected invalid Ontario MOH L-report target request for folder {}",
                    folder != null ? folder.folderCode() : "null");
            return new AssemblyResult(
                    new OnMohLReportViewModel(safeFileName, stylesheet, ""),
                    GENERIC_READ_ERROR_MESSAGE);
        }

        Optional<String> configuredRoot = folder.resolveConfiguredPath();
        if (configuredRoot.isEmpty()) {
            logger.warn("Ontario MOH EDT directory is not configured for {}", folder.propertyKey());
            return new AssemblyResult(new OnMohLReportViewModel(safeFileName, stylesheet, ""), null);
        }

        try {
            File baseDir = PathValidationUtils.resolveConfiguredDirectory(
                    configuredRoot.get(), folder.propertyKey());
            PathValidationUtils.validatePathComponent(safeFileName, "filename");
            File validatedFile = PathValidationUtils.validatePath(safeFileName, baseDir);
            Path targetPath = validatedFile.toPath();

            if (!Files.exists(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                return new AssemblyResult(new OnMohLReportViewModel(safeFileName, stylesheet, ""), null);
            }
            if (!Files.isRegularFile(targetPath, LinkOption.NOFOLLOW_LINKS)) {
                logger.error("Rejected non-regular Ontario MOH report file {}",
                        LogSafe.sanitize(safeFileName));
                return new AssemblyResult(
                        new OnMohLReportViewModel(safeFileName, stylesheet, ""),
                        GENERIC_READ_ERROR_MESSAGE);
            }

            byte[] rawBytes = readBoundedBytes(targetPath, 10 * 1024 * 1024);
            String xmlContent = decodeUtf8OrLatin1(rawBytes);
            return new AssemblyResult(
                    new OnMohLReportViewModel(safeFileName, stylesheet, xmlContent),
                    null);
        } catch (IOException | SecurityException e) {
            logger.error("Failed reading Ontario MOH report from {}: {}",
                    folder.folderCode(), LogSafe.exceptionTrace(e));
            return new AssemblyResult(
                    new OnMohLReportViewModel(safeFileName, stylesheet, ""),
                    GENERIC_READ_ERROR_MESSAGE);
        }
    }

    private static byte[] readBoundedBytes(Path targetPath, int maxBytes) throws IOException {
        try (InputStream stream = Files.newInputStream(targetPath, LinkOption.NOFOLLOW_LINKS);
             java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int total = 0;
            int read;
            while ((read = stream.read(buf)) != -1) {
                total += read;
                if (total > maxBytes) {
                    throw new IOException("Ontario MOH report exceeds maximum permitted size");
                }
                out.write(buf, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static String decodeUtf8OrLatin1(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException _) {
            return new String(bytes, StandardCharsets.ISO_8859_1);
        }
    }
}
