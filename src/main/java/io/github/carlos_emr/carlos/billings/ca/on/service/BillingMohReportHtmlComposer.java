/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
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
 */
package io.github.carlos_emr.carlos.billings.ca.on.service;

import java.io.InputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.Optional;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.ErrorListener;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMResult;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import javax.xml.transform.stream.StreamSource;

import org.w3c.dom.Document;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.utility.MiscUtils;

/**
 * Turns an Ontario MOH EDT response report (ES error summary or OU outside use) into an HTML
 * fragment for the legacy report page, using the bundled {@code ES.xsl} or {@code OU.xsl}.
 *
 * <p>The transform runs here because browsers are removing {@code XSLTProcessor}: Chrome turned it
 * off with version 158 (#7425).</p>
 *
 * <p>The report file comes from the MOH inbox, outside CARLOS, so it is parsed with the
 * document type refused and secure processing on: no entity or DTD is ever read. Its root must
 * be {@code REPORT}. The stylesheet is trusted (bundled with the WAR) and copies report values
 * only with {@code xsl:value-of}, and the HTML output method escapes every one of them, so
 * markup-like text in a report is shown as text.</p>
 *
 * <p>The result is the content of the stylesheet's {@code <body>}, or its whole root element when it
 * writes no body, ready to place inside an element of the page. Any failure gives an empty result
 * and a fixed log line that never carries report content (the report holds patient data).</p>
 *
 * @since 2026-12-21
 */
public final class BillingMohReportHtmlComposer {

    private static final String ROOT_ELEMENT = "REPORT";

    private BillingMohReportHtmlComposer() {
    }

    /**
     * Transforms a MOH report with a bundled stylesheet.
     *
     * @param reportXml  the report file's text; null or blank gives an empty result
     * @param stylesheet the bundled {@code ES.xsl} or {@code OU.xsl}; the caller closes it
     * @return the HTML fragment, or empty when the report is not well-formed XML, has a document
     *         type, has a root other than {@code REPORT}, or the transform yields nothing. Never
     *         throws for bad input.
     */
    public static Optional<String> compose(String reportXml, InputStream stylesheet) {
        if (reportXml == null || reportXml.isBlank() || stylesheet == null) {
            return refuse("the report or its stylesheet is empty");
        }
        try {
            // A file saved with a UTF-8 byte order mark reaches here starting with U+FEFF, which the
            // parser refuses as content before the prolog. The browser transform this replaced read such
            // files, so drop the mark.
            Document report = parseReport(reportXml.charAt(0) == '\uFEFF' ? reportXml.substring(1) : reportXml);
            if (!ROOT_ELEMENT.equals(report.getDocumentElement().getNodeName())) {
                return refuse("the report's root element is not REPORT");
            }
            String html = fragment(transform(report, stylesheet));
            return html.isBlank() ? refuse("the transform produced no content") : Optional.of(html);
        } catch (Exception e) {
            // The exception text can quote the report, so only its type is logged.
            return refuse("the report could not be read or transformed (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static Optional<String> refuse(String reason) {
        MiscUtils.getLogger().warn("MOH report not displayed: {}", reason);
        return Optional.empty();
    }

    private static Document parseReport(String reportXml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newDefaultInstance();
        factory.setNamespaceAware(false);
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        DocumentBuilder builder = factory.newDocumentBuilder();
        builder.setErrorHandler(new ErrorHandler() {
            @Override
            public void warning(SAXParseException e) {
                // Ignored: a warning does not make the report unusable.
            }

            @Override
            public void error(SAXParseException e) throws SAXParseException {
                throw e;
            }

            @Override
            public void fatalError(SAXParseException e) throws SAXParseException {
                throw e;
            }
        });
        return builder.parse(new InputSource(new StringReader(reportXml)));
    }

    private static TransformerFactory transformerFactory() throws TransformerException {
        TransformerFactory factory = TransformerFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        // The default listener prints to stderr; failures surface as exceptions instead.
        factory.setErrorListener(new ErrorListener() {
            @Override
            public void warning(TransformerException e) {
                // Ignored.
            }

            @Override
            public void error(TransformerException e) throws TransformerException {
                throw e;
            }

            @Override
            public void fatalError(TransformerException e) throws TransformerException {
                throw e;
            }
        });
        return factory;
    }

    // FindSecBugs MALICIOUS_XSLT: the stylesheet is a fixed resource bundled with the WAR (ES.xsl or OU.xsl), never request data
    @SuppressFBWarnings(value = "MALICIOUS_XSLT", justification = "the stylesheet is a fixed resource bundled with the WAR (ES.xsl or OU.xsl), never request data")
    private static Document transform(Document report, InputStream stylesheet) throws TransformerException {
        Transformer transformer = transformerFactory().newTransformer(new StreamSource(stylesheet));
        DOMResult result = new DOMResult();
        transformer.transform(new DOMSource(report), result);
        return (Document) result.getNode();
    }

    /**
     * Serializes the content of the result's {@code <body>} as HTML, or the root element itself when there is no
     * body: the root of the bundled stylesheets carries the class of the report's base style. Markup without any
     * text gives an empty string, so that a report with nothing to show is not displayed as a blank page.
     */
    private static String fragment(Document html) throws TransformerException {
        Node body = html.getElementsByTagName("body").item(0);
        Node container = body == null ? html.getDocumentElement() : body;
        if (container == null || container.getTextContent().isBlank()) {
            return "";
        }
        Transformer serializer = transformerFactory().newTransformer();
        serializer.setOutputProperty(OutputKeys.METHOD, "html");
        serializer.setOutputProperty(OutputKeys.INDENT, "no");
        serializer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "yes");
        StringWriter out = new StringWriter();
        if (body == null) {
            serializer.transform(new DOMSource(container), new StreamResult(out));
        } else {
            NodeList children = body.getChildNodes();
            for (int i = 0; i < children.getLength(); i++) {
                serializer.transform(new DOMSource(children.item(i)), new StreamResult(out));
            }
        }
        return out.toString().trim();
    }
}
