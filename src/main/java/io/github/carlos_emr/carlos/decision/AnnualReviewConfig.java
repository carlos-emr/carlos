/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Pattern;

import jakarta.servlet.ServletContext;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import io.github.carlos_emr.carlos.decision.AntenatalRiskConfigService.InvalidConfigurationException;

/** Fixed destinations and supported XML grammars for the two annual review editors. */
public enum AnnualReviewConfig {
    RISK("desannualreviewplannerrisk.xml", "riskFactors"),
    CHECKLIST("desannualreviewplannerriskchecklist.xml", "checklist");

    private static final Pattern IDENTIFIER = Pattern.compile("[a-zA-Z0-9_-]{1,64}");
    private static final Set<String> INLINE = Set.of("b", "i", "font", "a");
    private final String filename;
    private final String root;

    AnnualReviewConfig(String filename, String root) {
        this.filename = filename;
        this.root = root;
    }

    public String location(ServletContext context) throws IOException {
        return AntenatalConfigLocation.readableResourceLocation(filename,
                context.getResource("/decision/annualreview/" + filename));
    }

    public String read(ServletContext context) throws IOException {
        try (InputStream input = java.net.URI.create(location(context)).toURL().openStream()) {
            return new String(input.readNBytes(AntenatalRiskConfigService.MAX_XML_BYTES + 1), StandardCharsets.UTF_8);
        }
    }

    public void save(String xml) throws InvalidConfigurationException, IOException {
        save(xml, AntenatalConfigLocation.configuredPath(filename));
    }

    void save(String xml, Path target) throws InvalidConfigurationException, IOException {
        Document document = AntenatalRiskConfigService.parse(xml);
        Element top = document.getDocumentElement();
        if (!root.equals(top.getTagName())) {
            throw invalid();
        }
        for (Node node = document.getFirstChild(); node != null; node = node.getNextSibling()) {
            if (node != top && node.getNodeType() != Node.COMMENT_NODE) {
                throw invalid();
            }
        }
        if (validate(top, 0) == 0) {
            throw invalid();
        }
        // Checklist items contain inline formatting. Indentation would change their text.
        new AntenatalRiskConfigService(target).store(document, false);
    }

    private int validate(Element element, int depth) throws InvalidConfigurationException {
        if (depth > 12 || element.getNamespaceURI() != null) {
            throw invalid();
        }
        String tag = element.getTagName();
        Set<String> children = switch (tag) {
            case "riskFactors", "checklist" -> Set.of("section");
            case "section" -> Set.of("section_title", "risk");
            case "risk" -> this == RISK ? Set.of() : Set.of("item");
            case "section_title" -> Set.of();
            case "item", "font", "b", "i", "a" -> INLINE;
            default -> throw invalid();
        };
        String required = switch (tag) {
            case "section" -> this == CHECKLIST ? "number" : null;
            case "risk" -> this == RISK ? "name" : "riskname";
            case "item" -> "clname";
            case "a" -> "href";
            default -> null;
        };
        if (required != null && element.getAttribute(required).isBlank()) {
            throw invalid();
        }
        var attributes = element.getAttributes();
        for (int i = 0; i < attributes.getLength(); i++) {
            Node attr = attributes.item(i);
            String name = attr.getNodeName();
            String value = attr.getNodeValue();
            if ("href".equals(name) && ("a".equals(tag) || (this == RISK && "risk".equals(tag)))) {
                if (!AntenatalRiskLink.isSafe(value)) {
                    throw invalid();
                }
            } else if ("font".equals(tag) && PlannerMarkup.isFontAttribute(name)) {
                if (value.length() > 64) {
                    throw invalid();
                }
            } else if (!name.equals(required) || !IDENTIFIER.matcher(value).matches()) {
                throw invalid();
            }
        }
        int fields = ("item".equals(tag) || (this == RISK && "risk".equals(tag))) ? 1 : 0;
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element nested && children.contains(nested.getTagName())) {
                fields += validate(nested, depth + 1);
            } else if (child.getNodeType() == Node.TEXT_NODE || child.getNodeType() == Node.CDATA_SECTION_NODE) {
                if (!children.isEmpty() && !children.equals(INLINE) && !child.getNodeValue().isBlank()) {
                    throw invalid();
                }
            } else if (child.getNodeType() != Node.COMMENT_NODE) {
                throw invalid();
            }
        }
        return fields;
    }

    private static InvalidConfigurationException invalid() {
        return new InvalidConfigurationException("The document does not match the annual review configuration format.");
    }
}
