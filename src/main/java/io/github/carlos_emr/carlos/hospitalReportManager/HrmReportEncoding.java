/* Copyright (c) 2026 CARLOS Contributors. SPDX-License-Identifier: AGPL-3.0-or-later */
package io.github.carlos_emr.carlos.hospitalReportManager;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tells the character encoding of a hospital report's XML from its bytes.
 *
 * <p>Hospital Report Manager files are specified as UTF-8, but some arrive in another encoding, and the encoding
 * a file declares is not reliable. Text that is valid UTF-8 is UTF-8, whatever the declaration says. Other files
 * are read as they declare, except that every Western label counts as windows-1252: it is ISO-8859-1 plus the
 * dashes, curly quotes and euro sign that senders put into files with that label.</p>
 */
public final class HrmReportEncoding {

    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    private static final int LONGEST_DECLARATION = 1024;
    /** Anchored: a report may quote a declaration in its text. */
    private static final Pattern DECLARATION = Pattern.compile(
            "\\A\\uFEFF?\\s*<\\?xml\\s[^>]*?\\bencoding\\s*=\\s*([\"'])(?<encoding>[^\"'>]*)\\1",
            Pattern.CASE_INSENSITIVE);

    private HrmReportEncoding() {
    }

    /**
     * @param xml the bytes of a report file
     * @return the encoding to read it with, or empty when it is not UTF-8 and names an encoding nobody knows
     */
    public static Optional<Charset> detect(byte[] xml) {
        Charset utf16 = utf16(xml);
        if (utf16 != null) {
            return Optional.of(utf16);
        }
        if (isUtf8(xml)) {
            return Optional.of(StandardCharsets.UTF_8);
        }
        String start = new String(xml, 0, Math.min(xml.length, LONGEST_DECLARATION), StandardCharsets.ISO_8859_1);
        Matcher declaration = DECLARATION.matcher(start);
        if (!declaration.find()) {
            return Optional.of(WINDOWS_1252);
        }
        Charset declared = charset(declaration.group("encoding"));
        if (declared == null) {
            return Optional.empty();
        }
        boolean readsItsOwnDeclaration =
                new String(Arrays.copyOf(xml, declaration.end()), declared).equals(declaration.group());
        return Optional.of(!readsItsOwnDeclaration
                || declared.equals(StandardCharsets.UTF_8)
                || declared.equals(StandardCharsets.US_ASCII)
                || declared.equals(StandardCharsets.ISO_8859_1) ? WINDOWS_1252 : declared);
    }

    /**
     * @param xml the bytes of a report file that has been stored already
     * @return the encoding to read it with; windows-1252 when it cannot be told
     */
    static Charset of(byte[] xml) {
        return detect(xml).orElse(WINDOWS_1252);
    }

    /**
     * Converts a report to UTF-8 and declares it as such, so that every program reads the stored file alike.
     *
     * <p>A UTF-8 file whose declaration names another encoding, but reads the same in it, is returned unchanged:
     * a report sent twice is recognised by its whole text, also against files stored long ago.</p>
     *
     * @param xml      the bytes of a report file
     * @param encoding the encoding of these bytes
     * @return the same report in UTF-8
     */
    public static byte[] toUtf8(byte[] xml, Charset encoding) {
        String text = new String(xml, encoding);
        Matcher declaration = DECLARATION.matcher(text);
        boolean declares = declaration.find();
        if (encoding.equals(StandardCharsets.UTF_8)
                && (!declares || readsTheSame(xml, text, charset(declaration.group("encoding"))))) {
            return xml;
        }
        String converted = !declares ? text : text.substring(0, declaration.start("encoding"))
                + StandardCharsets.UTF_8.name() + text.substring(declaration.end("encoding"));
        return converted.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean readsTheSame(byte[] xml, String text, Charset declared) {
        return declared != null
                && (declared.equals(StandardCharsets.UTF_8) || new String(xml, declared).equals(text));
    }

    /** UTF-16 starts with a byte order mark, or shows in the two bytes of the first {@code <}. */
    private static Charset utf16(byte[] xml) {
        if (xml.length < 2) {
            return null;
        }
        return switch ((xml[0] & 0xFF) << 8 | xml[1] & 0xFF) {
            case 0xFEFF, 0xFFFE -> StandardCharsets.UTF_16;
            case 0x003C -> StandardCharsets.UTF_16BE;
            case 0x3C00 -> StandardCharsets.UTF_16LE;
            default -> null;
        };
    }

    private static Charset charset(String name) {
        try {
            return Charset.forName(name.trim());
        } catch (IllegalArgumentException unknown) {
            return null;
        }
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
