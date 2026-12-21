/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * An immutable namespace binding: a prefix and the URI it stands for.
 *
 * <p>Two bindings are equal when both prefix and URI are equal. Every lookup in this package
 * compares only the URI, never the prefix, so {@code p:a} and {@code q:a} in the same URI are the
 * same name to {@link XmlElement#getChild(String, XmlNamespace)}.
 *
 * <p>Every binding is checked when it is made, whether by {@link #of(String, String)} or by the
 * record constructor, so a binding that exists is one XML can write. {@code null} stands for the
 * empty string, for both prefix and URI. The checks, all {@link IllegalArgumentException}:
 * <ol>
 * <li>a prefix with an empty URI (only the no-namespace binding {@code ("", "")} has one);</li>
 * <li>a URI whose first {@code char} is a digit in any script ({@link Character#isDigit(char)}),
 *     {@code $}, {@code -}, space, TAB, CR or LF; later characters are not checked;</li>
 * <li>the XML namespace URI with any prefix but {@code xml}, and the {@code xmlns} URI with any
 *     prefix but {@code xmlns};</li>
 * <li>the prefixes {@code xml} and {@code xmlns}, exactly, with any URI but their own; another
 *     letter case ({@code XML}, {@code Xmlns}) is an ordinary prefix;</li>
 * <li>a prefix that is not an NCName ({@link XmlCharacters#isNcName(String)}).</li>
 * </ol>
 * These are the rules CARLOS's XML reader has always applied, so a namespace the reader refused
 * before is refused now, including while parsing.
 *
 * @param prefix the prefix; empty for the default namespace and for no namespace
 * @param uri the namespace URI; empty for no namespace
 * @since 2026-12-21
 */
public record XmlNamespace(String prefix, String uri) {

    static final String XML_URI = "http://www.w3.org/XML/1998/namespace";
    static final String XMLNS_URI = "http://www.w3.org/2000/xmlns/";

    /** No namespace: the empty prefix bound to the empty URI. */
    public static final XmlNamespace NONE = new XmlNamespace("", "");

    /** The {@code xml} prefix, bound to {@code http://www.w3.org/XML/1998/namespace} everywhere and never declared. */
    public static final XmlNamespace XML = new XmlNamespace("xml", XML_URI);

    /**
     * Checks the binding.
     *
     * @throws IllegalArgumentException when XML cannot bind {@code prefix} to {@code uri}
     */
    public XmlNamespace {
        prefix = prefix == null ? "" : prefix;
        uri = uri == null ? "" : uri;
        check(prefix, uri);
    }

    /**
     * @param prefix the prefix, or {@code null} or empty for the default namespace
     * @param uri the URI, or {@code null} or empty for no namespace
     * @return the binding; {@link #NONE} and {@link #XML} for those two bindings
     * @throws IllegalArgumentException when XML cannot bind {@code prefix} to {@code uri}
     */
    public static XmlNamespace of(String prefix, String uri) {
        XmlNamespace namespace = new XmlNamespace(prefix, uri);
        if (namespace.equals(NONE)) {
            return NONE;
        }
        return namespace.equals(XML) ? XML : namespace;
    }

    /**
     * @param uri the URI of a default namespace, or {@code null} or empty for no namespace
     * @return the default namespace for {@code uri}
     * @throws IllegalArgumentException when {@code uri} cannot be a namespace URI
     */
    public static XmlNamespace of(String uri) {
        return of("", uri);
    }

    private static void check(String prefix, String uri) {
        if ((prefix.isEmpty() && uri.isEmpty()) || (prefix.equals("xml") && uri.equals(XML_URI))
                || (prefix.equals("xmlns") && uri.equals(XMLNS_URI))) {
            return;
        }
        if (uri.isEmpty()) {
            throw new IllegalArgumentException("A namespace prefix needs a namespace URI");
        }
        char first = uri.charAt(0);
        if (Character.isDigit(first) || first == '$' || first == '-' || first == ' ' || first == '\t'
                || first == '\r' || first == '\n') {
            throw new IllegalArgumentException("A namespace URI cannot start with that character");
        }
        if (uri.equals(XML_URI) || uri.equals(XMLNS_URI)) {
            throw new IllegalArgumentException("That namespace URI is reserved for another prefix");
        }
        if (prefix.equals("xml") || prefix.equals("xmlns")) {
            throw new IllegalArgumentException("That namespace prefix is reserved for another URI");
        }
        if (!prefix.isEmpty() && !XmlCharacters.isNcName(prefix)) {
            throw new IllegalArgumentException("A namespace prefix must be an XML name without a colon");
        }
    }
}
