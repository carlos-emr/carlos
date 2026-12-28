/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import io.github.carlos_emr.carlos.utility.AsciiStrings;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import javax.xml.stream.XMLStreamException;

/**
 * XML byte-order detection before the decoded-character counter.
 *
 * @since 2026-12-28
 */
final class XmlDecoder {
    private XmlDecoder() { }

    static Reader open(InputStream source, String charset) throws IOException {
        var input = new BufferedInputStream(source);
        input.mark(4);
        byte[] prefix = input.readNBytes(4);
        input.reset();
        Charset encoding = charset == null ? null : httpCharset(charset);
        if (prefix.length >= 4) {
            int signature = java.nio.ByteBuffer.wrap(prefix).getInt();
            if (encoding == null) {
                if (signature == 0x4c6fa794) return new DeclarationReader(input, Charset.forName("CP037"), null);
                encoding = detect(signature);
            }
            encoding = resolveByteOrder(encoding, signature);
            input.skipNBytes(bomLength(encoding, signature));
            if (charset == null && hasDeclaration(input, encoding)) {
                return encoding.equals(StandardCharsets.UTF_8)
                        ? new DeclarationReader(input, StandardCharsets.US_ASCII, null)
                        : new DeclarationReader(input, encoding, signature);
            }
        }
        // The decoder reports malformed sequences instead of silently substituting U+FFFD.
        return new InputStreamReader(input, (encoding == null ? StandardCharsets.UTF_8 : encoding).newDecoder());
    }

    // An xml-stylesheet processing instruction is not a declaration (XML 1.0 Appendix F).
    private static boolean hasDeclaration(BufferedInputStream input, Charset encoding) throws IOException {
        int length = "<?xml ".getBytes(encoding).length;
        input.mark(length);
        String prefix = new String(input.readNBytes(length), encoding);
        input.reset();
        return prefix.length() == 6 && prefix.startsWith("<?xml") && " \t\r\n".indexOf(prefix.charAt(5)) >= 0;
    }

    private static Charset resolveByteOrder(Charset encoding, int signature) {
        if (encoding.equals(StandardCharsets.UTF_32)) {
            return signature >>> 24 == 0 ? StandardCharsets.UTF_32BE : StandardCharsets.UTF_32LE;
        }
        if (encoding.equals(StandardCharsets.UTF_16)) {
            return signature >>> 24 == 0 || signature >>> 16 == 0xfeff
                    ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE;
        }
        return encoding;
    }

    private static int bomLength(Charset encoding, int signature) {
        if (encoding.equals(StandardCharsets.UTF_32BE) && signature == 0x0000feff
                || encoding.equals(StandardCharsets.UTF_32LE) && signature == 0xfffe0000) {
            return 4;
        }
        if (encoding.equals(StandardCharsets.UTF_16BE) && signature >>> 16 == 0xfeff
                || encoding.equals(StandardCharsets.UTF_16LE) && signature >>> 16 == 0xfffe) {
            return 2;
        }
        if (encoding.equals(StandardCharsets.UTF_8) && signature >>> 8 == 0xefbbbf) return 3;
        return 0;
    }

    // Legacy HTTP input aliases. The SOAP servlet validates its Content-Type separately.
    private static Charset httpCharset(String name) {
        if (AsciiStrings.equalsIgnoreCase(name, "utf_8")) return StandardCharsets.UTF_8;
        if (AsciiStrings.equalsIgnoreCase(name, "ISO-8859_1")) return StandardCharsets.ISO_8859_1;
        return Charset.forName(name);
    }

    private static Charset detect(int signature) {
        if (signature == 0x0000feff || signature == 0xfffe0000
                || signature >>> 8 == 0 || (signature & 0xffffff) == 0) {
            return StandardCharsets.UTF_32;
        }
        // Without a BOM the XML signature for UTF-16 is "<?" in the corresponding byte order.
        if (signature >>> 16 == 0xfeff || signature >>> 16 == 0xfffe
                || signature == 0x003c003f || signature == 0x3c003f00) {
            return StandardCharsets.UTF_16;
        }
        return StandardCharsets.UTF_8;
    }

