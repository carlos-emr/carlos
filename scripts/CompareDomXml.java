/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
import io.github.carlos_emr.carlos.utility.xml.DomXml;

import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.io.StringWriter;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Random;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerException;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.xml.sax.InputSource;

/**
 * Standalone differential release check for #7429 comparing {@link DomXml} against Saxon-HE 11.6
 * loaded in an isolated class loader so the old provider is never on the application class path.
 *
 * @since 2026-12-26
 */
public class CompareDomXml {
    private static final String[] VALUES = {
        "", " ", "\n  ", "\t", "a", "A&B<>'\"", "é😀", "\r\n\t", "\0", "\u007f\u008a\u009f\u2028",
        "a\0b\013c\fd", "a\0b\0c\013", "\013\f\037", "\ufffe\uffff", "x".repeat(62), "a\nb", "  text ", "😀".repeat(24)
    };
    private static final String[] XML = {
        "<labUploadResult><outcome>uploaded</outcome><audit>success</audit></labUploadResult>",
        "<riskFactors><section><!--c--><risk name='risk1' href='https://example.org/long/path/for/a/wrapped/value'>Text</risk></section></riskFactors>",
        "<root><item value='&quot; &amp; &#x9;'/></root>",
        "<Results><Row><Column name='a'>a&#xD;b</Column></Row></Results>",
        "<r xmlns='urn:r' xmlns:t='urn:t'><t:e a='1' t:x='2'><n/></t:e></r>",
        "<r xmlns:x='x' xmlns:a='a'><x:e xmlns:x='y' a:b='c'><x:f/></x:e></r>",
        "<r xmlns='a'><c xmlns=''><b/></c></r>",
        "<r xml:space='preserve'><e xml:space='default'> <z/> <b/></e></r>",
        "<r>  <c><!--c--><n/>text<p/></c>\n</r>",
        "<r xmlns='a' xmlns:q='q'><c xmlns='b'><n xmlns:q='p' q:x='3'/></c></r>"
    };
    private final DocumentBuilder aware = secureBuilder(true);
    private final DocumentBuilder plain = secureBuilder(false);
    private final TransformerFactory oracle;
    private int checked;
    private int differences;

    private static DocumentBuilder secureBuilder(boolean namespaceAware) throws Exception {
        DocumentBuilderFactory factory = namespaceAware
                ? DocumentBuilderFactory.newDefaultNSInstance()
                : DocumentBuilderFactory.newDefaultInstance();
        factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        return factory.newDocumentBuilder();
    }

    private CompareDomXml(ClassLoader loader) throws Exception {
        oracle = TransformerFactory.newInstance("net.sf.saxon.TransformerFactoryImpl", loader);
        oracle.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
        oracle.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
        oracle.setAttribute(XMLConstants.ACCESS_EXTERNAL_STYLESHEET, "");
        if (!"11.6".equals(loader.loadClass("net.sf.saxon.Version").getMethod("getProductVersion").invoke(null))) {
            throw new IllegalArgumentException("Expected the 11.6 oracle");
        }
    }

