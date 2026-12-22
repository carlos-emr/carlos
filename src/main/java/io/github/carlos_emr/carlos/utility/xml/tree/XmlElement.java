/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * A mutable XML element: a name in a namespace, namespace declarations, attributes in the order
 * they were set, and content in document order.
 *
 * <p>An element sits in at most one parent, an element or a document. Adding one that already
 * has a parent throws {@link IllegalArgumentException}; {@link #detach()} it first. Leaf content
 * holds no parent. Every list returned is an unmodifiable snapshot.
 *
 * <p>Names are looked up as follows:
 * <ul>
 * <li>The one-argument child lookups ({@link #getChild(String)}, {@link #getChildren(String)},
 *     {@link #getChildText(String)}, {@link #removeChildren(String)}) see only direct children in
 *     no namespace.</li>
 * <li>{@link #getDescendants(String)} sees every descendant of that name in any namespace.</li>
 * <li>The two-argument forms compare the namespace URI, never the prefix.</li>
 * <li>A {@code null} name matches every name, and a {@code null} namespace argument means
 *     {@link XmlNamespace#NONE}.</li>
 * </ul>
 *
 * <p>A prefix is bound to one URI per element: its namespace, its declarations and its
 * attributes' namespaces cannot disagree, and a change that would make them disagree throws
 * {@link IllegalArgumentException}.
 *
 * <p>Not thread-safe. Never keep an element in a static field or in a shared (singleton) object.
 *
 * @since 2026-12-21
 */
public final class XmlElement implements XmlContent {

    private final String name;
    private XmlNamespace namespace;
    private final List<XmlNamespace> declarations = new ArrayList<>();
    private final List<XmlAttribute> attributes = new ArrayList<>();
    private final List<XmlContent> content = new ArrayList<>();
    /** The {@link XmlElement} or {@link XmlDocument} this element sits in, or {@code null}. */
    private Object parent;

    /**
     * Creates an element in no namespace.
     *
     * @param name the local name, an NCName
     * @throws IllegalArgumentException when {@code name} is {@code null} or not an NCName
     */
    public XmlElement(String name) {
        this(name, XmlNamespace.NONE);
    }

    /**
     * Creates an element.
     *
     * @param name the local name, an NCName
     * @param namespace the namespace; {@code null} means {@link XmlNamespace#NONE}
     * @throws IllegalArgumentException when {@code name} is {@code null} or not an NCName
     */
    public XmlElement(String name, XmlNamespace namespace) {
        if (!XmlCharacters.isNcName(name)) {
            throw new IllegalArgumentException("An element name must be an XML name without a colon");
        }
        this.name = name;
        this.namespace = canonicalize(namespace);
    }

    /**
     * Creates an element in the namespace {@code XmlNamespace.of(prefix, uri)}.
     *
     * @param name the local name, an NCName
     * @param prefix the prefix; {@code null} or empty for the default namespace
     * @param uri the namespace URI
     * @throws IllegalArgumentException when the name or the namespace is not legal
     */
    public XmlElement(String name, String prefix, String uri) {
        this(name, XmlNamespace.of(prefix, uri));
    }

    /** @return the local name */
    public String getName() {
        return name;
    }

    /** @return {@code prefix:name}, or the name alone when the namespace has no prefix */
    public String getQualifiedName() {
        return namespace.prefix().isEmpty() ? name : namespace.prefix() + ':' + name;
    }

    /** @return the namespace; {@link XmlNamespace#NONE} for none */
    public XmlNamespace getNamespace() {
        return namespace;
    }

    /** @return the namespace URI; empty for no namespace */
    public String getNamespaceURI() {
        return namespace.uri();
    }

    /**
     * @param newNamespace the namespace; {@code null} means {@link XmlNamespace#NONE}
     * @return this element
     * @throws IllegalArgumentException when a declaration or an attribute of this element binds
     *         the namespace's prefix to another URI
     */
    public XmlElement setNamespace(XmlNamespace newNamespace) {
        XmlNamespace checked = canonicalize(newNamespace);
        for (XmlNamespace declaration : declarations) {
            refuseSecondUri(declaration, checked);
        }
        refuseSecondUriFromAttributes(checked);
        this.namespace = checked;
        return this;
    }

    private static XmlNamespace canonicalize(XmlNamespace namespace) {
        if (namespace == null || namespace.equals(XmlNamespace.NONE)) {
            return XmlNamespace.NONE;
        }
        return namespace.equals(XmlNamespace.XML) ? XmlNamespace.XML : namespace;
    }

    /**
     * Records a namespace binding on this element. The writer decides what is written: a binding
     * already in scope, and the {@code xml} prefix, are not.
     *
     * @param declaration the binding
     * @return {@code true} when recorded, {@code false} when this exact binding was already declared
     * @throws NullPointerException when {@code declaration} is {@code null}
     * @throws IllegalArgumentException when this element's namespace, one of its declarations or
     *         one of its attributes binds the prefix to another URI
     */
    public boolean addNamespaceDeclaration(XmlNamespace declaration) {
        Objects.requireNonNull(declaration, "A namespace declaration cannot be null");
        refuseSecondUri(namespace, declaration);
        for (XmlNamespace existing : declarations) {
            if (existing.equals(declaration)) {
                return false;
            }
            refuseSecondUri(existing, declaration);
        }
        refuseSecondUriFromAttributes(declaration);
        declarations.add(declaration);
        return true;
    }

    /**
     * @return this element's namespace first, then every other binding in scope (from this
     *         element and its ancestors: namespaces, declarations and attribute namespaces, the
     *         nearest winning) ordered by prefix, including {@code xml} and, when no default
     *         namespace is bound, {@link XmlNamespace#NONE}
     */
    public List<XmlNamespace> getNamespacesInScope() {
        Map<String, XmlNamespace> inScope = new TreeMap<>();
        for (XmlElement element = this; element != null; element = element.parentElement()) {
            inScope.putIfAbsent(element.namespace.prefix(), element.namespace);
            for (XmlNamespace declaration : element.declarations) {
                inScope.putIfAbsent(declaration.prefix(), declaration);
            }
            for (XmlAttribute attribute : element.attributes) {
                if (!attribute.getNamespace().prefix().isEmpty()) {
                    inScope.putIfAbsent(attribute.getNamespace().prefix(), attribute.getNamespace());
                }
            }
        }
        inScope.putIfAbsent(XmlNamespace.XML.prefix(), XmlNamespace.XML);
        inScope.putIfAbsent(XmlNamespace.NONE.prefix(), XmlNamespace.NONE);
        List<XmlNamespace> result = new ArrayList<>(inScope.size());
        result.add(namespace);
        for (XmlNamespace binding : inScope.values()) {
            if (!binding.prefix().equals(namespace.prefix())) {
                result.add(binding);
            }
        }
        return Collections.unmodifiableList(result);
    }

    /** @return the attributes in order; namespace declarations are never among them */
    public List<XmlAttribute> getAttributes() {
        return List.copyOf(attributes);
    }

    /**
     * @param attributeName a local name; {@code null} finds nothing
     * @return the attribute of that name in no namespace, or {@code null}; a prefixed attribute is
     *         not found by its local name
     */
    public XmlAttribute getAttribute(String attributeName) {
        int index = attributeName == null ? -1 : indexOfAttribute(attributeName, "");
        return index < 0 ? null : attributes.get(index);
    }

    /**
     * @param attributeName a local name
     * @return the value of the attribute of that name in no namespace, or {@code null} when absent
     */
    public String getAttributeValue(String attributeName) {
        return getAttributeValue(attributeName, null);
    }

    /**
     * @param attributeName a local name
     * @param defaultValue what to return when the attribute is absent
     * @return the value of the attribute of that name in no namespace, or {@code defaultValue}
     */
    public String getAttributeValue(String attributeName, String defaultValue) {
        XmlAttribute attribute = getAttribute(attributeName);
        return attribute == null ? defaultValue : attribute.getValue();
    }

    /**
     * Sets an attribute in no namespace, in place when one of that name exists, else at the end.
     *
     * @param attributeName the name, an NCName other than {@code xmlns}
     * @param value the value
     * @return this element
     * @throws NullPointerException when {@code attributeName} is {@code null}, or {@code value}
     *         is {@code null} and the name is legal
     * @throws IllegalArgumentException when the name or value is not legal XML; an illegal name is
     *         reported before a {@code null} value
     */
    public XmlElement setAttribute(String attributeName, String value) {
        XmlAttribute attribute = new XmlAttribute(attributeName, value);
        int index = indexOfAttribute(attributeName, "");
        if (index >= 0) {
            attributes.set(index, attribute);
        } else {
            attributes.add(attribute);
        }
        return this;
    }

    /**
     * Sets an attribute in place of the one with the same local name and namespace URI, whatever
     * its prefix, else at the end.
     *
     * @param attribute the attribute
     * @return this element
     * @throws NullPointerException when {@code attribute} is {@code null}
     * @throws IllegalArgumentException when this element's namespace, a declaration or an existing
     *         attribute binds the attribute's prefix to another URI
     */
    public XmlElement setAttribute(XmlAttribute attribute) {
        Objects.requireNonNull(attribute, "An attribute cannot be null");
        XmlNamespace attributeNamespace = attribute.getNamespace();
        if (!attributeNamespace.prefix().isEmpty()) {
            refuseSecondUri(namespace, attributeNamespace);
            for (XmlNamespace declaration : declarations) {
                refuseSecondUri(declaration, attributeNamespace);
            }
            refuseSecondUriFromAttributes(attributeNamespace);
        }
        int index = indexOfAttribute(attribute.getName(), attributeNamespace.uri());
        if (index >= 0) {
            attributes.set(index, attribute);
        } else {
            attributes.add(attribute);
        }
        return this;
    }

    /**
     * @param attributeName a local name; {@code null} removes nothing
     * @return whether an attribute of that name in no namespace was removed
     */
    public boolean removeAttribute(String attributeName) {
        int index = attributeName == null ? -1 : indexOfAttribute(attributeName, "");
        if (index < 0) {
            return false;
        }
        attributes.remove(index);
        return true;
    }

    /** @return the content in document order */
    public List<XmlContent> getContent() {
        return List.copyOf(content);
    }

    /** @return how many nodes the content holds */
    public int getContentSize() {
        return content.size();
    }

    /**
     * @param index a position in the content
     * @return the node at {@code index}
     * @throws IndexOutOfBoundsException when there is no such position
     */
    public XmlContent getContent(int index) {
        return content.get(index);
    }

    /**
     * Adds a node at the end of the content.
     *
     * @param child the node
     * @return this element
     * @throws NullPointerException when {@code child} is {@code null}
     * @throws IllegalArgumentException when {@code child} is an element that has a parent, or is
     *         this element or one of its ancestors
     */
    public XmlElement addContent(XmlContent child) {
        checkAddable(child);
        content.add(child);
        adopt(child);
        return this;
    }

    /**
     * Inserts nodes at a position of the content: all of them, or none when one cannot be added.
     *
     * @param index the position, from 0 to {@link #getContentSize()}
     * @param children the nodes, in order
     * @return this element
     * @throws NullPointerException when {@code children} or one of them is {@code null}
     * @throws IndexOutOfBoundsException when {@code index} is not a position of the content
     * @throws IllegalArgumentException when one of them could not be added by
     *         {@link #addContent(XmlContent)}, or the same element is listed twice
     */
    public XmlElement addContent(int index, Collection<? extends XmlContent> children) {
        Objects.requireNonNull(children, "Cannot add a null collection");
        List<XmlContent> added = new ArrayList<>(children);
        if (index < 0 || index > content.size()) {
            throw new IndexOutOfBoundsException("Index: " + index + " Size: " + content.size());
        }
        Set<XmlElement> elements = Collections.newSetFromMap(new IdentityHashMap<>());
        for (XmlContent child : added) {
            checkAddable(child);
            if (child instanceof XmlElement element && !elements.add(element)) {
                throw new IllegalArgumentException("The same element cannot be added twice");
            }
        }
        content.addAll(index, added);
        for (XmlContent child : added) {
            adopt(child);
        }
        return this;
    }

    /**
     * @param index a position in the content
     * @return the node removed from {@code index}; an element is free to be added elsewhere
     * @throws IndexOutOfBoundsException when there is no such position
     */
    public XmlContent removeContent(int index) {
        XmlContent removed = content.remove(index);
        release(removed);
        return removed;
    }

    /**
     * Removes all content, then adds {@code child}. When {@code child} cannot be added the element
     * is left empty.
     *
     * @param child the node; may be a current child of this element
     * @return this element
     * @throws NullPointerException when {@code child} is {@code null}
     * @throws IllegalArgumentException as {@link #addContent(XmlContent)}
     */
    public XmlElement setContent(XmlContent child) {
        clearContent();
        return addContent(child);
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @return whether any direct child element of that name in no namespace was removed
     */
    public boolean removeChildren(String childName) {
        boolean removed = false;
        for (Iterator<XmlContent> iterator = content.iterator(); iterator.hasNext();) {
            if (iterator.next() instanceof XmlElement child && child.matches(childName, "")) {
                iterator.remove();
                child.parent = null;
                removed = true;
            }
        }
        return removed;
    }

    /**
     * Removes this element from its parent element or document. Does nothing when it has none.
     *
     * @return this element
     */
    public XmlElement detach() {
        if (parent instanceof XmlElement element) {
            element.removeChild(this);
        } else if (parent instanceof XmlDocument document) {
            document.removeRoot(this);
        }
        parent = null;
        return this;
    }

    /** @return every direct child element, in any namespace */
    public List<XmlElement> getChildren() {
        List<XmlElement> children = new ArrayList<>();
        for (XmlContent child : content) {
            if (child instanceof XmlElement element) {
                children.add(element);
            }
        }
        return Collections.unmodifiableList(children);
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @return the direct child elements of that name in no namespace
     */
    public List<XmlElement> getChildren(String childName) {
        return getChildren(childName, XmlNamespace.NONE);
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @param childNamespace the namespace whose URI the children must have; {@code null} means none
     * @return the direct child elements of that name and namespace URI
     */
    public List<XmlElement> getChildren(String childName, XmlNamespace childNamespace) {
        String uri = uriOf(childNamespace);
        List<XmlElement> children = new ArrayList<>();
        for (XmlContent child : content) {
            if (child instanceof XmlElement element && element.matches(childName, uri)) {
                children.add(element);
            }
        }
        return Collections.unmodifiableList(children);
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @return the first direct child element of that name in no namespace, or {@code null}
     */
    public XmlElement getChild(String childName) {
        return getChild(childName, XmlNamespace.NONE);
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @param childNamespace the namespace whose URI the child must have; {@code null} means none
     * @return the first direct child element of that name and namespace URI, or {@code null}
     */
    public XmlElement getChild(String childName, XmlNamespace childNamespace) {
        String uri = uriOf(childNamespace);
        for (XmlContent child : content) {
            if (child instanceof XmlElement element && element.matches(childName, uri)) {
                return element;
            }
        }
        return null;
    }

    /**
     * @param descendantName a local name; {@code null} matches every name
     * @return every descendant element of that name, in any namespace, in document order; never
     *         this element
     */
    public List<XmlElement> getDescendants(String descendantName) {
        List<XmlElement> found = new ArrayList<>();
        collectDescendants(descendantName, null, found);
        return Collections.unmodifiableList(found);
    }

    /**
     * @param descendantName a local name; {@code null} matches every name
     * @param descendantNamespace the namespace whose URI they must have; {@code null} means none
     * @return every descendant element of that name and namespace URI, in document order
     */
    public List<XmlElement> getDescendants(String descendantName, XmlNamespace descendantNamespace) {
        List<XmlElement> found = new ArrayList<>();
        collectDescendants(descendantName, uriOf(descendantNamespace), found);
        return Collections.unmodifiableList(found);
    }

    /** @return the direct text and CDATA children joined; empty when there are none */
    public String getText() {
        StringBuilder text = new StringBuilder();
        for (XmlContent child : content) {
            if (child instanceof XmlText leaf) {
                text.append(leaf.text());
            } else if (child instanceof XmlCdata leaf) {
                text.append(leaf.text());
            }
        }
        return text.toString();
    }

    /** @return {@link #getText()} trimmed by {@link String#trim()} */
    public String getTextTrim() {
        return getText().trim();
    }

    /**
     * Removes all content, then adds one {@link XmlText} unless {@code text} is {@code null}. When
     * the text is refused the element is left empty.
     *
     * @param text the text, or {@code null} for no content
     * @return this element
     * @throws IllegalArgumentException when {@code text} holds a character XML 1.0 does not allow
     */
    public XmlElement setText(String text) {
        clearContent();
        if (text != null) {
            content.add(new XmlText(text));
        }
        return this;
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @return the text of the first direct child of that name in no namespace, or {@code null}
     *         when there is none
     */
    public String getChildText(String childName) {
        XmlElement child = getChild(childName);
        return child == null ? null : child.getText();
    }

    /**
     * @param childName a local name; {@code null} matches every name
     * @return the trimmed text of the first direct child of that name in no namespace, or
     *         {@code null} when there is none
     */
    public String getChildTextTrim(String childName) {
        XmlElement child = getChild(childName);
        return child == null ? null : child.getTextTrim();
    }

    @Override
    public String getValue() {
        StringBuilder value = new StringBuilder();
        appendValue(value);
        return value.toString();
    }

    /**
     * @param format how to write the element
     * @return this element and its content as XML text, with no declaration and no trailing line
     *         break; every namespace binding it needs is declared, whatever its ancestors declare
     * @throws NullPointerException when {@code format} is {@code null}
     */
    public String toXml(XmlFormat format) {
        return XmlTreeWriter.write(this, format);
    }

    List<XmlNamespace> declarationList() {
        return Collections.unmodifiableList(declarations);
    }

    List<XmlAttribute> attributeList() {
        return Collections.unmodifiableList(attributes);
    }

    List<XmlContent> contentList() {
        return Collections.unmodifiableList(content);
    }

    /** @throws IllegalArgumentException when this element already sits in an element or document */
    void checkFree() {
        if (parent != null) {
            throw new IllegalArgumentException("The element already has a parent; detach it first");
        }
    }

    void attachTo(XmlDocument document) {
        parent = document;
    }

    void releaseFromDocument() {
        parent = null;
    }

    private XmlElement parentElement() {
        return parent instanceof XmlElement element ? element : null;
    }

    private void checkAddable(XmlContent child) {
        Objects.requireNonNull(child, "Cannot add null content");
        if (child instanceof XmlElement element) {
            element.checkFree();
            for (XmlElement ancestor = this; ancestor != null; ancestor = ancestor.parentElement()) {
                if (ancestor == element) {
                    throw new IllegalArgumentException("An element cannot be added to itself or below itself");
                }
            }
        }
    }

    private void adopt(XmlContent child) {
        if (child instanceof XmlElement element) {
            element.parent = this;
        }
    }

    private static void release(XmlContent child) {
        if (child instanceof XmlElement element) {
            element.parent = null;
        }
    }

    private void clearContent() {
        for (XmlContent child : content) {
            release(child);
        }
        content.clear();
    }

    private void removeChild(XmlElement child) {
        for (int i = 0; i < content.size(); i++) {
            if (content.get(i) == child) {
                content.remove(i);
                return;
            }
        }
    }

    private boolean matches(String wantedName, String wantedUri) {
        return (wantedName == null || name.equals(wantedName)) && (wantedUri == null || namespace.uri().equals(wantedUri));
    }

    private void collectDescendants(String wantedName, String wantedUri, List<XmlElement> found) {
        for (XmlContent child : content) {
            if (child instanceof XmlElement element) {
                if (element.matches(wantedName, wantedUri)) {
                    found.add(element);
                }
                element.collectDescendants(wantedName, wantedUri, found);
            }
        }
    }

    private void appendValue(StringBuilder value) {
        for (XmlContent child : content) {
            if (child instanceof XmlText leaf) {
                value.append(leaf.text());
            } else if (child instanceof XmlCdata leaf) {
                value.append(leaf.text());
            } else if (child instanceof XmlElement element) {
                element.appendValue(value);
            }
        }
    }

    private int indexOfAttribute(String attributeName, String uri) {
        for (int i = 0; i < attributes.size(); i++) {
            XmlAttribute attribute = attributes.get(i);
            if (attribute.getName().equals(attributeName) && attribute.getNamespace().uri().equals(uri)) {
                return i;
            }
        }
        return -1;
    }

    private static String uriOf(XmlNamespace wanted) {
        return wanted == null ? "" : wanted.uri();
    }

    /** Refuses {@code candidate} when an attribute in a namespace binds its prefix to another URI. */
    private void refuseSecondUriFromAttributes(XmlNamespace candidate) {
        for (XmlAttribute attribute : attributes) {
            // An attribute without a prefix is in no namespace and binds nothing, not even "".
            if (!attribute.getNamespace().prefix().isEmpty()) {
                refuseSecondUri(attribute.getNamespace(), candidate);
            }
        }
    }

    /** Refuses {@code candidate} when {@code bound} gives its prefix another URI. */
    private static void refuseSecondUri(XmlNamespace bound, XmlNamespace candidate) {
        if (bound.prefix().equals(candidate.prefix()) && !bound.uri().equals(candidate.uri())) {
            throw new IllegalArgumentException("The namespace prefix is already bound to another URI on this element");
        }
    }
}
