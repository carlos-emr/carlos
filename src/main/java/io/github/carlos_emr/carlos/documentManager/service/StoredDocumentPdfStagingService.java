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
package io.github.carlos_emr.carlos.documentManager.service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import io.github.carlos_emr.carlos.documentManager.StoredDocumentRevision;
import io.github.carlos_emr.carlos.documentManager.annotation.BoundedPdfTask;
import io.github.carlos_emr.carlos.utility.MiscUtils;
import org.apache.logging.log4j.Logger;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.io.IOUtils;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;

/**
 * Clean-room disk-backed PDF preparation and staging service for stored document page operations
 * ({@code split}, {@code rotate90}, {@code rotate180}, {@code removeFirstPage}).
 *
 * <p>Executes PDFBox work under {@link BoundedPdfTask#runWithin} using temp-file-only stream
 * caching, private {@code 0700} staging directories inside {@code DOCUMENT_DIR}, {@code 0600}
 * staged PDFs, closed-on-timeout worker handoff, and recovery-record retention when a downstream
 * database commit outcome is uncertain.</p>
 *
 * @since 2026-12-18
 */
public class StoredDocumentPdfStagingService {

    private static final Logger logger = MiscUtils.getLogger();
    private static final int PDF_TIMEOUT_SECONDS = 60;
    private static final String WORKER_THREAD_NAME = "stored-document-pages";
    private static final Set<PosixFilePermission> DIR_0700 = PosixFilePermissions.fromString("rwx------");
    private static final Set<PosixFilePermission> FILE_0600 = PosixFilePermissions.fromString("rw-------");

    /**
     * Validated page-selection entry for {@code split}.
     *
     * @param pageNumber 1-based page index in the source PDF
     * @param rotationDelta clockwise visual rotation delta (multiple of 90)
     */
    public record PageSelection(int pageNumber, int rotationDelta) {
    }

    /**
     * Supported stored-document page operations.
     */
    public enum Operation {
        SPLIT,
        ROTATE_90,
        ROTATE_180,
        REMOVE_FIRST_PAGE;

        public boolean isInPlace() {
            return this != SPLIT;
        }
    }

    /**
     * Private staged PDF artifact prepared on disk inside {@code DOCUMENT_DIR}.
     */
    public static final class StagedPdfMutation implements AutoCloseable {
        private final Path stagingDir;
        private final Path preparedPdf;
        private final Path originalBackupLink;
        private final Path publishedLink;
        private final int originalPageCount;
        private final int resultingPageCount;
        private final String observedRevision;
        private final String newRevision;
        private volatile boolean uncertain;

        StagedPdfMutation(
                Path stagingDir,
                Path preparedPdf,
                int originalPageCount,
                int resultingPageCount,
                String observedRevision,
                String newRevision) {
            this.stagingDir = stagingDir;
            this.preparedPdf = preparedPdf;
            this.originalBackupLink = stagingDir.resolve("original.pdf");
            this.publishedLink = stagingDir.resolve("published.pdf");
            this.originalPageCount = originalPageCount;
            this.resultingPageCount = resultingPageCount;
            this.observedRevision = observedRevision;
            this.newRevision = newRevision;
        }

        public Path stagingDir() {
            return stagingDir;
        }

        public Path preparedPdf() {
            return preparedPdf;
        }

        public Path originalBackupLink() {
            return originalBackupLink;
        }

        public Path publishedLink() {
            return publishedLink;
        }

        public int originalPageCount() {
            return originalPageCount;
        }

        public int resultingPageCount() {
            return resultingPageCount;
        }

        public String observedRevision() {
            return observedRevision;
        }

        public String newRevision() {
            return newRevision;
        }

        public boolean isUncertain() {
            return uncertain;
        }

        public void markUncertain(String targetFileName, boolean replacement) {
            this.uncertain = true;
            Path recoveryFile = stagingDir.resolve("recovery.txt");
            String body = "target=" + (targetFileName == null ? "" : targetFileName) + "\n"
                    + "replacement=" + replacement + "\n"
                    + "observedRevision=" + observedRevision + "\n"
                    + "newRevision=" + newRevision + "\n";
            try {
                Files.writeString(
                        recoveryFile,
                        body,
                        StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE_NEW,
                        StandardOpenOption.WRITE);
            } catch (FileAlreadyExistsException ignored) {
                // Already recorded for this uncertain outcome.
            } catch (IOException e) {
                logger.error("Failed writing stored-document recovery marker ({})",
                        e.getClass().getSimpleName());
            }
        }

        @Override
        public void close() throws IOException {
            if (uncertain) {
                return;
            }
            deleteStagingDirectoryStrict(stagingDir);
        }
    }

    public StagedPdfMutation prepare(
            File sourcePdf,
            File documentDir,
            String observedRevision,
            Operation operation,
            List<PageSelection> selections) throws IOException {
        AtomicBoolean callerGaveUp = new AtomicBoolean(false);
        Object handoffLock = new Object();

        try {
            StagedPdfMutation staged = runBounded(() -> {
                Path stagingDir = createPrivateStagingDirectory(documentDir.toPath());
                boolean handedOff = false;
                try {
                    StagedPdfMutation built = buildStagedPdf(
                            sourcePdf, stagingDir, observedRevision, operation, selections);
                    synchronized (handoffLock) {
                        if (callerGaveUp.get()) {
                            return null;
                        }
                        handedOff = true;
                        return built;
                    }
                } finally {
                    if (!handedOff) {
                        deleteStagingDirectoryBestEffort(stagingDir);
                    }
                }
            });
            if (staged == null) {
                throw new IOException("Stored document PDF preparation was abandoned after timeout");
            }
            return staged;
        } catch (IOException | RuntimeException e) {
            synchronized (handoffLock) {
                callerGaveUp.set(true);
            }
            throw e;
        }
    }

