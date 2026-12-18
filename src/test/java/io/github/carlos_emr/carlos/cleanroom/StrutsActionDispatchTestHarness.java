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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Black-box Struts 7 action resolution harness for Clean-Room v2 characterization tests.
 *
 * <p>Resolves the configured Struts action class solely from the external Tier A action name
 * declared in {@code struts-*.xml}, so characterization tests never reference Tier C legacy
 * Java class names.</p>
 *
 * @since 2026-12-18
 */
public final class StrutsActionDispatchTestHarness {

    private static final Path STRUTS_CONFIG_DIR = Path.of("src/main/webapp/WEB-INF/classes");

    private StrutsActionDispatchTestHarness() {
    }

    /**
     * Resolves the configured {@code class} attribute for an external Struts action name.
     *
     * @param strutsXmlFileName String name of the Struts config file (e.g. {@code "struts-billing.xml"})
     * @param actionName String external Tier A action name attribute
     * @return Optional containing the configured class or Spring bean name
     * @throws IOException if the Struts XML file cannot be read
     */
    public static Optional<String> resolveActionClass(String strutsXmlFileName, String actionName) throws IOException {
        Path xmlPath = STRUTS_CONFIG_DIR.resolve(strutsXmlFileName).normalize();
        if (!xmlPath.startsWith(STRUTS_CONFIG_DIR.normalize()) || !Files.isRegularFile(xmlPath)) {
            throw new IllegalArgumentException("Invalid Struts XML config: " + strutsXmlFileName);
        }
        Document doc = parseXmlSafely(xmlPath);
        NodeList actions = doc.getElementsByTagName("action");
        for (int i = 0; i < actions.getLength(); i++) {
            Element el = (Element) actions.item(i);
            if (actionName.equals(el.getAttribute("name"))) {
                String cls = el.getAttribute("class");
                if (cls != null && !cls.isBlank()) {
                    return Optional.of(cls.trim());
                }
            }
        }
        return Optional.empty();
    }

    /**
     * Resolves the configured {@code method} attribute for an external Struts action name, if any.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param actionName String external Tier A action name attribute
     * @return Optional containing the configured method name
     * @throws IOException if the Struts XML file cannot be read
     */
    public static Optional<String> resolveActionMethod(String strutsXmlFileName, String actionName) throws IOException {
        Path xmlPath = STRUTS_CONFIG_DIR.resolve(strutsXmlFileName).normalize();
        if (!xmlPath.startsWith(STRUTS_CONFIG_DIR.normalize()) || !Files.isRegularFile(xmlPath)) {
            throw new IllegalArgumentException("Invalid Struts XML config: " + strutsXmlFileName);
        }
        Document doc = parseXmlSafely(xmlPath);
        NodeList actions = doc.getElementsByTagName("action");
        for (int i = 0; i < actions.getLength(); i++) {
            Element el = (Element) actions.item(i);
            if (actionName.equals(el.getAttribute("name"))) {
                String method = el.getAttribute("method");
                if (method != null && !method.isBlank()) {
                    return Optional.of(method.trim());
                }
            }
        }
        return Optional.empty();
    }

    private static Document parseXmlSafely(Path xmlPath) throws IOException {
        try (InputStream in = Files.newInputStream(xmlPath)) {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
            factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
            factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
            factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
            factory.setXIncludeAware(false);
            factory.setExpandEntityReferences(false);
            return factory.newDocumentBuilder().parse(in);
        } catch (ParserConfigurationException | SAXException e) {
            throw new IOException("Failed to parse Struts XML: " + xmlPath.getFileName(), e);
        }
    }
}
