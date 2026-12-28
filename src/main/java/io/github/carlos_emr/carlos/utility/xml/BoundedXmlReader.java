/*
 * SPDX-FileCopyrightText: 2026 CARLOS Contributors
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import java.io.IOException;
import java.io.Reader;
import java.util.Objects;

/**
 * Counts the decoded document before StAX can normalize line ends or discard markup.
 * Reader's single-character and skip implementations both use our bulk read.
 *
 * @since 2026-12-28
 */
final class BoundedXmlReader extends Reader {
    private final Reader input;
    private final XmlLimits limits;
    private final AttributeGuard guard = new AttributeGuard();
    private long characters;
    private boolean closed;

    BoundedXmlReader(Reader input, XmlLimits limits) {
        this.input = input;
        this.limits = limits;
    }

    @Override
    public int read(char[] buffer, int offset, int length) throws IOException {
        Objects.checkFromIndexSize(offset, length, buffer.length);
        if (closed) throw new IOException("XML input closed");
        if (length == 0) return 0;
        long remaining = limits.characters() - characters;
        int count = input.read(buffer, offset, Math.clamp(remaining, 1, length));
        if (count <= 0) return count;
        characters = Math.addExact(characters, count);
        if (characters > limits.characters()) throw limit("XML document length exceeded");
        guard.accept(buffer, offset, offset + count);
        return count;
    }

    @Override
    public void close() throws IOException {
        if (!closed) {
            closed = true;
            input.close();
        }
    }

    private static IOException limit(String message) {
        return new IOException(new XmlLimitException(message));
    }

    /**
     * StAX allocates attribute values before START_ELEMENT. Bound that allocation
     * while streaming, without buffering or interpreting XML names or values.
     * Count a lower bound on normalized length (one unit per reference or CR pair).
     * The event check enforces the exact parsed length, including surrogate pairs.
     * DTDs are denied by the parser, so only comments and CDATA can follow &lt;!.
     */
    private final class AttributeGuard {
        private enum State { TEXT, OPEN, DECLARATION, COMMENT_OPEN, COMMENT, CDATA, PI, TAG, VALUE, REFERENCE }

        private State state = State.TEXT;
        private char previous;
        private char beforePrevious;
        private char quote;
        private long units;
        private long attributes;

        void accept(char[] chars, int offset, int end) throws IOException {
            while (offset < end) {
                if (state == State.TEXT) {
                    while (offset < end && chars[offset] != '<') offset++;
                    if (offset == end) return;
                }
                accept(chars[offset++]);
            }
        }

        private void accept(char c) throws IOException {
            switch (state) {
                // The bulk scan skips everything before the next opening bracket.
                case TEXT -> state = State.OPEN;
                case OPEN -> {
                    attributes = 0;
                    state = switch (c) {
                        case '?' -> State.PI;
                        case '!' -> State.DECLARATION;
                        default -> State.TAG;
                    };
                }
                case DECLARATION -> state = c == '-' ? State.COMMENT_OPEN : State.CDATA;
                // The opening dashes cannot also close the comment. <!--> and <!---> are still
                // open, and leaving early would let the guard and the parser disagree on markup.
                case COMMENT_OPEN -> {
                    state = State.COMMENT;
                    previous = 0;
                    return;
                }
                case COMMENT -> state = c == '>' && previous == '-' && beforePrevious == '-' ? State.TEXT : State.COMMENT;
                case CDATA -> state = c == '>' && previous == ']' && beforePrevious == ']' ? State.TEXT : State.CDATA;
                case PI -> state = c == '>' && previous == '?' ? State.TEXT : State.PI;
                case TAG -> acceptTag(c);
                case VALUE -> acceptValue(c);
                case REFERENCE -> state = c == ';' ? State.VALUE : State.REFERENCE;
                default -> throw new IllegalStateException("Unexpected XML attribute scanner state");
            }
            beforePrevious = previous;
            previous = c;
        }

        private void acceptTag(char c) throws IOException {
            if (c == '>') {
                state = State.TEXT;
            } else if (c == '"' || c == '\'') {
                attributes = Math.incrementExact(attributes);
                if (attributes > limits.attributes()) throw limit("XML attribute count exceeded");
                quote = c;
                units = 0;
                state = State.VALUE;
            }
        }

        private void acceptValue(char c) throws IOException {
            if (c == quote) {
                state = State.TAG;
            } else if (previous != '\r' || c != '\n' && c != '\u0085') {
                if (c == '&') state = State.REFERENCE;
                units = Math.incrementExact(units);
                if (units > limits.attributeSize()) throw limit("XML attribute length exceeded");
            }
        }
    }
}
