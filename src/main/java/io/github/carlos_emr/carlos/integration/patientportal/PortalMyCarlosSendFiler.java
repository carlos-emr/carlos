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
import java.util.Map;
import java.util.Objects;
import org.openpdf.text.pdf.PdfReader;

/**
 * Files one clean file a patient sent through myCarlos (issue #282; the contract's "CARLOS: where it
 * lands") as a document in the patient's chart, waiting in the requesting provider's inbox.
 *
 * <p>Only a file the scanner passed reaches here. It is copied out of the quarantine into the document
 * directory under a generated name ({@code mycarlos-<attachment id>.<ext>}), never the patient's
 * file name, and created new, so an existing file is never written over. The patient's own name for
 * it is the document's description, cut to the column. The source is {@value #SOURCE}, so a
 * document a patient sent is told apart from one the clinic filed. The caller's transaction owns
 * the rows: when it rolls back the copy is removed with them, and a failure before the rows are
 * added removes it at once. The quarantine copy is the caller's to discard after the commit.
 *
 * @since 2026-12-16
 */
final class PortalMyCarlosSendFiler {
    /** {@code document.source} for a document a patient sent through myCarlos. */
    static final String SOURCE = "mycarlos-patient";

    /** Adds the document's rows and routes it to a provider's inbox; returns the new document number. */
    interface Documents {
        int add(EDoc document, String providerNo) throws IOException;
    }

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
     * @param stored the opened file in the quarantine, which the scanner passed
     * @param described the signed envelope's entry for it (its {@code name})
     * @param observationDate the clinic's {@code yyyy-MM-dd} date the document is filed under
     */
    static Filed file(PortalMyCarlosSendQuarantine quarantine, PortalMyCarlosSendOpener.StoredFile stored,
            Map<?, ?> described, int demographicNo, String providerNo, String observationDate,
            File documentDirectory, Documents documents) throws IOException {
        Objects.requireNonNull(providerNo, "providerNo");
        String fileName = PathValidationUtils.validatePathComponent(
                "mycarlos-" + stored.attachmentId() + "." + extension(stored.mediaType()), "fileName");
        File target = new File(documentDirectory, fileName);
        // Set once this call has created the file: a file of that name already there is never ours to remove.
        boolean ours = false;
        boolean added = false;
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
            EDoc document = new EDoc(DocumentDescription.fitFileName((String) described.get("name")), "",
                    fileName, "", providerNo, providerNo, SOURCE, 'A', observationDate, "", "", "demographic",
                    String.valueOf(demographicNo), false);
            document.setDocPublic("0");
            document.setContentType(stored.mediaType());
            document.setNumberOfPages(pages);
            FileUploadCheck.discardOnRollback(target, documentDirectory);
            int documentNo = documents.add(document, providerNo);
            added = true;
            return new Filed(documentNo, fileName);
        } finally {
            if (ours && !added) {
                FileUploadCheck.discardUnreferenced(target, documentDirectory);
            }
        }
    }

    private static int pages(File pdf) throws IOException {
        try (PdfReader reader = new PdfReader(pdf.getPath())) {
            return reader.getNumberOfPages();
        }
    }
}
