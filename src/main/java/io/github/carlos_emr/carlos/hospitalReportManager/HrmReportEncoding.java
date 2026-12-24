/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/**
 * Tells the character encoding of a hospital report's XML from its bytes.
 *
 * <p>Hospital Report Manager files are specified as UTF-8, but some arrive in a single-byte encoding, and the
 * encoding a file declares is not reliable. The bytes decide: text that is valid UTF-8 is UTF-8, whatever the
 * declaration says.</p>
 */
public final class HrmReportEncoding {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");

    private HrmReportEncoding() {
    }

    /**
     * @param xml the bytes of a report file
     * @return UTF-8, windows-1252 or ISO-8859-1; {@code null} for a file that uses more than one byte for plain
     *         letters (UTF-16), whose encoding an XML parser finds itself
     */
    public static Charset of(byte[] xml) {
        if (isUtf8(xml)) {
            return StandardCharsets.UTF_8;
        }
        boolean windowsCharacters = false;
        for (byte value : xml) {
            if (value == 0) {
                return null;
            }
            // 0x80 to 0x9F: dashes, curly quotes and the euro sign in windows-1252, invisible controls in ISO-8859-1.
            windowsCharacters |= (value & 0xE0) == 0x80;
        }
        return windowsCharacters ? WINDOWS_1252 : StandardCharsets.ISO_8859_1;
    }

    private static boolean isUtf8(byte[] bytes) {
        try {
            StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes));
            return true;
        } catch (CharacterCodingException notUtf8) {
            return false;
        }
    }
}
