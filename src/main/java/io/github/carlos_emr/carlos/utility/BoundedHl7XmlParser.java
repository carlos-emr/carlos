/*
 * SPDX-License-Identifier: GPL-2.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility;

import org.w3c.dom.Document;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.parser.DefaultXMLParser;

/**
 * HAPI's HL7 v2 XML parser, reading the DOM {@link Hl7XmlMessageValidator#parseDocument(String)}
 * builds instead of one from HAPI's own {@code XMLUtils.parse}.
 *
 * <p>HAPI 2.6 builds the DOM with {@code DocumentBuilderFactory.newInstance()}, which since the
 * Xerces removal (#5466) is the JDK parser at the limits of {@code jaxp.properties}: in JDK 25 a
 * message with more than 100,000 escaped characters ({@code &amp;}, {@code &lt;} and the like) is
 * refused, while CARLOS's own check of the same text accepts it. This parser keeps HAPI's message
 * model and version handling and replaces only that step, so both parses refuse a {@code DOCTYPE}
 * and state the same {@link InboundXmlLimits} (#6494).
 *
 * <p>{@code GenericParser} creates its XML parser itself and offers no way to replace it, so a
 * caller that receives XML uses this class directly; see {@code PhsStarHandler.init}.
 *
 * @since 2026-12-03
 */
public class BoundedHl7XmlParser extends DefaultXMLParser {

    /**
     * {@inheritDoc}
     *
     * <p>Parsed by {@link Hl7XmlMessageValidator#parseDocument(String)}: namespace-aware, with any
     * {@code DOCTYPE} refused and the {@link InboundXmlLimits} stated. A refusal carries fixed text
     * that names the limit, never the message.
     */
    @Override
    protected synchronized Document parseStringIntoDocument(String message) throws HL7Exception {
        return Hl7XmlMessageValidator.parseDocument(message);
    }
}
