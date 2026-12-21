/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GNU Affero General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Affero General Public License
 * as published by the Free Software Foundation; version 3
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
package io.github.carlos_emr.carlos.integration.olis.parser;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Locale;

/**
 * Single-pass HL7 v2.5.1 escape encoder and decoder tailored to OntarioMD OLIS {@code R01.32}
 * messages and CARLOS {@link io.github.carlos_emr.carlos.lab.ca.all.parsers.MessageHandler}
 * line-break contracts.
 *
 * <p>Decodes {@code \F\} (&rarr; {@code |}), {@code \S\} (&rarr; {@code ^}), {@code \T\}
 * (&rarr; {@code &}), {@code \R\} (&rarr; {@code ~}), {@code \E\} (&rarr; {@code \}), and
 * {@code \.br\} (&rarr; {@code <br />} per {@code MessageHandler} line-break contract) in a
 * single left-to-right pass so escaped backslashes such as {@code \E\F\} decode safely to
 * {@code \F\} without double-unescaping.</p>
 *
 * @since 2026-12-20
 */
public final class OlisHl7EscapeCodec {

    /** Shared CARLOS MessageHandler line-break marker for HL7 {@code \.br\} escapes. */
    public static final String BREAK_MARKER = "<br />";

    private OlisHl7EscapeCodec() {
        // Utility class
    }

    /**
     * Decodes HL7 v2.5.1 escape sequences into display text, translating {@code \.br\} to
     * {@code <br />} for CARLOS {@code MessageHandler} consumers.
     *
     * @param encoded String raw HL7 field or component text (nullable)
     * @return String decoded text, never {@code null}
     */
    public static String unescape(String encoded) {
        return unescape(encoded, true);
    }

    /**
     * Decodes HL7 v2.5.1 escape sequences into plain text, optionally turning {@code \.br\} into
     * {@code <br />} or {@code "\n"}.
     *
     * @param encoded            String raw HL7 field or component text (nullable)
     * @param htmlBreakMarkers   boolean {@code true} to emit {@code <br />}, {@code false} for {@code "\n"}
     * @return String decoded text, never {@code null}
     */
    public static String unescape(String encoded, boolean htmlBreakMarkers) {
        if (encoded == null || encoded.isEmpty()) {
            return "";
        }
        String lineBreak = htmlBreakMarkers ? BREAK_MARKER : "\n";
        StringBuilder out = new StringBuilder(encoded.length());
        int len = encoded.length();
        int i = 0;
        while (i < len) {
            char ch = encoded.charAt(i);
            if (ch != '\\') {
                out.append(ch);
                i++;
                continue;
            }
            int end = encoded.indexOf('\\', i + 1);
            if (end < 0 || end == i + 1) {
                out.append(ch);
                i++;
                continue;
            }
            String token = encoded.substring(i + 1, end);
            String upper = token.toUpperCase(Locale.ROOT);
            switch (upper) {
                case "F" -> out.append('|');
                case "S" -> out.append('^');
                case "T" -> out.append('&');
                case "R" -> out.append('~');
                case "E" -> out.append('\\');
                case ".BR" -> out.append(lineBreak);
                case ".SP" -> out.append(lineBreak);
                default -> {
                    if (upper.startsWith("X") && token.length() >= 3 && (token.length() - 1) % 2 == 0) {
                        String decodedHex = tryDecodeHex(token.substring(1));
                        if (decodedHex != null) {
                            out.append(decodedHex);
                        } else {
                            out.append('\\').append(token).append('\\');
                        }
                    } else if (upper.startsWith(".SP") && upper.length() > 3) {
                        out.append(lineBreak);
                    } else {
                        out.append('\\').append(token).append('\\');
                    }
                }
            }
            i = end + 1;
        }
        return out.toString();
    }

    /**
     * Escapes HL7 v2.5.1 delimiter characters and converts CR/LF line breaks into {@code \.br\}
     * for safe ER7 text or comment fields ({@code OBX-5}, {@code NTE-3}).
     *
     * @param plainText String unescaped text (nullable)
     * @return String HL7-escaped text safe for ER7 fields, never {@code null}
     */
    public static String escapeText(String plainText) {
        return escapeInternal(plainText, true);
    }

    /**
     * Escapes HL7 v2.5.1 delimiter characters and strips CR/LF/control characters for structured
     * single-line HL7 components (names, identifiers, codes, units).
     *
     * @param value String unescaped component text (nullable)
     * @return String HL7-escaped single-line component text, never {@code null}
     */
    public static String escapeComponent(String value) {
        return escapeInternal(value, false);
    }

    private static String escapeInternal(String input, boolean preserveLineBreaks) {
        if (input == null || input.isEmpty()) {
            return "";
        }
        String normalized = input.replace("\r\n", "\n").replace('\r', '\n');
        if (preserveLineBreaks) {
            normalized = normalized.replace("<br />", "\n").replace("<br/>", "\n").replace("<br>", "\n");
        }
        StringBuilder out = new StringBuilder(normalized.length() + 8);
        for (int i = 0; i < normalized.length(); i++) {
            char ch = normalized.charAt(i);
            switch (ch) {
                case '\\' -> out.append("\\E\\");
                case '|' -> out.append("\\F\\");
                case '^' -> out.append("\\S\\");
                case '&' -> out.append("\\T\\");
                case '~' -> out.append("\\R\\");
                case '\n' -> {
                    if (preserveLineBreaks) {
                        out.append("\\.br\\");
                    } else {
                        out.append(' ');
                    }
                }
                default -> {
                    if (ch >= 0x20 || ch == '\t') {
                        out.append(ch == '\t' ? ' ' : ch);
                    }
                }
            }
        }
        return out.toString();
    }

    private static String tryDecodeHex(String hex) {
        try {
            byte[] bytes = HexFormat.of().parseHex(hex);
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
        } catch (IllegalArgumentException | CharacterCodingException ignored) {
            return null;
        }
    }
}
