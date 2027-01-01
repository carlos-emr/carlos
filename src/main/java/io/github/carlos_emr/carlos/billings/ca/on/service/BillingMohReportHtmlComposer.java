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
import java.util.ArrayList;
import java.util.List;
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
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.ErrorHandler;
import org.xml.sax.InputSource;
import org.xml.sax.SAXParseException;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import io.github.carlos_emr.carlos.billings.ca.on.viewmodel.MohLReportContent;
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

    /**
     * Parses a MOH {@code ES} or {@code OU} XML report into a structured view model matching
     * the bundled {@code ES.xsl} and {@code OU.xsl} stylesheets so the JSP can render every value
     * with standard encoding tags and no raw HTML interpolation.
     *
     * @param reportXml  the report file's text; null or blank gives an empty result
     * @param outsideUse {@code true} for {@code OU}, {@code false} for {@code ES}
     * @return the structured report content, or empty when invalid or blank
     */
    public static Optional<MohLReportContent> composeContent(String reportXml, boolean outsideUse) {
        if (reportXml == null || reportXml.isBlank()) {
            return refuse("the report is empty");
        }
        try {
            Document report = parseReport(reportXml.charAt(0) == '\uFEFF' ? reportXml.substring(1) : reportXml);
            Element root = report.getDocumentElement();
            if (!ROOT_ELEMENT.equals(root.getNodeName())) {
                return refuse("the report's root element is not REPORT");
            }
            Element reportDtl = firstChild(root, "REPORT-DTL");
            String title = reportDtl == null ? "" : childText(reportDtl, "REPORT-NAME");
            List<MohLReportContent.Field> meta = new ArrayList<>();
            if (reportDtl != null) {
                addIfNotBlank(meta, "Report ID", childText(reportDtl, "REPORT-ID"));
                addIfNotBlank(meta, "Report Date", childText(reportDtl, "REPORT-DATE"));
                if (outsideUse) {
                    addIfNotBlank(meta, "Period Start", childText(reportDtl, "REPORT-PERIOD-START"));
                    addIfNotBlank(meta, "Period End", childText(reportDtl, "REPORT-PERIOD-END"));
                } else {
                    addIfNotBlank(meta, "As Of Date", childText(reportDtl, "REPORT-AS-OF-DATE"));
                }
            }
            List<MohLReportContent.Group> groups = new ArrayList<>();
            for (Element groupEl : children(root, "GROUP")) {
                Element groupDtl = firstChild(groupEl, "GROUP-DTL");
                List<MohLReportContent.Field> groupFields = new ArrayList<>();
                if (groupDtl != null) {
                    addIfNotBlank(groupFields, "Group Name", childText(groupDtl, "GROUP-NAME"));
                    addIfNotBlank(groupFields, "Group ID", childText(groupDtl, "GROUP-ID"));
                    addIfNotBlank(groupFields, "Group Type", childText(groupDtl, "GROUP-TYPE"));
                }
                List<MohLReportContent.Provider> providers = new ArrayList<>();
                for (Element providerEl : children(groupEl, "PROVIDER")) {
                    Element providerDtl = firstChild(providerEl, "PROVIDER-DTL");
                    List<MohLReportContent.Field> providerFields = new ArrayList<>();
                    if (providerDtl != null) {
                        addIfNotBlank(providerFields, "Provider Number", childText(providerDtl, "PROVIDER-NUMBER"));
                        providerFields.add(new MohLReportContent.Field("Provider Name", formatProviderName(providerDtl)));
                    }
                    List<MohLReportContent.MemberRow> memberRows = new ArrayList<>();
                    String memberTotal = null;
                    List<MohLReportContent.ServiceRow> serviceRows = new ArrayList<>();
                    if (outsideUse) {
                        for (Element patientEl : children(providerEl, "PATIENT")) {
                            Element patDtl = firstChild(patientEl, "PATIENT-DTL");
                            String patientName = patDtl == null ? "" : formatPatientName(patDtl);
                            String hin = patDtl == null ? "" : childText(patDtl, "PATIENT-HEALTH-NUMBER");
                            String dob = patDtl == null ? "" : childText(patDtl, "PATIENT-BIRTHDATE");
                            String sex = patDtl == null ? "" : childText(patDtl, "PATIENT-SEX");
                            for (Element svcEl : children(patientEl, "SERVICE-DTL1")) {
                                String amt = childText(svcEl, "SERVICE-AMT");
                                serviceRows.add(new MohLReportContent.ServiceRow(
                                        patientName,
                                        hin,
                                        dob,
                                        sex,
                                        childText(svcEl, "SERVICE-DATE"),
                                        childText(svcEl, "SERVICE-CODE"),
                                        childText(svcEl, "SERVICE-DESCRIPTION"),
                                        amt.isBlank() ? "" : "$" + amt));
                            }
                        }
                    } else {
                        for (Element memberEl : children(providerEl, "MEMBER-DTL")) {
                            memberRows.add(new MohLReportContent.MemberRow(
                                    childText(memberEl, "MEMBER-TYPE"),
                                    childText(memberEl, "MEMBER-TYPE-TOTAL")));
                        }
                        Element totalDtl = firstChild(providerEl, "TOTAL-DTL");
                        if (totalDtl != null) {
                            memberTotal = childText(totalDtl, "MEMBER-TOTAL");
                        }
                    }
                    providers.add(new MohLReportContent.Provider(
                            providerDtl != null, providerFields, memberRows, memberTotal, serviceRows));
                }
                groups.add(new MohLReportContent.Group(groupDtl != null, groupFields, providers));
            }
            if (reportDtl == null && groups.isEmpty()) {
                return refuse("the report produced no content");
            }
            return Optional.of(new MohLReportContent(outsideUse ? "ou" : "es", title, meta, groups));
        } catch (Exception e) {
            return refuse("the report could not be read or transformed (" + e.getClass().getSimpleName() + ")");
        }
    }

    private static void addIfNotBlank(List<MohLReportContent.Field> fields, String label, String value) {
        if (!value.isBlank()) {
            fields.add(new MohLReportContent.Field(label, value));
        }
    }

    private static String formatProviderName(Element providerDtl) {
        StringBuilder name = new StringBuilder(childText(providerDtl, "PROVIDER-LAST-NAME"));
        String first = childText(providerDtl, "PROVIDER-FIRST-NAME");
        if (!first.isBlank()) {
            name.append(", ").append(first);
        }
        String middle = childText(providerDtl, "PROVIDER-MIDDLE-NAME");
        if (!middle.isBlank()) {
            name.append(' ').append(middle);
        }
        return name.toString();
    }

    private static String formatPatientName(Element patientDtl) {
        StringBuilder name = new StringBuilder(childText(patientDtl, "PATIENT-LAST-NAME"));
        String first = childText(patientDtl, "PATIENT-FIRST-NAME");
        if (!first.isBlank()) {
            name.append(", ").append(first);
        }
        return name.toString();
    }

    private static Element firstChild(Element parent, String tagName) {
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element el && tagName.equals(el.getNodeName())) {
                return el;
            }
        }
        return null;
    }

    private static List<Element> children(Element parent, String tagName) {
        List<Element> result = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element el && tagName.equals(el.getNodeName())) {
                result.add(el);
            }
        }
        return result;
    }

    private static String childText(Element parent, String tagName) {
        Element child = firstChild(parent, tagName);
        return child == null || child.getTextContent() == null ? "" : child.getTextContent();
    }

    private static <T> Optional<T> refuse(String reason) {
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
