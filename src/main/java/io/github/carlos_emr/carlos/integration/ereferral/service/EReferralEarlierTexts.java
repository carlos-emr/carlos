/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.integration.ereferral.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The texts a partner's message had before the partner amended it, in the form kept in
 * {@code ereferral_communication.earlier_texts_json}.
 *
 * @since 2026-12-24
 */
public final class EReferralEarlierTexts {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<Entry>> ENTRIES = new TypeReference<>() { };
    private static final DateTimeFormatter DAY_AND_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm z", Locale.CANADA);

    /** One earlier text and the UTC instant at which it was sent. */
    public record Entry(String text, String sent) {

        /** @return String the time on the clinic's clock */
        public String when() {
            return Instant.parse(sent).atZone(ZoneId.systemDefault()).format(DAY_AND_TIME);
        }

        /** Leaves the text out, so that logging this object cannot reveal it. */
        @Override
        public String toString() {
            return "Entry[sent=" + sent + ']';
        }
    }

    private EReferralEarlierTexts() {
    }

    /**
     * @param stored String the content of the column, or {@code null}
     * @return List the earlier texts, the oldest first
     */
    public static List<Entry> read(String stored) {
        if (stored == null) {
            return List.of();
        }
        try {
            return JSON.readValue(stored, ENTRIES);
        } catch (JsonProcessingException unreadable) {
            // The cause is left out because its text can quote the stored content.
            throw new IllegalStateException("Earlier texts of an eReferral message cannot be read");
        }
    }

    static String add(String stored, String text, LocalDateTime sentUtc) {
        List<Entry> texts = new ArrayList<>(read(stored));
        texts.add(new Entry(text, sentUtc.toInstant(ZoneOffset.UTC).toString()));
        try {
            return JSON.writeValueAsString(texts);
        } catch (JsonProcessingException unwritable) {
            throw new IllegalStateException("Earlier texts of an eReferral message cannot be stored");
        }
    }
}
