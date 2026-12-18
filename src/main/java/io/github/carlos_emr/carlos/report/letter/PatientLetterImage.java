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
package io.github.carlos_emr.carlos.report.letter;

import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validator and canonicalizer for embedded raster {@code data:} image URIs in patient letter
 * templates.
 *
 * <p>Accepts only base64-encoded PNG, JPEG, and GIF payloads of at most {@link #MAX_IMAGE_BYTES}
 * whose decoded leading bytes match the declared image format signature, and re-encodes the URI
 * from the decoded bytes.</p>
 *
 * @since 2026-12-04
 */
public final class PatientLetterImage {

    /** Maximum decoded embedded image size in bytes (256 KiB). */
    public static final int MAX_IMAGE_BYTES = 262_144;

    private static final int MAX_BASE64_CHARS = ((MAX_IMAGE_BYTES + 2) / 3) * 4;
    private static final Pattern PREFIX = Pattern.compile("data:image/(png|jpeg|gif);base64,");

    private PatientLetterImage() {
    }

    /**
     * Validates an embedded {@code data:} URI and returns its re-encoded canonical representation.
     *
     * @param src String candidate image {@code src} value
     * @return String canonical {@code data:image/(png|jpeg|gif);base64,...} URI
     * @throws IllegalArgumentException if {@code src} is missing, malformed, oversized, unpadded, or mismatched
     */
    public static String canonicalDataUri(String src) {
        if (src == null) {
            throw new IllegalArgumentException("img:src");
        }
        Matcher prefix = PREFIX.matcher(src);
        if (!prefix.lookingAt()) {
            throw new IllegalArgumentException("img:src");
        }
        String format = prefix.group(1);
        String payload = src.substring(prefix.end());
        if (payload.isEmpty() || payload.length() > MAX_BASE64_CHARS || payload.length() % 4 != 0) {
            throw new IllegalArgumentException("img:src");
        }

        byte[] decoded;
        try {
            decoded = Base64.getDecoder().decode(payload);
        } catch (IllegalArgumentException _) {
            throw new IllegalArgumentException("img:src");
        }

        if (decoded.length == 0 || decoded.length > MAX_IMAGE_BYTES || !hasSignature(format, decoded)) {
            throw new IllegalArgumentException("img:src");
        }
        return "data:image/" + format + ";base64," + Base64.getEncoder().encodeToString(decoded);
    }

    private static boolean hasSignature(String format, byte[] image) {
        return switch (format) {
            case "png" -> startsWith(image, 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A);
            case "jpeg" -> startsWith(image, 0xFF, 0xD8, 0xFF);
            case "gif" -> startsWith(image, 'G', 'I', 'F', '8', '7', 'a')
                    || startsWith(image, 'G', 'I', 'F', '8', '9', 'a');
            default -> false;
        };
    }

    private static boolean startsWith(byte[] data, int... expected) {
        if (data.length < expected.length) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            if ((data[i] & 0xFF) != expected[i]) {
                return false;
            }
        }
        return true;
    }
}
