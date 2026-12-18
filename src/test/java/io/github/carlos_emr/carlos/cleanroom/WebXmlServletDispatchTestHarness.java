/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * SPDX-License-Identifier: GPL-2.0-or-later
 */
package io.github.carlos_emr.carlos.cleanroom;

import jakarta.servlet.http.HttpServlet;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Black-box {@code web.xml} servlet resolution harness for Clean-Room v2 characterization tests.
 *
 * <p>Resolves and instantiates a mapped {@link HttpServlet} strictly by its external Tier A
 * {@code <url-pattern>} using its public no-argument constructor, so characterization tests
 * never reference Tier C legacy servlet names or invoke private reflection.</p>
 *
 * @since 2026-12-18
 */
public final class WebXmlServletDispatchTestHarness {

    private static final Path WEB_XML_PATH = Path.of("src/main/webapp/WEB-INF/web.xml");

    private WebXmlServletDispatchTestHarness() {
    }

    /**
     * Resolves the configured {@code <servlet-class>} mapped to an exact Tier A {@code <url-pattern>}.
     *
     * @param urlPattern String exact URL pattern declared in {@code web.xml}
     * @return Optional&lt;String&gt; containing the fully qualified servlet class name
     * @throws IOException if {@code web.xml} cannot be read or parsed
     */
    public static Optional<String> resolveServletClassByUrlPattern(String urlPattern) throws IOException {
        Document doc = parseWebXmlSafely();
        Map<String, String> servletNameToClass = new HashMap<>();
        NodeList servlets = doc.getElementsByTagName("servlet");
        for (int i = 0; i < servlets.getLength(); i++) {
            Element el = (Element) servlets.item(i);
            String name = childText(el, "servlet-name");
            String cls = childText(el, "servlet-class");
            if (name != null && cls != null) {
                servletNameToClass.put(name, cls);
            }
        }
        NodeList mappings = doc.getElementsByTagName("servlet-mapping");
        for (int i = 0; i < mappings.getLength(); i++) {
            Element el = (Element) mappings.item(i);
            String name = childText(el, "servlet-name");
            NodeList patterns = el.getElementsByTagName("url-pattern");
            for (int j = 0; j < patterns.getLength(); j++) {
                if (urlPattern.equals(patterns.item(j).getTextContent().trim())) {
                    return Optional.ofNullable(servletNameToClass.get(name));
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Instantiates the {@link HttpServlet} mapped to an exact Tier A {@code <url-pattern>}
     * via its public no-argument constructor.
     *
     * @param urlPattern String exact URL pattern declared in {@code web.xml}
     * @return HttpServlet freshly instantiated servlet instance
     * @throws IOException if {@code web.xml} cannot be read or the servlet cannot be instantiated
     * @throws IllegalStateException if no servlet is mapped to {@code urlPattern}
     */
    public static HttpServlet instantiateServletByUrlPattern(String urlPattern) throws IOException {
        String className = resolveServletClassByUrlPattern(urlPattern)
                .orElseThrow(() -> new IllegalStateException("No servlet mapped for URL pattern: " + urlPattern));
        try {
            Class<?> clazz = Class.forName(className);
            return (HttpServlet) clazz.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IOException("Failed to instantiate servlet mapped to " + urlPattern, e);
        }
    }

    private static String childText(Element parent, String tag) {
        NodeList list = parent.getElementsByTagName(tag);
        if (list.getLength() == 0) {
            return null;
        }
        String text = list.item(0).getTextContent();
        return text == null ? null : text.trim();
    }

    private static Document parseWebXmlSafely() throws IOException {
        try (InputStream in = Files.newInputStream(WEB_XML_PATH)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(in);
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Failed to parse web.xml", e);
        }
    }
}
