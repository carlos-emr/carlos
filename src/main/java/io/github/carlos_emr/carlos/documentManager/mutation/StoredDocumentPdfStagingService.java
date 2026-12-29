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
package io.github.carlos_emr.carlos.documentManager.mutation;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentMutationExceptions.InvalidMutationInputException;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.Operation;
import io.github.carlos_emr.carlos.documentManager.mutation.DocumentPageMutationCommand.PageSelection;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.stereotype.Service;

/**
 * Bounded, disk-backed PDFBox 3.x staging service for split, rotation, and first-page
 * removal mutations. All outputs are written to owner-only temporary staging directories
 * under {@code DOCUMENT_DIR}; workers never mutate source bytes or database state directly.
 *
 * @since 2026-12-19
 */
@Service
public class StoredDocumentPdfStagingService {

    private static final int DEFAULT_EXECUTION_TIMEOUT_SECONDS = 60;
    private static final String STAGING_DIR_PREFIX = ".carlos-doc-stage-";
    private static final String STAGED_PDF_NAME = "staged.pdf";
    private static final Set<PosixFilePermission> OWNER_DIR_PERMISSIONS =
            PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> OWNER_FILE_PERMISSIONS =
            PosixFilePermissions.fromString("rw-------");

    private static final Logger logger = MiscUtils.getLogger();

    private final int executionTimeoutSeconds;

    /**
     * Creates the staging service with default bounded execution timeout.
     */
    public StoredDocumentPdfStagingService() {
        this(DEFAULT_EXECUTION_TIMEOUT_SECONDS);
    }

    /**
     * Creates the staging service with an explicit execution timeout (for testing or configuration).
     *
     * @param executionTimeoutSeconds maximum seconds for a single PDF preparation task
     */
    public StoredDocumentPdfStagingService(int executionTimeoutSeconds) {
        if (executionTimeoutSeconds <= 0) {
            throw new IllegalArgumentException("Execution timeout must be positive");
        }
        this.executionTimeoutSeconds = executionTimeoutSeconds;
    }

    /**
     * Prepared staged PDF artifact awaiting transactional publication.
     *
     * @param stagingDir owner-only temporary directory under {@code DOCUMENT_DIR}
     * @param stagedFile owner-only staged PDF file inside {@code stagingDir}
     * @param sourcePageCount page count of the source PDF observed during preparation
     * @param resultPageCount page count of the staged output PDF
     * @param stagedSha256 SHA-256 hex digest of the staged output PDF
     */
    public record StagedPdfResult(
            Path stagingDir,
            Path stagedFile,
            int sourcePageCount,
            int resultPageCount,
            String stagedSha256) {
    }

    /**
     * Runs PDFBox preparation inside the shared bounded PDF admission pool.
     * If the caller times out or is interrupted, the worker cleans up its own staging
     * directory upon exit without publishing bytes or touching database state.
     *
     * @param sourceFile validated canonical source PDF under mutation lease
     * @param documentDir validated {@code DOCUMENT_DIR}
     * @param operation requested mutation operation
     * @param selections ordered split page selections (non-empty for {@link Operation#SPLIT})
     * @return prepared staged artifact ready for transactional publication
     * @throws IOException on bounded capacity refusal ({@link BoundedPdfTask.BusyException}),
     *                     timeout, or PDFBox/filesystem failure
     */
    public StagedPdfResult prepare(
            File sourceFile,
            File documentDir,
            Operation operation,
            List<PageSelection> selections) throws IOException {
        Object cleanupLock = new Object();
        AtomicBoolean abandoned = new AtomicBoolean(false);
        AtomicBoolean workerFinished = new AtomicBoolean(false);
        AtomicReference<Path> createdDir = new AtomicReference<>();
        boolean handedOff = false;
        try {
            StagedPdfResult result = BoundedPdfTask.runWithin(
                    executionTimeoutSeconds,
                    "carlos-stored-doc-mutation",
                    () -> executeStagedPreparation(
                            sourceFile, documentDir, operation, selections,
                            cleanupLock, abandoned, workerFinished, createdDir));
            handedOff = true;
            return result;
        } finally {
            if (!handedOff) {
                Path dirToClean = null;
                synchronized (cleanupLock) {
                    abandoned.set(true);
                    if (workerFinished.get()) {
                        dirToClean = createdDir.getAndSet(null);
                    }
                }
                if (dirToClean != null) {
                    cleanupStagingQuietly(dirToClean);
                }
            }
        }
    }

