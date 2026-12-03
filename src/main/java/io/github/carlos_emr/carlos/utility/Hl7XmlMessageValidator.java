/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA 02111-1307, USA.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 *
 */
package io.github.carlos_emr.carlos.utility;

import java.io.IOException;
import java.io.StringReader;

import javax.xml.parsers.ParserConfigurationException;

import org.w3c.dom.Document;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.DefaultHandler;

import ca.uhn.hl7v2.HL7Exception;
import ca.uhn.hl7v2.parser.Parser;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

/**
 * Refuses HL7 v2 XML messages that carry a document type declaration, before HAPI parses them.
 *
 * <p>HL7 v2 XML encoding has no use for a DTD, and a DTD is how an XML document asks the parser
 * for files, network resources and exponentially growing entities (CWE-611, CWE-776). HAPI HL7 v2
 * 1.0.1 followed all of it. HAPI 2.x switches off external general and parameter entities and
 * external DTD loading, which closes the file and network reads, but it still accepts a
 * {@code DOCTYPE} and expands the internal entities it declares, so a small "billion laughs"
 * message costs the server time and memory. This validator closes that remaining gap by parsing
 * the text first with the project's hardened SAX parser ({@link XmlUtils#createSecureSAXParserFactory()}),
 * which rejects a {@code DOCTYPE} outright and so never reaches entity expansion.
 *
 * <p>Both parses here state the {@link InboundXmlLimits}: no limit on predefined references such
 * as {@code &amp;} (safe because the {@code DOCTYPE} is refused) and fixed depth, attribute and
 * name limits. HAPI's own XML parser builds its DOM with {@code DocumentBuilderFactory.newInstance()}
 * and the JDK's defaults, which refuse a message with more than 100,000 escaped characters;
 * {@link BoundedHl7XmlParser} gives HAPI the DOM from {@link #parseDocument(String)} instead
 * (#6494).
 *
 * <p>Pipe-delimited ({@code MSH|...}) messages are not touched. Whether a message is XML is
 * decided by the same {@link Parser#getEncoding(String)} call HAPI makes when it picks a parser,
 * so a message cannot be classed as pipe-delimited here and as XML there.
 *
 * <p>Call {@link #requireNoDocumentType(Parser, String)} before {@code Parser.parse} on any text
 * that can come from outside CARLOS and may be XML. The only such call today is
 * {@code PhsStarHandler.init}, which uses {@code GenericParser} for pipe-delimited text and
 * {@link BoundedHl7XmlParser} for XML; the lab handlers use {@code PipeParser}, which never reads
 * XML.
 *
 * @since 2026-10-29
 */
public final class Hl7XmlMessageValidator {

    private static final String XML_ENCODING = "XML";

    static final String NOT_WELL_FORMED =
            "HL7 XML message rejected: it must be well-formed and must not declare a document type";

    private Hl7XmlMessageValidator() {
    }

    /**
     * Throws if {@code message} is XML that HAPI would parse and it is not well-formed, declares
     * a document type, or is past one of the {@link InboundXmlLimits}. Returns without reading
     * anything when the message is not XML.
     *
     * <p>The exception text is fixed and carries no part of the message, so it is safe to log and
     * to show: it names the limit when a limit refused the message. The parse error that caused it
     * is chained as the cause; its own message may quote the document.
     *
     * @param parser the HAPI parser that will parse {@code message}, used only to decide whether
     *               the text is XML
     * @param message the raw message text
     * @throws HL7Exception if the message is XML and is malformed, has a {@code DOCTYPE}, or is past
     *                      a limit
     */
    // FindSecBugs XXE_XMLREADER: the reader comes from XmlUtils, which rejects any DOCTYPE and disables external entities.
    @SuppressFBWarnings(value = "XXE_XMLREADER", justification = "XMLReader is created by XmlUtils.createSecureSAXParserFactory(), which rejects DOCTYPE declarations and disables external entities; InboundXmlLimits.applyTo checks the DOCTYPE refusal")
    public static void requireNoDocumentType(Parser parser, String message) throws HL7Exception {
        if (!isXml(parser, message)) {
            return;
        }
        try {
            // A streaming parse: only well-formedness, the DOCTYPE and the limits matter here, so no
            // DOM is built for a message HAPI is about to parse again. DefaultHandler throws on a fatal
            // error and stays quiet otherwise, so a rejected message is not also printed to stderr.
            XMLReader reader = XmlUtils.createSecureSAXParserFactory().newSAXParser().getXMLReader(); // nosemgrep: xmlreader-xxe, xmlreader-xxe-parameter-entities -- XXE protection applied by XmlUtils.createSecureSAXParserFactory()
            InboundXmlLimits.applyTo(reader);
            reader.setErrorHandler(new DefaultHandler());
            reader.parse(new InputSource(new StringReader(message)));
        } catch (SAXException | IOException | ParserConfigurationException e) {
            throw rejection(e);
        }
    }

    /**
     * Whether HAPI would read {@code message} as XML.
     *
     * @param parser the HAPI parser that will parse {@code message}
     * @param message the raw message text; may be {@code null}
     * @return {@code true} when {@code parser} classes the text as XML
     */
    public static boolean isXml(Parser parser, String message) {
        return message != null && XML_ENCODING.equals(parser.getEncoding(message));
    }

    /**
     * Parses an HL7 v2 XML message into the namespace-aware DOM HAPI's XML parser reads, with a
     * {@code DOCTYPE} refused and the {@link InboundXmlLimits} stated.
     *
     * @param message the raw message text
     * @return the message as a DOM
     * @throws HL7Exception with the same fixed text as {@link #requireNoDocumentType} when the
     *                      message is malformed, has a {@code DOCTYPE} or is past a limit
     */
    // FindSecBugs XXE_DOCUMENT: the builder comes from InboundXmlLimits.newDocumentBuilder, which uses XmlUtils (DOCTYPE rejected, external entities off) and refuses a factory that accepts a DOCTYPE.
    @SuppressFBWarnings(value = "XXE_DOCUMENT", justification = "DocumentBuilder is created by InboundXmlLimits.newDocumentBuilder from XmlUtils.createSecureDocumentBuilderFactory(), which rejects DOCTYPE declarations and disables external entities; InboundXmlLimits.applyTo checks the DOCTYPE refusal")
    static Document parseDocument(String message) throws HL7Exception {
        try {
            return InboundXmlLimits.newDocumentBuilder(true).parse(new InputSource(new StringReader(message)));
        } catch (SAXException | IOException | ParserConfigurationException e) {
            throw rejection(e);
        }
    }

    private static HL7Exception rejection(Exception cause) {
        String reason = InboundXmlLimits.exceededLimit(cause)
                .map(limit -> "HL7 XML message rejected: it exceeds " + InboundXmlLimits.describe(limit))
                .orElse(NOT_WELL_FORMED);
        return new HL7Exception(reason, cause);
    }
}
