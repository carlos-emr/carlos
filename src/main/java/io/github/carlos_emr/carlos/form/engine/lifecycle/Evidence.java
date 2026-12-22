/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine.lifecycle;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.lifecycle.AnswerState.Place;
import io.github.carlos_emr.carlos.form.engine.operation.OperationResult;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What belongs to a saved revision and is not an answer: the findings that the clinician accepted, and the results that were
 * not calculated from the answers beside them. It holds identifiers only.
 *
 * @param accepted ids of the questions that were confirmed
 * @param outdated results with the state of the operation that was missing
 */
record Evidence(Set<String> accepted, Map<Place, OperationResult.State> outdated) {
    /** Entry of the delivery table that holds it. No effect id contains a colon. */
    static final String EFFECT = "form:confirmed";
    static final Evidence NONE = new Evidence(Set.of(), Map.of());
    private static final ObjectMapper JSON = new ObjectMapper();

    boolean isEmpty() {
        return accepted.isEmpty() && outdated.isEmpty();
    }

    String text() {
        var rows = new ArrayList<Map<String, Object>>();
        accepted.forEach(id -> rows.add(Map.of("check", id)));
        outdated.forEach((place, state) -> {
            var row = new LinkedHashMap<String, Object>();
            row.put("outdated", place.item());
            if (place.row() != null) row.put("row", place.row());
            row.put("state", state.name());
            rows.add(row);
        });
        return InvocationService.text(rows);
    }

    static Evidence read(String text) {
        var accepted = new LinkedHashSet<String>();
        var outdated = new LinkedHashMap<Place, OperationResult.State>();
        try {
            for (Map<String, String> row : JSON.readValue(text, new TypeReference<List<Map<String, String>>>() { })) {
                if (row.containsKey("check")) accepted.add(row.get("check"));
                if (row.containsKey("outdated")) outdated.put(new Place(row.get("outdated"), row.get("row")), OperationResult.State.valueOf(row.get("state")));
            }
        } catch (JsonProcessingException failure) {
            throw new IllegalStateException("The evidence of a save cannot be read: " + failure.getClass().getName());
        }
        return new Evidence(accepted, outdated);
    }
}
