/**
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 *
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 3
 * of the License, or (at your option) any later version.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.decision;

import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.StandardOpenOption;
import java.nio.file.LinkOption;
import org.apache.commons.codec.digest.DigestUtils;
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
    private static final String ENTRY = "entry";
    private static final String SECTION = "section";
    private static final Set<String> INLINE = Set.of("b", "i", "font", "a");
    private final Object saveLock = new Object();
    private final String filename;
    private final String root;

    AnnualReviewConfig(String filename, String root) {
        this.filename = filename;
        this.root = root;
    }

    /** Resolves the clinic override or its bundled fallback for a planner reader. */
    public String location(ServletContext context) throws IOException {
        Path override = AnnualReviewStorage.override(context, filename);
        if (override != null) return override.toUri().toString();
        var packaged = context.getResource("/decision/annualreview/" + filename);
        if (packaged == null) throw new IOException("Annual review configuration unavailable");
        return packaged.toExternalForm();
    }

    /** Reads a complete editor document or fails before exposing a partial copy. */
    public String read(ServletContext context) throws IOException {
        Path override = AnnualReviewStorage.override(context, filename);
        try (InputStream input = override == null
                ? context.getResourceAsStream("/decision/annualreview/" + filename)
                : Files.newInputStream(override, LinkOption.NOFOLLOW_LINKS)) {
            if (input == null) {
                throw new IOException("Annual review configuration unavailable");
            }
            return readComplete(input);
        }
    }

    static String readComplete(InputStream input) throws IOException {
        byte[] bytes = input.readNBytes(AntenatalRiskConfigService.MAX_XML_BYTES + 1);
        if (bytes.length > AntenatalRiskConfigService.MAX_XML_BYTES) {
            throw new IOException("Annual review configuration exceeds the editor limit");
        }
        // A file in another encoding fails here; decoded with replacement characters it would lose letters at the next save.
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
    }

    /** Identifies exactly the XML used to populate an editor, including bundled defaults. */
    public static String revision(String xml) {
        return DigestUtils.sha256Hex(xml);
    }

    /**
     * Validates and atomically replaces the configuration if the displayed revision is current.
     * Serializes editors in this JVM and locks a stable sibling file across shared storage nodes.
     *
     * @return false if another editor has saved a different revision, or the revision is absent
     */
    public boolean saveIfCurrent(ServletContext context, String expected, String xml)
            throws InvalidConfigurationException, IOException {
        if (expected == null || expected.isBlank()) {
            return false;
        }
        synchronized (saveLock) {
            Path target = AnnualReviewStorage.destination(context, filename);
            Path lockPath = target.resolveSibling(filename + ".lock");
            try (FileChannel channel = FileChannel.open(lockPath, StandardOpenOption.CREATE,
                    StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS);
                    FileLock lock = channel.lock()) {
                if (!lock.isValid() || !revision(read(context)).equals(expected)) {
                    return false;
                }
                save(xml, target);
                return true;
            }
        }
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
            case "riskFactors", "checklist" -> Set.of(SECTION);
            case SECTION -> this == RISK ? Set.of("section_title", "risk", ENTRY)
                    : Set.of("section_title", "risk");
            case "risk" -> this == RISK ? Set.of() : Set.of("item");
            case "section_title", ENTRY -> Set.of();
            case "item", "font", "b", "i", "a" -> INLINE;
            default -> throw invalid();
        };
        validateAttributes(element, tag);
        int fields = "item".equals(tag) || isRiskField(tag) ? 1 : 0;
        for (Node child = element.getFirstChild(); child != null; child = child.getNextSibling()) {
            if (child instanceof Element nested && children.contains(nested.getTagName())) {
                fields += validate(nested, depth + 1);
            } else if (!allowedContent(child, children)) {
                throw invalid();
            }
        }
        return fields;
    }

    private boolean isRiskField(String tag) {
        return this == RISK && ("risk".equals(tag) || ENTRY.equals(tag));
    }

    private static boolean allowedContent(Node child, Set<String> children) {
        return switch (child.getNodeType()) {
            case Node.COMMENT_NODE -> true;
            case Node.TEXT_NODE, Node.CDATA_SECTION_NODE ->
                    children.isEmpty() || children.equals(INLINE) || child.getNodeValue().isBlank();
            default -> false;
        };
    }

    private void validateAttributes(Element element, String tag) throws InvalidConfigurationException {
        String required = switch (tag) {
            case SECTION -> this == CHECKLIST ? "number" : null;
            case "risk", ENTRY -> this == RISK ? "name" : "riskname";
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
            if (!allowedAttribute(tag, required, attr.getNodeName(), attr.getNodeValue())) {
                throw invalid();
            }
        }
    }

    private boolean allowedAttribute(String tag, String required, String name, String value) {
        if ("href".equals(name) && ("a".equals(tag) || isRiskField(tag))) {
            return AntenatalRiskLink.isSafe(value);
        }
        if ("font".equals(tag) && PlannerMarkup.isFontAttribute(name)) {
            return value.length() <= 64;
        }
        return name.equals(required) && IDENTIFIER.matcher(value).matches();
    }

    private static InvalidConfigurationException invalid() {
        return new InvalidConfigurationException("The document does not match the annual review configuration format.");
    }
}