    /**
     * Deletes a staging directory and its private files, propagating {@link IOException}
     * so post-commit cleanup failures are never silently masked.
     *
     * @param stagingDir staging directory created by {@link #prepare}
     * @throws IOException if any staged artifact or directory cannot be removed
     */
    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "stagingDir is created privately under validated DOCUMENT_DIR by createPrivateStagingDirectory")
    public void deleteStagingChecked(Path stagingDir) throws IOException {
        if (stagingDir == null || !Files.exists(stagingDir, LinkOption.NOFOLLOW_LINKS)) {
            return;
        }
        IOException failure = null;
        try (var entries = Files.list(stagingDir)) {
            for (Path entry : entries.toList()) {
                try {
                    Files.deleteIfExists(entry);
                } catch (IOException ex) {
                    if (failure == null) {
                        failure = ex;
                    } else {
                        failure.addSuppressed(ex);
                    }
                }
            }
        }
        try {
            Files.deleteIfExists(stagingDir);
        } catch (IOException ex) {
            if (failure == null) {
                failure = ex;
            } else {
                failure.addSuppressed(ex);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    /**
     * Best-effort staging removal used only during pre-publication error unwinding.
     *
     * @param stagingDir staging directory to remove
     */
    public void cleanupStagingQuietly(Path stagingDir) {
        if (stagingDir == null) {
            return;
        }
        try {
            deleteStagingChecked(stagingDir);
        } catch (IOException | RuntimeException ex) {
            logger.warn("Unable to remove temporary document mutation staging directory");
        }
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "sourceFile and documentDir are already containment-validated by the caller under the source lease")
    private StagedPdfResult executeStagedPreparation(
            File sourceFile,
            File documentDir,
            Operation operation,
            List<PageSelection> selections,
            Object cleanupLock,
            AtomicBoolean abandoned,
            AtomicBoolean workerFinished,
            AtomicReference<Path> createdDir) throws IOException {
        Path stagingDir = createPrivateStagingDirectory(documentDir.toPath());
        boolean cancelledEarly = false;
        synchronized (cleanupLock) {
            createdDir.set(stagingDir);
            if (abandoned.get()) {
                workerFinished.set(true);
                createdDir.set(null);
                cancelledEarly = true;
            }
        }
        if (cancelledEarly) {
            cleanupStagingQuietly(stagingDir);
            throw new IOException("Document mutation preparation was cancelled before reading source");
        }
        boolean success = false;
        try {
            if (abandoned.get() || Thread.currentThread().isInterrupted()) {
                throw new IOException("Document mutation preparation was cancelled before reading source");
            }
            Path stagedFile = createOwnerOnlyFile(stagingDir.resolve(STAGED_PDF_NAME));
            int sourcePages;
            int resultPages;

            try (PDDocument sourceDoc = Loader.loadPDF(sourceFile, IOUtils.createTempFileOnlyStreamCache())) {
                sourceDoc.setAllSecurityToBeRemoved(true);
                sourcePages = sourceDoc.getNumberOfPages();
                if (sourcePages < 1) {
                    throw new InvalidMutationInputException("Document contains no pages.");
                }

                if (operation == Operation.SPLIT) {
                    resultPages = writeSplitDocument(sourceDoc, sourcePages, selections, stagedFile);
                } else {
                    resultPages = writeInPlaceDocument(sourceDoc, sourcePages, operation, stagedFile);
                }
            }

            if (abandoned.get() || Thread.currentThread().isInterrupted()) {
                throw new IOException("Document mutation preparation was cancelled before handoff");
            }
            String stagedSha256 = StoredDocumentRevision.sha256(stagedFile);
            success = true;
            return new StagedPdfResult(stagingDir, stagedFile, sourcePages, resultPages, stagedSha256);
        } finally {
            Path dirToClean = null;
            synchronized (cleanupLock) {
                workerFinished.set(true);
                if (!success || abandoned.get()) {
                    dirToClean = createdDir.getAndSet(null);
                }
            }
            if (dirToClean != null) {
                cleanupStagingQuietly(dirToClean);
            }
        }
    }

    private int writeSplitDocument(
            PDDocument sourceDoc,
            int sourcePages,
            List<PageSelection> selections,
            Path stagedFile) throws IOException {
        if (selections == null || selections.isEmpty()) {
            throw new InvalidMutationInputException("At least one page selection is required.");
        }
        for (PageSelection selection : selections) {
            if (selection.pageNumber() < 1 || selection.pageNumber() > sourcePages) {
                throw new InvalidMutationInputException("Selected page number is out of range.");
            }
        }

        try (PDDocument outputDoc = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
            for (PageSelection selection : selections) {
                PDPage original = sourceDoc.getPage(selection.pageNumber() - 1);
                PDPage copy = outputDoc.importPage(original);
                // Explicitly preserve inherited resources from parent /Pages nodes.
                copy.setResources(original.getResources());
                int updatedRotation = Math.floorMod(original.getRotation() + selection.rotationDeltaDegrees(), 360);
                copy.setRotation(updatedRotation);
            }
            saveToExistingStagedFile(outputDoc, stagedFile);
            return outputDoc.getNumberOfPages();
        }
    }

    private int writeInPlaceDocument(
            PDDocument sourceDoc,
            int sourcePages,
            Operation operation,
            Path stagedFile) throws IOException {
        switch (operation) {
            case ROTATE_90 -> {
                rotateAllPages(sourceDoc, 90);
                saveToExistingStagedFile(sourceDoc, stagedFile);
                return sourcePages;
            }
            case ROTATE_180 -> {
                rotateAllPages(sourceDoc, 180);
                saveToExistingStagedFile(sourceDoc, stagedFile);
                return sourcePages;
            }
            case REMOVE_FIRST_PAGE -> {
                if (sourcePages < 2) {
                    throw new InvalidMutationInputException("Removing the first page requires at least two pages.");
                }
                sourceDoc.removePage(0);
                saveToExistingStagedFile(sourceDoc, stagedFile);
                return sourcePages - 1;
            }
            default -> throw new InvalidMutationInputException("Unsupported in-place operation.");
        }
    }

    private void rotateAllPages(PDDocument document, int deltaDegrees) {
        for (PDPage page : document.getPages()) {
            page.setRotation(Math.floorMod(page.getRotation() + deltaDegrees, 360));
        }
    }

    private void saveToExistingStagedFile(PDDocument document, Path stagedFile) throws IOException {
        try (OutputStream out = Files.newOutputStream(
                stagedFile, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
            document.save(out);
        }
    }

    private Path createPrivateStagingDirectory(Path documentDir) throws IOException {
        try {
            return Files.createTempDirectory(
                    documentDir,
                    STAGING_DIR_PREFIX,
                    PosixFilePermissions.asFileAttribute(OWNER_DIR_PERMISSIONS));
        } catch (UnsupportedOperationException nonPosix) {
            return Files.createTempDirectory(documentDir, STAGING_DIR_PREFIX);
        }
    }

    private Path createOwnerOnlyFile(Path target) throws IOException {
        try {
            return Files.createFile(target, PosixFilePermissions.asFileAttribute(OWNER_FILE_PERMISSIONS));
        } catch (UnsupportedOperationException nonPosix) {
            return Files.createFile(target);
        }
    }
}
