/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * How {@link XmlElement#toXml(XmlFormat)} and {@link XmlDocument#toXml(XmlFormat)} write a tree.
 *
 * @param indented {@code true} to indent two spaces per level and trim text at the ends of each
 *        run of text, as {@link #pretty()}; {@code false} to write content exactly, as {@link #raw()}
 * @param expandEmptyElements {@code true} to write an empty element as {@code <a></a>} instead of
 *        {@code <a />}
 * @param literalSupplementaryCharacters {@code true} to write characters above U+FFFF as
 *        themselves instead of as character references such as {@code &#x1f600;}
 * @since 2026-12-21
 */
public record XmlFormat(boolean indented, boolean expandEmptyElements, boolean literalSupplementaryCharacters) {

    /** @return content written exactly as it is in the tree */
    public static XmlFormat raw() {
        return new XmlFormat(false, false, false);
    }

    /** @return content indented two spaces per level, CRLF line breaks, text trimmed at run ends */
    public static XmlFormat pretty() {
        return new XmlFormat(true, false, false);
    }

    /** @return this format, writing empty elements as a start tag and an end tag */
    public XmlFormat withExpandedEmptyElements() {
        return new XmlFormat(indented, true, literalSupplementaryCharacters);
    }

    /** @return this format, writing characters above U+FFFF as themselves */
    public XmlFormat withLiteralSupplementaryCharacters() {
        return new XmlFormat(indented, expandEmptyElements, true);
    }
}
