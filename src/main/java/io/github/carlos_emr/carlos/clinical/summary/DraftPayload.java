/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.clinical.summary;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;

/**
 * The text of one summary as it is sealed into a saved row: the validated summary JSON (overview, points with their
 * evidence excerpts, and the left-out count), exactly as the clinician would have been shown it.
 *
 * <p>It holds clinical text: never log it, never put it in an exception message, and never store it unsealed.
 * {@link #toString()} says only how large it is.</p>
 *
 * @param json the summary JSON, already validated by {@link DocumentSummaryService}
 * @since 2026-12-03
 */
public record DraftPayload(String json) {
    /** A saved summary is at most this large (50 points of 2,000 characters with 5 excerpts each fit well inside). */
    public static final int MAX_BYTES = 1024 * 1024;

    /** Requires a JSON object that is not too large; the content itself was validated when it was generated. */
    public DraftPayload {
        if (json == null || json.isBlank() || json.charAt(0) != '{') {
            throw new IllegalArgumentException("A summary payload must be a JSON object");
        }
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_BYTES) {
            throw new IllegalArgumentException("A summary payload is larger than " + MAX_BYTES + " bytes");
        }
    }

    /** @return the payload of a summary that passed validation */
    public static DraftPayload of(DocumentSummary summary) {
        try {
            return new DraftPayload(ClinicalSummaryAgentProtocol.JSON.writeValueAsString(summary.json()));
        } catch (JsonProcessingException impossible) {
            throw new IllegalStateException("A validated summary could not be written as JSON", impossible);
        }
    }

    /**
     * Rebuilds the summary this payload was made from. The value was sealed by CARLOS and its tag checked when it
     * was opened, so it is trusted as what was saved; its shape is still checked, so a bug can never show a half
     * summary.
     *
     * @throws IllegalArgumentException when the JSON is not a summary
     */
    public DocumentSummary toSummary() {
        JsonNode value;
        try {
            value = ClinicalSummaryAgentProtocol.JSON.readTree(json);
        } catch (JsonProcessingException unreadable) {
            throw new IllegalArgumentException("A saved summary is not readable JSON");
        }
        if (value == null || !value.isObject() || !value.path("overview").isTextual() || !value.path("points").isArray()) {
            throw new IllegalArgumentException("A saved summary is not a summary");
        }
        return new DocumentSummary(value);
    }

    /** @return the bytes that are sealed */
    public byte[] bytes() {
        return json.getBytes(StandardCharsets.UTF_8);
    }

    /** Never the text: only its size. */
    @Override
    public String toString() {
        return "DraftPayload[" + json.length() + " chars]";
    }
}
