/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import javax.xml.transform.Result;

/**
 * The only code that turns a tree into text. Its output is part of what CARLOS stores, downloads
 * and sends: flowsheets, report templates and a SOAP request are compared byte for byte with what
 * the previous writer produced, so every rule below is a compatibility contract, not a style.
 *
 * <ul>
 * <li>A document starts with {@code <?xml version="1.0" encoding="UTF-8"?>} and CRLF whatever the
 *     source declared. Raw output puts nothing between top-level nodes and one CRLF after the
 *     last; pretty output puts CRLF after each.</li>
 * <li>A start tag holds the element's own namespace declaration first (unless that binding is
 *     already in scope), then every other binding the element declares or its attributes need and
 *     the scope lacks, ordered by prefix; then the attributes in list order. {@code xml} is never
 *     declared.</li>
 * <li>An element without content is {@code <a />}, or {@code <a></a>} when expanded.</li>
 * <li>Text escapes {@code < > &}, writes LF as CRLF and CR as {@code &#xD;}. Attribute values also
 *     escape {@code "}, LF, CR and TAB as references. Characters above U+FFFF are written as
 *     {@code &#x...;} in lower-case hex unless the format keeps them literal. CDATA, comments and
 *     processing instructions are written verbatim.</li>
 * <li>Pretty output indents two spaces per level with CRLF. Consecutive text and CDATA nodes form
 *     a run, trimmed of XML white space at its two ends only; a run that is the only remaining
 *     content stays on the element's line, otherwise every run and node gets its own line.
 *     {@code xml:space="preserve"} switches an element's content to raw output and
 *     {@code xml:space="default"} switches it back.</li>
 * <li>The TrAX processing instructions {@code javax.xml.transform.disable-output-escaping} and
 *     {@code javax.xml.transform.enable-output-escaping} ({@link Result#PI_DISABLE_OUTPUT_ESCAPING},
 *     {@link Result#PI_ENABLE_OUTPUT_ESCAPING}; exact target, any data) are never written; they
 *     turn escaping off and on, as they did in the previous writer. While it is off, text,
 *     attribute values and namespace URIs are written exactly as stored. Each output starts with
 *     escaping on; an element's content starts in the state its start tag was written in, and the
 *     state is restored after its end tag. In pretty output a switch takes a line of its own, and
 *     a run right after a switch that changed the state stays on that line.</li>
 * </ul>
 */
final class XmlTreeWriter {

    private static final String LINE_BREAK = "\r\n";
    private static final String INDENT = "  ";
    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    private final XmlFormat format;
    private final StringBuilder out = new StringBuilder();
    /** Off between a TrAX disable-output-escaping instruction and the next enable (Appendix A rule 10). */
    private boolean escaping = true;

    private XmlTreeWriter(XmlFormat format) {
        this.format = Objects.requireNonNull(format, "An XML format is required");
    }

    static String write(XmlDocument document, XmlFormat format) {
        XmlTreeWriter writer = new XmlTreeWriter(format);
        writer.document(document);
        return writer.out.toString();
    }

    static String write(XmlElement element, XmlFormat format) {
        XmlTreeWriter writer = new XmlTreeWriter(format);
        writer.element(element, 0, Scope.TOP, format.indented());
        return writer.out.toString();
    }

    private void document(XmlDocument document) {
        out.append(DECLARATION).append(LINE_BREAK);
        List<XmlContent> content = document.contentList();
        for (XmlContent node : content) {
            if (node instanceof XmlText text) {
                // White space outside the root (B23a): verbatim in raw output, with no escaping
                // and no line-break conversion; left out of pretty output, line break and all.
                if (!format.indented()) {
                    out.append(text.text());
                }
                continue;
            }
            node(node, 0, Scope.TOP, format.indented());
            if (format.indented()) {
                out.append(LINE_BREAK);
            }
        }
        if (!format.indented() && !content.isEmpty()) {
            out.append(LINE_BREAK);
        }
    }

