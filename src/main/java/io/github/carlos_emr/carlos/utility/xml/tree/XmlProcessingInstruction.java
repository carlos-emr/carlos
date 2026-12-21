/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * A processing instruction, written as {@code <?target data?>}, or {@code <?target?>} when the
 * data is empty.
 *
 * <p>Two targets are not written: {@code javax.xml.transform.disable-output-escaping} and
 * {@code javax.xml.transform.enable-output-escaping} turn the writer's escaping off and on for the
 * text, attribute values and namespace URIs that follow, as the previous writer did. The parser
 * keeps them as ordinary processing instructions.
 *
 * @param target the target: an NCName other than {@code xml} in any letter case
 * @param data the data, written verbatim after one space; may be empty
 * @since 2026-12-21
 */
public record XmlProcessingInstruction(String target, String data) implements XmlContent {

    /**
     * @throws IllegalArgumentException when {@code target} is {@code null}, not an NCName, or
     *         {@code xml} in any letter case; or when {@code data} is {@code null}, holds
     *         {@code ?>}, or holds a character XML 1.0 does not allow
     */
    public XmlProcessingInstruction {
        if (!XmlCharacters.isNcName(target)) {
            throw new IllegalArgumentException("A processing instruction target must be an XML name without a colon");
        }
        if (isXmlInAnyCase(target)) {
            throw new IllegalArgumentException("A processing instruction target cannot be \"xml\" in any letter case");
        }
        if (data == null) {
            throw new IllegalArgumentException("A processing instruction needs data, which may be empty");
        }
        if (!XmlCharacters.isLegalText(data)) {
            throw new IllegalArgumentException("A processing instruction cannot hold that character");
        }
        if (data.contains("?>")) {
            throw new IllegalArgumentException("A processing instruction cannot hold its own end marker");
        }
    }

    @Override
    public String getValue() {
        return data;
    }

    // ASCII comparison on purpose: no other character folds to x, m or l, and a locale-free check
    // keeps the rule exact.
    private static boolean isXmlInAnyCase(String target) {
        return target.length() == 3
                && (target.charAt(0) | 0x20) == 'x'
                && (target.charAt(1) | 0x20) == 'm'
                && (target.charAt(2) | 0x20) == 'l';
    }
}
