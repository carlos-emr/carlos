/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

/**
 * A node that can sit in an element's or a document's content: an element, text, CDATA, a comment
 * or a processing instruction.
 *
 * <p>The four leaf kinds are immutable records, so two leaves with the same text are equal and one
 * leaf may sit in several places. Content is found by index or by identity, never by
 * {@code equals}.
 *
 * @since 2026-12-21
 */
public sealed interface XmlContent permits XmlElement, XmlText, XmlCdata, XmlComment, XmlProcessingInstruction {

    /**
     * @return for an element, the text of all its descendant text and CDATA nodes in document
     *         order; for a leaf, its text or data
     */
    String getValue();
}
