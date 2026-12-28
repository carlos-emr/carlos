/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import org.apache.commons.io.input.BoundedInputStream;
import javax.xml.stream.XMLStreamException;

/** XML byte-order detection before the decoded-character counter. */
final class XmlDecoder {
    private XmlDecoder() { }

    static Reader open(InputStream source, String charset) throws IOException {
        var input = new BufferedInputStream(source);
        input.mark(4);
        byte[] prefix = input.readNBytes(4);
        input.reset();
        Charset encoding = charset == null ? null : httpCharset(charset);
        int skip = 0;
        if (prefix.length == 4) {
            int signature = java.nio.ByteBuffer.wrap(prefix).getInt();
            if (encoding == null) {
                encoding = detect(input, signature);
            }
            if (encoding.equals(StandardCharsets.UTF_32)) {
                encoding = prefix[0] == 0 ? StandardCharsets.UTF_32BE : StandardCharsets.UTF_32LE;
            } else if (encoding.equals(StandardCharsets.UTF_16)) {
                encoding = prefix[0] == 0 || signature >>> 16 == 0xfeff
                        ? StandardCharsets.UTF_16BE : StandardCharsets.UTF_16LE;
            }
            if (encoding.equals(StandardCharsets.UTF_32BE) && signature == 0x0000feff
                    || encoding.equals(StandardCharsets.UTF_32LE) && signature == 0xfffe0000) {
                skip = 4;
            } else if (encoding.equals(StandardCharsets.UTF_16BE) && signature >>> 16 == 0xfeff
                    || encoding.equals(StandardCharsets.UTF_16LE) && signature >>> 16 == 0xfffe) {
                skip = 2;
            } else if (encoding.equals(StandardCharsets.UTF_8) && signature >>> 8 == 0xefbbbf) {
                skip = 3;
            }
        }
        input.skipNBytes(skip);
        // The decoder reports malformed sequences instead of silently substituting U+FFFD.
        return new InputStreamReader(input, (encoding == null ? StandardCharsets.UTF_8 : encoding).newDecoder());
    }

    // Legacy SOAP clients can supply these aliases on input. The service checks
    // the original spelling separately before attempting to encode a response.
    private static Charset httpCharset(String name) {
        if ("utf_8".equalsIgnoreCase(name)) return StandardCharsets.UTF_8;
        if ("ISO-8859_1".equalsIgnoreCase(name)) return StandardCharsets.ISO_8859_1;
        return Charset.forName(name);
    }

    private static Charset detect(BufferedInputStream input, int signature) throws IOException {
        if (signature == 0x0000feff || signature == 0xfffe0000
                || signature >>> 8 == 0 || (signature & 0xffffff) == 0) {
            return StandardCharsets.UTF_32;
        }
        if (signature >>> 16 == 0xfeff || signature >>> 16 == 0xfffe
                || signature >>> 24 == 0 || (signature & 0xff0000) == 0) {
            return StandardCharsets.UTF_16;
        }
        // ASCII-compatible or EBCDIC XML declaration (XML 1.0 Appendix F). Let
        // the platform parse the declaration, then replay the bytes exactly once.
        if (signature != 0x3c3f786d && signature != 0x4c6fa794) return StandardCharsets.UTF_8;
        int probeLimit = XmlLimits.DEFAULT.attributeSize();
        input.mark(probeLimit);
        var probe = BoundedInputStream.builder().setInputStream(input).setMaxCount(probeLimit)
                .setPropagateClose(false).get();
        try {
            var reader = BoundedXmlInputFactory.create(XmlLimits.DEFAULT).createXMLStreamReader(probe);
            try {
                String declared = reader.getCharacterEncodingScheme();
                return declared == null ? StandardCharsets.UTF_8 : Charset.forName(declared);
            } finally {
                reader.close();
            }
        } catch (XMLStreamException failure) {
            throw new IOException("Invalid XML declaration", failure);
        } finally {
            input.reset();
        }
    }
}
