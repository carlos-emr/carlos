/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import org.codehaus.stax2.util.StreamWriterDelegate;

import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import java.io.BufferedOutputStream;
import java.io.OutputStream;
import java.nio.CharBuffer;
import java.util.regex.Pattern;

/** Stream SOAP text without losing carriage returns or emitting malformed XML 1.0. */
final class SoapTextWriter extends StreamWriterDelegate {
    // Java regex treats a valid surrogate pair as one code point. Lone surrogates are illegal.
    private static final Pattern SPECIAL = Pattern.compile("[\\x00-\\x08\\x0B-\\x1F\\uD800-\\uDFFF\\uFFFE\\uFFFF]");

    SoapTextWriter(OutputStream output, String encoding) throws XMLStreamException {
        // JDK StAX escapes characters outside the response charset as one reference per code point.
        // Its UTF-8 encoder writes one byte at a time. Batch those calls before the servlet filters.
        super(XMLOutputFactory.newDefaultFactory().createXMLStreamWriter(new BufferedOutputStream(output), encoding));
    }

    @Override public void writeCharacters(String text) throws XMLStreamException {
        int start = 0;
        var special = SPECIAL.matcher(text);
        while (special.find()) {
            super.writeCharacters(text.substring(start, special.start()));
            // A literal CR would become LF on read. Preserve it and apply the legacy
            // space replacement only to characters that XML 1.0 cannot represent.
            if (text.charAt(special.start()) == '\r') super.writeEntityRef("#13");
            else super.writeCharacters(" ");
            start = special.end();
        }
        super.writeCharacters(text.substring(start));
    }

    @Override public void writeCharacters(char[] text, int offset, int length) throws XMLStreamException {
        if (SPECIAL.matcher(CharBuffer.wrap(text, offset, length)).find()) {
            writeCharacters(new String(text, offset, length));
        } else {
            super.writeCharacters(text, offset, length);
        }
    }
}
