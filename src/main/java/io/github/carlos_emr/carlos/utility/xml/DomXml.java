/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

import javax.xml.XMLConstants;
import javax.xml.transform.TransformerException;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;

/**
 * CARLOS's persisted DOM representation. The declaration, references and whitespace are part
 * of the wire format (#7429). This is an XML serializer for documents and element subtrees,
 * with no stylesheet processing, entity resolution or access to external resources.
 *
 * <p>Produce the entire value before handing it to a caller. In particular, encoding a
 * malformed UTF-16 string must fail before any bytes reach a form archive.
 *
 * @since 2026-12-26
 */
public final class DomXml {
    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";
    private static final String XHTML = "http://www.w3.org/1999/xhtml";
    // Inline comment markup with no URL rewriting, head metadata or block layout.
    private static final Set<String> INLINE = Set.of("b", "br", "em", "i", "span", "strong", "sub", "sup", "u");

    private DomXml() {
    }

    /**
     * Serializes a DOM {@code Document} or {@code Element} to the UTF-16 character
     * representation used in form fields and database columns.
     *
     * <p>Refuses {@code null}, non-document/element sources, unqualified HTML roots,
     * XHTML beyond inline comment markup, DTDs,
     * entity references and unprefixed namespaced attributes. Malformed UTF-16 follows
     * the legacy rules in docs/dom-serialization.md and may survive in a Java string.
     *
     * @param source Node the XML {@code Document} or {@code Element} to serialize
     * @param indent boolean {@code true} to apply three-space indentation and attribute wrapping
     * @return String complete serialized XML starting with the UTF-8 XML declaration
     * @throws TransformerException if the node type or content is outside the supported contract
     */
    public static String serialize(Node source, boolean indent) throws TransformerException {
        if (!(source instanceof Document) && !(source instanceof Element)) {
            throw new TransformerException("Expected an XML document or element");
        }
        Map<String, String> inherited = inheritedNamespaces(source);
        Element root = source instanceof Document doc ? doc.getDocumentElement() : (Element) source;
        boolean xhtml = isXhtml(root, inherited);
        if (xhtml && indent) {
            // Only the antenatal XML path requests indentation. Do not approximate the
            // separate XHTML line-wrapping algorithm for long or multiline comments.
            String text = root.getTextContent();
            if (text.length() > 80 || text.contains("\n")) {
                throw new TransformerException("XHTML text reflow is not supported");
            }
        }
        return new Serializer(indent, xhtml).serialize(source, inherited);
    }

    /**
     * Serializes a DOM {@code Document} or {@code Element} to UTF-8 bytes for files and
     * wire messages. Rejects any unpaired surrogate remaining after legacy conversion.
     *
     * @param source Node the XML {@code Document} or {@code Element} to serialize
     * @param indent boolean {@code true} to apply three-space indentation and attribute wrapping
     * @return byte[] complete UTF-8 encoded XML document
     * @throws TransformerException if the source is unsupported or contains unencodable UTF-16
     */
    public static byte[] utf8(Node source, boolean indent) throws TransformerException {
        String xml = serialize(source, indent);
        try {
            ByteBuffer bytes = StandardCharsets.UTF_8.newEncoder().encode(CharBuffer.wrap(xml));
            byte[] result = new byte[bytes.remaining()];
            bytes.get(result);
            return result;
        } catch (CharacterCodingException e) {
            throw new TransformerException("Invalid UTF-16 in XML", e);
        }
    }

    private static final class Serializer {
        private final StringBuilder out = new StringBuilder(DECLARATION);
        // xml:space changes layout locally. The output mode still governs text conversion.
        private final boolean indentedOutput;
        private final boolean xhtml;

        Serializer(boolean indent, boolean xhtml) {
            this.xhtml = xhtml;
            this.indentedOutput = indent && !xhtml;
        }

        String serialize(Node source, Map<String, String> inherited) throws TransformerException {
            if (source instanceof Element element) {
                newline(indentedOutput, 0);
                element(element, inherited, indentedOutput, 0);
            } else {
                children(source, inherited, indentedOutput, 0);
            }
            newline(indentedOutput, 0);
            return out.toString();
        }

