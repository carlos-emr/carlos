/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app.mvc.upload;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.servlet.http.HttpServletRequest;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import io.github.carlos_emr.carlos.app.mvc.upload.MultipartParts.RefusedBodyException;

/**
 * The text fields of a posted form with files, or the reason why nothing of the form may be used.
 *
 * @since 2026-12-29
 */
public final class FormTexts {

    /** The fields of a request that is not such a form. */
    public static final FormTexts NONE = new FormTexts(Map.of(), null);

    /** 16 MiB for all texts together, where the packaged firewall stops as well. An eForm can hold pictures. */
    static final int MAX_BYTES = 16 * 1024 * 1024;

    private static final Logger LOGGER = LogManager.getLogger(FormTexts.class);

    private final Map<String, List<String>> values;
    private final UploadRefusal refusal;

    private FormTexts(Map<String, List<String>> values, UploadRefusal refusal) {
        this.values = Collections.unmodifiableMap(values);
        this.refusal = refusal;
    }

    /**
     * Reads the fields and passes over the files. Never fails: a form that breaks a rule has a
     * {@link #refusal()} and no fields.
     */
    public static FormTexts read(HttpServletRequest request) {
        Reader fields = new Reader();
        try {
            MultipartParts.read(request, fields);
        } catch (RefusedBodyException refused) {
            LOGGER.warn("A form with files was refused: {}", refused.reason());
            return new FormTexts(Map.of(), refused.refusal());
        }
        return new FormTexts(fields.values, null);
    }

    /** Every field with its texts, in the order they were sent. */
    public Map<String, List<String>> values() {
        return values;
    }

    /** Why nothing of the form may be used; empty if it is complete. */
    public Optional<UploadRefusal> refusal() {
        return Optional.ofNullable(refusal);
    }

    private static final class Reader implements MultipartParts.Taker {

        private final Map<String, List<String>> values = new LinkedHashMap<>();
        private int room = MAX_BYTES;

        @Override
        public void text(String field, InputStream content) throws IOException {
            byte[] text = content.readNBytes(room + 1);
            if (text.length > room) {
                throw new RefusedBodyException(null, UploadRefusal.TEXT_TOO_LONG, MAX_BYTES / (1024 * 1024));
            }
            room -= text.length;
            values.computeIfAbsent(field, unused -> new ArrayList<>()).add(new String(text, StandardCharsets.UTF_8));
        }

        @Override
        public void file(String field, String name, String contentType, InputStream content) {
            // StoredFiles reads them, once it is known that somebody wants them.
        }
    }
}