    private void node(XmlContent node, int level, Scope scope, boolean pretty) {
        switch (node) {
            case XmlElement element -> element(element, level, scope, pretty);
            case XmlText text -> text(text.text());
            case XmlCdata cdata -> cdata(cdata.text());
            case XmlComment comment -> out.append("<!--").append(comment.text()).append("-->");
            case XmlProcessingInstruction instruction when isEscapingSwitch(instruction) -> switchEscaping(instruction);
            case XmlProcessingInstruction instruction -> instruction(instruction);
        }
    }

    private void element(XmlElement element, int level, Scope scope, boolean pretty) {
        // A switch inside the element's content reaches its descendants but not its later siblings.
        boolean escapingOfParent = escaping;
        try {
            elementAndContent(element, level, scope, pretty);
        } finally {
            escaping = escapingOfParent;
        }
    }

    private void elementAndContent(XmlElement element, int level, Scope scope, boolean pretty) {
        String name = element.getQualifiedName();
        out.append('<').append(name);
        Scope inner = declarations(element, scope);
        for (XmlAttribute attribute : element.attributeList()) {
            out.append(' ').append(attribute.getQualifiedName()).append("=\"");
            attributeValue(attribute.getValue());
            out.append('"');
        }
        List<XmlContent> content = element.contentList();
        if (!prettyContent(element, pretty)) {
            if (content.isEmpty()) {
                emptyElementEnd(name);
                return;
            }
            out.append('>');
            for (XmlContent child : content) {
                node(child, level + 1, inner, false);
            }
        } else {
            List<Segment> segments = segments(content);
            if (segments.isEmpty()) {
                emptyElementEnd(name);
                return;
            }
            out.append('>');
            if (segments.size() == 1 && segments.getFirst() instanceof Run run) {
                run(run);
            } else {
                // A run right after a switch that changed the state continues the switch's line.
                boolean sameLine = false;
                for (Segment segment : segments) {
                    if (!(sameLine && segment instanceof Run)) {
                        lineBreak(level + 1);
                    }
                    sameLine = false;
                    switch (segment) {
                        case Run run -> run(run);
                        case Single single when single.node() instanceof XmlProcessingInstruction instruction
                                && isEscapingSwitch(instruction) -> sameLine = switchEscaping(instruction);
                        case Single single -> node(single.node(), level + 1, inner, true);
                    }
                }
                lineBreak(level);
            }
        }
        out.append("</").append(name).append('>');
    }

    /** {@code xml:space} decides for the element that carries it and its descendants. */
    private boolean prettyContent(XmlElement element, boolean inherited) {
        for (XmlAttribute attribute : element.attributeList()) {
            if (attribute.getName().equals("space") && attribute.getNamespace().uri().equals(XmlNamespace.XML_URI)) {
                if (attribute.getValue().equals("preserve")) {
                    return false;
                }
                if (attribute.getValue().equals("default")) {
                    return format.indented();
                }
            }
        }
        return inherited;
    }

    private Scope declarations(XmlElement element, Scope scope) {
        Scope current = scope;
        XmlNamespace own = element.getNamespace();
        if (!current.binds(own)) {
            declare(own);
            current = current.with(own);
        }
        Map<String, XmlNamespace> others = new TreeMap<>();
        for (XmlNamespace declaration : element.declarationList()) {
            others.putIfAbsent(declaration.prefix(), declaration);
        }
        for (XmlAttribute attribute : element.attributeList()) {
            if (!attribute.getNamespace().prefix().isEmpty()) {
                others.putIfAbsent(attribute.getNamespace().prefix(), attribute.getNamespace());
            }
        }
        for (XmlNamespace namespace : others.values()) {
            if (!current.binds(namespace)) {
                declare(namespace);
                current = current.with(namespace);
            }
        }
        return current;
    }

    private void declare(XmlNamespace namespace) {
        out.append(" xmlns");
        if (!namespace.prefix().isEmpty()) {
            out.append(':').append(namespace.prefix());
        }
        out.append("=\"");
        attributeValue(namespace.uri());
        out.append('"');
    }

