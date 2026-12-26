/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.utility.xml;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

import javax.xml.transform.TransformerException;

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
 */
public final class DomXml {
    private static final String DECLARATION = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>";

    private DomXml() {
    }

    /** Serialize to the character representation used in form fields and database columns. */
    public static String serialize(Node source, boolean indent) throws TransformerException {
        if (source == null || (source.getNodeType() != Node.DOCUMENT_NODE && !(source instanceof Element))) {
            throw new TransformerException("Expected an XML document or element");
        }
        return new Serializer().serialize(source, indent);
    }

    /** Serialize for a UTF-8 file or wire message, rejecting unencodable characters. */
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

        String serialize(Node source, boolean indent) throws TransformerException {
            Map<String, String> inherited = inheritedNamespaces(source);
            if (source instanceof Element element) {
                newline(indent, 0);
                element(element, inherited, indent, 0);
            } else {
                children(source, inherited, indent, 0);
            }
            newline(indent, 0);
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
            if (depth == 0 && name.equalsIgnoreCase("html")) {
                throw new TransformerException("HTML output is not supported");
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
                    attributes.put(attr.getNodeName(), attr.getNodeValue());
                }
            }
            out.append('<').append(name);
            attributes(attributes, pretty, depth, name.length());
            if (!element.hasChildNodes()) {
                out.append("/>");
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
                escape(attribute.getValue(), true, false);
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
                String value = node.getNodeValue();
                switch (node.getNodeType()) {
                    case Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                        if (indent && isWhitespace(value)) {
                            // Adjacent whitespace-only events replace the pending whitespace.
                            out.setLength(whitespace);
                            escape(value, false, true);
                        } else {
                            mixed = true;
                            afterElement = false;
                            escape(value, false, indent);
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
                    default -> throw new TransformerException("Unsupported XML node type " + node.getNodeType());
                }
                whitespace = out.length();
            }
            if (depth > 0 && indent && afterElement) {
                out.setLength(whitespace);
                newline(true, depth - 1);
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

        private void escape(String value, boolean attribute, boolean indent) throws TransformerException {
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
                        } else if (Character.isHighSurrogate(c)) {
                            if (++i == value.length() || Character.isHighSurrogate(value.charAt(i))) {
                                throw new TransformerException("Incomplete surrogate in XML");
                            }
                            char next = value.charAt(i);
                            // A legacy attribute combines the next unit even for a malformed pair.
                            // Text retains the original units until UTF-8 encoding.
                            if (indent && !Character.isLowSurrogate(next)) {
                                throw new TransformerException("Unmatched surrogate in indented text");
                            }
                            if (attribute) {
                                out.appendCodePoint(Character.toCodePoint(c, next));
                            } else {
                                out.append(c).append(next);
                            }
                        } else {
                            out.append(c);
                        }
                    }
                }
            }
        }
    }

    private static boolean isDeclaration(String name) {
        return name.equals("xmlns") || name.startsWith("xmlns:");
    }

    /** Element sources include the in-scope declarations of their ancestors. */
    private static Map<String, String> inheritedNamespaces(Node source) {
        ArrayDeque<Element> ancestors = new ArrayDeque<>();
        for (Node node = source.getParentNode(); node instanceof Element parent; node = parent.getParentNode()) {
            ancestors.push(parent);
        }
        Map<String, String> bindings = Map.of();
        for (Element ancestor : ancestors) {
            bindings = namespaces(ancestor, bindings);
        }
        return bindings;
    }

    private static Map<String, String> namespaces(Element element, Map<String, String> parent) {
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
                if (!attr.getNodeValue().isEmpty() || parent.containsKey(prefix)) {
                    bind(bindings, prefix, attr.getNodeValue());
                }
            } else if (attr.getPrefix() != null) {
                bind(bindings, attr.getPrefix(), attr.getNamespaceURI());
            }
        }
        return bindings;
    }

    private static void bind(Map<String, String> bindings, String prefix, String uri) {
        if (!prefix.equals("xml")) {
            bindings.put(prefix, uri);
        }
    }
}
