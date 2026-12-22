/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import java.util.Objects;

/**
 * An immutable attribute: a local name, a value and a namespace.
 *
 * <p>An attribute holds no link to its element, so one instance may be set on several elements.
 * Namespace declarations ({@code xmlns}, {@code xmlns:p}) are never attributes: they belong to
 * {@link XmlElement#addNamespaceDeclaration(XmlNamespace)}.
 *
 * @since 2026-12-21
 */
public final class XmlAttribute {

    private final String name;
    private final String value;
    private final XmlNamespace namespace;

    /**
     * Creates an attribute in no namespace.
     *
     * @param name the name, an NCName other than {@code xmlns}
     * @param value the value; may be empty
     * @throws NullPointerException when {@code name} is {@code null}, or {@code value} is
     *         {@code null} and the name is legal
     * @throws IllegalArgumentException when the name or value is not legal XML; an illegal name is
     *         reported before a {@code null} value
     */
    public XmlAttribute(String name, String value) {
        this(name, value, XmlNamespace.NONE);
    }

    /**
     * Creates an attribute.
     *
     * @param name the local name, an NCName other than {@code xmlns}
     * @param value the value; may be empty
     * @param namespace the namespace, with a prefix unless it is {@link XmlNamespace#NONE};
     *        {@code null} means {@code NONE}
     * @throws NullPointerException when {@code name} is {@code null}, or {@code value} is
     *         {@code null} and the name is legal
     * @throws IllegalArgumentException when the name or value is not legal XML, or the namespace
     *         is a default namespace (non-empty URI, empty prefix), which XML cannot give an
     *         attribute; an illegal name is reported before a {@code null} value
     */
    public XmlAttribute(String name, String value, XmlNamespace namespace) {
        // The order of these checks is the old tree's, so the same bad call throws the same
        // exception: the name first (null, then illegal), then a null value (B11).
        Objects.requireNonNull(name, "An attribute needs a name");
        if (!XmlCharacters.isNcName(name)) {
            throw new IllegalArgumentException("An attribute name must be an XML name without a colon");
        }
        if (name.equals("xmlns")) {
            throw new IllegalArgumentException("A namespace declaration is not an attribute");
        }
        Objects.requireNonNull(value, "An attribute needs a value, which may be empty");
        XmlNamespace checked = namespace == null || namespace.equals(XmlNamespace.NONE) ? XmlNamespace.NONE : namespace;
        if (checked.prefix().isEmpty() && !checked.uri().isEmpty()) {
            throw new IllegalArgumentException("An attribute in a namespace needs a prefix");
        }
        if (!XmlCharacters.isLegalText(value)) {
            throw new IllegalArgumentException("An attribute value cannot hold that character");
        }
        this.name = name;
        this.value = value;
        this.namespace = checked;
    }

    /** @return the local name */
    public String getName() {
        return name;
    }

    /** @return the value, never {@code null} */
    public String getValue() {
        return value;
    }

    /** @return the namespace; {@link XmlNamespace#NONE} for none */
    public XmlNamespace getNamespace() {
        return namespace;
    }

    /** @return {@code prefix:name}, or the name alone when there is no prefix */
    public String getQualifiedName() {
        return namespace.prefix().isEmpty() ? name : namespace.prefix() + ':' + name;
    }
}
