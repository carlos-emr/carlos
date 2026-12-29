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
package io.github.carlos_emr.carlos.form.engine.store;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.core.StreamReadFeature;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CoderResult;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Reads the rows of a repeating group that an earlier program has stored as JSON text in one column. The text is data of a
 * clinic and can be broken in any way, so its size, depth and number of parts are limited while it is read, and it is read
 * completely or not at all.
 */
final class ListParser {
    /** Many times the 64 KiB of a BLOB column, which is what the known programs have used. */
    static final int MAX_CHARACTERS = 1024 * 1024;
    static final int MAX_DEPTH = 20;
    /** The names come from stored text, so they are not collected in the table of names that all parsers of a factory share. */
    private static final JsonFactory FACTORY = JsonFactory.builder().disable(JsonFactory.Feature.CANONICALIZE_FIELD_NAMES).enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .streamReadConstraints(StreamReadConstraints.builder().maxNestingDepth(MAX_DEPTH).maxStringLength(MAX_CHARACTERS).maxNameLength(1000).maxNumberLength(1000).maxTokenCount(200_000).build())
            .build();
    private final String text;
    private final JsonParser parser;

    private ListParser(String text, JsonParser parser) {
        this.text = text;
        this.parser = parser;
    }

    /**
     * Value of one property.
     *
     * @param text the string itself, null for {@code null}, and the stored characters of anything else
     * @param structure whether it is an object or a list
     */
    record Property(String text, boolean structure) { }

    /**
     * @param rows properties of each object, in the stored order
     * @param around other properties of the object that holds the list
     */
    record Content(List<Map<String, Property>> rows, Map<String, Property> around) { }

    /** The text is not the list that the package describes. */
    private static final class NoList extends IOException {
        private static final long serialVersionUID = 1L;
    }

    /**
     * @param text stored text, null and empty for no list
     * @param at property that holds the list when the text is an object, or null
     * @return empty when the text cannot be read completely. It has to be shown as it is then
     */
    static Optional<Content> read(String text, String at) {
        if (text == null || text.isEmpty()) return Optional.of(new Content(List.of(), Map.of()));
        if (text.length() > MAX_CHARACTERS) return Optional.empty();
        try (JsonParser parser = FACTORY.createParser(text)) {
            return Optional.of(new ListParser(text, parser).content(at));
        } catch (IOException unreadable) {
            // Its message can quote the text.
            return Optional.empty();
        }
    }

    /** The same for bytes, which have to be UTF-8. */
    static Optional<Content> read(byte[] stored, String at) {
        if (stored.length > MAX_CHARACTERS) return Optional.empty();
        try {
            return read(StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(stored)).toString(), at);
        } catch (CharacterCodingException unreadable) {
            return Optional.empty();
        }
    }

    /** Stored bytes for the eye of a clinician. A byte that is no part of a character is shown with its number. */
    static String printable(byte[] stored) {
        var decoder = StandardCharsets.UTF_8.newDecoder();
        var input = ByteBuffer.wrap(stored);
        var output = CharBuffer.allocate(stored.length);
        var text = new StringBuilder();
        while (true) {
            CoderResult result = decoder.decode(input, output, true);
            text.append(output.flip());
            output.clear();
            if (!result.isError()) return text.toString();
            for (int i = 0; i < result.length(); i++) text.append("\\x").append(HexFormat.of().withUpperCase().toHexDigits(input.get()));
        }
    }

    private Content content(String at) throws IOException {
        var around = new LinkedHashMap<String, Property>();
        List<Map<String, Property>> rows = null;
        JsonToken first = parser.nextToken();
        if (first == JsonToken.START_ARRAY) {
            rows = rows();
        } else if (first == JsonToken.START_OBJECT && at != null) {
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String name = complete(parser.currentName());
                if (parser.nextToken() == JsonToken.START_ARRAY && name.equals(at)) rows = rows();
                else around.put(name, property());
            }
        }
        if (rows == null || parser.nextToken() != null) throw new NoList();
        return new Content(rows, around);
    }

    private List<Map<String, Property>> rows() throws IOException {
        var rows = new ArrayList<Map<String, Property>>();
        while (parser.nextToken() == JsonToken.START_OBJECT) {
            var row = new LinkedHashMap<String, Property>();
            while (parser.nextToken() == JsonToken.FIELD_NAME) {
                String name = complete(parser.currentName());
                parser.nextToken();
                row.put(name, property());
            }
            rows.add(row);
        }
        if (parser.currentToken() != JsonToken.END_ARRAY) throw new NoList();
        return rows;
    }

    private Property property() throws IOException {
        return switch (parser.currentToken()) {
            case VALUE_STRING -> new Property(complete(parser.getText()), false);
            case VALUE_NULL -> new Property(null, false);
            case START_OBJECT, START_ARRAY -> {
                int start = (int) parser.currentTokenLocation().getCharOffset();
                parser.skipChildren();
                yield new Property(text.substring(start, (int) parser.currentLocation().getCharOffset()), true);
            }
            default -> new Property(parser.getText(), false);
        };
    }

    /** Half of a surrogate pair is no character. It could be neither shown nor stored again. */
    private static String complete(String text) throws NoList {
        if (!AnswerText.isUnicode(text)) throw new NoList();
        return text;
    }
}
