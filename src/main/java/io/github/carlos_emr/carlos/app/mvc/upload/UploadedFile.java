/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.File;

/**
 * A file the user sent with a form. It is a temporary file on the server, which is deleted when the
 * request ends: a controller that wants to keep it copies or moves it.
 *
 * <p>The names and the content type are whatever the sender claims. The original name can be
 * patient information and does not belong into a log.</p>
 *
 * @since 2026-12-28
 */
public interface UploadedFile {

    /** The temporary file with the content. */
    File getContent();

    /** The path of the temporary file. */
    String getAbsolutePath();

    /** The name of the form field the file was sent in. */
    String getInputName();

    /** The name the file has on the user's computer, as sent; it can contain a path. */
    String getOriginalName();

    /** The type the sender states, or {@code null}. */
    String getContentType();

    /** Whether the temporary file is still there. */
    boolean isFile();
}
