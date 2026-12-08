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
import java.util.List;
import java.util.Map;

/** Immutable, display-neutral result of summarizing one document. */
public final class DocumentSummary {
    private final JsonNode value;

    DocumentSummary(JsonNode value) { this.value = value.deepCopy(); }

    /** A copy of the validated JSON, for sealing a saved summary ({@link DraftPayload#of}); package-private on purpose. */
    JsonNode json() { return value.deepCopy(); }

    public String overview() { return value.get("overview").asText(); }

    /**
     * How many points the model wrote that could not be tied to a line of the document and were left out (0 when
     * none): the review screen says so, so a smaller summary is never mistaken for a complete one.
     */
    public int leftOut() { return value.path("leftOut").asInt(0); }

    public List<Map<String, Object>> points() {
        return ClinicalSummaryAgentProtocol.JSON.convertValue(value.get("points"), new TypeReference<>() { });
    }
}
