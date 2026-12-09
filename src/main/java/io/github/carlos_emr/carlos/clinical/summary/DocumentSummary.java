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

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Immutable, display-neutral result of summarizing one document. */
public final class DocumentSummary {
    private final JsonNode value;
    private final Set<Integer> steeringMatches;

    /** A summary with no steering marks: for callers that do not have the source text (tests, stored values). */
    DocumentSummary(JsonNode value) {
        this.value = value.deepCopy();
        this.steeringMatches = Set.of();
    }

    /**
     * A summary whose points are checked against {@code source} for the payload of instruction-like text
     * ({@link DocumentSummarySteeringResolver}). The marks live here, not in the JSON, so validation and fingerprints
     * read the same value as before; the source itself is not kept.
     */
    DocumentSummary(JsonNode value, String source) {
        // null: the marker reads the guard's sentences itself, and only after its early return (no points, blank source).
        this(value, source, null);
    }

    /**
     * As above, with the guard's sentences already read from {@code source} (the service reads them once per summary);
     * null reads them only when there is something to mark.
     */
    DocumentSummary(JsonNode value, String source, List<String> flagged) {
        this.value = value.deepCopy();
        List<String> statements = new ArrayList<>();
        this.value.path("points").forEach(point -> statements.add(point.path("text").asText()));
        this.steeringMatches = Collections.unmodifiableSet(
                DocumentSummarySteeringResolver.steeringMatches(statements, source, flagged));
    }

    /** A copy of the validated JSON, for sealing a saved summary ({@link DraftPayload#of}); package-private on purpose. */
    JsonNode json() { return value.deepCopy(); }

    public String overview() { return value.get("overview").asText(); }

    /**
     * How many points the model wrote that could not be tied to a line of the document and were left out (0 when
     * none): the review screen says so, so a smaller summary is never mistaken for a complete one.
     */
    public int leftOut() { return value.path("leftOut").asInt(0); }

    /**
     * The indexes of {@link #points()} that repeat what instruction-like text in the document asked the AI to say. The
     * screen marks them ("check this in the original"); nothing is refused for them. Empty when the document holds no
     * such text.
     */
    public Set<Integer> steeringMatches() { return steeringMatches; }

    public List<Map<String, Object>> points() {
        return ClinicalSummaryAgentProtocol.JSON.convertValue(value.get("points"), new TypeReference<>() { });
    }
}
