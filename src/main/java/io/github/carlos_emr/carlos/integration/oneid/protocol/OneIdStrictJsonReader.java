/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program; if not, see <https://www.gnu.org/licenses/>.
 *
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.integration.oneid.protocol;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.core.StreamReadConstraints;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Strict UTF-8, bounded-depth, duplicate-key-rejecting JSON reader for all ONE ID OIDC protocol
 * payloads (token responses, discovery metadata, JWKS sets, JOSE headers, JWT claim sets, and
 * {@code serviceEntitlements} payloads).
 *
 * <p>Rejects duplicate object keys at every nesting level, trailing garbage tokens, invalid UTF-8
 * byte sequences, and nesting depth exceeding {@link #MAX_NESTING_DEPTH} (16).</p>
 *
 * @since 2026-12-05
 */
public final class OneIdStrictJsonReader {

    /** Maximum permitted JSON nesting depth across OIDC responses and JWT payloads. */
    public static final int MAX_NESTING_DEPTH = 16;

    /** Maximum permitted OIDC HTTP JSON payload size in bytes (64 KiB). */
    public static final int MAX_OIDC_PAYLOAD_BYTES = 64 * 1024;

    private static final ObjectMapper STRICT_MAPPER;

    static {
        StreamReadConstraints constraints = StreamReadConstraints.builder()
                .maxNestingDepth(MAX_NESTING_DEPTH)
                .maxStringLength(MAX_OIDC_PAYLOAD_BYTES)
                .maxDocumentLength(MAX_OIDC_PAYLOAD_BYTES)
                .build();
        JsonFactory factory = JsonFactory.builder()
                .streamReadConstraints(constraints)
                .enable(com.fasterxml.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                .build();
        STRICT_MAPPER = new ObjectMapper(factory)
                .enable(DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
                .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS);
    }

    private OneIdStrictJsonReader() {
    }

    /**
     * Strictly decodes UTF-8 bytes (rejecting malformed sequences) and parses a JSON object without
     * permitting duplicate keys or excessive nesting.
     *
     * @param bytes    byte[] raw UTF-8 JSON bytes
     * @param maxBytes int maximum allowed byte length
     * @return JsonNode root JSON object node
     * @throws IllegalArgumentException if UTF-8 decoding fails, size exceeds {@code maxBytes},
     *                                  duplicate keys exist, depth exceeds 16, or root is not an object
     */
    public static JsonNode parseStrictObject(byte[] bytes, int maxBytes) {
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("JSON payload must not be empty");
        }
        if (bytes.length > maxBytes) {
            throw new IllegalArgumentException("JSON payload exceeds maximum allowed byte length");
        }
        String decoded;
        try {
            decoded = StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("JSON payload is not valid UTF-8", e);
        }
        return parseStrictObject(decoded);
    }

    /**
     * Parses a JSON object or array string rejecting duplicate keys, trailing tokens, and depth &gt; 16.
     *
     * @param json String UTF-8 JSON object or array string
     * @return JsonNode root JSON node
     * @throws IllegalArgumentException if parsing fails or root is neither object nor array
     */
    public static JsonNode parseStrict(String json) {
        if (json == null || json.isBlank()) {
            throw new IllegalArgumentException("JSON payload must not be blank");
        }
        try (JsonParser parser = STRICT_MAPPER.getFactory().createParser(json)) {
            parser.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            JsonNode root = STRICT_MAPPER.readTree(parser);
            if (root == null || (!root.isObject() && !root.isArray())) {
                throw new IllegalArgumentException("Expected a JSON object or array root");
            }
            if (parser.nextToken() != null) {
                throw new IllegalArgumentException("Unexpected trailing JSON tokens");
            }
            verifyNoDuplicateKeysRecursively(json);
            verifyNoUnpairedSurrogates(root);
            return root;
        } catch (IOException e) {
            throw new IllegalArgumentException("Strict JSON parsing failed (malformed or duplicate key)", e);
        }
    }

    /**
     * Rejects lone UTF-16 high/low surrogates introduced via JSON {@code \uD800}–{@code \uDFFF} escapes
     * so downstream UTF-8 serialization never silently substitutes replacement characters into identifiers.
     */
    private static void verifyNoUnpairedSurrogates(JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isTextual()) {
            assertValidUtf16Surrogates(node.asText());
        } else if (node.isObject()) {
            var fields = node.fields();
            while (fields.hasNext()) {
                var entry = fields.next();
                assertValidUtf16Surrogates(entry.getKey());
                verifyNoUnpairedSurrogates(entry.getValue());
            }
        } else if (node.isArray()) {
            for (JsonNode child : node) {
                verifyNoUnpairedSurrogates(child);
            }
        }
    }

    private static void assertValidUtf16Surrogates(String value) {
        if (value == null) {
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    throw new IllegalArgumentException("JSON string contains unpaired high UTF-16 surrogate");
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                throw new IllegalArgumentException("JSON string contains unpaired low UTF-16 surrogate");
            }
        }
    }

    /**
     * Parses a JSON object string rejecting duplicate keys, trailing tokens, and depth &gt; 16.
     *
     * @param json String UTF-8 JSON object string
     * @return JsonNode root JSON object node
     * @throws IllegalArgumentException if parsing fails or root is not a JSON object
     */
    public static JsonNode parseStrictObject(String json) {
        JsonNode root = parseStrict(json);
        if (!root.isObject()) {
            throw new IllegalArgumentException("Expected a JSON object root");
        }
        return root;
    }

    /**
     * Streaming pass enforcing duplicate-key and nesting-depth checks across nested objects/arrays.
     */
    private static void verifyNoDuplicateKeysRecursively(String json) throws IOException {
        try (JsonParser p = STRICT_MAPPER.getFactory().createParser(json)) {
            p.enable(JsonParser.Feature.STRICT_DUPLICATE_DETECTION);
            int depth = 0;
            JsonToken token;
            while ((token = p.nextToken()) != null) {
                if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                    depth++;
                    if (depth > MAX_NESTING_DEPTH) {
                        throw new IllegalArgumentException("JSON nesting depth exceeds limit of " + MAX_NESTING_DEPTH);
                    }
                } else if (token == JsonToken.END_OBJECT || token == JsonToken.END_ARRAY) {
                    depth--;
                }
            }
        }
    }
}
