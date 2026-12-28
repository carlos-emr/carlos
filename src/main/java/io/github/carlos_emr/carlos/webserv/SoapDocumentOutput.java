/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.webserv;

import org.glassfish.jaxb.core.marshaller.NoEscapeHandler;
import org.glassfish.jaxb.runtime.v2.runtime.output.Pcdata;
import org.glassfish.jaxb.runtime.v2.runtime.output.XMLStreamWriterOutput;
import org.glassfish.jaxb.runtime.v2.runtime.unmarshaller.Base64Data;
import org.xml.sax.SAXException;

import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamWriter;
import java.io.IOException;
import java.util.Base64;

/** Keep inline document content bounded when GlassFish JAXB writes a SOAP fragment to StAX. */
final class SoapDocumentOutput extends XMLStreamWriterOutput {
    private final XMLStreamWriter writer;

    SoapDocumentOutput(XMLStreamWriter writer) {
        super(writer, NoEscapeHandler.theInstance);
        this.writer = writer;
    }

    @Override public void text(Pcdata text, boolean separate) throws XMLStreamException, IOException, SAXException {
        if (!(text instanceof Base64Data binary)) {
            super.text(text, separate);
            return;
        }
        // XMLStreamWriterOutput normally calls Base64Data.toString(), allocating the
        // entire encoded file twice. Only the final group may contain padding.
        if (separate) writer.writeCharacters(" ");
        byte[] bytes = binary.get();
        int length = binary.getDataLen();
        var encoder = Base64.getEncoder();
        int groups = Math.min(2048, Math.ceilDiv(length, 3));
        byte[] input = new byte[3 * groups];
        byte[] encoded = new byte[4 * groups];
        char[] chars = new char[encoded.length];
        for (int offset = 0; offset < length; offset += input.length) {
            if (length - offset < input.length) input = new byte[length - offset];
            System.arraycopy(bytes, offset, input, 0, input.length);
            int count = encoder.encode(input, encoded);
            for (int i = 0; i < count; i++) chars[i] = (char) encoded[i];
            writer.writeCharacters(chars, 0, count);
        }
    }
}