    // FindSecBugs POTENTIAL_XML_INJECTION: name is the element's qualified name, whose prefix and local name XmlNamespace and XmlElement accept only as NCNames, so it cannot carry markup.
    @SuppressFBWarnings(value = "POTENTIAL_XML_INJECTION",
            justification = "name is the element's qualified name, whose prefix and local name XmlNamespace and XmlElement accept "
                    + "only as NCNames, so it cannot carry markup")
    private void emptyElementEnd(String name) {
        if (format.expandEmptyElements()) {
            out.append("></").append(name).append('>');
        } else {
            out.append(" />");
        }
    }

    private void lineBreak(int level) {
        out.append(LINE_BREAK);
        for (int i = 0; i < level; i++) {
            out.append(INDENT);
        }
    }

    /** Splits pretty content into trimmed runs of text and CDATA and single other nodes. */
    private static List<Segment> segments(List<XmlContent> content) {
        List<Segment> segments = new ArrayList<>();
        int start = 0;
        while (start < content.size()) {
            XmlContent node = content.get(start);
            if (!isCharacterData(node)) {
                segments.add(new Single(node));
                start++;
                continue;
            }
            int end = start;
            while (end < content.size() && isCharacterData(content.get(end))) {
                end++;
            }
            Run run = trimmedRun(content.subList(start, end));
            if (run != null) {
                segments.add(run);
            }
            start = end;
        }
        return segments;
    }

