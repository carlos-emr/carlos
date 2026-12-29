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
package io.github.carlos_emr.carlos.form.engine.report;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.function.Function;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Replaces the random parts that OpenPDF writes, so that printing a revision again gives the same bytes: the six letters in
 * front of an embedded subset font, and the file id. Every replacement has the same length, which keeps all offsets valid,
 * and binary stream contents are left untouched.
 */
final class StablePdf {
    private static final Pattern SUBSET = Pattern.compile("(?<=/(?:BaseFont|FontName) ?/)[A-Z]{6}(?=\\+)");
    private static final Pattern FILE_ID = Pattern.compile("(?<=/ID ?\\[<)[0-9a-fA-F]{32}(?=><)|(?<=/ID ?\\[<[0-9a-fA-F]{32}><)[0-9a-fA-F]{32}(?=>])");
    private static final Pattern STREAM_START = Pattern.compile("(?<=\\s|>>)stream(?:\\r\\n|\\n)");
    private static final Pattern DIRECT_LENGTH = Pattern.compile("/Length\\s+(\\d+)(?!\\s+\\d+\\s+R)\\b");
    private static final Pattern ENDSTREAM = Pattern.compile("(?:\\r\\n|\\r|\\n)?endstream\\b");

    private StablePdf() { }

    static byte[] of(byte[] pdf) {
        String raw = new String(pdf, StandardCharsets.ISO_8859_1);
        var names = new HashMap<String, String>();
        String text = replaceOutsideStreams(raw, SUBSET, match -> names.computeIfAbsent(match.group(), prefix -> letters(names.size())));
        int trailer = text.lastIndexOf("trailer");
        if (trailer < 0) {
            String zeroed = replaceOutsideStreams(text, FILE_ID, _ -> "0".repeat(32));
            String id = digest(zeroed.getBytes(StandardCharsets.ISO_8859_1));
            return replaceOutsideStreams(zeroed, FILE_ID, _ -> id).getBytes(StandardCharsets.ISO_8859_1);
        }
        String head = text.substring(0, trailer);
        String tail = text.substring(trailer);
        String zeroedTail = FILE_ID.matcher(tail).replaceAll("0".repeat(32));
        String id = digest((head + zeroedTail).getBytes(StandardCharsets.ISO_8859_1));
        String stableTail = FILE_ID.matcher(zeroedTail).replaceAll(id);
        return (head + stableTail).getBytes(StandardCharsets.ISO_8859_1);
    }

    /** Applies {@code pattern} only to PDF dictionary/object syntax outside {@code stream ... endstream} byte ranges. */
    private static String replaceOutsideStreams(String raw, Pattern pattern, Function<MatchResult, String> replacer) {
        var result = new StringBuilder(raw.length());
        Matcher streams = STREAM_START.matcher(raw);
        Matcher ends = ENDSTREAM.matcher(raw);
        int pos = 0;
        while (streams.find(pos)) {
            int streamStart = streams.start();
            result.append(pattern.matcher(raw.substring(pos, streamStart)).replaceAll(replacer));
            int bodyStart = streams.end();
            int streamEnd = findStreamEnd(raw, pos, streamStart, bodyStart, ends);
            if (streamEnd < 0) {
                result.append(raw, streamStart, raw.length());
                return result.toString();
            }
            result.append(raw, streamStart, streamEnd);
            pos = streamEnd;
        }
        result.append(pattern.matcher(raw.substring(pos)).replaceAll(replacer));
        return result.toString();
    }

    private static int findStreamEnd(String raw, int searchFloor, int streamStart, int bodyStart, Matcher ends) {
        int dictStart = Math.max(searchFloor, streamStart - 512);
        Matcher lengths = DIRECT_LENGTH.matcher(raw.substring(dictStart, streamStart));
        int length = -1;
        while (lengths.find()) {
            try {
                length = Integer.parseInt(lengths.group(1));
            } catch (NumberFormatException ignored) {
                length = -1;
            }
        }
        if (length >= 0 && bodyStart + (long) length <= raw.length()) {
            int afterBody = bodyStart + length;
            if (ends.find(afterBody) && ends.start() - afterBody <= 2) return ends.end();
        }
        return ends.find(bodyStart) ? ends.end() : -1;
    }

    private static String letters(int number) {
        var letters = new char[6];
        for (int i = letters.length - 1; i >= 0; i--, number /= 26) letters[i] = (char) ('A' + number % 26);
        return new String(letters);
    }

    private static String digest(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content), 0, 16);
        } catch (NoSuchAlgorithmException error) {
            throw new IllegalStateException(error);
        }
    }
}
