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
package io.github.carlos_emr.carlos.clinical.summary;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Reads the saved-summary keyring file. The format is the outbound email archive keyring's (#3448), so operators
 * learn one format, but the file, its path and its keys are the summaries' own:
 * <pre>
 * # comments and blank lines are ignored
 * format=1
 * current=2
 * key.1=&lt;Base64 of 32 random bytes&gt;
 * key.2=&lt;Base64 of 32 random bytes&gt;
 * </pre>
 *
 * <p>Parsing is strict and fails closed: a duplicate line, an unknown name, an unknown format, a key that is not
 * exactly 32 bytes, or a {@code current} that names no key is an error. Messages give the line number and field name
 * only, never a value. {@code java.util.Properties} is not used: it silently keeps the last of two {@code key.1}
 * lines, which would turn a botched hand edit into rows that no longer open.</p>
 *
 * @since 2026-12-03
 */
public final class SavedSummaryKeyringParser {
    /** The only format this build reads. */
    public static final String FORMAT_1 = "1";
    /** A keyring file is a few hundred bytes; anything this large is not one. */
    public static final int MAX_FILE_BYTES = 64 * 1024;
    private static final String KEY_PREFIX = "key.";
    private static final Pattern KEY_ID = Pattern.compile("[1-9][0-9]{0,9}");

    private SavedSummaryKeyringParser() {
    }

    /**
     * @param content the whole file
     * @return the keyring
     * @throws IllegalArgumentException naming the line and field (never a value) when the file is not a valid keyring
     */
    public static SavedSummaryKeyring parse(byte[] content) {
        if (content == null || content.length == 0) throw new IllegalArgumentException("the file is empty");
        if (content.length > MAX_FILE_BYTES) {
            throw new IllegalArgumentException("the file is larger than " + MAX_FILE_BYTES + " bytes");
        }
        for (byte b : content) {
            if (b < 0) throw new IllegalArgumentException("the file contains non-ASCII bytes");
        }
        String format = null;
        Integer current = null;
        TreeMap<Integer, byte[]> keys = new TreeMap<>();
        try {
            String[] lines = new String(content, StandardCharsets.US_ASCII).split("\n", -1);
            for (int index = 0; index < lines.length; index++) {
                int lineNumber = index + 1;
                String line = lines[index].strip();
                if (line.isEmpty() || line.startsWith("#")) continue;
                int equals = line.indexOf('=');
                if (equals <= 0) throw new IllegalArgumentException("line " + lineNumber + " is not name=value");
                String name = line.substring(0, equals).strip();
                String value = line.substring(equals + 1).strip();
                if ("format".equals(name)) {
                    requireFirst(format == null, lineNumber, name);
                    format = value;
                } else if ("current".equals(name)) {
                    requireFirst(current == null, lineNumber, name);
                    current = keyId(value, lineNumber, name);
                } else if (name.startsWith(KEY_PREFIX)) {
                    int id = keyId(name.substring(KEY_PREFIX.length()), lineNumber, "key id");
                    requireFirst(!keys.containsKey(id), lineNumber, KEY_PREFIX + id);
                    keys.put(id, decode(value, lineNumber, KEY_PREFIX + id));
                } else {
                    throw new IllegalArgumentException("line " + lineNumber + " has an unknown name");
                }
            }
            if (!FORMAT_1.equals(format)) {
                throw new IllegalArgumentException(format == null ? "format is missing"
                        : "format is not " + FORMAT_1 + ", the only version this CARLOS build reads");
            }
            if (current == null) throw new IllegalArgumentException("current is missing");
            if (keys.isEmpty()) throw new IllegalArgumentException("the file holds no key.N lines");
            if (!keys.containsKey(current)) {
                throw new IllegalArgumentException("current names key " + current + ", which is not in the file");
            }
            return new SavedSummaryKeyring(current, keys);
        } finally {
            // The keyring holds its own copies; leave no decoded key bytes behind, on success or failure.
            keys.values().forEach(material -> Arrays.fill(material, (byte) 0));
        }
    }

    private static void requireFirst(boolean first, int lineNumber, String name) {
        if (!first) throw new IllegalArgumentException("line " + lineNumber + " repeats " + name);
    }

    private static int keyId(String value, int lineNumber, String name) {
        if (!KEY_ID.matcher(value).matches()) {
            throw new IllegalArgumentException("line " + lineNumber + ": " + name + " is not a positive whole number");
        }
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException tooLarge) {
            throw new IllegalArgumentException("line " + lineNumber + ": " + name + " is too large", tooLarge);
        }
    }

    private static byte[] decode(String value, int lineNumber, String name) {
        byte[] material;
        try {
            material = Base64.getDecoder().decode(value);
        } catch (IllegalArgumentException notBase64) {
            // The decoder's message can quote the bad character; say only where it is.
            throw new IllegalArgumentException("line " + lineNumber + ": " + name + " is not Base64");
        }
        if (material.length != SavedSummaryKeyring.KEY_BYTES) {
            Arrays.fill(material, (byte) 0);
            throw new IllegalArgumentException("line " + lineNumber + ": " + name + " is not "
                    + SavedSummaryKeyring.KEY_BYTES + " bytes");
        }
        return material;
    }
}
