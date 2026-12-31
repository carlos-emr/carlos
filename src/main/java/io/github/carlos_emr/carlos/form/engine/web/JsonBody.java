/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
package io.github.carlos_emr.carlos.form.engine.web;

import com.fasterxml.jackson.core.JsonFactoryBuilder;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;
import org.springframework.http.InvalidMediaTypeException;
import org.springframework.http.MediaType;

/**
 * One strict JSON object from a request: bounded, UTF-8, no duplicate names, nothing after the object and no field that
 * the route does not know. A refused body is never quoted.
 */
final class JsonBody {
    /** More than the largest text of every question of a long form; a body beyond it is not a form. */
    static final int MAX_BYTES = 4 * 1024 * 1024;
    private static final ObjectMapper MAPPER = JsonMapper.builder(new JsonFactoryBuilder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .disable(StreamReadFeature.INCLUDE_SOURCE_IN_LOCATION)
                    .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(32).maxNameLength(255).maxNumberLength(64)
                            .maxStringLength(MAX_BYTES).build()).build())
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            // A measured 0.10 is not the same record as 0.1.
            .disable(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES)
            .build();

    private final ObjectNode fields;

    private JsonBody(ObjectNode fields) {
        this.fields = fields;
    }

    static JsonBody read(HttpServletRequest request, Set<String> known) throws IOException, RequestRefused {
        requireJson(request.getContentType());
        if (request.getContentLengthLong() > MAX_BYTES) throw tooLarge();
        byte[] bytes = request.getInputStream().readNBytes(MAX_BYTES + 1);
        if (bytes.length > MAX_BYTES) throw tooLarge();
        return parse(bytes, known);
    }

    static JsonBody parse(byte[] bytes, Set<String> known) throws RequestRefused {
        JsonNode root;
        try {
            // The strict decoder refuses malformed input. Jackson would guess UTF-16 or UTF-32 from the first bytes.
            root = MAPPER.readTree(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString());
        } catch (CharacterCodingException malformed) {
            throw new RequestRefused("The request is not UTF-8 text.");
        } catch (JsonProcessingException malformed) {
            // The message of the parser can quote an answer.
            throw new RequestRefused("The request is not valid JSON.");
        }
        if (!(root instanceof ObjectNode object)) throw new RequestRefused("The request must be one JSON object.");
        for (var field : object.properties()) {
            if (!known.contains(field.getKey())) throw new RequestRefused("The request has an unknown field.");
        }
        return new JsonBody(object);
    }

    private static void requireJson(String contentType) throws RequestRefused {
        MediaType type = null;
        try {
            type = contentType == null ? null : MediaType.parseMediaType(contentType);
        } catch (InvalidMediaTypeException malformed) {
            // Refused below like any other type.
        }
        if (type == null || !type.equalsTypeAndSubtype(MediaType.APPLICATION_JSON)
                || type.getCharset() != null && !StandardCharsets.UTF_8.equals(type.getCharset())) {
            throw new RequestRefused(415, "The request must be application/json.");
        }
    }

    private static RequestRefused tooLarge() {
        return new RequestRefused(413, "The form is too large to send.");
    }

    /** Token of the editor that the request is about. */
    String token() throws RequestRefused {
        return requiredText("token", 200);
    }

    /** The browser may repeat a receipt after a lost answer, so it has to be the same well-formed value each time. */
    String receipt() throws RequestRefused {
        String receipt = requiredText("receipt", 36);
        try {
            if (UUID.fromString(receipt).toString().equals(receipt)) return receipt;
        } catch (IllegalArgumentException _) {
            // Refused below.
        }
        throw new RequestRefused("The field receipt is not valid.");
    }

    /** Text field, null when it is absent or null. */
    String text(String name, int maximum) throws RequestRefused {
        JsonNode value = fields.get(name);
        if (value == null || value.isNull()) return null;
        if (!value.isTextual() || value.textValue().length() > maximum) throw new RequestRefused("The field " + name + " is not valid.");
        return value.textValue();
    }

    String requiredText(String name, int maximum) throws RequestRefused {
        String value = text(name, maximum);
        if (value == null || value.isBlank()) throw new RequestRefused("The field " + name + " is missing.");
        return value;
    }

    /** For a field whose absence must not count as a no. */
    boolean requiredFlag(String name) throws RequestRefused {
        if (!fields.path(name).isBoolean()) throw new RequestRefused("The field " + name + " is not valid.");
        return flag(name);
    }

    boolean flag(String name) throws RequestRefused {
        JsonNode value = fields.get(name);
        if (value == null || value.isNull()) return false;
        if (!value.isBoolean()) throw new RequestRefused("The field " + name + " is not valid.");
        return value.booleanValue();
    }

    /** List of names without duplicates, empty when absent. */
    Set<String> names(String name, int maximum) throws RequestRefused {
        JsonNode value = fields.get(name);
        var names = new LinkedHashSet<String>();
        if (value == null || value.isNull()) return names;
        if (!value.isArray() || value.size() > maximum) throw new RequestRefused("The field " + name + " is not valid.");
        for (JsonNode entry : value) {
            if (!entry.isTextual() || entry.textValue().length() > 255 || !names.add(entry.textValue())) {
                throw new RequestRefused("The field " + name + " is not valid.");
            }
        }
        return names;
    }

    /** Object field, empty when it is absent. */
    ObjectNode object(String name) throws RequestRefused {
        JsonNode value = fields.get(name);
        if (value == null || value.isNull()) return JsonNodeFactory.instance.objectNode();
        if (!(value instanceof ObjectNode object)) throw new RequestRefused("The field " + name + " is not valid.");
        return object;
    }
}