        private void newline(boolean indent, int depth) {
            if (indent) {
                out.append('\n').repeat("   ", depth);
            }
        }

        private void element(Element element, Map<String, String> parent, boolean indent, int depth)
                throws TransformerException {
            String name = element.getNodeName();
            if (xhtml && depth > 0 && !INLINE.contains(localPart(name))) {
                throw new TransformerException("Unsupported XHTML comment markup");
            }
            boolean pretty = indent && !"preserve".equals(element.getAttribute("xml:space"));
            Map<String, String> namespaces = namespaces(element, parent);
            Map<String, String> attributes = new LinkedHashMap<>();
            for (var binding : namespaces.entrySet()) {
                String prefix = binding.getKey();
                String uri = binding.getValue();
                if (depth == 0 || !uri.equals(parent.get(prefix))) {
                    attributes.put(prefix.isEmpty() ? "xmlns" : "xmlns:" + prefix, uri);
                }
            }
            NamedNodeMap nodes = element.getAttributes();
            for (int i = 0; i < nodes.getLength(); i++) {
                Node attr = nodes.item(i);
                if (!isDeclaration(attr.getNodeName())) {
                    attributes.put(attr.getNodeName(), Objects.toString(attr.getNodeValue(), ""));
                }
            }
            out.append('<').append(name);
            attributes(attributes, pretty, depth, name.length());
            if (!element.hasChildNodes() && !xhtml) {
                out.append("/>");
            } else if (xhtml && "br".equals(localPart(name)) && XHTML.equals(elementNamespace(name, namespaces))
                    && !element.hasChildNodes()) {
                out.append(" />");
            } else {
                out.append('>');
                children(element, namespaces, pretty, depth + 1);
                out.append("</").append(name).append('>');
            }
        }

        private void attributes(Map<String, String> attributes, boolean indent, int depth, int nameLength)
                throws TransformerException {
            // The historical line budget counts unescaped UTF-16 units and a fixed allowance
            // per attribute. Neither the element name nor the initial indentation counts.
            int width = 0;
            if (indent) {
                for (var attribute : attributes.entrySet()) {
                    String key = attribute.getKey();
                    width += key.length() + attribute.getValue().length() + (isDeclaration(key) ? 4 : 8);
                }
            }
            boolean first = true;
            for (var attribute : attributes.entrySet()) {
                if (first || width <= 80) {
                    out.append(' ');
                } else {
                    out.append('\n').repeat(' ', depth * 3 + nameLength + 2);
                }
                first = false;
                out.append(attribute.getKey()).append("=\"");
                escape(attribute.getValue(), true);
                out.append('"');
            }
        }

        private void children(Node parent, Map<String, String> namespaces, boolean indent, int depth)
                throws TransformerException {
            // Only replace whitespace between tags. Comments and processing instructions
            // keep the preceding context, including a comment immediately after a start tag.
            boolean afterElement = depth == 0;
            boolean mixed = false;
            int whitespace = out.length();
            for (Node node = parent.getFirstChild(); node != null; node = node.getNextSibling()) {
                String value = Objects.toString(node.getNodeValue(), "");
                switch (node.getNodeType()) {
                    case Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        if (indent && isWhitespace(value)) {
                            // Adjacent whitespace-only events replace the pending whitespace.
                            out.setLength(whitespace);
                            escape(value, false);
                        } else {
                            mixed = true;
                            afterElement = false;
                            escape(value, false);
                            whitespace = out.length();
                        }
                        continue;
                    }
                    case Node.ELEMENT_NODE -> {
                        if (indent && !mixed) {
                            out.setLength(whitespace);
                            newline(true, depth);
                        }
                        element((Element) node, namespaces, indent, depth);
                        afterElement = true;
                        mixed = false;
                    }
                    case Node.COMMENT_NODE, Node.PROCESSING_INSTRUCTION_NODE -> {
                        if (indent && afterElement) {
                            out.setLength(whitespace);
                            newline(true, depth);
                        }
                        commentOrInstruction(node, value);
                    }
                    default -> throw new TransformerException("Unsupported XML node type " + node.getNodeType());
                }
                whitespace = out.length();
            }
            if (depth > 0 && indent && afterElement) {
                out.setLength(whitespace);
                newline(true, depth - 1);
            }
        }