    /**
     * Java 25 consumes the XML declaration before returning START_DOCUMENT.
     * For single-byte prefixes, give it only the declaration in the bootstrap
     * encoding. For UTF-16 and UTF-32, retain the detected byte order and check
     * the declaration before exposing the reader. Both paths use the same document
     * counter without saving or replaying a potentially very long declaration.
     */
    static final class DeclarationReader extends Reader {
        // Java 25 switches scanners for XML 1.1 and can lose the encoding at START_DOCUMENT.
        // Retain only the declaration's non-whitespace tokens. Even with version and
        // standalone, a registered charset name (40 characters, RFC 2978) fits easily.
        private static final int TOKEN_BUFFER = 256;
        private static final Pattern ENCODING = Pattern.compile("encoding=['\"]([^'\"]++)['\"]");
        private StringBuilder tokens = new StringBuilder();
        private final InputStream input;
        private final Charset bootstrap;
        private final Integer signature;
        private Reader decoder;

        DeclarationReader(InputStream input, Charset bootstrap, Integer signature) {
            this.input = input;
            this.bootstrap = bootstrap;
            this.signature = signature;
            if (signature != null) {
                decoder = new InputStreamReader(input, bootstrap.newDecoder());
                return;
            }
            int terminator = ">".getBytes(bootstrap)[0] & 0xff;
            decoder = new InputStreamReader(new InputStream() {
                private boolean finished;

                // InputStream's default bulk read swallows I/O failures after the first byte.
                @Override public int read(byte[] bytes, int offset, int length) throws IOException {
                    java.util.Objects.checkFromIndexSize(offset, length, bytes.length);
                    int count = 0;
                    while (count < length) {
                        int value = read();
                        if (value == -1) return count == 0 ? -1 : count;
                        bytes[offset + count++] = (byte) value;
                    }
                    return count;
                }

                @Override public int read() throws IOException {
                    if (finished) return -1;
                    int value = input.read();
                    finished = value == terminator;
                    return value;
                }
            }, bootstrap.newDecoder());
        }

        void selectEncoding(String declared) throws XMLStreamException {
            try {
                Charset encoding = declared == null ? declarationCharset() : xmlCharset(declared);
                tokens = null;
                if (signature != null) {
                    if (!bootstrap.equals(resolveByteOrder(encoding, signature))) {
                        throw new XMLStreamException("Inconsistent XML encoding");
                    }
                    return;
                }
                if (!"<?xml".equals(new String("<?xml".getBytes(bootstrap), encoding))) {
                    throw new XMLStreamException("Inconsistent XML encoding");
                }
                decoder = new InputStreamReader(input, encoding.newDecoder());
            } catch (IllegalArgumentException failure) {
                throw new XMLStreamException("Unsupported XML encoding", failure);
            }
        }

        private static Charset xmlCharset(String name) {
            if (AsciiStrings.equalsIgnoreCase(name, "UCS-2")) return StandardCharsets.UTF_16;
            if (AsciiStrings.equalsIgnoreCase(name, "UCS-4")) return StandardCharsets.UTF_32;
            return Charset.forName(name);
        }

        // Only consult the captured tokens once StAX has validated the declaration.
        private Charset declarationCharset() throws XMLStreamException {
            var match = ENCODING.matcher(tokens);
            if (match.find()) return xmlCharset(match.group(1));
            if (tokens.length() == TOKEN_BUFFER) throw new XMLStreamException("Unsupported XML encoding");
            return signature == null ? StandardCharsets.UTF_8 : bootstrap;
        }

        @Override public int read(char[] chars, int offset, int length) throws IOException {
            int count = decoder.read(chars, offset, length);
            if (tokens != null) {
                for (int i = offset; i < offset + count && tokens.length() < TOKEN_BUFFER; i++) {
                    if (chars[i] > ' ') tokens.append(chars[i]);
                    if (chars[i] == '>') break;
                }
            }
            return count;
        }

        @Override public void close() throws IOException {
            input.close();
        }
    }
}
