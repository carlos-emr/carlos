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
import java.util.LinkedHashSet;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.SAXException;

/**
 * Black-box Struts 7 action resolution and instantiation harness for Clean-Room v2
 * characterization tests.
 *
 * <p>Resolves the configured Struts action class (FQCN or Spring bean name) solely from
 * the external Tier A action name declared in {@code struts-*.xml}, so characterization
 * tests never reference Tier C legacy Java class names or invoke private reflection.</p>
 *
 * @since 2026-12-18
 */
public final class StrutsActionDispatchTestHarness {

    private static final Path STRUTS_CONFIG_DIR = Path.of("src/main/webapp/WEB-INF/classes");
    private static final Path MAIN_JAVA_DIR = Path.of("src/main/java");
    private static final Path APPLICATION_CONTEXT_XML = Path.of("src/main/resources/applicationContext.xml");

    private StrutsActionDispatchTestHarness() {
    }

    /**
     * Resolves the configured {@code class} attribute for an external Struts action name.
     *
     * <p>Throws {@link IllegalStateException} if multiple packages in the same XML file map
     * the same action name to distinct classes (use the 3-argument namespace-aware overload
     * to disambiguate).</p>
     *
     * @param strutsXmlFileName String name of the Struts config file (e.g. {@code "struts-billing.xml"})
     * @param actionName String external Tier A action name attribute
     * @return Optional&lt;String&gt; containing the configured class or Spring bean name
     * @throws IOException if the Struts XML file cannot be read or parsed
     * @throws IllegalArgumentException if {@code strutsXmlFileName} is invalid or outside the Struts config directory
     * @throws IllegalStateException if multiple conflicting {@code class} attributes exist for {@code actionName}
     */
    public static Optional<String> resolveActionClass(String strutsXmlFileName, String actionName) throws IOException {
        return resolveActionAttribute(strutsXmlFileName, null, actionName, "class");
    }

    /**
     * Resolves the configured {@code class} attribute for an external Struts action name within
     * a specific Struts package {@code namespace}.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param namespace String exact Struts package {@code namespace} attribute
     * @param actionName String external Tier A action name attribute
     * @return Optional&lt;String&gt; containing the configured class or Spring bean name
     * @throws IOException if the Struts XML file cannot be read or parsed
     * @throws IllegalArgumentException if {@code strutsXmlFileName} is invalid or outside the Struts config directory
     */
    public static Optional<String> resolveActionClass(
            String strutsXmlFileName, String namespace, String actionName) throws IOException {
        return resolveActionAttribute(strutsXmlFileName, namespace, actionName, "class");
    }

    /**
     * Resolves the configured {@code method} attribute for an external Struts action name, if any.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param actionName String external Tier A action name attribute
     * @return Optional&lt;String&gt; containing the configured method name
     * @throws IOException if the Struts XML file cannot be read or parsed
     * @throws IllegalArgumentException if {@code strutsXmlFileName} is invalid or outside the Struts config directory
     */
    public static Optional<String> resolveActionMethod(String strutsXmlFileName, String actionName) throws IOException {
        return resolveActionAttribute(strutsXmlFileName, null, actionName, "method");
    }

    /**
     * Resolves the configured {@code method} attribute for an external Struts action name within
     * a specific Struts package {@code namespace}.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param namespace String exact Struts package {@code namespace} attribute
     * @param actionName String external Tier A action name attribute
     * @return Optional&lt;String&gt; containing the configured method name
     * @throws IOException if the Struts XML file cannot be read or parsed
     * @throws IllegalArgumentException if {@code strutsXmlFileName} is invalid or outside the Struts config directory
     */
    public static Optional<String> resolveActionMethod(
            String strutsXmlFileName, String namespace, String actionName) throws IOException {
        return resolveActionAttribute(strutsXmlFileName, namespace, actionName, "method");
    }

    /**
     * Resolves the Java {@link Class} mapped to an external Struts action name, supporting both
     * fully qualified class names and Spring bean names.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param actionName String external Tier A action name attribute
     * @return Class&lt;?&gt; loaded Struts action class
     * @throws IOException if the XML cannot be read or the target class cannot be loaded
     */
    public static Class<?> resolveActionType(String strutsXmlFileName, String actionName) throws IOException {
        return resolveActionType(strutsXmlFileName, null, actionName);
    }

    /**
     * Resolves the Java {@link Class} mapped to an external Struts action name in a specific namespace,
     * supporting both fully qualified class names and Spring bean names.
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param namespace String exact Struts package {@code namespace} attribute, or {@code null} for any package
     * @param actionName String external Tier A action name attribute
     * @return Class&lt;?&gt; loaded Struts action class
     * @throws IOException if the XML cannot be read or the target class cannot be loaded
     */
    public static Class<?> resolveActionType(
            String strutsXmlFileName, String namespace, String actionName) throws IOException {
        String rawClassOrBean = resolveActionAttribute(strutsXmlFileName, namespace, actionName, "class")
                .orElseThrow(() -> new IllegalStateException(
                        "No Struts action mapped for '" + actionName + "' in " + strutsXmlFileName));
        String fqcn = rawClassOrBean.contains(".")
                ? rawClassOrBean
                : resolveSpringBeanClassName(rawClassOrBean)
                        .orElseThrow(() -> new IOException(
                                "Unable to resolve Spring bean '" + rawClassOrBean + "' for action " + actionName));
        try {
            return Class.forName(fqcn);
        } catch (ClassNotFoundException e) {
            throw new IOException("Failed to load Struts action class for action " + actionName, e);
        }
    }

