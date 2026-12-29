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
package io.github.carlos_emr.carlos.form.engine.spec;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ValueNode;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.io.IOException;
import java.io.Serial;
import java.math.BigDecimal;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;

/**
 * Reader for every JSON file of a package. Accepts UTF-8 only and refuses duplicate keys, comments, trailing text,
 * non-finite numbers and excessive depth. Decimal numbers keep their exact value.
 */
public final class StrictJson {
    public static final int MAX_BYTES = 16 * 1024 * 1024;
    public static final int MAX_DEPTH = 60;
    /** More digits or a larger exponent never occur in a form and would make arithmetic with them expensive. */
    private static final int MAX_SCALE = 400;

    private static final JsonMapper MAPPER = JsonMapper.builder(JsonFactory.builder()
                    .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                    .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_DEPTH).maxStringLength(MAX_BYTES)
                            .maxNameLength(1000).maxNumberLength(100).maxTokenCount(5_000_000).build()).build())
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .nodeFactory(new BoundedNumbers()).build();

    private StrictJson() { }

    /**
     * @param file name for diagnostics
     * @throws SpecException {@link Code#LIMIT} for size and depth, {@link Code#SCHEMA} for anything that is not strict JSON
     */
    public static JsonNode read(byte[] bytes, String file) throws SpecException {
        if (bytes.length > MAX_BYTES) throw new SpecException(Code.LIMIT, file, "", "is larger than 16 MiB");
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException _) {
            throw new SpecException(Code.SCHEMA, file, "", "is not UTF-8 text");
        }
        try (JsonParser parser = MAPPER.createParser(text)) {
            try {
                JsonNode result = MAPPER.readTree(parser);
                if (result == null || result.isMissingNode()) throw new SpecException(Code.SCHEMA, file, "", "is empty");
                if (parser.nextToken() != null) throw new SpecException(Code.SCHEMA, file, "", "has text after the end of the JSON value");
                return result;
            } catch (JsonParseException | NumberTooLarge failure) {
                throw refused(failure, parser, file, Code.SCHEMA);
            } catch (IOException failure) {
                // The remaining failures of a parser on text in memory are its size and depth limits.
                throw refused(failure, parser, file, Code.LIMIT);
            }
        } catch (IOException impossible) {
            throw new IllegalStateException("Closing a parser on text failed", impossible);
        }
    }

    private static SpecException refused(Exception failure, JsonParser parser, String file, Code code) {
        String reason = failure instanceof JsonProcessingException json ? json.getOriginalMessage() : failure.getMessage();
        var place = parser.currentLocation();
        return new SpecException(code, file, parser.getParsingContext().pathAsPointer().toString(),
                "is not strict JSON at line " + place.getLineNr() + ", column " + place.getColumnNr() + ": " + reason);
    }

    private static final class NumberTooLarge extends RuntimeException {
        @Serial
        private static final long serialVersionUID = 1L;

        NumberTooLarge() {
            super("number is too large or too precise", null, false, false);
        }
    }

    private static final class BoundedNumbers extends JsonNodeFactory {
        @Serial
        private static final long serialVersionUID = 1L;

        @Override
        public ValueNode numberNode(BigDecimal value) {
            if (value != null && Math.abs((long) value.scale()) > MAX_SCALE) throw new NumberTooLarge();
            return super.numberNode(value);
        }
    }
}
