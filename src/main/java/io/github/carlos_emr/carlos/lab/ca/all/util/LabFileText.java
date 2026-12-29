/*
 * Copyright (c) 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.lab.ca.all.util;

import io.github.carlos_emr.carlos.utility.LogSafe;
import java.io.File;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the text of a laboratory file in the character set it was written in.
 *
 * <p>UTF-8 comes first, whatever the message declares: CARLOS writes a report that arrives over a web
 * service or a form as UTF-8 and leaves its MSH-18 as it was. Accented text in another set is
 * practically never valid UTF-8 by accident. A message that is not valid UTF-8 is read in the set its
 * MSH-18 declares, or as Windows-1252 when that field says nothing about it. UTF-8 text in which a few
 * characters are damaged, for example cut in half at the end of a field, stays UTF-8 and loses only those.</p>
 *
 * @since 2026-12-24
 */
public final class LabFileText {
    private static final Charset WINDOWS_1252 = Charset.forName("windows-1252");
    /** The vertical tab is the start character of a message that was saved as it was transmitted. */
    private static final Pattern MESSAGE_START = Pattern.compile("(?<=[\\r\\n\\x0B])(?=MSH)");

    // Names of HL7 table 0211, and the spellings of the same sets that are common outside it.
    /** Nothing, or plain ASCII, which the bytes have already ruled out. */
    private static final Pattern UNDECLARED = Pattern.compile("|\"\"|(?:US-)?ASCII|ISO IR6", Pattern.CASE_INSENSITIVE);
    private static final Pattern UTF_8_NAMES = Pattern.compile("UNICODE|(?:UNICODE )?UTF-?8", Pattern.CASE_INSENSITIVE);
    private static final Pattern ISO_8859 = Pattern.compile("(?:ISO[ _-]?)?8859[/_-](\\d{1,2})", Pattern.CASE_INSENSITIVE);
    private static final Pattern WINDOWS = Pattern.compile("(?:WINDOWS-?|CP)(125\\d)", Pattern.CASE_INSENSITIVE);

    private LabFileText() {
    }

    /**
     * @param file the validated file
     * @return its whole text
     * @throws IOException if the file cannot be read, or declares a character set that CARLOS cannot read
     */
    public static String read(File file) throws IOException {
        return decode(Files.readAllBytes(file.toPath()));
    }

    /**
     * @param content the bytes as the laboratory sent them
     * @return their text
     * @throws UnsupportedEncodingException if a message needs a character set that CARLOS cannot read;
     *         storing it would damage names and units for good
     */
    public static String decode(byte[] content) throws UnsupportedEncodingException {
        String text = utf8(content);
        if (text != null) return text;
        // Latin-1 maps every byte to one character and back, so the file can be split before its set is known.
        StringBuilder messages = new StringBuilder(content.length);
        for (String message : MESSAGE_START.split(new String(content, StandardCharsets.ISO_8859_1))) {
            byte[] bytes = message.getBytes(StandardCharsets.ISO_8859_1);
            String asUtf8 = utf8(bytes);
            messages.append(asUtf8 != null ? asUtf8 : new String(bytes, characterSet(message, bytes)));
        }
        return messages.toString();
    }

    /** The set of a message that is not valid UTF-8 throughout. */
    private static Charset characterSet(String message, byte[] bytes) throws UnsupportedEncodingException {
        Charset declared = declaredCharacterSet(message);
        boolean declaresUtf8 = declared.equals(StandardCharsets.UTF_8);
        // Text in another set that was named can look like UTF-8, for example Cyrillic capitals.
        if (!declaresUtf8 && !declared.equals(WINDOWS_1252)) return declared;
        return isDamagedUtf8(new String(bytes, StandardCharsets.UTF_8), declaresUtf8)
                ? StandardCharsets.UTF_8 : WINDOWS_1252;
    }

    /**
     * Tells damaged UTF-8 from Windows-1252 by what a UTF-8 decoder makes of the bytes: at least half of what
     * is not ASCII must be readable characters.
     */
    private static boolean isDamagedUtf8(String decoded, boolean declaresUtf8) {
        long notAscii = decoded.chars().filter(c -> c > 0x7F).count();
        long readable = decoded.chars().filter(c -> c > 0x7F && isReadable(c, declaresUtf8)).count();
        return 2 * readable >= notAscii;
    }

    private static boolean isReadable(int c, boolean declaresUtf8) {
        // 0x240 to 0x27F, mostly phonetic letters, is what a capital E acute makes together with a sign after it,
        // such as the no-break space before a colon in French.
        if (c == 0xFFFD || c >= 0x240 && c <= 0x27F) return false;
        // Without a declaration only the letters and signs of western text speak for UTF-8.
        return declaresUtf8 || c <= 0x17F || c >= 0x370 && c <= 0x3FF || c >= 0x2000 && c <= 0x2FFF;
    }

    private static String utf8(byte[] content) {
        try {
            // A new decoder reports what is not UTF-8 instead of replacing it.
            return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content)).toString();
        } catch (CharacterCodingException notUtf8) {
            return null;
        }
    }

    private static Charset declaredCharacterSet(String message) throws UnsupportedEncodingException {
        String header = message.lines().filter(line -> line.startsWith("MSH") && line.length() > 3).findFirst().orElse("MSH|");
        String[] fields = header.split(Pattern.quote(header.substring(3, 4)), 19);
        // fields[0] is "MSH" and fields[1] is MSH-2, so MSH-18 is fields[17]. Its first repetition is the main set.
        String name = fields.length > 17 ? fields[17].split("~", 2)[0].strip() : "";
        if (UNDECLARED.matcher(name).matches()) return WINDOWS_1252;
        if (UTF_8_NAMES.matcher(name).matches()) return StandardCharsets.UTF_8;
        Matcher iso = ISO_8859.matcher(name);
        Matcher windows = WINDOWS.matcher(name);
        String javaName = null;
        if (iso.matches()) {
            // Laboratory systems on Windows call their set 8859/1. Its codes 128 to 159 are quotes and dashes there,
            // but control codes in 8859/1 proper.
            javaName = "1".equals(iso.group(1)) ? "windows-1252" : "ISO-8859-" + iso.group(1);
        } else if (windows.matches()) {
            javaName = "windows-" + windows.group(1);
        }
        if (javaName == null || !Charset.isSupported(javaName)) {
            throw new UnsupportedEncodingException(
                    "The laboratory file declares a character set that CARLOS cannot read: " + LogSafe.sanitize(name));
        }
        return Charset.forName(javaName);
    }
}
