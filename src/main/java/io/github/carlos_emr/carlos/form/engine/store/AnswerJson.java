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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * JSON of stored answers. A text is the exact answer, {@code null} an answer that is recorded as empty, and
 * {@code {"kept": text}} a stored value that the question type cannot express. Equal answers always give equal bytes.
 */
final class AnswerJson {
    static final JsonMapper MAPPER = JsonMapper.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS).build();
    private static final String KEPT = "kept";
    private static final Pattern HALF_CHARACTER = Pattern.compile("\\p{Cs}");

    private AnswerJson() { }

    static ObjectNode write(Map<String, Answer> answers) {
        ObjectNode json = MAPPER.createObjectNode();
        new TreeMap<>(answers).forEach((linkId, answer) -> {
            if (answer.state() == State.UNREPRESENTED) json.putObject(linkId).put(KEPT, answer.text());
            else json.put(linkId, answer.text());
        });
        return json;
    }

    static Map<String, Answer> read(JsonNode json) {
        var answers = new LinkedHashMap<String, Answer>();
        json.properties().forEach(entry -> {
            JsonNode value = entry.getValue();
            answers.put(entry.getKey(), value.isObject() ? new Answer(State.UNREPRESENTED, value.get(KEPT).textValue()) : Answer.of(value.textValue()));
        });
        return answers;
    }

    static ObjectNode write(AnswerPatch patch) {
        ObjectNode json = MAPPER.createObjectNode();
        json.set("answers", write(patch.values()));
        ObjectNode groups = json.putObject("groups");
        new TreeMap<>(patch.rows()).forEach((group, rows) -> writeRows(groups.putArray(group), rows));
        return json;
    }

    /** Text of a draft. It keeps half of a surrogate pair, for which UTF-8 has no bytes, until its question has refused it. */
    static String text(AnswerPatch patch) {
        return HALF_CHARACTER.matcher(write(patch).toString()).replaceAll(half -> String.format("\\\\u%04x", (int) half.group().charAt(0)));
    }

    static AnswerPatch readPatch(String text) {
        JsonNode json = parse(text);
        var groups = new LinkedHashMap<String, List<Answers.Row>>();
        json.get("groups").properties().forEach(group -> groups.put(group.getKey(), readRows(group.getValue())));
        return new AnswerPatch(read(json.get("answers")), groups);
    }

    static void writeRows(com.fasterxml.jackson.databind.node.ArrayNode json, List<Answers.Row> rows) {
        for (Answers.Row row : rows) json.addObject().put("key", row.key()).set("answers", write(row.values()));
    }

    static List<Answers.Row> readRows(JsonNode json) {
        var rows = new ArrayList<Answers.Row>();
        json.forEach(row -> rows.add(new Answers.Row(row.get("key").textValue(), read(row.get("answers")))));
        return rows;
    }

    static JsonNode parse(String text) {
        try {
            return MAPPER.readTree(text);
        } catch (JsonProcessingException damaged) {
            // The message would quote the answers.
            throw new StoreRefusal(StoreRefusal.Code.ALTERED, "Stored JSON is damaged");
        }
    }
}