    /**
     * Trims a run at its two ends only: end nodes holding only white space, or nothing, are
     * dropped, the first remaining node loses its leading white space and the last its trailing
     * white space, and every node between them stays as it is, even when empty.
     *
     * @return the trimmed run, or {@code null} when nothing is left
     */
    private static Run trimmedRun(List<XmlContent> nodes) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < nodes.size(); i++) {
            if (!isWhiteSpace(characterData(nodes.get(i)))) {
                if (first < 0) {
                    first = i;
                }
                last = i;
            }
        }
        if (first < 0) {
            return null;
        }
        List<Piece> pieces = new ArrayList<>(last - first + 1);
        for (int i = first; i <= last; i++) {
            String text = characterData(nodes.get(i));
            if (i == first) {
                text = trimLeading(text);
            }
            if (i == last) {
                text = trimTrailing(text);
            }
            pieces.add(new Piece(nodes.get(i) instanceof XmlCdata, text));
        }
        return new Run(pieces);
    }

    private void run(Run run) {
        for (Piece piece : run.pieces()) {
            if (piece.cdata()) {
                cdata(piece.text());
            } else {
                text(piece.text());
            }
        }
    }

    private void cdata(String text) {
        out.append("<![CDATA[").append(text).append("]]>");
    }

    private static boolean isEscapingSwitch(XmlProcessingInstruction instruction) {
        return instruction.target().equals(Result.PI_DISABLE_OUTPUT_ESCAPING)
                || instruction.target().equals(Result.PI_ENABLE_OUTPUT_ESCAPING);
    }

    /**
     * Applies a TrAX escaping switch, which is never written.
     *
     * @return whether escaping changed: {@code false} for a disable while escaping is already off,
     *         or an enable while it is on
     */
    private boolean switchEscaping(XmlProcessingInstruction instruction) {
        boolean wanted = instruction.target().equals(Result.PI_ENABLE_OUTPUT_ESCAPING);
        boolean changed = escaping != wanted;
        escaping = wanted;
        return changed;
    }

    private void instruction(XmlProcessingInstruction instruction) {
        out.append("<?").append(instruction.target());
        if (!instruction.data().isEmpty()) {
            out.append(' ').append(instruction.data());
        }
        out.append("?>");
    }

    private void text(String text) {
        if (!escaping) {
            unescaped(text);
            return;
        }
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            switch (c) {
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '&' -> out.append("&amp;");
                case '\n' -> out.append(LINE_BREAK);
                case '\r' -> out.append("&#xD;");
                default -> i = character(text, i);
            }
        }
    }

    private void attributeValue(String value) {
        if (!escaping) {
            unescaped(value);
            return;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '<' -> out.append("&lt;");
                case '>' -> out.append("&gt;");
                case '&' -> out.append("&amp;");
                case '"' -> out.append("&quot;");
                case '\n' -> out.append("&#xA;");
                case '\r' -> out.append("&#xD;");
                case '\t' -> out.append("&#x9;");
                default -> i = character(value, i);
            }
        }
    }

    /**
     * Writes text, an attribute value or a namespace URI while a TrAX disable-output-escaping
     * instruction is in force: as stored, without entities, character references or line-end
     * conversion, as the previous writer did. The result need not be well-formed.
     */
    // FindSecBugs POTENTIAL_XML_INJECTION: reproduces JDOM's TrAX escaping switch; a value written while a disable-output-escaping instruction is in force goes out exactly as stored, not escaped and not validated as markup, as the previous writer wrote it.
    @SuppressFBWarnings(value = "POTENTIAL_XML_INJECTION",
            justification = "Reproduces JDOM's TrAX escaping switch; a value written while a disable-output-escaping instruction is "
                    + "in force goes out exactly as stored, not escaped and not validated as markup, as the previous writer wrote it")
    private void unescaped(String value) {
        out.append(value);
    }

    /**
     * Writes the character at {@code index}, or the supplementary character whose high surrogate
     * is there.
     *
     * @return the index of the last {@code char} written
     */
    private int character(String text, int index) {
        char c = text.charAt(index);
        if (Character.isHighSurrogate(c) && index + 1 < text.length() && Character.isLowSurrogate(text.charAt(index + 1))) {
            char low = text.charAt(index + 1);
            if (format.literalSupplementaryCharacters()) {
                out.append(c).append(low);
            } else {
                out.append("&#x").append(Integer.toHexString(Character.toCodePoint(c, low))).append(';');
            }
            return index + 1;
        }
        out.append(c);
        return index;
    }

    private static boolean isCharacterData(XmlContent node) {
        return node instanceof XmlText || node instanceof XmlCdata;
    }

    private static String characterData(XmlContent node) {
        return node instanceof XmlText text ? text.text() : ((XmlCdata) node).text();
    }

    private static boolean isXmlWhiteSpace(char c) {
        return c == ' ' || c == '\t' || c == '\r' || c == '\n';
    }

    private static boolean isWhiteSpace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (!isXmlWhiteSpace(text.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static String trimLeading(String text) {
        int start = 0;
        while (start < text.length() && isXmlWhiteSpace(text.charAt(start))) {
            start++;
        }
        return text.substring(start);
    }

    private static String trimTrailing(String text) {
        int end = text.length();
        while (end > 0 && isXmlWhiteSpace(text.charAt(end - 1))) {
            end--;
        }
        return text.substring(0, end);
    }

    private sealed interface Segment permits Run, Single {
    }

    private record Run(List<Piece> pieces) implements Segment {
    }

    private record Single(XmlContent node) implements Segment {
    }

    private record Piece(boolean cdata, String text) {
    }

    /** The namespace bindings in force where an element is written, prefix to URI. */
    private static final class Scope {

        static final Scope TOP = new Scope(Map.of(XmlNamespace.NONE.prefix(), XmlNamespace.NONE.uri(),
                XmlNamespace.XML.prefix(), XmlNamespace.XML.uri()));

        private final Map<String, String> bindings;

        private Scope(Map<String, String> bindings) {
            this.bindings = bindings;
        }

        boolean binds(XmlNamespace namespace) {
            return namespace.uri().equals(bindings.get(namespace.prefix()));
        }

        Scope with(XmlNamespace namespace) {
            Map<String, String> wider = new HashMap<>(bindings);
            wider.put(namespace.prefix(), namespace.uri());
            return new Scope(wider);
        }
    }
}