    /**
     * Runs the differential comparison corpus against Saxon-HE 11.6 jars in the supplied local
     * Maven repository.
     *
     * @param args String[] {@code args[0]} local Maven repository path; optional {@code args[1]}
     *             document count per seed (default 10,000)
     * @throws Exception if the oracle jars cannot be loaded or an unexpected error occurs
     * @throws AssertionError if an unexpected difference or refusal occurs
     */
    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args[0].isBlank()) {
            throw new IllegalArgumentException("Usage: CompareDomXml <m2-repository-path> [documents-per-seed]");
        }
        Path repo = Path.of(args[0]);
        URL[] jars = {
            repo.resolve("net/sf/saxon/Saxon-HE/11.6/Saxon-HE-11.6.jar").toUri().toURL(),
            repo.resolve("org/xmlresolver/xmlresolver/5.2.1/xmlresolver-5.2.1.jar").toUri().toURL(),
            repo.resolve("org/xmlresolver/xmlresolver/5.2.1/xmlresolver-5.2.1-data.jar").toUri().toURL()
        };
        try (var loader = new URLClassLoader(jars, ClassLoader.getPlatformClassLoader())) {
            var comparison = new CompareDomXml(loader);
            comparison.checkMalformedText();
            for (long seed : new long[]{7429, 202608}) {
                comparison.run(seed, args.length > 1 ? Integer.parseInt(args[1]) : 10000);
            }
            System.out.printf("%d seeded comparisons, %d differences%n", comparison.checked, comparison.differences);
            comparison.checkBoundaries();
            if (comparison.differences != 0) {
                throw new AssertionError("XML output differs");
            }
        }
    }

    private void run(long seed, int count) throws Exception {
        Random random = new Random(seed);
        String[] malformed = {"a\ud800b", "a\udc00b", "\ud800", "\udc00", "a\ud800", "\ud800\ud800", "\udbff\uffff",
                "😀\udc00a", "\udc00a&😀", "\udc00\ud800", "😀\udc00", "😀\udfffa", "\ud800a&"};
        for (int i = 0; i < count; i++) {
            boolean parsed = i % 3 == 0;
            DocumentBuilder builder = random.nextBoolean() ? aware : plain;
            Document doc = parsed ? builder.parse(new InputSource(new StringReader(XML[random.nextInt(XML.length)])))
                    : builder.newDocument();
            if (!parsed) {
                doc.appendChild(doc.createComment("before"));
                doc.appendChild(doc.createProcessingInstruction("input", "data"));
                doc.appendChild(element(doc, random, 0, i % 3 == 1));
                doc.appendChild(doc.createProcessingInstruction("end", ""));
                doc.appendChild(doc.createComment("after"));
            }
            if (i < malformed.length * 2) {
                doc = plain.newDocument();
                Element e = doc.createElement("r");
                doc.appendChild(e);
                if (i % 2 == 0) {
                    e.setAttribute("a", malformed[i / 2]);
                } else {
                    e.setTextContent(malformed[i / 2]);
                }
            }
            Element root = doc.getDocumentElement();
            Node source = switch (random.nextInt(3)) {
                case 0 -> doc;
                case 1 -> root;
                default -> root.getFirstChild() instanceof Element child ? child : root;
            };
            compare(source, "seed " + seed + " index " + i);
        }
    }

    private static Element element(Document doc, Random random, int depth, boolean ns) {
        Element e = ns ? doc.createElementNS("urn:" + random.nextInt(3), random.nextBoolean() ? "e" : "p:e")
                : doc.createElement("row");
        if (random.nextInt(10) == 0) {
            e.setAttributeNS("http://www.w3.org/XML/1998/namespace", "xml:space", "preserve");
        }
        int attributes = random.nextInt(5);
        for (int i = 0; i < attributes; i++) {
            String value = VALUES[random.nextInt(VALUES.length)];
            if (ns && random.nextBoolean()) {
                e.setAttributeNS("urn:q", "q:a" + i, value);
            } else {
                e.setAttribute("a" + i, value);
            }
        }
        int children = random.nextInt(7);
        for (int i = 0; i < children; i++) {
            String value = VALUES[random.nextInt(VALUES.length)];
            e.appendChild(switch (random.nextInt(depth < 3 ? 7 : 5)) {
                case 0 -> doc.createComment("comment");
                case 1 -> doc.createProcessingInstruction("note", "value");
                case 2 -> doc.createCDATASection(value);
                case 3, 4 -> doc.createTextNode(value);
                default -> element(doc, random, depth + 1, ns);
            });
        }
        return e;
    }

    // Keep intentional differences separate from the zero-difference seeded corpus.
    // Pin both complete results so a new mismatch cannot be counted as an exception.
    private void checkMalformedText() throws Exception {
        String[] following = {"&", "<", ">", "\r", "\001", "\u007f", "\u0085", "\u2028", "\0", "😀&"};
        String[] escaped = {"&amp;", "&lt;", "&gt;", "&#xD;", "&#x1;", "&#x7f;", "&#x85;", "&#x2028;", "", "😀&amp;"};
        String prefix = "<?xml version=\"1.0\" encoding=\"UTF-8\"?><r>\ud800";
        for (int i = 0; i < following.length; i++) {
            Document doc = plain.newDocument();
            Element root = doc.createElement("r");
            doc.appendChild(root);
            root.setTextContent("\ud800" + following[i] + "tail");
            for (boolean indent : new boolean[]{false, true}) {
                for (boolean bytes : new boolean[]{false, true}) {
                    // Both implementations must refuse byte output and indented text.
                    String legacy = indent || bytes ? null : prefix + following[i] + "tail</r>";
                    String current = indent || bytes ? null : prefix + escaped[i] + "tail</r>";
                    if (!java.util.Objects.equals(legacy, saxon(doc, indent, bytes))
                            || !java.util.Objects.equals(current, carlos(doc, indent, bytes))) {
                        throw new AssertionError("Unexpected result after high surrogate before U+%04X, indent=%b, bytes=%b"
                                .formatted((int) following[i].charAt(0), indent, bytes));
                    }
                }
            }
        }
        System.out.printf("Malformed text: %d expected string differences, %d matching refusals%n",
                following.length, 3 * following.length);
    }

    private Object saxon(Node node, boolean indent, boolean bytes) throws TransformerException {
        // The constructor disables external DTDs and stylesheets on this final factory before use.
        // nosemgrep: saxtransformerfactory-xxe, saxtransformerfactory-xxe-stylesheet
        Transformer transformer = oracle.newTransformer();
        transformer.setOutputProperty(OutputKeys.INDENT, indent ? "yes" : "no");
        StringWriter writer = new StringWriter();
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        try {
            transformer.transform(new DOMSource(node), bytes ? new StreamResult(stream) : new StreamResult(writer));
            return bytes ? stream.toByteArray() : writer.toString();
        } catch (TransformerException | IndexOutOfBoundsException | IllegalStateException
                | IllegalArgumentException refused) {
            return null;
        }
    }

    private static Object carlos(Node node, boolean indent, boolean bytes) {
        try {
            return bytes ? DomXml.utf8(node, indent) : DomXml.serialize(node, indent);
        } catch (TransformerException refused) {
            return null;
        }
    }

    // Keep fixed regressions independent of the random seeds and requested corpus size.
    private void checkBoundaries() throws Exception {
        int start = checked;
        int priorDifferences = differences;
        String[] values = {"\ud800&&", "A&B \ud800<", "\ud800<tag>&tail", "\ud800\0&", "a\ud800b",
                "\ud800", "\udc00", "😀\udc00a", "😀\udc00", "\ud800a&", "😀"};
        for (int i = 0; i < values.length; i++) {
            String value = values[i];
            Document doc = plain.newDocument();
            Element root = doc.createElement("r");
            doc.appendChild(root);
            root.setAttribute("a", value);
            compare(doc, "attribute " + i);
            root.removeAttribute("a");
            root.setTextContent(value);
            compare(doc, "text " + i);
            root.replaceChild(doc.createCDATASection(value), root.getFirstChild());
            compare(doc, "CDATA " + i);
            root.replaceChild(doc.createComment(value), root.getFirstChild());
            compare(doc, "comment " + i);
            root.replaceChild(doc.createProcessingInstruction("note", value), root.getFirstChild());
            compare(doc, "processing instruction " + i);
            root.setTextContent(value);
            root.setAttributeNS(XMLConstants.XML_NS_URI, "xml:space", "preserve");
            compare(doc, "preserved text " + i);
        }
        String xml = "<?xml version='1.1'?><r xmlns:p='urn:p'><x xmlns:p=''><y/>"
                + "<p:z xmlns:p='urn:new'/></x><p:sibling/></r>";
        for (DocumentBuilder builder : new DocumentBuilder[]{plain, aware}) {
            Document implicit = builder.parse(new InputSource(
                    new StringReader("<comments><xml:html>note</xml:html><xml:HTML/></comments>")));
            compare(implicit.getDocumentElement().getFirstChild(), "implicit xml prefix");
            compare(implicit.getDocumentElement().getLastChild(), "implicit xml prefix on empty element");
            for (String ns : new String[]{"urn:medical", "http://www.w3.org/1999/xhtml"}) {
                for (String text : new String[]{"", "value &amp; text", "<b>note</b><br/><i/>"}) {
                    String comment = "<comments><html xmlns='" + ns + "'>" + text + "</html></comments>";
                    Document schedule = builder.parse(new InputSource(new StringReader(comment)));
                    compare(schedule, "whole comment");
                    compare(schedule.getDocumentElement().getFirstChild(), "namespaced html subtree");
                }
            }
            Document doc = builder.parse(new InputSource(new StringReader(xml)));
            Node x = doc.getDocumentElement().getFirstChild();
            compare(doc, "prefix undeclaration");
            compare(x, "subtree undeclaring a prefix");
            compare(x.getFirstChild(), "subtree below an undeclaration");
        }
        System.out.printf("%d boundary comparisons, %d differences%n", checked - start, differences - priorDifferences);
    }

    private void compare(Node node, String label) throws TransformerException {
        for (boolean indent : new boolean[]{false, true}) {
            for (boolean bytes : new boolean[]{false, true}) {
                Object expected = saxon(node, indent, bytes);
                Object actual = carlos(node, indent, bytes);
                checked++;
                if (!java.util.Objects.deepEquals(expected, actual) && differences++ < 8) {
                    System.out.printf("%s indent %b bytes %b%nSaxon: %s%nCARLOS: %s%n", label, indent, bytes,
                            describe(expected), describe(actual));
                }
            }
        }
    }

    private static String describe(Object result) {
        return result instanceof byte[] bytes ? java.util.Arrays.toString(bytes) : String.valueOf(result);
    }
}