        private void commentOrInstruction(Node node, String value) throws TransformerException {
            // These values are copied literally. Valid pairs appear as one supplementary
            // code point, so any remaining high surrogate is unpaired.
            if (value.codePoints().anyMatch(c -> c >= Character.MIN_HIGH_SURROGATE
                    && c <= Character.MAX_HIGH_SURROGATE)) {
                throw new TransformerException("Unmatched high surrogate in comment or processing instruction");
            }
            if (node.getNodeType() == Node.COMMENT_NODE) {
                out.append("<!--").append(value).append("-->");
            } else {
                out.append("<?").append(node.getNodeName());
                if (!value.isEmpty()) {
                    out.append(' ').append(value);
                }
                out.append("?>");
            }
        }

        private static boolean isWhitespace(String value) {
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c != ' ' && c != '\t' && c != '\n' && c != '\r') {
                    return false;
                }
            }
            return true;
        }

        // Saxon 11.6 chose how to handle malformed UTF-16 per DOM value. Even a
        // supplementary character later in the same value can change the result.
        private String legacySurrogates(String value, boolean attribute)
                throws TransformerException {
            int highCount = 0;
            boolean malformed = false;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isHighSurrogate(c)) {
                    highCount++;
                    if (i + 1 < value.length() && Character.isLowSurrogate(value.charAt(i + 1))) {
                        i++;
                    } else if (indentedOutput && !attribute) {
                        throw new TransformerException("Unmatched surrogate in indented text");
                    } else {
                        malformed = true;
                    }
                } else if (Character.isLowSurrogate(c)) {
                    malformed = true;
                }
            }
            if (!malformed || highCount == 0 || !shouldCombineSurrogates(value, highCount, attribute)) {
                return value;
            }

            StringBuilder converted = new StringBuilder(value.length());
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isSurrogate(c)) {
                    int codePoint = Character.toCodePoint(c, value.charAt(++i));
                    if (!Character.isValidCodePoint(codePoint)) {
                        throw new TransformerException("Invalid surrogate pair in XML");
                    }
                    converted.appendCodePoint(codePoint);
                } else {
                    converted.append(c);
                }
            }
            return converted.toString();
        }

        // With a high surrogate present, each surrogate starts a two-unit
        // group, even a stray low. Check all groups before combining them.
        private static boolean shouldCombineSurrogates(String value, int highCount, boolean attribute)
                throws TransformerException {
            int groups = 0;
            boolean requiresEscaping = false;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (Character.isSurrogate(c)) {
                    if (++i == value.length()) {
                        throw new TransformerException("Incomplete surrogate in XML");
                    }
                    groups++;
                } else {
                    requiresEscaping |= needsTextEscape(c);
                }
            }
            if (groups < highCount) {
                throw new TransformerException("Incomplete surrogate in XML");
            }
            // An escape outside a group triggers conversion of the entire value, even
            // when the second unit of a group is itself markup.
            return attribute || groups > highCount || requiresEscaping;
        }

        private static boolean needsTextEscape(char c) {
            return c == '&' || c == '<' || c == '>' || c == 0x2028
                    || (Character.isISOControl(c) && c != '\t' && c != '\n');
        }

        private void escape(String input, boolean attribute) throws TransformerException {
            String value = legacySurrogates(input, attribute);
            // The previous serializer treated NUL as a paired escape-state marker within
            // one DOM value. Preserve even this non-XML input for existing records (#7429).
            boolean literal = false;
            for (int i = 0; i < value.length(); i++) {
                char c = value.charAt(i);
                if (c == 0) {
                    literal = !literal;
                    continue;
                }
                if (literal) {
                    out.append(c);
                    continue;
                }
                switch (c) {
                    case '&' -> out.append("&amp;");
                    case '<' -> out.append("&lt;");
                    case '>' -> out.append("&gt;");
                    case '"' -> out.append(attribute ? "&#34;" : "\"");
                    case '\r' -> out.append("&#xD;");
                    case '\n' -> out.append(attribute ? "&#xA;" : "\n");
                    case '\t' -> out.append(attribute ? "&#x9;" : "\t");
                    default -> {
                        if (c < 32 || (c >= 127 && c <= 159) || c == 0x2028) {
                            out.append("&#x").append(Integer.toHexString(c)).append(';');
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
        }
    }

    // FindSecBugs IMPROPER_UNICODE: case-insensitive match of the fixed ASCII XML root name "html"; not a security or authorization decision. See docs/static-analysis-workflows.md
    @SuppressFBWarnings(value = "IMPROPER_UNICODE", justification = "case-insensitive match of the fixed ASCII XML root name \"html\"; not a security or authorization decision")
    private static boolean isXhtml(Element root, Map<String, String> inherited) throws TransformerException {
        if (root == null) {
            return false;
        }
        String name = root.getNodeName();
        String local = localPart(name);
        if (!local.equalsIgnoreCase("html")) {
            return false;
        }
        // A namespace-unaware DOM has no namespace URI, even with an explicit xmlns.
        // Use the same effective binding that will be emitted for this subtree.
        String uri = elementNamespace(name, namespaces(root, inherited));
        if (uri.isEmpty()) {
            throw new TransformerException("HTML output is not supported");
        }
        return XHTML.equals(uri) && "html".equals(local);
    }

    private static String localPart(String name) {
        return name.substring(name.indexOf(':') + 1);
    }

    private static String elementNamespace(String name, Map<String, String> namespaces) {
        int colon = name.indexOf(':');
        String prefix = colon < 0 ? "" : name.substring(0, colon);
        // The xml prefix is always bound, but never needs a declaration in the output.
        return XMLConstants.XML_NS_PREFIX.equals(prefix)
                ? XMLConstants.XML_NS_URI : namespaces.getOrDefault(prefix, "");
    }

    private static boolean isDeclaration(String name) {
        return name.equals("xmlns") || name.startsWith("xmlns:");
    }

    /** Element sources include the in-scope declarations of their ancestors. */
    private static Map<String, String> inheritedNamespaces(Node source) throws TransformerException {
        Deque<Element> ancestors = new ArrayDeque<>();
        for (Node node = source.getParentNode(); node instanceof Element parent; node = parent.getParentNode()) {
            ancestors.push(parent);
        }
        Map<String, String> bindings = Map.of();
        for (Element ancestor : ancestors) {
            bindings = namespaces(ancestor, bindings);
        }
        return bindings;
    }

    private static Map<String, String> namespaces(Element element, Map<String, String> parent)
            throws TransformerException {
        Map<String, String> bindings = new TreeMap<>(parent);
        String uri = element.getNamespaceURI();
        if (uri != null) {
            bind(bindings, element.getPrefix() == null ? "" : element.getPrefix(), uri);
        } else if (parent.containsKey("")) {
            bindings.put("", "");
        }
        NamedNodeMap nodes = element.getAttributes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node attr = nodes.item(i);
            String name = attr.getNodeName();
            if (isDeclaration(name)) {
                String prefix = name.equals("xmlns") ? "" : name.substring(6);
                String attrValue = Objects.toString(attr.getNodeValue(), "");
                if (!prefix.isEmpty() && attrValue.isEmpty()) {
                    // XML 1.1 can undeclare a prefix. Drop it from the inherited scope
                    // without emitting an invalid prefixed undeclaration in XML 1.0.
                    bindings.remove(prefix);
                } else if (!attrValue.isEmpty() || parent.containsKey(prefix)) {
                    bind(bindings, prefix, attrValue);
                }
            } else if (attr.getPrefix() != null) {
                bind(bindings, attr.getPrefix(), attr.getNamespaceURI());
            } else if (attr.getNamespaceURI() != null) {
                throw new TransformerException("Namespaced attribute requires a prefix");
            }
        }
        return bindings;
    }

    private static void bind(Map<String, String> bindings, String prefix, String uri) {
        if (!XMLConstants.XML_NS_PREFIX.equals(prefix)) {
            bindings.put(prefix, uri);
        }
    }
}
