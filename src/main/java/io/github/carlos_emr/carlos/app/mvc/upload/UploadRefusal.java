/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.Serializable;
import java.util.List;

/**
 * Why a form with files, or one of its files, was not accepted.
 *
 * @param key       the key of the message for the user in {@code oscarResources}
 * @param arguments the values for the message. A file name is among them, so the arguments are for
 *                  the page and never for a log
 * @since 2026-12-28
 */
public record UploadRefusal(String key, List<Serializable> arguments) implements Serializable {

    static final String TOO_LARGE = "upload.refused.tooLarge";
    static final String TOO_MANY_FILES = "upload.refused.tooManyFiles";
    static final String TOO_MANY_FIELDS = "upload.refused.tooManyFields";
    static final String TEXT_TOO_LONG = "upload.refused.textTooLong";
    static final String EMPTY_FILE = "upload.refused.emptyFile";
    static final String UNREADABLE = "upload.refused.unreadable";

    public UploadRefusal {
        arguments = List.copyOf(arguments);
    }

    static UploadRefusal of(String key, Serializable... arguments) {
        return new UploadRefusal(key, List.of(arguments));
    }
}
