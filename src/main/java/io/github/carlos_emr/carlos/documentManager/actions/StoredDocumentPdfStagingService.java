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
package io.github.carlos_emr.carlos.documentManager.actions;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.springframework.stereotype.Service;

import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Disk-backed PDFBox 3.x staging service for split, rotate90, rotate180, and removeFirstPage
 * mutations executed inside {@link BoundedPdfTask}.
 *
 * @since 2026-12-18
 */
@Service
public class StoredDocumentPdfStagingService {

    static final int PDF_TASK_TIMEOUT_SECONDS = 60;
    static final String PDF_TASK_NAME = "stored-document-pages";

    private static final Logger LOGGER = MiscUtils.getLogger();
    private static final Set<PosixFilePermission> DIR_PERMS = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_PERMS = PosixFilePermissions.fromString("rw-------");

    /** Supported stored-document PDF page mutation kinds. */
    public enum MutationKind {
        SPLIT,
        ROTATE_90,
        ROTATE_180,
        REMOVE_FIRST_PAGE;

        public boolean isInPlace() {
            return this != SPLIT;
        }
    }

    /**
     * Staged PDF output residing inside a private {@code 0700} staging directory in {@code DOCUMENT_DIR}.
     * Closing deletes the private staging directory unless retained for uncertain-commit recovery.
     */
    public static final class StagedPdf implements Closeable {

        private final Path stagingDir;
        private final Path outputFile;
        private final int originalPageCount;
        private final int resultingPageCount;
        private final String newSha256;
        private boolean retainForRecovery;

        StagedPdf(
                Path stagingDir,
                Path outputFile,
                int originalPageCount,
                int resultingPageCount,
                String newSha256) {
            this.stagingDir = stagingDir;
            this.outputFile = outputFile;
            this.originalPageCount = originalPageCount;
            this.resultingPageCount = resultingPageCount;
            this.newSha256 = newSha256;
        }

        public Path stagingDir() {
            return stagingDir;
        }

        public Path outputFile() {
            return outputFile;
        }

        public int originalPageCount() {
            return originalPageCount;
        }

        public int resultingPageCount() {
            return resultingPageCount;
        }

        public String newSha256() {
            return newSha256;
        }

        public void markRetainForRecovery() {
            this.retainForRecovery = true;
        }

        @Override
        public void close() throws IOException {
            if (retainForRecovery) {
                return;
            }
            deleteDirectoryTree(stagingDir);
        }
    }

    /**
     * Exception indicating a client validation error detected while inspecting PDF page bounds
     * (mapped to HTTP 400).
     */
    public static final class InvalidPageMutationException extends IOException {
        private static final long serialVersionUID = 1L;

        public InvalidPageMutationException(String message) {
            super(message);
        }
    }

    /**
     * Prepares a staged PDF output for {@code kind} inside a private {@code 0700} directory
     * under {@code documentDir}, bounded by {@link BoundedPdfTask}.
     */
    public StagedPdf prepareStagedMutation(
            File sourceFile,
            File documentDir,
            MutationKind kind,
            List<StoredDocumentPageSelection> selections) throws IOException {

        AtomicBoolean timedOutOrCancelled = new AtomicBoolean(false);
        try {
            StagedPdf staged = BoundedPdfTask.runWithin(PDF_TASK_TIMEOUT_SECONDS, PDF_TASK_NAME, () -> {
                Path stagingDir = createPrivateStagingDir(documentDir.toPath());
                Path outputPath = stagingDir.resolve("staged-" + UUID.randomUUID() + ".pdf");
                boolean handedOff = false;
                try {
                    StagedPdf prepared = renderMutation(sourceFile, stagingDir, outputPath, kind, selections);
                    if (timedOutOrCancelled.get() || Thread.currentThread().isInterrupted()) {
                        deleteDirectoryTreeQuietly(stagingDir);
                        throw new BoundedPdfTask.BusyException();
                    }
                    handedOff = true;
                    return prepared;
                } finally {
                    if (!handedOff) {
                        deleteDirectoryTreeQuietly(stagingDir);
                    }
                }
            });
            return staged;
        } catch (IOException ex) {
            timedOutOrCancelled.set(true);
            throw ex;
        } catch (RuntimeException ex) {
            timedOutOrCancelled.set(true);
            throw ex;
        }
    }

