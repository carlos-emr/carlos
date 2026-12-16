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
package io.github.carlos_emr.carlos.integration.patientportal;

import com.fasterxml.jackson.core.JsonFactory;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The bytes of the {@code mycarlos-send/1} contract (patient to clinic, and the clinic's upload
 * requests): canonical JSON, the compact signed form's two halves, and the text rules.
 *
 * <p>Canonical form is RFC 8785 over I-JSON, for the values the contract uses: objects, arrays,
 * strings, integers in 0..2^53-1 and null. There are no floats, so there is no number formatting;
 * keys sort by UTF-16 code unit, which is {@link String#compareTo}; only the quote, the backslash
 * and the controls below U+0020 are escaped. This is deliberately not Gson or a general Jackson
 * writer: an HTML-safe or otherwise different escape changes the signed bytes.
 *
 * <p>The reason strings returned here are the contract's own ({@code not_base64url},
 * {@code not_json}, {@code bad_number}, {@code not_canonical}, ...). The shared fixture
 * {@code send-contract-v1.json} lists what each input must answer, and the tests run those lists.
 * Nothing here logs: callers hold patient words and key material.
 *
 * @since 2026-12-15
 */
final class PortalMyCarlosSendJson {
    /** The largest integer every implementation holds exactly (I-JSON, RFC 7493). */
    static final long MAX_SAFE_INTEGER = 9_007_199_254_740_991L;
    /** Objects and arrays nested deeper than this are refused; the outermost object is depth 1. */
    static final int MAX_DEPTH = 8;

    private static final String NOT_JSON = "not_json";
    private static final JsonFactory FACTORY = new JsonFactory();
    private static final char[] HEX = "0123456789abcdef".toCharArray();

    private PortalMyCarlosSendJson() {}

    /** A parsed value, or the contract's reason it was refused; exactly one of the two is set. */
    record Parsed(Object value, String refused) {
        static Parsed of(Object value) {
            return new Parsed(value, null);
        }

        static Parsed refuse(String reason) {
            return new Parsed(null, reason);
        }

        boolean accepted() {
            return refused == null;
        }
    }

    /** Thrown by {@link #canonical(Object)} for a value the contract cannot carry. */
    static final class NotCanonicalValueException extends IllegalArgumentException {
        private static final long serialVersionUID = 1L;

        NotCanonicalValueException() {
            super("value has no mycarlos-send canonical form");
        }
    }

    /**
     * The canonical bytes of a value built from {@link Map} (string keys), {@link List},
     * {@link String}, {@link Long} or {@link Integer} in 0..2^53-1, and {@code null}.
     *
     * @throws NotCanonicalValueException for any other value, a lone surrogate or nesting too deep
     */
    static byte[] canonical(Object value) {
        StringBuilder out = new StringBuilder();
        write(out, value, 1);
        return out.toString().getBytes(StandardCharsets.UTF_8);
    }

