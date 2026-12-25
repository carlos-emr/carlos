/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.patientportal;

import io.github.carlos_emr.carlos.documentManager.DocumentDescription;
import io.github.carlos_emr.carlos.documentManager.EDoc;
import io.github.carlos_emr.carlos.lab.FileUploadCheck;
import io.github.carlos_emr.carlos.utility.PathValidationUtils;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.util.Objects;
import org.openpdf.text.pdf.PdfReader;

/**
 * Files one clean file a patient sent through myCarlos (issue #282; the contract's "CARLOS: where it
 * lands") as a document in the patient's chart, waiting in the requesting provider's inbox.
 *
 * <p>Only a file the scanner passed reaches here. Filing has two steps, so that the slow one stays out of
 * the short transaction that commits the rows:
 * <ol>
 *   <li>{@link #copy} runs before the transaction. It copies the file out of the quarantine into the
 *       document directory under a generated name ({@code mycarlos-<attachment id>.<ext>}), never the
 *       patient's file name. The copy is created new, so an existing file is never written over, and a
 *       PDF's pages are counted.</li>
 *   <li>{@link #add} runs inside the caller's transaction and adds the rows. The patient's own name for the
 *       file is the document's description, cut to the column, and the source is {@value #SOURCE}, so a
 *       document a patient sent is told apart from one the clinic filed.</li>
 * </ol>
 *
 * <p>The copy is removed when the transaction rolls back, when the rows cannot be added, or by
 * {@link #discard} when the transaction never reached {@code add}. The quarantine copy is the caller's to
 * discard after the commit.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendFiler {
    /** {@code document.source} for a document a patient sent through myCarlos. */
    static final String SOURCE = "mycarlos-patient";
    /** The description of a file whose name was not kept (collected before the file row held one). */
    static final String UNNAMED = "Sent by the patient through myCarlos";

    /** Adds the document's rows and routes it to a provider's inbox; returns the new document number. */
    interface Documents {
        int add(EDoc document, String providerNo) throws IOException;
    }

    /** A file copied into the document directory, not yet a document. */
    record Copied(File file, String fileName, String mediaType, int pages) {}

    /** The filed document and the name of its file in the document directory. */
    record Filed(int documentNo, String fileName) {}

    private PortalMyCarlosSendFiler() {}

    /** The file extension for each type the contract allows; any other type is not filed. */
    static String extension(String mediaType) {
        return switch (mediaType) {
            case "application/pdf" -> "pdf";
            case "image/jpeg" -> "jpg";
            case "image/png" -> "png";
            case "image/heic" -> "heic";
            case "video/mp4" -> "mp4";
            case "video/quicktime" -> "mov";
            case "video/webm" -> "webm";
            default -> throw new IllegalArgumentException("not a type myCarlos may send");
        };
    }

    /**
     * Copies a file the scanner passed out of the quarantine, before the transaction. On any failure it
     * leaves nothing of its own behind.
     */
    static Copied copy(PortalMyCarlosSendQuarantine quarantine, PortalMyCarlosSendOpener.StoredFile stored,
            File documentDirectory) throws IOException {
        String fileName = PathValidationUtils.validatePathComponent(
                "mycarlos-" + stored.attachmentId() + "." + extension(stored.mediaType()), "fileName");
        // The name is generated (a UUID and a fixed extension); the final File is still checked to stay
        // inside the document directory, as the path rule asks of every assembled target.
        File target = PathValidationUtils.validateGeneratedChildPath(fileName, documentDirectory);
        // Set once this call has created the file: a file of that name already there is never ours to remove.
        boolean ours = false;
        boolean done = false;
        try {
            try (InputStream in = quarantine.open(stored.token())) {
                // No REPLACE_EXISTING: a file of that name already there is an error, never overwritten.
                try {
                    Files.copy(in, target.toPath());
                } catch (FileAlreadyExistsException taken) {
                    throw taken;
                } catch (IOException | RuntimeException partial) {
                    ours = true;
                    throw partial;
                }
                ours = true;
            }
            int pages = "application/pdf".equals(stored.mediaType()) ? pages(target) : 1;
            done = true;
            return new Copied(target, fileName, stored.mediaType(), pages);
        } finally {
            if (ours && !done) {
                FileUploadCheck.discardUnreferenced(target, documentDirectory);
            }
        }
    }

    /**
     * Adds the rows for a copied file, inside the caller's transaction. A rollback of that transaction
     * removes the copy; so does a failure here.
     *
     * @param description the patient's own name for the file, as the file row kept it from the signed
     *     envelope (already fitted to the column; fitted again here, which changes nothing that fits), or
     *     {@code null} for a file collected before names were kept, which gets {@link #UNNAMED}
     * @param observationDate the clinic's {@code yyyy-MM-dd} date the document is filed under
     */
    static Filed add(Copied copied, String description, int demographicNo, String providerNo,
            String observationDate, File documentDirectory, Documents documents) throws IOException {
        boolean added = false;
        try {
            Objects.requireNonNull(providerNo, "providerNo");
            EDoc document = new EDoc(DocumentDescription.fitFileName(description == null ? UNNAMED : description), "",
                    copied.fileName(), "", providerNo, providerNo, SOURCE, 'A', observationDate, "", "",
                    "demographic", String.valueOf(demographicNo), false);
            document.setDocPublic("0");
            document.setContentType(copied.mediaType());
            document.setNumberOfPages(copied.pages());
            FileUploadCheck.discardOnRollback(copied.file(), documentDirectory);
            int documentNo = documents.add(document, providerNo);
            added = true;
            return new Filed(documentNo, copied.fileName());
        } finally {
            if (!added) {
                discard(copied, documentDirectory);
            }
        }
    }

    /** Removes a copy whose rows were never added (the transaction did not reach {@link #add}). */
    static void discard(Copied copied, File documentDirectory) {
        FileUploadCheck.discardUnreferenced(copied.file(), documentDirectory);
    }

    private static int pages(File pdf) throws IOException {
        try (PdfReader reader = new PdfReader(pdf.getPath())) {
            return reader.getNumberOfPages();
        }
    }
}