    private StagedPdf renderMutation(
            File sourceFile,
            Path stagingDir,
            Path outputPath,
            MutationKind kind,
            List<StoredDocumentPageSelection> selections) throws IOException {

        try (PDDocument sourceDoc = Loader.loadPDF(
                sourceFile, "", null, null, IOUtils.createTempFileOnlyStreamCache())) {
            sourceDoc.setAllSecurityToBeRemoved(true);
            int originalPages = sourceDoc.getNumberOfPages();
            if (originalPages <= 0) {
                throw new InvalidPageMutationException("Source PDF has no pages.");
            }

            int resultPages;
            if (kind == MutationKind.SPLIT) {
                resultPages = writeSplitPdf(sourceDoc, originalPages, selections, outputPath);
            } else {
                resultPages = writeInPlacePdf(sourceDoc, originalPages, kind, outputPath);
            }
            applyPosixPermissionsSafely(outputPath, FILE_PERMS);
            String newSha = StoredDocumentRevision.sha256(outputPath);
            return new StagedPdf(stagingDir, outputPath, originalPages, resultPages, newSha);
        }
    }

    private static int writeSplitPdf(
            PDDocument sourceDoc,
            int originalPages,
            List<StoredDocumentPageSelection> selections,
            Path outputPath) throws IOException {
        if (selections == null || selections.isEmpty()) {
            throw new InvalidPageMutationException("At least one page selection is required.");
        }
        try (PDDocument targetDoc = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
            for (StoredDocumentPageSelection sel : selections) {
                if (sel.pageNumber() < 1 || sel.pageNumber() > originalPages) {
                    throw new InvalidPageMutationException("Selected page is out of range.");
                }
                PDPage original = sourceDoc.getPage(sel.pageNumber() - 1);
                PDPage imported = targetDoc.importPage(original);
                imported.setResources(original.getResources());
                int newRotation = Math.floorMod(original.getRotation() + sel.rotationDelta(), 360);
                imported.setRotation(newRotation);
            }
            targetDoc.save(outputPath.toFile());
            return targetDoc.getNumberOfPages();
        }
    }

    private static int writeInPlacePdf(
            PDDocument sourceDoc,
            int originalPages,
            MutationKind kind,
            Path outputPath) throws IOException {
        switch (kind) {
            case ROTATE_90 -> rotateAllPages(sourceDoc, 90);
            case ROTATE_180 -> rotateAllPages(sourceDoc, 180);
            case REMOVE_FIRST_PAGE -> {
                if (originalPages < 2) {
                    throw new InvalidPageMutationException("Document must have at least 2 pages to remove page 1.");
                }
                sourceDoc.removePage(0);
            }
            default -> throw new InvalidPageMutationException("Unsupported in-place mutation.");
        }
        sourceDoc.save(outputPath.toFile());
        return sourceDoc.getNumberOfPages();
    }

    private static void rotateAllPages(PDDocument doc, int deltaDegrees) {
        for (PDPage page : doc.getPages()) {
            int updated = Math.floorMod(page.getRotation() + deltaDegrees, 360);
            page.setRotation(updated);
        }
    }

    static Path createPrivateStagingDir(Path documentDir) throws IOException {
        String name = ".carlos-doc-stage-" + UUID.randomUUID();
        try {
            return Files.createDirectory(
                    documentDir.resolve(name),
                    PosixFilePermissions.asFileAttribute(DIR_PERMS));
        } catch (UnsupportedOperationException nonPosix) {
            return Files.createDirectory(documentDir.resolve(name));
        }
    }

    static void applyPosixPermissionsSafely(Path path, Set<PosixFilePermission> perms) throws IOException {
        try {
            Files.setPosixFilePermissions(path, perms);
        } catch (UnsupportedOperationException nonPosix) {
            LOGGER.debug("Filesystem does not support POSIX permissions; skipping chmod");
        }
    }

    static void deleteDirectoryTree(Path dir) throws IOException {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        IOException firstError = null;
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path p : paths) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ex) {
                    if (firstError == null) {
                        firstError = ex;
                    }
                }
            }
        }
        if (firstError != null) {
            throw firstError;
        }
    }

    private static void deleteDirectoryTreeQuietly(Path dir) {
        try {
            deleteDirectoryTree(dir);
        } catch (IOException ex) {
            LOGGER.warn("Failed to clean up abandoned PDF staging directory ({})", ex.getClass().getName());
        }
    }
}