    private static void write(StringBuilder out, Object value, int depth) {
        if (value == null) {
            out.append("null");
        } else if (value instanceof String text) {
            string(out, text);
        } else if (value instanceof Boolean flag) {
            // No contract field is a boolean, so the field rules refuse one; it still has one byte
            // form, which the canonical comparison of a parsed payload needs.
            out.append(flag ? "true" : "false");
        } else if (value instanceof Long || value instanceof Integer) {
            long number = ((Number) value).longValue();
            if (number < 0 || number > MAX_SAFE_INTEGER) {
                throw new NotCanonicalValueException();
            }
            out.append(number);
        } else if (value instanceof Map<?, ?> map) {
            if (depth > MAX_DEPTH) {
                throw new NotCanonicalValueException();
            }
            // String order is UTF-16 code unit order, which is RFC 8785's (section 3.2.3).
            TreeMap<String, Object> sorted = new TreeMap<>();
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                if (!(entry.getKey() instanceof String key)) {
                    throw new NotCanonicalValueException();
                }
                sorted.put(key, entry.getValue());
            }
            out.append('{');
            boolean first = true;
            for (Map.Entry<String, Object> entry : sorted.entrySet()) {
                if (!first) {
                    out.append(',');
                }
                first = false;
                string(out, entry.getKey());
                out.append(':');
                write(out, entry.getValue(), depth + 1);
            }
            out.append('}');
        } else if (value instanceof List<?> list) {
            if (depth > MAX_DEPTH) {
                throw new NotCanonicalValueException();
            }
            out.append('[');
            for (int i = 0; i < list.size(); i++) {
                if (i > 0) {
                    out.append(',');
                }
                write(out, list.get(i), depth + 1);
            }
            out.append(']');
        } else {
            throw new NotCanonicalValueException();
        }
    }

    private static void string(StringBuilder out, String value) {
        if (hasLoneSurrogate(value)) {
            throw new NotCanonicalValueException();
        }
        out.append('"');
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"' -> out.append("\\\"");
                case '\\' -> out.append("\\\\");
                case '\b' -> out.append("\\b");
                case '\f' -> out.append("\\f");
                case '\n' -> out.append("\\n");
                case '\r' -> out.append("\\r");
                case '\t' -> out.append("\\t");
                default -> {
                    if (c < 0x20) {
                        out.append("\\u00").append(HEX[c >>> 4]).append(HEX[c & 15]);
                    } else {
                        out.append(c);
                    }
                }
            }
        }
        out.append('"');
    }

    static boolean hasLoneSurrogate(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isHighSurrogate(c)) {
                if (i + 1 >= value.length() || !Character.isLowSurrogate(value.charAt(i + 1))) {
                    return true;
                }
                i++;
            } else if (Character.isLowSurrogate(c)) {
                return true;
            }
        }
        return false;
    }

    /**
     * One half of the compact form {@code b64url(payload).b64url(signature)}: unpadded and
     * canonical base64url, so one byte string has exactly one text.
     *
     * @return the bytes, or {@code null} when the text is not that
     */
    // Sonar java:S1168: null is this method's "not canonical base64url" answer, which every caller refuses. An empty
    // array is the valid decoding of the empty text, so returning one for bad input would let it through as empty.
    @SuppressWarnings("java:S1168")
    static byte[] base64UrlDecode(String text) {
        if (text == null || text.length() % 4 == 1) {
            return null;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            boolean allowed = (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || (c >= '0' && c <= '9')
                    || c == '-' || c == '_';
            if (!allowed) {
                return null;
            }
        }
        byte[] raw;
        try {
            raw = Base64.getUrlDecoder().decode(text);
        } catch (IllegalArgumentException notBase64) {
            return null;
        }
        // The unused low bits of the last character must be zero.
        return base64Url(raw).equals(text) ? raw : null;
    }

    static String base64Url(byte[] raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw);
    }

    /**
     * Steps 3 and 4 of the contract's check order, for a payload whose signature has already
     * verified: UTF-8 I-JSON, and the bytes are their own canonical form.
     */
    static Parsed parseCanonical(byte[] raw) {
        if (raw == null) {
            return Parsed.refuse(NOT_JSON);
        }
        String text;
        try {
            text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(raw)).toString();
        } catch (CharacterCodingException notUtf8) {
            return Parsed.refuse(NOT_JSON);
        }
        Object value;
        String[] problem = new String[1];
        try (JsonParser parser = FACTORY.createParser(text)) {
            if (parser.nextToken() == null) {
                return Parsed.refuse(NOT_JSON);
            }
            value = read(parser, 1, problem);
            if (parser.nextToken() != null) {
                return Parsed.refuse(NOT_JSON);
            }
        } catch (IOException | RuntimeException notJson) {
            // A syntax error anywhere outranks an I-JSON problem found before it, as in the
            // reference, which parses the whole text first. Jackson's own nesting and number
            // length limits end here too, never as an uncaught error.
            return Parsed.refuse(NOT_JSON);
        }
        if (problem[0] != null) {
            return Parsed.refuse(problem[0]);
        }
        if (!Arrays.equals(canonical(value), raw)) {
            return Parsed.refuse("not_canonical");
        }
        return Parsed.of(value);
    }

    /** The compact form's first half: step 1, then {@link #parseCanonical(byte[])}. */
    static Parsed parseCompactPayload(String payloadBase64Url) {
        byte[] raw = base64UrlDecode(payloadBase64Url);
        return raw == null ? Parsed.refuse("not_base64url") : parseCanonical(raw);
    }

    private static Object read(JsonParser parser, int depth, String[] problem) throws IOException {
        JsonToken token = parser.currentToken();
        switch (token) {
            case START_OBJECT -> {
                if (depth > MAX_DEPTH) {
                    note(problem, NOT_JSON);
                    parser.skipChildren();
                    return null;
                }
                Map<String, Object> object = new LinkedHashMap<>();
                while (parser.nextToken() != JsonToken.END_OBJECT) {
                    if (parser.currentToken() != JsonToken.FIELD_NAME) {
                        throw new IOException("not an object");
                    }
                    String name = parser.currentName();
                    if (hasLoneSurrogate(name)) {
                        note(problem, NOT_JSON);
                    }
                    parser.nextToken();
                    // A key given twice keeps its last value; the bytes then differ from the
                    // canonical form, which is how a duplicate is refused.
                    object.put(name, read(parser, depth + 1, problem));
                }
                return object;
            }
            case START_ARRAY -> {
                if (depth > MAX_DEPTH) {
                    note(problem, NOT_JSON);
                    parser.skipChildren();
                    return null;
                }
                List<Object> array = new ArrayList<>();
                while (parser.nextToken() != JsonToken.END_ARRAY) {
                    array.add(read(parser, depth + 1, problem));
                }
                return array;
            }
            case VALUE_STRING -> {
                String text = parser.getText();
                if (hasLoneSurrogate(text)) {
                    note(problem, NOT_JSON);
                }
                return text;
            }
            case VALUE_NUMBER_INT -> {
                if (parser.getNumberType() != JsonParser.NumberType.INT
                        && parser.getNumberType() != JsonParser.NumberType.LONG) {
                    note(problem, "bad_number");
                    return 0L;
                }
                long number = parser.getLongValue();
                if (number < 0 || number > MAX_SAFE_INTEGER) {
                    note(problem, "bad_number");
                }
                return number;
            }
            case VALUE_NULL -> {
                return null;
            }
            case VALUE_TRUE, VALUE_FALSE -> {
                // A boolean parses; no contract field is one, so the field rules refuse it.
                return token == JsonToken.VALUE_TRUE;
            }
            default -> throw new IOException("not a contract value");
        }
    }

    private static void note(String[] problem, String reason) {
        if (problem[0] == null) {
            problem[0] = reason;
        }
    }

    /**
     * The contract's text rules, for words the app may show.
     *
     * @param text the text
     * @param name true for a name (no line feed, no white space at either end); false for a body
     * @return {@code null} when the text is allowed, else {@code bad_text}, {@code not_nfc},
     *     {@code forbidden_character} or {@code edge_white_space}
     */
    static String checkText(Object text, boolean name) {
        if (!(text instanceof String value)) {
            return "bad_text";
        }
        if (!Normalizer.isNormalized(value, Normalizer.Form.NFC)) {
            return "not_nfc";
        }
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            i += Character.charCount(codePoint);
            if (codePoint == '\n' && !name) {
                continue;
            }
            switch (Character.getType(codePoint)) {
                case Character.CONTROL, Character.FORMAT, Character.LINE_SEPARATOR,
                        Character.PARAGRAPH_SEPARATOR, Character.SURROGATE, Character.PRIVATE_USE -> {
                    return "forbidden_character";
                }
                default -> {
                    // Every other character type is allowed; the checks after the loop still apply.
                }
            }
        }
        if (name && !value.isEmpty()
                && (isWhiteSpace(value.codePointAt(0)) || isWhiteSpace(value.codePointBefore(value.length())))) {
            return "edge_white_space";
        }
        return null;
    }

    /** True when the text holds nothing but white space ("empty" in the contract's words). */
    static boolean isBlank(String value) {
        for (int i = 0; i < value.length(); ) {
            int codePoint = value.codePointAt(i);
            i += Character.charCount(codePoint);
            if (!isWhiteSpace(codePoint)) {
                return false;
            }
        }
        return true;
    }

    /**
     * White space as the reference strips it: the space separators, the line and paragraph
     * separators, and the white-space controls (tab to carriage return, the four information
     * separators, next line).
     */
    static boolean isWhiteSpace(int codePoint) {
        return switch (Character.getType(codePoint)) {
            case Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> true;
            default -> (codePoint >= 0x09 && codePoint <= 0x0D) || (codePoint >= 0x1C && codePoint <= 0x1F)
                    || codePoint == 0x85;
        };
    }

    /** The number of code points, which is what the contract's "characters" limits count. */
    static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }

    /** Each part preceded by its length as eight bytes, big endian (the other contracts' frame). */
    static byte[] frame(byte[]... parts) {
        int size = 0;
        for (byte[] part : parts) {
            size = Math.addExact(size, Math.addExact(8, part.length));
        }
        ByteBuffer out = ByteBuffer.allocate(size);
        for (byte[] part : parts) {
            out.putLong(part.length).put(part);
        }
        return out.array();
    }
}