    /**
     * Instantiates the Struts action mapped to an external Tier A action name using its public
     * no-argument constructor (zero private reflection).
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param actionName String external Tier A action name attribute
     * @return Object newly constructed Struts action instance
     * @throws IOException if resolution or public construction fails
     */
    public static Object instantiateAction(String strutsXmlFileName, String actionName) throws IOException {
        return instantiateAction(strutsXmlFileName, null, actionName);
    }

    /**
     * Instantiates the Struts action mapped to an external Tier A action name in a specific namespace
     * using its public no-argument constructor (zero private reflection).
     *
     * @param strutsXmlFileName String name of the Struts config file
     * @param namespace String exact Struts package {@code namespace} attribute, or {@code null} for any package
     * @param actionName String external Tier A action name attribute
     * @return Object newly constructed Struts action instance
     * @throws IOException if resolution or public construction fails
     */
    public static Object instantiateAction(
            String strutsXmlFileName, String namespace, String actionName) throws IOException {
        Class<?> clazz = resolveActionType(strutsXmlFileName, namespace, actionName);
        try {
            return clazz.getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new IOException("Failed to instantiate Struts action mapped to " + actionName, e);
        }
    }

    private static Optional<String> resolveActionAttribute(
            String strutsXmlFileName, String namespace, String actionName, String attributeName) throws IOException {
        Path xmlPath = STRUTS_CONFIG_DIR.resolve(strutsXmlFileName).normalize();
        if (!xmlPath.startsWith(STRUTS_CONFIG_DIR.normalize()) || !Files.isRegularFile(xmlPath)) {
            throw new IllegalArgumentException("Invalid Struts XML config: " + strutsXmlFileName);
        }
        Document doc = parseXmlSafely(xmlPath);
        NodeList actions = doc.getElementsByTagName("action");
        Set<String> matches = new LinkedHashSet<>();
        for (int i = 0; i < actions.getLength(); i++) {
            Element el = (Element) actions.item(i);
            if (!actionName.equals(el.getAttribute("name"))) {
                continue;
            }
            if (namespace != null) {
                String pkgNamespace = enclosingPackageNamespace(el);
                if (!namespace.equals(pkgNamespace)) {
                    continue;
                }
            }
            String value = el.getAttribute(attributeName);
            if (value != null && !value.isBlank()) {
                matches.add(value.trim());
            }
        }
        if (matches.size() > 1) {
            throw new IllegalStateException(
                    "Ambiguous Struts action '" + actionName + "' in " + strutsXmlFileName
                            + " matched multiple " + attributeName + " values: " + matches);
        }
        return matches.stream().findFirst();
    }

    private static String enclosingPackageNamespace(Element actionElement) {
        Node parent = actionElement.getParentNode();
        while (parent != null) {
            if (parent instanceof Element parentEl && "package".equals(parentEl.getTagName())) {
                return parentEl.getAttribute("namespace");
            }
            parent = parent.getParentNode();
        }
        return "";
    }

    private static Optional<String> resolveSpringBeanClassName(String beanName) throws IOException {
        if (Files.isRegularFile(APPLICATION_CONTEXT_XML)) {
            Document doc = parseXmlSafely(APPLICATION_CONTEXT_XML);
            NodeList beans = doc.getElementsByTagName("bean");
            for (int i = 0; i < beans.getLength(); i++) {
                Element el = (Element) beans.item(i);
                if (beanName.equals(el.getAttribute("id")) || beanName.equals(el.getAttribute("name"))) {
                    String cls = el.getAttribute("class");
                    if (cls != null && !cls.isBlank()) {
                        return Optional.of(cls.trim());
                    }
                }
            }
        }
        // Fallback: default Spring @Component bean name convention (decapitalized simple class name)
        if (!beanName.isEmpty() && Files.isDirectory(MAIN_JAVA_DIR)) {
            String expectedSimpleName = Character.toUpperCase(beanName.charAt(0)) + beanName.substring(1) + ".java";
            try (Stream<Path> walk = Files.walk(MAIN_JAVA_DIR)) {
                Optional<Path> match = walk
                        .filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().equals(expectedSimpleName))
                        .findFirst();
                if (match.isPresent()) {
                    String rel = MAIN_JAVA_DIR.relativize(match.get()).toString().replace('\\', '/');
                    if (rel.endsWith(".java")) {
                        return Optional.of(rel.substring(0, rel.length() - 5).replace('/', '.'));
                    }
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
            throw new IOException("Failed to parse XML: " + xmlPath.getFileName(), e);
        }
    }
}
