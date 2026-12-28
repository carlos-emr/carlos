/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import com.ctc.wstx.api.WstxInputProperties;
import com.ctc.wstx.stax.WstxInputFactory;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

/** Shared XML parser limits for inbound REST entities and SOAP envelopes. */
public final class BoundedXmlInputFactory {
    private BoundedXmlInputFactory() { }

    public static WstxInputFactory create() {
        var factory = new WstxInputFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(WstxInputProperties.P_MAX_ELEMENT_DEPTH, 100);
        factory.setProperty(WstxInputProperties.P_MAX_CHILDREN_PER_ELEMENT, 10000);
        factory.setProperty(WstxInputProperties.P_MAX_ELEMENT_COUNT, 50000);
        factory.setProperty(WstxInputProperties.P_MAX_ATTRIBUTES_PER_ELEMENT, 500);
        factory.setProperty(WstxInputProperties.P_MAX_ATTRIBUTE_SIZE, 65536);
        factory.setProperty(WstxInputProperties.P_MAX_TEXT_LENGTH, 67108864);
        factory.setProperty(WstxInputProperties.P_MAX_CHARACTERS, 67108864);
        return factory;
    }

    /** Apply the HTTP charset consistently to SOAP preflight and replay, or let XML choose it. */
    public static XMLStreamReader reader(XMLInputFactory factory, InputStream input, String charset)
            throws XMLStreamException, IOException {
        if (charset == null) {
            return factory.createXMLStreamReader(input);
        }
        // Woodstox assumes little-endian for an explicit generic UTF-32 charset.
        // XML starts with a BOM, '<' or XML whitespace. In UTF-32 the first byte
        // of each is zero only in big-endian order, even without a BOM.
        if ("UTF-32".equalsIgnoreCase(charset)) {
            var buffered = new BufferedInputStream(input);
            buffered.mark(1);
            String order = buffered.read() == 0 ? "UTF-32BE" : "UTF-32LE";
            buffered.reset();
            return factory.createXMLStreamReader(buffered, order);
        }
        return factory.createXMLStreamReader(input, charset);
    }
}
