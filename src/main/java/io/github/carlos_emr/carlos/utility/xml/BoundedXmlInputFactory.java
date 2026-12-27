/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import com.ctc.wstx.api.WstxInputProperties;
import com.ctc.wstx.stax.WstxInputFactory;
import javax.xml.stream.XMLInputFactory;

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
}
