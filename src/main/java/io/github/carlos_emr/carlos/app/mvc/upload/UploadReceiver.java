/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.util.List;

/**
 * A controller that takes the files of a posted form.
 *
 * @since 2026-12-28
 */
public interface UploadReceiver {

    /**
     * Receives the files before the text fields are filled in and before the handler method runs.
     * Not called when the form had no file, or when it or one of its files was refused.
     *
     * <p>A controller that does not accept a file adds an error message here; the handler method
     * then does not run and the user gets the answer declared for refused input.</p>
     *
     * @param uploadedFiles at least one file, in the order they were sent
     */
    void withUploadedFiles(List<UploadedFile> uploadedFiles);
}
