/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * A comment, written as {@code <!--text-->}.
 *
 * @param text the comment's text; may be empty
 * @since 2026-12-21
 */
public record XmlComment(String text) implements XmlContent {

    /**
     * @throws IllegalArgumentException when {@code text} is {@code null}, holds {@code --}, ends in
     *         {@code -}, or holds a character XML 1.0 does not allow
     */
    public XmlComment {
        if (text == null) {
            throw new IllegalArgumentException("A comment needs text");
        }
        if (!XmlCharacters.isLegalText(text)) {
            throw new IllegalArgumentException("A comment cannot hold that character");
        }
        if (text.contains("--") || text.endsWith("-")) {
            throw new IllegalArgumentException("A comment cannot hold \"--\" or end with \"-\"");
        }
    }

    @Override
    public String getValue() {
        return text;
    }
}
