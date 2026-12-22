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
package io.github.carlos_emr.carlos.form.engine.report;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.regex.Pattern;

/**
 * Replaces the random parts that OpenPDF writes, so that printing a revision again gives the same bytes: the six letters in
 * front of an embedded subset font, and the file id. Every replacement has the same length, which keeps all offsets valid.
 */
final class StablePdf {
    private static final Pattern SUBSET = Pattern.compile("(?<=/(?:BaseFont|FontName) ?/)[A-Z]{6}(?=\\+)");
    private static final Pattern FILE_ID = Pattern.compile("(?<=/ID ?\\[<)[0-9a-f]{32}(?=><)|(?<=/ID ?\\[<[0-9a-f]{32}><)[0-9a-f]{32}(?=>])");

    private StablePdf() { }

    static byte[] of(byte[] pdf) {
        var names = new HashMap<String, String>();
        String text = SUBSET.matcher(new String(pdf, StandardCharsets.ISO_8859_1))
                .replaceAll(match -> names.computeIfAbsent(match.group(), prefix -> letters(names.size())));
        String zeroed = FILE_ID.matcher(text).replaceAll("0".repeat(32));
        String id = digest(zeroed.getBytes(StandardCharsets.ISO_8859_1));
        return FILE_ID.matcher(zeroed).replaceAll(id).getBytes(StandardCharsets.ISO_8859_1);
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
