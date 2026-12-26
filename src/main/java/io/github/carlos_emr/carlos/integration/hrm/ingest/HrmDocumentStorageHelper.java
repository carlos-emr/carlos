/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.hrm.ingest;

import io.github.carlos_emr.CarlosProperties;
import io.github.carlos_emr.carlos.hospitalReportManager.HRMReportParser;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Clock;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import org.apache.logging.log4j.Logger;

/**
 * Durable, traversal-proof file writer for validated OntarioMD HRM plaintext XML reports
 * stored inside {@code DOCUMENT_DIR}.
 *
 * <p>Writes each validated XML payload via a sibling staging temp file followed by an atomic
 * move (falling back to {@link StandardCopyOption#REPLACE_EXISTING} across filesystems),
 * validates every path via {@link PathValidationUtils}, and returns a file whose basename
 * is stored in {@code HRMDocument.reportFile} for 100% OSCAR 19 compatibility.</p>
 *
 * @since 2026-12-20
 */
public class HrmDocumentStorageHelper {

    private static final Logger logger = MiscUtils.getLogger();
    private static final DateTimeFormatter FILE_TIMESTAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);

    private final Supplier<File> documentDirectorySupplier;
    private final Clock clock;

    /**
     * Constructs the helper reading {@code DOCUMENT_DIR} from {@link CarlosProperties}.
     */
    public HrmDocumentStorageHelper() {
        this(HrmDocumentStorageHelper::resolveConfiguredDocumentDirectory, Clock.systemUTC());
    }

    /**
     * Constructs the helper with an explicit directory supplier and clock (for testing).
     *
     * @param documentDirectorySupplier Supplier returning the validated {@code DOCUMENT_DIR}
     * @param clock                     Clock UTC clock for collision-safe timestamps
     */
    public HrmDocumentStorageHelper(Supplier<File> documentDirectorySupplier, Clock clock) {
        this.documentDirectorySupplier = Objects.requireNonNull(documentDirectorySupplier);
        this.clock = Objects.requireNonNull(clock);
    }

    /**
     * Writes validated plaintext HRM XML bytes atomically into {@code DOCUMENT_DIR} under a
     * collision-safe basename ending in {@code .xml}. When this returns, the file and its name are on
     * disk: the caller deletes the hospital's copy next.
     *
     * @param validatedXmlBytes byte[] validated UTF-8 XML payload bytes
     * @return File destination file inside {@code DOCUMENT_DIR} (callers persist only {@link File#getName()})
     * @throws IOException if {@code DOCUMENT_DIR} is unavailable or writing/moving fails
     */
    public File writeValidatedXmlAtomically(byte[] validatedXmlBytes) throws IOException {
        if (validatedXmlBytes == null || validatedXmlBytes.length == 0) {
            throw new IOException("HRM XML bytes must not be empty");
        }
        File docDir = resolveDocumentDirectory();
        return write(validatedXmlBytes, newReportFile(docDir), docDir);
    }

    /**
     * Writes a stored report again when its file is gone, just as durably. The file gets its former name back:
     * when it only seems lost because a disk is not mounted, the stored name is right with and without that disk.
     *
     * @param storedLocation    String {@code HRMDocument.reportFile}: a filename, or a path from an earlier system
     * @param validatedXmlBytes byte[] validated UTF-8 XML payload bytes of the same report
     * @return File the file written, whose name can differ from an unusable stored one, or {@code null} when the
     *         report's file is there
     * @throws IOException if {@code DOCUMENT_DIR} is unavailable or writing/moving fails
     */
    public File restoreIfMissing(String storedLocation, byte[] validatedXmlBytes) throws IOException {
        File docDir = resolveDocumentDirectory();
        if (HRMReportParser.isStored(storedLocation, docDir)) {
            return null;
        }
        return write(validatedXmlBytes, formerReportFile(storedLocation, docDir), docDir);
    }

    private File formerReportFile(String storedLocation, File docDir) {
        try {
            File former = PathValidationUtils.validatePath(
                    storedLocation == null ? null : storedLocation.trim(), docDir);
            // The last part of a stored path can be the name of another report.
            return former.length() == 0 ? former : newReportFile(docDir);
        } catch (SecurityException unusableName) {
            return newReportFile(docDir);
        }
    }

    private File newReportFile(File docDir) {
        String randomToken = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        String generatedName = "HRM_" + FILE_TIMESTAMP.format(clock.instant()) + "_" + randomToken + ".xml";
        return PathValidationUtils.validatePath(generatedName, docDir);
    }

    private static File write(byte[] validatedXmlBytes, File destination, File docDir) throws IOException {
        Path stagingPath = null;
        try {
            stagingPath = Files.createTempFile(docDir.toPath(), ".hrm-stage-", ".tmp");
            PathValidationUtils.validateChildPath(stagingPath.toFile(), docDir);
            writeAndForce(stagingPath, validatedXmlBytes);
            try {
                Files.move(
                        stagingPath,
                        destination.toPath(),
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException fallback) {
                Files.move(stagingPath, destination.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
            stagingPath = null;
            forceDirectoryOrDiscard(destination.toPath());
            return destination;
        } finally {
            if (stagingPath != null) {
                try {
                    Files.deleteIfExists(stagingPath);
                } catch (IOException cleanupEx) {
                    logger.warn("Unable to remove temporary HRM staging file after failed write");
                }
            }
        }
    }

    private static void writeAndForce(Path path, byte[] contents) throws IOException {
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE)) {
            ByteBuffer remaining = ByteBuffer.wrap(contents);
            while (remaining.hasRemaining()) {
                channel.write(remaining);
            }
            channel.force(true);
        }
    }

    /** The name of a new file is kept by its directory, so it survives a power failure only once that is on disk. */
    private static void forceDirectoryOrDiscard(Path storedFile) throws IOException {
        try (FileChannel directory = FileChannel.open(storedFile.getParent(), StandardOpenOption.READ)) {
            directory.force(true);
        } catch (IOException e) {
            try {
                Files.deleteIfExists(storedFile);
            } catch (IOException cleanupEx) {
                e.addSuppressed(cleanupEx);
            }
            throw e;
        }
    }

    /**
     * Best-effort cleanup of a newly written HRM file when a surrounding database transaction
     * rolls back, ensuring no orphaned files remain in {@code DOCUMENT_DIR}. Not for a commit that
     * failed without an answer: the report can be stored then.
     *
     * @param file File file previously returned by {@link #writeValidatedXmlAtomically(byte[])}
     */
    public void deleteQuietly(File file) {
        if (file == null) {
            return;
        }
        try {
            File docDir = resolveDocumentDirectory();
            File validated = PathValidationUtils.validateExistingPath(file, docDir);
            Files.deleteIfExists(validated.toPath());
        } catch (IOException | SecurityException e) {
            logger.warn("Unable to delete rolled-back HRM XML file from DOCUMENT_DIR");
        }
    }

    private File resolveDocumentDirectory() throws IOException {
        File dir = documentDirectorySupplier.get();
        if (dir == null || !dir.isDirectory()) {
            throw new IOException("Configured DOCUMENT_DIR does not exist or is not a directory");
        }
        return dir;
    }

    private static File resolveConfiguredDocumentDirectory() {
        String configured = CarlosProperties.getInstance().getProperty("DOCUMENT_DIR");
        if (configured == null || configured.isBlank()) {
            configured = CarlosProperties.getInstance().getDocumentDirectory();
        }
        return PathValidationUtils.resolveConfiguredDirectory(configured, "DOCUMENT_DIR");
    }
}
