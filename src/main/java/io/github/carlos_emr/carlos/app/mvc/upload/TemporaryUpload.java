/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

import org.springframework.web.multipart.MultipartFile;

import io.github.carlos_emr.carlos.utility.PathValidationUtils;

/**
 * An uploaded file in the temporary directory of the application.
 *
 * @since 2026-12-28
 */
record TemporaryUpload(File content, String inputName, String originalName, String contentType)
        implements UploadedFile, MultipartFile {

    @Override
    public File getContent() {
        return content;
    }

    @Override
    public String getAbsolutePath() {
        return content.getAbsolutePath();
    }

    @Override
    public String getInputName() {
        return inputName;
    }

    @Override
    public String getOriginalName() {
        return originalName;
    }

    @Override
    public String getContentType() {
        return contentType;
    }

    @Override
    public boolean isFile() {
        return content.isFile();
    }

    @Override
    public String getName() {
        return inputName;
    }

    @Override
    public String getOriginalFilename() {
        return originalName;
    }

    @Override
    public boolean isEmpty() {
        return getSize() == 0;
    }

    @Override
    public long getSize() {
        return content.length();
    }

    @Override
    public byte[] getBytes() throws IOException {
        try (InputStream stream = getInputStream()) {
            return stream.readAllBytes();
        }
    }

    /** @throws IOException also if the file is outside the temporary directories of the server */
    @Override
    public InputStream getInputStream() throws IOException {
        return PathValidationUtils.openValidatedUploadInputStream(content);
    }

    /** Copies the content; the temporary file stays until the request ends. */
    @Override
    public void transferTo(File target) throws IOException {
        try (InputStream stream = getInputStream()) {
            Files.copy(stream, target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** Without the names, which can be patient information. */
    @Override
    public String toString() {
        return "uploaded file " + content.getName();
    }
}
