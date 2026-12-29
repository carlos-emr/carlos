/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import java.io.IOException;
import java.io.Reader;
import java.util.regex.Pattern;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.util.StreamReaderDelegate;

/**
 * Checks each StAX event once, before returning it to the caller. Only the open
 * elements need child counters. Text lengths are in decoded UTF-16 code units.
 *
 * @since 2026-12-28
 */
final class BoundedXmlStreamReader extends StreamReaderDelegate implements BoundedXmlInputFactory.ReaderHandle {
    // JDK StAX exposes no separate diagnostic code. Match only the initial code
    // (attributes, XML name/namespace length, depth), never names from the input
    // embedded in a localized syntax error. DTD denial (00010008) is a bad request.
    private static final Pattern JDK_LIMIT = Pattern.compile(
            "(?:ParseError at \\[row,col\\]:\\[-?\\d+,-?\\d+\\]\\RMessage: )?JAXP0001000[256]\\b");

    private final XmlLimits limits;
    private final Reader source;
    private final long[] children;
    private int depth;
    private long elements;
    private long text;
    private XMLStreamException failure;

    BoundedXmlStreamReader(XMLStreamReader reader, XmlLimits limits) {
        this(reader, limits, null);
    }

    BoundedXmlStreamReader(XMLStreamReader reader, XmlLimits limits, Reader source) {
        super(reader);
        this.limits = limits;
        this.source = source;
        children = new long[limits.depth()];
    }

    /** Preserve document limits wrapped by the decoder or reported by the JDK parser. */
    static XMLStreamException classify(XMLStreamException exception) {
        Throwable current = exception;
        for (int i = 0; current != null && i < 16; i++) {
            if (current instanceof XmlLimitException limit) {
                return limit;
            }
            if (current instanceof XMLStreamException xml) {
                String message = xml.getMessage();
                if (message != null && JDK_LIMIT.matcher(message).lookingAt()) {
                    return new XmlLimitException("JDK XML processing limit exceeded", exception);
                }
                if (xml.getNestedException() != null) {
                    current = xml.getNestedException();
                    continue;
                }
            }
            current = current.getCause();
        }
        return exception;
    }

    @Override
    public int next() throws XMLStreamException {
        if (failure != null) {
            throw failure;
        }
        try {
            int event = super.next();
            switch (event) {
                case START_ELEMENT -> startElement();
                case END_ELEMENT -> {
                    depth--;
                    text = 0;
                }
                case CHARACTERS, SPACE, CDATA -> countText(getTextLength());
                case ENTITY_REFERENCE -> {
                    String replacement = getText();
                    if (replacement == null) {
                        throw new XMLStreamException("Unresolved XML entity", getLocation());
                    }
                    countText(replacement.length());
                }
                default -> { /* Comments and processing instructions do not reset the text budget. */ }
            }
            return event;
        } catch (XMLStreamException exception) {
            // A failed event has already moved the delegate. Never resume past it.
            failure = classify(exception);
            throw failure;
        }
    }

    private void startElement() throws XmlLimitException {
        if (depth >= children.length) {
            throw new XmlLimitException("XML element depth exceeded");
        }
        elements = Math.incrementExact(elements);
        if (elements > limits.elements()) {
            throw new XmlLimitException("XML element count exceeded");
        }
        if (depth > 0) {
            int parent = depth - 1;
            children[parent] = Math.incrementExact(children[parent]);
            if (children[parent] > limits.children()) {
                throw new XmlLimitException("XML child count exceeded");
            }
        }
        // StAX reports namespace declarations separately, including xmlns=""
        // whose URI the JDK represents as null.
        int attributes = getAttributeCount();
        int namespaces = getNamespaceCount();
        if (Math.addExact((long) attributes, namespaces) > limits.attributes()) {
            throw new XmlLimitException("XML attribute count exceeded");
        }
        for (int i = 0; i < attributes; i++) {
            checkAttribute(getAttributeValue(i));
        }
        for (int i = 0; i < namespaces; i++) {
            checkAttribute(getNamespaceURI(i));
        }
        children[depth++] = 0;
        text = 0;
    }

    private void checkAttribute(String value) throws XmlLimitException {
        if (value != null && value.length() > limits.attributeSize()) {
            throw new XmlLimitException("XML attribute length exceeded");
        }
    }

    private void countText(int length) throws XmlLimitException {
        text = Math.addExact(text, length);
        if (text > limits.text()) {
            throw new XmlLimitException("XML text length exceeded");
        }
    }

    /** Even whitespace skipped by StAX convenience methods consumes the text budget. */
    @Override
    public int nextTag() throws XMLStreamException {
        while (hasNext()) {
            int event = next();
            if (event == START_ELEMENT || event == END_ELEMENT) {
                return event;
            }
            if (event != COMMENT && event != PROCESSING_INSTRUCTION && event != SPACE
                    && !((event == CHARACTERS || event == CDATA) && isWhiteSpace())) {
                break;
            }
        }
        throw new XMLStreamException("Expected an XML start or end tag", getLocation());
    }

    /** Accumulate only checked text and leave the reader positioned on the end tag. */
    @Override
    public String getElementText() throws XMLStreamException {
        if (!isStartElement()) {
            throw new XMLStreamException("Expected an XML start tag", getLocation());
        }
        var value = new StringBuilder();
        while (hasNext()) {
            switch (next()) {
                case END_ELEMENT -> {
                    return value.toString();
                }
                case CHARACTERS, SPACE, CDATA -> value.append(getTextCharacters(), getTextStart(), getTextLength());
                case ENTITY_REFERENCE -> value.append(getText());
                case COMMENT, PROCESSING_INSTRUCTION -> { /* No text content. */ }
                default -> throw new XMLStreamException("Expected text-only XML content", getLocation());
            }
        }
        throw new XMLStreamException("Expected an XML end tag", getLocation());
    }

    @Override
    public void close() throws XMLStreamException {
        // StAX does not guarantee that closing the parser closes its input.
        try (source) {
            super.close();
        } catch (IOException exception) {
            throw new XMLStreamException(exception);
        }
    }
}
