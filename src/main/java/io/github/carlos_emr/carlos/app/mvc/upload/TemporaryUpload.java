/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;

/**
 * An uploaded file in the temporary directory of the application.
 *
 * @since 2026-12-28
 */
record TemporaryUpload(File content, String inputName, String originalName, String contentType)
        implements UploadedFile {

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
}
