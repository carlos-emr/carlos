/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.commons.fileupload2.core.DiskFileItem;
import org.apache.commons.fileupload2.core.DiskFileItemFactory;
import org.apache.commons.fileupload2.core.FileItemInput;
import org.apache.commons.fileupload2.core.FileItemInputIterator;
import org.apache.commons.fileupload2.core.FileUploadException;
import org.apache.commons.fileupload2.core.FileUploadSizeException;
import org.apache.commons.fileupload2.jakarta.servlet6.JakartaServletFileUpload;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Reads the body of one form with files.
 *
 * <p>A body that breaks a rule never ends in an exception. The refusal is kept, so that the right
 * controller is still found and can show it on its own page. There are two kinds:</p>
 * <ul>
 *   <li>one part is refused, an empty file or a text that is too long: the other parts stay;</li>
 *   <li>the whole body is refused, because it is too large, has too many parts or is not a form:
 *       nothing of it is used, so that half a form is never taken for a whole one.</li>
 * </ul>
 *
 * @since 2026-12-28
 */
final class MultipartReader {

    /** 50 MiB for the whole body, the size at which the packaged web server stops as well. */
    static final long MAX_BODY_BYTES = 52_428_800;
    static final int MAX_FILES = 256;
    static final int MAX_FIELDS = 256;
    static final int MAX_TEXT_LENGTH = 4_096;
    /** The library's default today, written down so that an update cannot change it unnoticed. */
    static final int MAX_PART_HEADER_BYTES = 512;

    private static final Logger LOGGER = LogManager.getLogger(MultipartReader.class);

    private final Path directory;
    private final JakartaServletFileUpload<DiskFileItem, DiskFileItemFactory> form = new JakartaServletFileUpload<>();
    private final Map<String, List<String>> texts = new LinkedHashMap<>();
    private final List<TemporaryUpload> files = new ArrayList<>();
    private final List<UploadRefusal> refusals = new ArrayList<>();
    private final List<Path> created = new ArrayList<>();
    private int fieldCount;
    private int fileCount;

    MultipartReader(Path directory) {
        this.directory = directory;
        form.setMaxSize(MAX_BODY_BYTES);
        form.setMaxPartHeaderSize(MAX_PART_HEADER_BYTES);
        form.setHeaderCharset(StandardCharsets.UTF_8);
    }

    Map<String, List<String>> texts() {
        return texts;
    }

    List<TemporaryUpload> files() {
        return files;
    }

    List<UploadRefusal> refusals() {
        return refusals;
    }

    void read(HttpServletRequest request) {
        try {
            FileItemInputIterator parts = form.getItemIterator(request);
            boolean withinLimits = true;
            while (withinLimits && parts.hasNext()) {
                withinLimits = readPart(parts.next());
            }
        } catch (FileUploadSizeException tooLarge) {
            refuseBody(UploadRefusal.TOO_LARGE, MAX_BODY_BYTES / (1024 * 1024));
        } catch (FileUploadException notAForm) {
            refuseBody(UploadRefusal.UNREADABLE);
        } catch (IOException cutOff) {
            refuse(UploadRefusal.of(UploadRefusal.UNREADABLE));
        }
    }

    /** Reads one part; {@code false} if the form has more parts than allowed. */
    private boolean readPart(FileItemInput part) throws IOException {
        String field = part.getFieldName();
        if (part.isFormField()) {
            if (field == null) {
                return true;
            }
            if (fieldCount == MAX_FIELDS) {
                refuseBody(UploadRefusal.TOO_MANY_FIELDS, MAX_FIELDS);
                return false;
            }
            fieldCount++;
            readText(field, part);
            return true;
        }
        // Not part.getName(): it fails for "résumé.pdf" on a server without a UTF-8 locale.
        String name = form.getFileName(part.getHeaders());
        if (field == null || name == null || name.isBlank()) {
            // The browser sends such a part for a file input the user left empty.
            return true;
        }
        if (name.indexOf('\0') >= 0) {
            refuseBody(UploadRefusal.UNREADABLE);
            return false;
        }
        if (fileCount == MAX_FILES) {
            refuseBody(UploadRefusal.TOO_MANY_FILES, MAX_FILES);
            return false;
        }
        fileCount++;
        readFile(field, name, part);
        return true;
    }

    private void readText(String field, FileItemInput part) throws IOException {
        String text;
        try (InputStream content = part.getInputStream()) {
            text = new String(content.readAllBytes(), StandardCharsets.UTF_8);
        }
        if (text.length() > MAX_TEXT_LENGTH) {
            refuse(UploadRefusal.of(UploadRefusal.TEXT_TOO_LONG, field, MAX_TEXT_LENGTH));
        } else {
            texts.computeIfAbsent(field, unused -> new ArrayList<>()).add(text);
        }
    }

    private void readFile(String field, String name, FileItemInput part) throws IOException {
        // Readable by the application alone where the file system can express that.
        Path target = Files.createTempFile(directory, "upload_", ".tmp");
        // Noted before the first byte, so that a broken transfer leaves nothing behind.
        created.add(target);
        long size;
        try (InputStream content = part.getInputStream(); OutputStream out = Files.newOutputStream(target)) {
            size = content.transferTo(out);
        }
        if (size == 0) {
            delete(target);
            refuse(UploadRefusal.of(UploadRefusal.EMPTY_FILE, name));
        } else {
            files.add(new TemporaryUpload(target.toFile(), field, name, part.getContentType()));
        }
    }

    private void refuse(UploadRefusal refusal) {
        if (!refusals.contains(refusal)) {
            refusals.add(refusal);
            LOGGER.warn("A form with files was refused in part or in whole: {}", refusal.key());
        }
    }

    private void refuseBody(String key, Object... arguments) {
        deleteFiles();
        files.clear();
        texts.clear();
        refuse(UploadRefusal.of(key, arguments));
    }

    /** Deletes the temporary files; a controller may have moved or deleted one already. */
    void deleteFiles() {
        created.forEach(MultipartReader::delete);
        created.clear();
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
