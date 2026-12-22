/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * An XML document: comments, processing instructions, white space and at most one root element,
 * in order.
 *
 * <p>Outside the root element, text may hold only space, TAB, CR and LF (as the old tree allowed);
 * {@link #toXml(XmlFormat)} writes it verbatim in raw output and leaves it out of pretty output. The
 * parser never builds it. CDATA cannot sit outside the root element. The XML declaration and the
 * encoding the source declared are not kept: {@link #toXml(XmlFormat)} always writes
 * {@code <?xml version="1.0" encoding="UTF-8"?>}.
 *
 * <p>As in the old tree, {@link #getContent()} needs a root element: a document without one can be
 * written and emptied, but its content cannot be listed.
 *
 * <p>Not thread-safe. Never keep a document in a static field or in a shared (singleton) object.
 *
 * @since 2026-12-21
 */
public final class XmlDocument {

    private final List<XmlContent> content = new ArrayList<>();

    /** Creates a document with no content. */
    public XmlDocument() {
    }

    /**
     * Creates a document whose only content is {@code root}.
     *
     * @param root the root element; {@code null} gives a document with no content, as
     *        {@link #XmlDocument()} does
     * @throws IllegalArgumentException when {@code root} already has a parent
     */
    public XmlDocument(XmlElement root) {
        if (root != null) {
            setRootElement(root);
        }
    }

    /**
     * @return the root element
     * @throws IllegalStateException when the document has none
     */
    public XmlElement getRootElement() {
        int index = rootIndex();
        if (index < 0) {
            throw new IllegalStateException("Root element not set");
        }
        return (XmlElement) content.get(index);
    }

    /**
     * Puts {@code root} in place of the current root element, or at the end when there is none.
     * The old root is free to be added elsewhere.
     *
     * @param root the new root element
     * @return this document
     * @throws NullPointerException when {@code root} is {@code null}
     * @throws IllegalArgumentException when {@code root} already has a parent
     */
    public XmlDocument setRootElement(XmlElement root) {
        Objects.requireNonNull(root, "A document root cannot be null");
        root.checkFree();
        int index = rootIndex();
        if (index < 0) {
            content.add(root);
        } else {
            ((XmlElement) content.set(index, root)).releaseFromDocument();
        }
        root.attachTo(this);
        return this;
    }

    /**
     * Removes the root element, leaving the rest of the content.
     *
     * @return the removed root, free to be added elsewhere, or {@code null} when there was none
     */
    public XmlElement detachRootElement() {
        int index = rootIndex();
        if (index < 0) {
            return null;
        }
        XmlElement root = (XmlElement) content.remove(index);
        root.releaseFromDocument();
        return root;
    }

    /**
     * @return the content in document order
     * @throws IllegalStateException when the document has no root element, whatever else it holds
     */
    public List<XmlContent> getContent() {
        if (rootIndex() < 0) {
            throw new IllegalStateException("Root element not set");
        }
        return List.copyOf(content);
    }

    /**
     * Adds a node at the end of the content.
     *
     * @param node a comment, a processing instruction, text made only of space, TAB, CR and LF
     *        (empty included), or the root element
     * @return this document
     * @throws NullPointerException when {@code node} is {@code null}
     * @throws IllegalArgumentException when {@code node} is CDATA, text holding any other
     *         character, or an element while the document has a root or while the element has a
     *         parent
     */
    public XmlDocument addContent(XmlContent node) {
        Objects.requireNonNull(node, "Cannot add null content");
        if (node instanceof XmlCdata) {
            throw new IllegalArgumentException("CDATA cannot sit outside the root element");
        }
        if (node instanceof XmlText text && !isWhiteSpace(text.text())) {
            throw new IllegalArgumentException("Only white space can sit outside the root element");
        }
        if (node instanceof XmlElement element) {
            if (rootIndex() >= 0) {
                throw new IllegalArgumentException("A document has only one root element");
            }
            element.checkFree();
            element.attachTo(this);
        }
        content.add(node);
        return this;
    }

    /**
     * Removes all content.
     *
     * @return what was removed, in order; a removed root is free to be added elsewhere
     */
    public List<XmlContent> removeContent() {
        List<XmlContent> removed = List.copyOf(content);
        content.clear();
        for (XmlContent node : removed) {
            if (node instanceof XmlElement element) {
                element.releaseFromDocument();
            }
        }
        return removed;
    }

    /**
     * @param format how to write the document
     * @return the XML declaration, a CRLF, then the content as XML text
     * @throws NullPointerException when {@code format} is {@code null}
     */
    public String toXml(XmlFormat format) {
        return XmlTreeWriter.write(this, format);
    }

    List<XmlContent> contentList() {
        return Collections.unmodifiableList(content);
    }

    /** Removes {@code root}, found by identity; called by {@link XmlElement#detach()}. */
    void removeRoot(XmlElement root) {
        for (int i = 0; i < content.size(); i++) {
            if (content.get(i) == root) {
                content.remove(i);
                return;
            }
        }
    }

    /** XML white space only (space, TAB, CR, LF); the empty string counts. */
    private static boolean isWhiteSpace(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != ' ' && c != '\t' && c != '\r' && c != '\n') {
                return false;
            }
        }
        return true;
    }

    private int rootIndex() {
        for (int i = 0; i < content.size(); i++) {
            if (content.get(i) instanceof XmlElement) {
                return i;
            }
        }
        return -1;
    }
}