    protected <T> T runBounded(java.util.concurrent.Callable<T> task) throws IOException {
        return BoundedPdfTask.runWithin(PDF_TIMEOUT_SECONDS, WORKER_THREAD_NAME, task);
    }

    @SuppressFBWarnings(
            value = "PATH_TRAVERSAL_IN",
            justification = "sourcePdf is a canonical PathValidationUtils-validated path held under IncomingDocumentMutationLock; stagingDir is a freshly created 0700 directory inside DOCUMENT_DIR")
    private StagedPdfMutation buildStagedPdf(
            File sourcePdf,
            Path stagingDir,
            String observedRevision,
            Operation operation,
            List<PageSelection> selections) throws IOException {
        Path preparedPdf = stagingDir.resolve("prepared.pdf");
        int originalPageCount;
        int resultingPageCount;

        if (operation == Operation.SPLIT) {
            if (selections == null || selections.isEmpty()) {
                throw new IllegalArgumentException("At least one page selection is required for split");
            }
            try (PDDocument sourceDoc = Loader.loadPDF(sourcePdf, IOUtils.createTempFileOnlyStreamCache());
                 PDDocument targetDoc = new PDDocument(IOUtils.createTempFileOnlyStreamCache())) {
                originalPageCount = sourceDoc.getNumberOfPages();
                if (originalPageCount <= 0) {
                    throw new IllegalArgumentException("Source PDF has no pages");
                }
                for (PageSelection selection : selections) {
                    if (selection.pageNumber() < 1 || selection.pageNumber() > originalPageCount) {
                        throw new IllegalArgumentException("Selected page is out of range");
                    }
                    PDPage originalPage = sourceDoc.getPage(selection.pageNumber() - 1);
                    PDPage copiedPage = targetDoc.importPage(originalPage);
                    copiedPage.setResources(originalPage.getResources());
                    int combinedRotation = Math.floorMod(
                            originalPage.getRotation() + selection.rotationDelta(), 360);
                    copiedPage.setRotation(combinedRotation);
                }
                resultingPageCount = targetDoc.getNumberOfPages();
                savePrivatePdf(targetDoc, preparedPdf);
            }
        } else {
            try (PDDocument doc = Loader.loadPDF(sourcePdf, IOUtils.createTempFileOnlyStreamCache())) {
                originalPageCount = doc.getNumberOfPages();
                if (originalPageCount <= 0) {
                    throw new IllegalArgumentException("Source PDF has no pages");
                }
                switch (operation) {
                    case ROTATE_90 -> rotateAllPages(doc, 90);
                    case ROTATE_180 -> rotateAllPages(doc, 180);
                    case REMOVE_FIRST_PAGE -> {
                        if (originalPageCount < 2) {
                            throw new IllegalArgumentException(
                                    "Cannot remove first page from a document with fewer than 2 pages");
                        }
                        doc.removePage(0);
                    }
                    default -> throw new IllegalArgumentException("Unsupported in-place operation");
                }
                resultingPageCount = doc.getNumberOfPages();
                savePrivatePdf(doc, preparedPdf);
            }
        }

        String newRevision = StoredDocumentRevision.sha256(preparedPdf);
        return new StagedPdfMutation(
                stagingDir, preparedPdf, originalPageCount, resultingPageCount, observedRevision, newRevision);
    }

    private static void rotateAllPages(PDDocument doc, int deltaDegrees) {
        for (PDPage page : doc.getPages()) {
            page.setRotation(Math.floorMod(page.getRotation() + deltaDegrees, 360));
        }
    }

    private static void savePrivatePdf(PDDocument doc, Path preparedPdf) throws IOException {
        Files.createFile(preparedPdf, PosixFilePermissions.asFileAttribute(FILE_0600));
        doc.save(preparedPdf.toFile());
        try {
            Files.setPosixFilePermissions(preparedPdf, FILE_0600);
        } catch (UnsupportedOperationException ignored) {
            // Non-POSIX filesystem
        }
    }

    private static Path createPrivateStagingDirectory(Path documentDir) throws IOException {
        try {
            return Files.createTempDirectory(
                    documentDir, ".doc-mutation-", PosixFilePermissions.asFileAttribute(DIR_0700));
        } catch (UnsupportedOperationException nonPosix) {
            return Files.createTempDirectory(documentDir, ".doc-mutation-");
        }
    }

    private static void deleteStagingDirectoryStrict(Path stagingDir) throws IOException {
        if (stagingDir == null || !Files.exists(stagingDir)) {
            return;
        }
        IOException failure = null;
        try (var stream = Files.list(stagingDir)) {
            for (Path child : stream.toList()) {
                try {
                    Files.deleteIfExists(child);
                } catch (IOException e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
        }
        try {
            Files.deleteIfExists(stagingDir);
        } catch (IOException e) {
            if (failure == null) {
                failure = e;
            } else {
                failure.addSuppressed(e);
            }
        }
        if (failure != null) {
            throw failure;
        }
    }

    private static void deleteStagingDirectoryBestEffort(Path stagingDir) {
        try {
            deleteStagingDirectoryStrict(stagingDir);
        } catch (IOException e) {
            logger.warn("Unable to clean abandoned PDF staging directory ({})",
                    e.getClass().getSimpleName());
        }
    }
}
