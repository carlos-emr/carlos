/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * A CDATA section: character data written between {@code <![CDATA[} and {@code ]]>} without
 * escaping.
 *
 * @param text the characters; {@code null} is held as the empty string
 * @since 2026-12-21
 */
public record XmlCdata(String text) implements XmlContent {

    /**
     * @throws IllegalArgumentException when {@code text} holds a character XML 1.0 does not allow,
     *         or {@code ]]>}, which would end the section
     */
    public XmlCdata {
        text = text == null ? "" : text;
        if (!XmlCharacters.isLegalText(text)) {
            throw new IllegalArgumentException("A CDATA section cannot hold that character");
        }
        if (text.contains("]]>")) {
            throw new IllegalArgumentException("A CDATA section cannot hold its own end marker");
        }
    }

    @Override
    public String getValue() {
        return text;
    }
}
