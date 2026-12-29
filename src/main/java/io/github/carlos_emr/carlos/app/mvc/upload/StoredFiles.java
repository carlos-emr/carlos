/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * The files of a posted form, kept in the temporary directory of the application until the request
 * ends.
 *
 * @since 2026-12-29
 */
final class StoredFiles implements MultipartParts.Taker {

    private static final Logger LOGGER = LogManager.getLogger(StoredFiles.class);

    private final Path directory;
    private final List<TemporaryUpload> accepted = new ArrayList<>();
    private final List<UploadRefusal> refusals = new ArrayList<>();
    private final List<Path> created = new ArrayList<>();

    private StoredFiles(Path directory) {
        this.directory = directory;
    }

    /**
     * Stores the files of a form whose text fields have been read.
     *
     * @throws UncheckedIOException if a file cannot be written; nothing is left behind then
     */
    static StoredFiles of(HttpServletRequest request, Path directory) {
        StoredFiles files = new StoredFiles(directory);
        boolean complete = false;
        try {
            MultipartParts.read(request, files);
            complete = true;
        } finally {
            if (!complete) {
                files.delete();
            }
        }
        return files;
    }

    /** In the order they were sent. */
    List<TemporaryUpload> accepted() {
        return Collections.unmodifiableList(accepted);
    }

    /** One for every empty file. */
    List<UploadRefusal> refusals() {
        return Collections.unmodifiableList(refusals);
    }

    /** Deletes the files; a controller may have moved or deleted one already. */
    void delete() {
        created.forEach(StoredFiles::delete);
        created.clear();
    }

    @Override
    public void text(String field, InputStream content) {
        // FormTexts has read them.
    }

    @Override
    public void file(String field, String name, String contentType, InputStream content) {
        try {
            // Readable by the application alone where the file system can express that.
            Path target = Files.createTempFile(directory, "upload_", ".tmp");
            // Noted before the first byte, so that a failure leaves nothing behind.
            created.add(target);
            long size;
            try (OutputStream out = Files.newOutputStream(target)) {
                size = content.transferTo(out);
            }
            if (size > 0) {
                accepted.add(new TemporaryUpload(target.toFile(), field, name, contentType));
            } else {
                delete(target);
                refuse(UploadRefusal.of(UploadRefusal.EMPTY_FILE, name));
            }
        } catch (IOException disk) {
            // Not the sender's fault: the body is in memory and was read to its end before.
            throw new UncheckedIOException("An uploaded file could not be stored", disk);
        }
    }

    private void refuse(UploadRefusal refusal) {
        if (!refusals.contains(refusal)) {
            refusals.add(refusal);
            LOGGER.warn("A file of a form was refused: {}", refusal.key());
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException stillInUse) {
            LOGGER.warn("The temporary file {} could not be deleted ({})", file.getFileName(),
                    stillInUse.getClass().getName());
        }
    }
}
