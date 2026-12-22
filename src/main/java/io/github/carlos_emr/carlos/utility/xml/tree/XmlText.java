/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * Character data, as parsed: entity and character references already replaced, line ends already
 * normalized to LF. The writer escapes it.
 *
 * @param text the characters; {@code null} is held as the empty string
 * @since 2026-12-21
 */
public record XmlText(String text) implements XmlContent {

    /**
     * @throws IllegalArgumentException when {@code text} holds a character XML 1.0 does not allow
     */
    public XmlText {
        text = text == null ? "" : text;
        if (!XmlCharacters.isLegalText(text)) {
            throw new IllegalArgumentException("XML text cannot hold that character");
        }
    }

    @Override
    public String getValue() {
        return text;
    }
}
