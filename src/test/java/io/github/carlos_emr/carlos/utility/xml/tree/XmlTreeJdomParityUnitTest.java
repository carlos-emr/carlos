/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.List;
import java.util.Random;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.jdom2.Attribute;
import org.jdom2.CDATA;
import org.jdom2.Comment;
import org.jdom2.Content;
import org.jdom2.Document;
import org.jdom2.Element;
import org.jdom2.Namespace;
import org.jdom2.ProcessingInstruction;
import org.jdom2.Text;
import org.jdom2.input.JDOMParseException;
import org.jdom2.input.SAXBuilder;
import org.jdom2.output.Format;
import org.jdom2.output.XMLOutputter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.xml.sax.SAXParseException;

/**
 * Temporary differential proof: the new tree, writer and parser against JDOM 2.0.6.1, the library
 * they replace. Every case is run through both; the outputs in all eight formats, a structural dump
 * of both trees, or the failure each one reports must be the same. Deleted in Task 7 with JDOM.
 *
 * <p>JDOM is used only through its public API. All inputs are synthetic or files already in the
 * source tree; nothing is logged.
 */
@Tag("unit")
@DisplayName("XML tree: parity with JDOM 2.0.6.1 (temporary)")
class XmlTreeJdomParityUnitTest {

    private static final int LONG_OUTPUT = 100_000;
    private static final int MISMATCHES_SHOWN = 10;
    /** Reparsed generated trees that are not well-formed, refused by both parsers alike (measured). */
    private static final int REPARSE_REFUSED = 438;
    /** Generated switch documents refused by both parsers, all for Appendix D's {@code ]]>} rule (measured). */
    private static final int SWITCH_DOCUMENTS_REFUSED = 249;
    /** TrAX escaping switches in the 20,000 generated switch documents (measured). */
    private static final int GENERATED_SWITCHES = 140_745;
    /** Generated trees holding at least one TrAX escaping switch, and the switches in them (measured). */
    private static final int TREES_WITH_SWITCHES = 1_821;
    private static final int SWITCHES_IN_TREES = 5_836;

    private record Style(String name, XmlFormat ours, Supplier<Format> jdom) {
    }

    /** Every {@link XmlFormat}: raw and pretty, each with and without expanded empty elements and literal supplementary characters. */
    private static final List<Style> STYLES = styles();

    private static final String DISABLE = "javax.xml.transform.disable-output-escaping";
    private static final String ENABLE = "javax.xml.transform.enable-output-escaping";

    private static List<Style> styles() {
        List<Style> styles = new ArrayList<>();
        for (boolean pretty : new boolean[] {false, true}) {
            for (boolean expand : new boolean[] {false, true}) {
                for (boolean literal : new boolean[] {false, true}) {
                    String name = (pretty ? "pretty" : "raw") + (expand ? "+expandEmpty" : "") + (literal ? "+literalSupplementary" : "");
                    styles.add(new Style(name, new XmlFormat(pretty, expand, literal), () -> {
                        Format format = pretty ? Format.getPrettyFormat() : Format.getRawFormat();
                        format.setExpandEmptyElements(expand);
                        if (literal) {
                            format.setEscapeStrategy(c -> false);
                        }
                        return format;
                    }));
                }
            }
        }
        return List.copyOf(styles);
    }

    /** What one side did with one case: the outputs and the tree, or how it failed. */
    private record Outcome(String failure, List<String> results) {

        static Outcome failed(String failure) {
            return new Outcome(failure, List.of());
        }

        boolean refused() {
            return failure != null;
        }
    }

    @FunctionalInterface
    private interface Source {
        InputStream open() throws IOException;
    }

    @FunctionalInterface
    private interface Call {
        Object run() throws Exception;
    }

    // ------------------------------------------------------------------ corpora

    @Test
    @DisplayName("every XML file in the source tree parses and writes as JDOM did")
    void shouldMatchJdom_forEveryXmlFileInTheSourceTree() throws Exception {
        List<Path> files = new ArrayList<>();
        for (String root : List.of("src/main/resources", "src/main/webapp")) {
            try (Stream<Path> walk = Files.walk(Path.of(root))) {
                walk.filter(path -> Files.isRegularFile(path) && path.getFileName().toString().endsWith(".xml"))
                        .sorted().forEach(files::add);
            }
        }
        Parity parity = new Parity();
        int refusedForDoctype = 0;
        for (Path file : files) {
            byte[] bytes = Files.readAllBytes(file);
            Outcome jdom = parity.compareParse(file.toString(), () -> new ByteArrayInputStream(bytes));
            if (jdom.refused() && jdom.failure().contains("DOCTYPE")) {
                refusedForDoctype++;
            }
        }

        // Every file is refused by both or by neither (a difference is a mismatch). The counts are
        // not pinned, so a merge that adds or removes a file cannot break this test.
        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(files.size()).isGreaterThanOrEqualTo(100);
        assertThat(refusedForDoctype).isPositive();
        assertThat(parity.refusedByBoth).isGreaterThanOrEqualTo(refusedForDoctype);
    }

    @Test
    @DisplayName("3,000 generated trees, built through both APIs, write and dump as JDOM's do")
    void shouldMatchJdom_forGeneratedTrees() {
        Parity parity = new Parity();
        int operationsRefusedByBoth = 0;
        int treesWithSwitches = 0;
        int switches = 0;
        for (long seed = 1; seed <= 3_000; seed++) {
            Twin twin = Twin.generate(seed);
            operationsRefusedByBoth += twin.refusedByBoth;
            parity.mismatches.addAll(twin.mismatches);
            if (twin.mismatches.isEmpty()) {
                parity.compare("seed " + seed, describe(twin.ourDocument), describe(twin.jdomDocument));
            }
            int inTree = countSwitches(twin.ourDocument.getContent());
            switches += inTree;
            treesWithSwitches += inTree > 0 ? 1 : 0;
        }

        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(3_000);
        assertThat(operationsRefusedByBoth).isPositive();
        assertThat(treesWithSwitches).isEqualTo(TREES_WITH_SWITCHES);
        assertThat(switches).isEqualTo(SWITCHES_IN_TREES);
    }

    @Test
    @DisplayName("each generated tree, written by JDOM and parsed again by both, matches")
    void shouldMatchJdom_afterReparsingGeneratedTrees() throws Exception {
        Parity parity = new Parity();
        for (long seed = 1; seed <= 3_000; seed++) {
            Twin twin = Twin.generate(seed);
            parity.mismatches.addAll(twin.mismatches);
            byte[] xml = new XMLOutputter(Format.getRawFormat()).outputString(twin.jdomDocument).getBytes(UTF_8);
            parity.compareParse("seed " + seed, () -> new ByteArrayInputStream(xml));
        }

        // Text, attribute values and namespace URIs written after a disable-output-escaping switch
        // are not escaped, so some of these documents are not well-formed: both parsers must refuse
        // those at the same place with the same message.
        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(3_000);
        assertThat(parity.refusedByBoth).isEqualTo(REPARSE_REFUSED);
    }

    @Test
    @DisplayName("20,000 generated documents with TrAX escaping switches parse and write as JDOM's do (Appendix A rule 10)")
    void shouldMatchJdom_forGeneratedDocumentsWithEscapingSwitches() throws Exception {
        Parity parity = new Parity();
        int switches = 0;
        int refusedUnchecked = 0;
        for (long seed = 1; seed <= 20_000; seed++) {
            StringBuilder xml = new StringBuilder();
            switches += switchDocument(new Random(seed), xml);
            byte[] bytes = xml.toString().getBytes(UTF_8);
            Outcome jdom = parity.compareParse("seed " + seed, () -> new ByteArrayInputStream(bytes));
            if (jdom.refused() && jdom.failure().equals(IllegalArgumentException.class.getName())) {
                refusedUnchecked++;
            }
        }

        // The only refusals are text ending in "]]>" followed by an empty CDATA section, which both
        // build into one CDATA node and refuse (Appendix D); every other document is accepted.
        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(20_000);
        assertThat(parity.refusedByBoth).isEqualTo(SWITCH_DOCUMENTS_REFUSED);
        assertThat(refusedUnchecked).isEqualTo(SWITCH_DOCUMENTS_REFUSED);
        assertThat(switches).isEqualTo(GENERATED_SWITCHES);
    }

    @Test
    @DisplayName("50,000 generated text and CDATA documents build the nodes JDOM built (Appendix D)")
    void shouldMatchJdom_forGeneratedTextAndCdataDocuments() throws Exception {
        Parity parity = new Parity();
        int refusedUnchecked = 0;
        for (long seed = 1; seed <= 50_000; seed++) {
            StringBuilder xml = new StringBuilder();
            textAndCdataElement(new Random(seed), xml, 0);
            byte[] bytes = xml.toString().getBytes(UTF_8);
            Outcome jdom = parity.compareParse("seed " + seed, () -> new ByteArrayInputStream(bytes));
            if (jdom.refused() && jdom.failure().equals(IllegalArgumentException.class.getName())) {
                refusedUnchecked++;
            }
        }

        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(50_000);
        assertThat(parity.refusedByBoth).isEqualTo(1_085);
        assertThat(refusedUnchecked).isEqualTo(1_085);
    }

    @Test
    @DisplayName("every parse input of Appendices A, C and D, and the listed edge documents, match")
    void shouldMatchJdom_forListedEdgeDocuments() throws Exception {
        Parity parity = new Parity();
        for (String xml : edgeDocuments()) {
            byte[] bytes = xml.getBytes(UTF_8);
            parity.compareParse(describeInput(xml), () -> new ByteArrayInputStream(bytes));
        }
        for (byte[] bytes : edgeByteDocuments()) {
            parity.compareParse("bytes " + HexFormat.of().formatHex(bytes, 0, Math.min(bytes.length, 32)),
                    () -> new ByteArrayInputStream(bytes));
        }
        parity.compareParse("null stream", () -> null);
        parity.compareParse("failing stream", () -> new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("FAKE read failure");
            }
        });
        parity.compareParse("ISO-8859-1 bytes", () -> new ByteArrayInputStream(
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\"?><a b='\u00e9'>\u00e9</a>".getBytes(StandardCharsets.ISO_8859_1)));

        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(edgeDocuments().size() + edgeByteDocuments().size() + 3);
    }

    @Test
    @DisplayName("illegal names, values and namespace collisions are refused as JDOM refused them")
    void shouldThrowLikeJdom_forIllegalInput() {
        Parity parity = new Parity();
        for (PairedCall call : pairedIllegalCalls()) {
            parity.compareCall(call.name(), call.ours(), call.jdom());
        }
        for (String[] pair : namespacePairs()) {
            parity.compareCall("namespace (" + describeInput(pair[0]) + ", " + describeInput(pair[1]) + ")",
                    () -> XmlNamespace.of(pair[0], pair[1]).uri(), () -> Namespace.getNamespace(pair[0], pair[1]).getURI());
        }
        Random random = new Random(5482);
        for (int i = 0; i < 500; i++) {
            String name = randomString(random, NAME_ALPHABET);
            for (PairedCall call : nameCalls(name)) {
                parity.compareCall(call.name(), call.ours(), call.jdom());
            }
            String value = randomString(random, VALUE_ALPHABET);
            for (PairedCall call : valueCalls(value)) {
                parity.compareCall(call.name(), call.ours(), call.jdom());
            }
        }

        parity.assertNoMismatches();
        assertThat(parity.compared).isGreaterThan(5_000);
        assertThat(parity.refusedByBoth).isPositive();
    }

    @Test
    @DisplayName("documents: a null root, content without a root, and text outside the root behave as in JDOM")
    void shouldMatchJdom_forDocumentLevelContent() {
        Parity parity = new Parity();
        for (PairedCall call : pairedDocumentCalls()) {
            parity.compareCall(call.name(), call.ours(), call.jdom());
        }

        parity.assertNoMismatches();
        assertThat(parity.compared).isEqualTo(pairedDocumentCalls().size());
        assertThat(parity.refusedByBoth).isPositive();
    }

    // ------------------------------------------------------------------ comparison

    /** Runs cases through both sides and keeps the differences. */
    private static final class Parity {
        private final SAXBuilder builder = XmlUtils.createSecureSAXBuilder();
        private final XmlTreeParser parser = XmlUtils.createSecureXmlTreeParser();
        private final List<String> mismatches = new ArrayList<>();
        private int compared;
        private int refusedByBoth;

        Outcome compareParse(String name, Source source) throws IOException {
            Outcome ours;
            try (InputStream input = source.open()) {
                ours = describe(parser.parse(input));
            } catch (SAXParseException e) {
                ours = Outcome.failed(parseFailure(e.getLineNumber(), e.getColumnNumber(), e.getMessage()));
            } catch (Exception e) {
                ours = Outcome.failed(category(e));
            }
            Outcome jdom;
            try (InputStream input = source.open()) {
                jdom = describe(builder.build(input));
            } catch (JDOMParseException e) {
                jdom = Outcome.failed(e.getCause() instanceof SAXParseException cause
                        ? parseFailure(e.getLineNumber(), e.getColumnNumber(), cause.getMessage())
                        : "JDOMParseException caused by " + e.getCause());
            } catch (Exception e) {
                jdom = Outcome.failed(category(e));
            }
            compare(name, ours, jdom);
            return jdom;
        }

        void compareCall(String name, Call ours, Call jdom) {
            compare(name, callOutcome(ours), callOutcome(jdom));
        }

        void compare(String name, Outcome ours, Outcome jdom) {
            compared++;
            if (ours.refused() && jdom.refused() && ours.failure().equals(jdom.failure())) {
                refusedByBoth++;
            }
            if (!ours.equals(jdom)) {
                mismatches.add(name + "\n    new:  " + summary(ours) + "\n    JDOM: " + summary(jdom));
            }
        }

        void assertNoMismatches() {
            assertThat(mismatches).as("%d differences, the first %d:%n%s", mismatches.size(), MISMATCHES_SHOWN,
                    String.join("\n", mismatches.subList(0, Math.min(MISMATCHES_SHOWN, mismatches.size())))).isEmpty();
        }

        private static String summary(Outcome outcome) {
            return outcome.refused() ? "refused: " + outcome.failure() : String.join("\n          ", outcome.results());
        }
    }

    private static Outcome callOutcome(Call call) {
        try {
            Object result = call.run();
            return new Outcome(null, List.of("accepted: " + result));
        } catch (Exception e) {
            return Outcome.failed(category(e));
        }
    }

    /** JDOM's {@code Illegal*Exception}s are {@code IllegalArgumentException}s; anything else must be the same class. */
    private static String category(Throwable failure) {
        if (failure instanceof IllegalArgumentException) {
            return IllegalArgumentException.class.getName();
        }
        if (failure instanceof NullPointerException) {
            return NullPointerException.class.getName();
        }
        return failure.getClass().getName();
    }

    private static String parseFailure(int line, int column, String message) {
        return "SAXParseException at " + line + ":" + column + " " + message;
    }

    private static Outcome describe(XmlDocument document) {
        List<String> results = new ArrayList<>();
        for (Style style : STYLES) {
            results.add(style.name() + " document: " + bounded(document.toXml(style.ours())));
            results.add(style.name() + " root: " + bounded(document.getRootElement().toXml(style.ours())));
        }
        StringBuilder tree = new StringBuilder();
        document.getContent().forEach(node -> dump(node, tree));
        results.add("tree: " + bounded(tree.toString()));
        return new Outcome(null, results);
    }

    private static Outcome describe(Document document) {
        List<String> results = new ArrayList<>();
        for (Style style : STYLES) {
            XMLOutputter outputter = new XMLOutputter(style.jdom().get());
            results.add(style.name() + " document: " + bounded(outputter.outputString(document)));
            results.add(style.name() + " root: " + bounded(outputter.outputString(document.getRootElement())));
        }
        StringBuilder tree = new StringBuilder();
        document.getContent().forEach(node -> dump(node, tree));
        results.add("tree: " + bounded(tree.toString()));
        return new Outcome(null, results);
    }

    private static void dump(XmlContent node, StringBuilder out) {
        switch (node) {
            case XmlElement element -> {
                out.append("<").append(element.getQualifiedName()).append(" {").append(quote(element.getNamespaceURI())).append('}');
                for (XmlAttribute attribute : element.getAttributes()) {
                    out.append(" @").append(attribute.getQualifiedName()).append('{').append(quote(attribute.getNamespace().uri()))
                            .append("}=").append(quote(attribute.getValue()));
                }
                out.append(" declared").append(element.declarationList().stream()
                        .map(namespace -> namespace.prefix() + "=" + quote(namespace.uri())).sorted().toList());
                out.append(" scope").append(element.getNamespacesInScope().stream()
                        .map(namespace -> namespace.prefix() + "=" + quote(namespace.uri())).toList());
                out.append('>');
                element.getContent().forEach(child -> dump(child, out));
                out.append("</>");
            }
            case XmlText text -> out.append("Text(").append(quote(text.text())).append(')');
            case XmlCdata cdata -> out.append("CDATA(").append(quote(cdata.text())).append(')');
            case XmlComment comment -> out.append("Comment(").append(quote(comment.text())).append(')');
            case XmlProcessingInstruction pi -> out.append("PI(").append(pi.target()).append(',').append(quote(pi.data())).append(')');
        }
    }

    private static void dump(Content node, StringBuilder out) {
        switch (node) {
            case Element element -> {
                out.append("<").append(element.getQualifiedName()).append(" {").append(quote(element.getNamespaceURI())).append('}');
                for (Attribute attribute : element.getAttributes()) {
                    out.append(" @").append(attribute.getQualifiedName()).append('{').append(quote(attribute.getNamespaceURI()))
                            .append("}=").append(quote(attribute.getValue()));
                }
                out.append(" declared").append(element.getAdditionalNamespaces().stream()
                        .map(namespace -> namespace.getPrefix() + "=" + quote(namespace.getURI())).sorted().toList());
                out.append(" scope").append(element.getNamespacesInScope().stream()
                        .map(namespace -> namespace.getPrefix() + "=" + quote(namespace.getURI())).toList());
                out.append('>');
                element.getContent().forEach(child -> dump(child, out));
                out.append("</>");
            }
            case CDATA cdata -> out.append("CDATA(").append(quote(cdata.getText())).append(')');
            case Text text -> out.append("Text(").append(quote(text.getText())).append(')');
            case Comment comment -> out.append("Comment(").append(quote(comment.getText())).append(')');
            case ProcessingInstruction pi -> out.append("PI(").append(pi.getTarget()).append(',').append(quote(pi.getData())).append(')');
            default -> out.append("unexpected ").append(node.getClass().getSimpleName());
        }
    }

    private static String quote(String value) {
        StringBuilder out = new StringBuilder("\"");
        for (char c : value.toCharArray()) {
            if (c < 0x20 || c > 0x7e || c == '"' || c == '\\') {
                out.append(String.format("\\u%04x", (int) c));
            } else {
                out.append(c);
            }
        }
        return out.append('"').toString();
    }

    private static String bounded(String value) {
        if (value.length() <= LONG_OUTPUT) {
            return value;
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(UTF_8));
            return "length " + value.length() + " sha256 " + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String describeInput(String value) {
        if (value == null) {
            return "null";
        }
        String shown = value.length() > 120 ? value.substring(0, 120) + "... (" + value.length() + " chars)" : value;
        return quote(shown);
    }

    // ------------------------------------------------------------------ generated trees

    private static final String[] NAMES = {"a", "b", "item", "rule", "x-y", "_z"};
    private static final String[][] ELEMENT_NAMESPACES = {
        {"", ""}, {"", ""}, {"", "urn:d1"}, {"", "urn:d2"}, {"p", "urn:p1"}, {"p", "urn:p2"}, {"q", "urn:q1"}, {"r", "urn:p1"}};
    private static final String[][] ATTRIBUTE_NAMESPACES = {{"p", "urn:p1"}, {"p", "urn:p2"}, {"q", "urn:q1"}, {"r", "urn:p1"}};
    private static final String[] TEXT_ALPHABET = {
        "<", ">", "&", "\"", "'", "\n", "\r", "\t", " ", "\u00a0", "\u0085", "\u2028", "\uD83D\uDE00", "\u00e9"};
    private static final String[] WHITESPACE = {" ", "\t", "\r", "\n"};
    private static final String[] XML_SPACE_VALUES = {"preserve", "default", "PRESERVE", "foo"};
    private static final String[] PI_TARGETS = {"p", "x-y", "_z", "item", DISABLE, ENABLE};
    private static final String[] SWITCH_TARGETS = {DISABLE, ENABLE};

    /** One tree built twice from one operation list: once through the new API, once through JDOM. */
    private static final class Twin {
        private final long seed;
        private final Random random;
        private final XmlDocument ourDocument = new XmlDocument();
        private final Document jdomDocument = new Document();
        private final List<XmlElement> ours = new ArrayList<>();
        private final List<Element> jdom = new ArrayList<>();
        private final List<Integer> depths = new ArrayList<>();
        private final List<String> mismatches = new ArrayList<>();
        private int refusedByBoth;

        private Twin(long seed) {
            this.seed = seed;
            this.random = new Random(seed);
        }

        static Twin generate(long seed) {
            Twin twin = new Twin(seed);
            try {
                twin.build();
            } catch (Diverged e) {
                // the mismatch is recorded; the two trees are no longer the same tree
            }
            return twin;
        }

        private void build() {
            int before = random.nextInt(3);
            for (int i = 0; i < before; i++) {
                topLevel();
            }
            String name = pick(NAMES);
            String[] namespace = pick(ELEMENT_NAMESPACES);
            XmlElement ourRoot = new XmlElement(name, XmlNamespace.of(namespace[0], namespace[1]));
            Element jdomRoot = new Element(name, Namespace.getNamespace(namespace[0], namespace[1]));
            if (both("setRootElement", () -> ourDocument.setRootElement(ourRoot), () -> jdomDocument.setRootElement(jdomRoot))) {
                track(ourRoot, jdomRoot, 0);
            }
            int operations = random.nextInt(41);
            for (int i = 0; i < operations; i++) {
                operate();
            }
            int after = random.nextInt(3);
            for (int i = 0; i < after; i++) {
                topLevel();
            }
        }

        private void topLevel() {
            switch (random.nextInt(3)) {
                case 0 -> {
                    String text = text();
                    both("document comment", () -> ourDocument.addContent(new XmlComment(text)),
                            () -> jdomDocument.addContent(new Comment(text)));
                }
                case 1 -> {
                    String target = pick(PI_TARGETS);
                    String data = text();
                    both("document PI", () -> ourDocument.addContent(new XmlProcessingInstruction(target, data)),
                            () -> jdomDocument.addContent(new ProcessingInstruction(target, data)));
                }
                default -> {
                    // white space is allowed outside the root (B23a); other text is refused by both
                    String text = random.nextBoolean() ? whitespace() : text();
                    both("document text", () -> ourDocument.addContent(new XmlText(text)),
                            () -> jdomDocument.addContent(new Text(text)));
                }
            }
        }

        private void operate() {
            int index = random.nextInt(ours.size());
            XmlElement our = ours.get(index);
            Element their = jdom.get(index);
            switch (random.nextInt(17)) {
                case 0, 1 -> {
                    if (depths.get(index) >= 6) {
                        return;
                    }
                    String name = pick(NAMES);
                    String[] namespace = pick(ELEMENT_NAMESPACES);
                    XmlElement ourChild = new XmlElement(name, XmlNamespace.of(namespace[0], namespace[1]));
                    Element jdomChild = new Element(name, Namespace.getNamespace(namespace[0], namespace[1]));
                    if (both("addContent(element)", () -> our.addContent(ourChild), () -> their.addContent(jdomChild))) {
                        track(ourChild, jdomChild, depths.get(index) + 1);
                    }
                }
                case 2 -> {
                    String[] namespace = pick(ELEMENT_NAMESPACES);
                    value("addNamespaceDeclaration " + namespace[0] + "=" + namespace[1],
                            () -> our.addNamespaceDeclaration(XmlNamespace.of(namespace[0], namespace[1])),
                            () -> their.addNamespaceDeclaration(Namespace.getNamespace(namespace[0], namespace[1])));
                }
                case 3 -> {
                    String[] namespace = pick(ELEMENT_NAMESPACES);
                    both("setNamespace " + namespace[0] + "=" + namespace[1],
                            () -> our.setNamespace(XmlNamespace.of(namespace[0], namespace[1])),
                            () -> their.setNamespace(Namespace.getNamespace(namespace[0], namespace[1])));
                }
                case 4 -> {
                    String name = pick(NAMES);
                    String value = text();
                    both("setAttribute " + name, () -> our.setAttribute(name, value), () -> their.setAttribute(name, value));
                }
                case 5 -> {
                    String name = pick(NAMES);
                    String value = text();
                    String[] namespace = pick(ATTRIBUTE_NAMESPACES);
                    setPrefixedAttribute(our, their, name, value, namespace[0], namespace[1]);
                }
                case 6 -> {
                    String name = pick(NAMES);
                    value("removeAttribute " + name, () -> our.removeAttribute(name), () -> their.removeAttribute(name));
                }
                case 7 -> {
                    String text = random.nextInt(8) == 0 ? null : text();
                    both("addContent(text)", () -> our.addContent(new XmlText(text)), () -> their.addContent(new Text(text)));
                }
                case 8 -> {
                    String text = whitespace();
                    both("addContent(whitespace)", () -> our.addContent(new XmlText(text)), () -> their.addContent(new Text(text)));
                }
                case 9 -> {
                    String text = switch (random.nextInt(4)) {
                        case 0 -> null;
                        case 1 -> "";
                        case 2 -> whitespace();
                        default -> text();
                    };
                    both("addContent(CDATA)", () -> our.addContent(new XmlCdata(text)), () -> their.addContent(new CDATA(text)));
                }
                case 10 -> {
                    String text = text();
                    both("addContent(comment)", () -> our.addContent(new XmlComment(text)), () -> their.addContent(new Comment(text)));
                }
                case 11 -> {
                    String target = pick(PI_TARGETS);
                    String data = text();
                    both("addContent(PI)", () -> our.addContent(new XmlProcessingInstruction(target, data)),
                            () -> their.addContent(new ProcessingInstruction(target, data)));
                }
                case 12 -> {
                    String text = switch (random.nextInt(3)) {
                        case 0 -> null;
                        case 1 -> "";
                        default -> text();
                    };
                    both("setText", () -> our.setText(text), () -> their.setText(text));
                }
                case 13 -> {
                    String value = pick(XML_SPACE_VALUES);
                    both("xml:space=" + value, () -> our.setAttribute(new XmlAttribute("space", value, XmlNamespace.XML)),
                            () -> their.setAttribute(new Attribute("space", value, Namespace.XML_NAMESPACE)));
                }
                case 14 -> both("space=preserve", () -> our.setAttribute("space", "preserve"),
                        () -> their.setAttribute("space", "preserve"));
                case 15 -> {
                    // a sequence of TrAX escaping switches, with and without data, some with text between them
                    int count = 1 + random.nextInt(3);
                    for (int i = 0; i < count; i++) {
                        String target = pick(SWITCH_TARGETS);
                        String data = random.nextBoolean() ? "" : text();
                        both("addContent(" + target + ")", () -> our.addContent(new XmlProcessingInstruction(target, data)),
                                () -> their.addContent(new ProcessingInstruction(target, data)));
                        if (random.nextBoolean()) {
                            String text = text();
                            both("addContent(text)", () -> our.addContent(new XmlText(text)), () -> their.addContent(new Text(text)));
                        }
                    }
                }
                default -> {
                    // replace a prefixed attribute through setAttribute(XmlAttribute) with another prefix for its URI
                    List<XmlAttribute> prefixed = our.getAttributes().stream()
                            .filter(attribute -> !attribute.getNamespace().prefix().isEmpty()).toList();
                    if (prefixed.isEmpty()) {
                        return;
                    }
                    XmlAttribute existing = prefixed.get(random.nextInt(prefixed.size()));
                    String prefix = existing.getNamespace().prefix().equals("s") ? "t" : "s";
                    setPrefixedAttribute(our, their, existing.getName(), text(), prefix, existing.getNamespace().uri());
                }
            }
        }

        private void setPrefixedAttribute(XmlElement our, Element their, String name, String value, String prefix, String uri) {
            both("setAttribute " + prefix + ":" + name + " {" + uri + "}",
                    () -> our.setAttribute(new XmlAttribute(name, value, XmlNamespace.of(prefix, uri))),
                    () -> their.setAttribute(new Attribute(name, value, Namespace.getNamespace(prefix, uri))));
        }

        private void track(XmlElement our, Element their, int depth) {
            ours.add(our);
            jdom.add(their);
            depths.add(depth);
        }

        private boolean both(String operation, Call ourCall, Call jdomCall) {
            Outcome our = callOutcome(() -> {
                ourCall.run();
                return "";
            });
            Outcome their = callOutcome(() -> {
                jdomCall.run();
                return "";
            });
            return agree(operation, our, their);
        }

        private void value(String operation, Call ourCall, Call jdomCall) {
            agree(operation, callOutcome(ourCall), callOutcome(jdomCall));
        }

        private boolean agree(String operation, Outcome our, Outcome their) {
            if (!our.equals(their)) {
                mismatches.add("seed " + seed + " " + operation + "\n    new:  " + our + "\n    JDOM: " + their);
                throw new Diverged();
            }
            if (our.refused()) {
                refusedByBoth++;
            }
            return !our.refused();
        }

        private String text() {
            return switch (random.nextInt(6)) {
                case 0 -> "";
                case 1 -> whitespace();
                default -> {
                    StringBuilder text = new StringBuilder();
                    int length = 1 + random.nextInt(6);
                    for (int i = 0; i < length; i++) {
                        text.append(pick(TEXT_ALPHABET));
                    }
                    yield text.toString();
                }
            };
        }

        private String whitespace() {
            StringBuilder text = new StringBuilder();
            int length = 1 + random.nextInt(4);
            for (int i = 0; i < length; i++) {
                text.append(pick(WHITESPACE));
            }
            return text.toString();
        }

        private <T> T pick(T[] values) {
            return values[random.nextInt(values.length)];
        }
    }

    /** Thrown when the two sides of a generated tree disagree, so the rest of its operations are skipped. */
    private static final class Diverged extends RuntimeException {
        private static final long serialVersionUID = 1L;

        Diverged() {
            super(null, null, false, false);
        }
    }

    // ------------------------------------------------------------------ text and CDATA documents

    private static final String[] TEXT_PARTS = {"a", " ", "  ", "&amp;", "&#65;", "&#x1F600;", "\n", "\r\n", "]]&gt;", "\u00e9", "xyz"};
    private static final String[] CDATA_PARTS = {"", " ", "b", "\n", "]]", "x y", "\r\n", "<&>"};

    /** Element {@code e<depth>} with 0 to 6 parts; a child element is a part only below depth 3 (depths 0 to 2). */
    private static void textAndCdataElement(Random random, StringBuilder xml, int depth) {
        xml.append("<e").append(depth).append('>');
        int parts = random.nextInt(7);
        for (int i = 0; i < parts; i++) {
            switch (random.nextInt(5)) {
                case 0 -> xml.append(TEXT_PARTS[random.nextInt(TEXT_PARTS.length)]);
                case 1 -> xml.append("<![CDATA[").append(CDATA_PARTS[random.nextInt(CDATA_PARTS.length)]).append("]]>");
                case 2 -> xml.append("<![CDATA[]]>");
                case 3 -> xml.append(random.nextBoolean() ? "<!--c-->" : "<?p d?>");
                default -> {
                    if (depth < 3) {
                        textAndCdataElement(random, xml, depth + 1);
                    }
                }
            }
        }
        xml.append("</e").append(depth).append('>');
    }

    // ------------------------------------------------------------------ documents with TrAX escaping switches

    private static int countSwitches(List<XmlContent> content) {
        int switches = 0;
        for (XmlContent node : content) {
            if (node instanceof XmlProcessingInstruction pi && (pi.target().equals(DISABLE) || pi.target().equals(ENABLE))) {
                switches++;
            } else if (node instanceof XmlElement element) {
                switches += countSwitches(element.getContent());
            }
        }
        return switches;
    }

    private static final String[] SWITCHES = {
        "<?" + DISABLE + "?>", "<?" + ENABLE + "?>", "<?" + DISABLE + " d?>", "<?" + ENABLE + "  x y?>"};
    private static final String[] SWITCH_TEXT = {
        "&lt;t&gt;", "a&amp;b", " ", "  ", "\n", "\r\n", "x\ty", "&#13;", "&quot;'", "&#x1F600;", "\u00e9", "]]&gt;", "z"};
    private static final String[] SWITCH_ATTRIBUTE_VALUES = {"", "&lt;", "&amp;&quot;", "&#10;&#13;&#9;", "&#x1F600;", "'", "v"};
    private static final String[] SWITCH_NAMESPACE_URIS = {"urn:a&amp;b", "urn:&quot;q&lt;", "urn:x"};
    private static final String[] TOP_LEVEL_MISC = {"<!--c-->", "<?p d?>", " ", "\n"};

    /**
     * A document with switches before, inside and after the root, alone and in runs, among text,
     * CDATA, comments, other instructions, elements with attributes and namespace URIs that need
     * escaping, and {@code xml:space}.
     *
     * @return the number of switches written
     */
    private static int switchDocument(Random random, StringBuilder xml) {
        int switches = topLevelMisc(random, xml);
        switches += switchElement(random, xml, 0);
        return switches + topLevelMisc(random, xml);
    }

    private static int topLevelMisc(Random random, StringBuilder xml) {
        int switches = 0;
        int count = random.nextInt(3);
        for (int i = 0; i < count; i++) {
            if (random.nextBoolean()) {
                xml.append(SWITCHES[random.nextInt(SWITCHES.length)]);
                switches++;
            } else {
                xml.append(TOP_LEVEL_MISC[random.nextInt(TOP_LEVEL_MISC.length)]);
            }
        }
        return switches;
    }

    /** Element {@code e<depth>}, perhaps prefixed, with up to 8 parts; a child element only below depth 3. */
    private static int switchElement(Random random, StringBuilder xml, int depth) {
        int switches = 0;
        String name = (random.nextInt(4) == 0 ? "p:e" : "e") + depth;
        xml.append('<').append(name);
        if (name.startsWith("p:") || random.nextInt(4) == 0) {
            xml.append(" xmlns:p=\"").append(SWITCH_NAMESPACE_URIS[random.nextInt(SWITCH_NAMESPACE_URIS.length)]).append('"');
        }
        int attributes = random.nextInt(3);
        for (int i = 0; i < attributes; i++) {
            xml.append(" a").append(i).append("=\"").append(SWITCH_ATTRIBUTE_VALUES[random.nextInt(SWITCH_ATTRIBUTE_VALUES.length)]).append('"');
        }
        switch (random.nextInt(8)) {
            case 0 -> xml.append(" xml:space=\"preserve\"");
            case 1 -> xml.append(" xml:space=\"default\"");
            default -> {
                // no xml:space
            }
        }
        xml.append('>');
        int parts = random.nextInt(9);
        for (int i = 0; i < parts; i++) {
            switch (random.nextInt(8)) {
                case 0, 1, 2 -> {
                    xml.append(SWITCHES[random.nextInt(SWITCHES.length)]);
                    switches++;
                }
                case 3 -> xml.append(SWITCH_TEXT[random.nextInt(SWITCH_TEXT.length)]);
                case 4 -> xml.append(random.nextBoolean() ? "<![CDATA[ <c> ]]>" : "<![CDATA[]]>");
                case 5 -> xml.append(random.nextBoolean() ? "<!--m-->" : "<?p d?>");
                default -> {
                    if (depth < 3) {
                        switches += switchElement(random, xml, depth + 1);
                    } else {
                        xml.append(SWITCH_TEXT[random.nextInt(SWITCH_TEXT.length)]);
                    }
                }
            }
        }
        xml.append("</").append(name).append('>');
        return switches;
    }

    // ------------------------------------------------------------------ listed edge documents

    private static List<String> edgeDocuments() {
        List<String> documents = new ArrayList<>(List.of(
                // Appendix A
                "<r a=\"1\"/>",
                "<flowsheet xmlns=\"flowsheets.oscarehr.org\" name=\"n\" display_name=\"d\" zeta=\"1\" alpha=\"2\" xmlns:x=\"urn:x\" "
                        + "x:b=\"3\"><item value_name=\"v\" measurement_type=\"A1C\" display_name=\"dd\"/></flowsheet>",
                "<r>line1\nline2\r\nline3 &lt; &amp; &gt; &quot; &apos; &#65; &#x1F600; <![CDATA[<raw> & ]]>tail<!--c--><?pi data?>"
                        + "<e/><e></e><e> </e></r>",
                "<a>\n  <b>  text  </b>\n  <c>one<d/>two</c>\n  <e>   </e>\n  <f xml:space=\"preserve\">  keep <g/> </f>\n"
                        + "  <h><![CDATA[  cd  ]]></h><i>x<!--cm-->y</i><j><k><l>deep</l></k></j>\n</a>",
                "<?xml version=\"1.0\" encoding=\"ISO-8859-1\" standalone=\"yes\"?><!--before--><?pi x?><r a=\"1\"/><!--after-->",
                "<b:e xmlns:z='urn:z' xmlns:b='urn:b' xmlns:a='urn:a' c:p='1' xmlns:c='urn:c' q='2'><b:k xmlns:b='urn:b' a:r='1'/>"
                        + "<k xmlns:b='urn:other'><b:m/></k><n xmlns='urn:d'><o/></n></b:e>",
                "<r a=\" x\ty\nz \" b='q\"q'><c xmlns=\"u1\"><d xmlns=\"\"/><e xmlns=\"u1\"/></c></r>",
                "<r><![CDATA[l1\nl2\r\nl3 \t]]><?p?><?q  d  ?><!-- c\nd --></r>",
                "<r>  <![CDATA[ x ]]>  </r>",
                "<r><a/><![CDATA[   ]]><b/></r>",
                "<r><a/> t1 <b/>\n\n<c/></r>",
                "<r xml:space='preserve'> <a xml:space='default'> <b/> </a> </r>",
                "<report>t1<a/>t2</report>",
                "<i><!--c--></i>", "<i><?p d?></i>", "<i><e/></i>", "<i>  <!--c-->  </i>", "<i><!--a--><!--b--></i>",
                "<i>a<![CDATA[b]]>c</i>", "<i><![CDATA[ ]]></i>", "<i>\n</i>", "<i>a<!--c-->b</i>", "<i> a <e/></i>", "<i><e/> a </i>",
                "<r xml:space='preserve'><a><b/> </a></r>",
                "<r><a xml:space='preserve'><b> <c/> </b></a></r>",
                "<r xml:space='PRESERVE'> <a/> </r>",
                "<r><a xml:space='preserve'/><b/></r>",
                "<r xml:space='preserve'><a xml:space='foo'> <b/> </a></r>",
                "<r><a space='preserve'> <b/> </a></r>",
                "<i>x<![CDATA[]]>y</i>", "<i><![CDATA[]]>y</i>", "<i>  <![CDATA[]]>  </i>",
                "<a xmlns:xml='http://www.w3.org/XML/1998/namespace'><b xml:lang='en'/></a>",
                "<a xmlns:p='urn:p'><p:b xmlns:p='urn:p'/><c xmlns:p='urn:p' p:x='1'/></a>",
                "<a xmlns='urn:d'><b xmlns='urn:d'/><c xmlns=''><d xmlns=''/></c></a>",
                "<report a='1'/>", "<report xmlns='urn:d'/>", "<l xmlns='urn:d' xmlns:p='urn:p'><p:report/></l>",
                "<l xmlns:p='urn:p' xmlns:q='urn:q'><p:report/></l>", "<l xmlns:q='urn:q'><report/></l>",
                // Appendix C
                "<a><b></a>", "<flowsheet>\n<item></flowsheet>", "", "<p:a/>", "<a>&undefined;</a>", "<a/><b/>", "<a>&#1;</a>",
                "<!DOCTYPE root><root/>",
                "<?xml version=\"1.0\" encoding=\"FAKE-ENC\"?><a/>",
                "<a xmlns='1abc'/>", "<a xmlns='$x'/>", "<a xmlns='-x'/>", "<a xmlns=' x'/>", "<p:a xmlns:p='1x'/>",
                "<a xmlns:q='1x'/>",
                "<?xml version='1.1'?><p:a xmlns:p='urn:x'><b xmlns:p=''/></p:a>",
                "<a><?a:b d?></a>",
                "<?xml version='1.1'?><a>&#x1;</a>",
                "<a xmlns='x y'/>",
                "<xmlfoo:a xmlns:xmlfoo='urn:x'/>", "<XMLa:a xmlns:XMLa='urn:x'/>", "<XML:a xmlns:XML='urn:x'/>",
                "<Xmlns:a xmlns:Xmlns='urn:x'/>",
                "<a><?xml-stylesheet href='x'?></a>",
                "<?xml version='1.1'?><a>x&#x85;y\u2028z\u0085w</a>",
                "<a xmlns='http://www.w3.org/XML/1998/namespace'/>",
                "<a xmlns:x='http://www.w3.org/2000/xmlns/'/>",
                // Appendix D
                "<i>x<![CDATA[]]></i>", "<i><![CDATA[]]></i>", "<i><![CDATA[a]]><![CDATA[b]]></i>",
                "<i><![CDATA[a]]><![CDATA[]]>b</i>", "<i><![CDATA[a]]>b<![CDATA[c]]></i>", "<i>a<![CDATA[]]><![CDATA[b]]>c</i>",
                "<i>x<![CDATA[]]><e/>y</i>", "<i>x<![CDATA[]]><!--c-->y</i>", "<i>a&amp;<![CDATA[]]>&lt;b</i>",
                "<i><![CDATA[a]]>&amp;</i>", "<i>x<![CDATA[ ]]>y</i>", "<i>a<![CDATA[]]>b<![CDATA[]]>c</i>",
                "<i>a\r\nb<![CDATA[c\r\nd]]></i>",
                "<e>]]&gt;<![CDATA[]]></e>", "<e>]]&gt;<![CDATA[x]]></e>", "<e>]]&gt;</e>",
                "<i>x<!---->y</i>", "<i>x<!----><![CDATA[]]>y</i>", "<e>]]&gt;<!----><![CDATA[]]></e>",
                "<i><!-- --><!----></i>", "<!----><!--y--><r><!----></r><!----><!--z-->",
                // the step 8 list
                "<a xmlnsfoo='1' b='2'/>", "<a xmlns-x='1'/>", "<a xmlns:xmlnsx='urn:x' xmlnsx:y='1'/>", "<a xml='1' xmlfoo='2'/>",
                "<a xml:lang='en' xml:space='default'/>", "<xmlns/>", "<a xmlns:XML='urn:x'/>", "<a xmlns:Xmlns='urn:x'/>",
                "<?xml version='1.1'?><a>&#x85;</a>", "<?xml version='1.1'?><a>\u2028</a>",
                // namespace URIs and attribute values that need escaping
                "<a xmlns:p='urn:a&amp;b&quot;c&lt;d' p:x='1'/>", "<a xmlns='urn:&#9;x'/>",
                "<a b='&#xD;&#xA;&#x9;' c='\uD83D\uDE00'>\uD83D\uDE00&#x10FFFF;</a>",
                // TrAX escaping switches (Appendix A rule 10)
                "<?" + DISABLE + "?><z a='&lt;'>&lt;z&gt;</z>",
                "<z/><?" + DISABLE + "?><!--m-->",
                "<r xml:space='preserve'><?" + DISABLE + "?> &lt;a&gt; <k> &lt;b&gt; </k><?" + ENABLE + "?> &lt;c&gt; </r>",
                "<r><?" + DISABLE + "?>&lt;p&gt;<?" + ENABLE + " x?>&lt;q&gt;</r>",
                "<r><?" + DISABLE + "?></r>", "<r><?" + ENABLE + "?></r>", "<r><?" + DISABLE + "?><?" + ENABLE + "?></r>",
                "<r>\n  <?" + DISABLE + "?>\n  &lt;p&gt;\n  <k/>\n</r>",
                "<?" + ENABLE + "?><?" + DISABLE + " d?>\n<r a='&quot;&#10;'><k b='&amp;'>&#x1F600;&#13;</k></r><?" + ENABLE + "?>",
                "<r><?javax.xml.transform.Disable-output-escaping?>&lt;a&gt;<?" + DISABLE + "x?>&lt;b&gt;</r>",
                "<r><k><?" + DISABLE + "?>&lt;k&gt;</k>&lt;a&gt;<?" + DISABLE + "?><p:m xmlns:p='urn:a&amp;&quot;'/><n xmlns='urn:&lt;'/></r>",
                "<r><?" + DISABLE + "?><![CDATA[ c ]]>  &lt;a&gt;  <!--m--><?" + DISABLE + "?> <?" + ENABLE + "?>&lt;b&gt;<k/></r>"));
        documents.add(withAttributes(200));
        documents.add(withAttributes(201));
        documents.add("<e>".repeat(100) + "</e>".repeat(100));
        documents.add("<e>".repeat(101) + "</e>".repeat(101));
        documents.add("<a>" + "&amp;".repeat(100_000) + "</a>");
        documents.add("<a>" + "&amp;".repeat(100_001) + "</a>");
        documents.add("<a>" + "x".repeat(10 * 1024 * 1024) + "</a>");
        documents.add("<a>" + "&#65;".repeat(100_001) + "</a>");
        return documents;
    }

    private static List<byte[]> edgeByteDocuments() {
        return List.of(
                new byte[] {'<', 'a', '>', (byte) 0xC3, 0x28, '<', '/', 'a', '>'},
                new byte[] {'<', 'a', '>', (byte) 0xE2, (byte) 0x82},
                "<?xml version=\"1.0\" encoding=\"UTF-16\"?><a/>".getBytes(UTF_8),
                concat(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF}, "<a>\u00e9</a>".getBytes(UTF_8)),
                concat(new byte[] {(byte) 0xFF, (byte) 0xFE}, "<a>\u00e9</a>".getBytes(StandardCharsets.UTF_16LE)));
    }

    private static byte[] concat(byte[] first, byte[] second) {
        byte[] all = new byte[first.length + second.length];
        System.arraycopy(first, 0, all, 0, first.length);
        System.arraycopy(second, 0, all, first.length, second.length);
        return all;
    }

    private static String withAttributes(int count) {
        StringBuilder xml = new StringBuilder("<a");
        for (int i = 0; i < count; i++) {
            xml.append(" a").append(i).append("='v'");
        }
        return xml.append("/>").toString();
    }

    // ------------------------------------------------------------------ illegal input

    private record PairedCall(String name, Call ours, Call jdom) {
    }

    private static List<PairedCall> pairedIllegalCalls() {
        return List.of(
                // step 3's illegal list
                new PairedCall("setAttribute(a, bad\\u0001)", () -> new XmlElement("x").setAttribute("a", "bad\u0001"),
                        () -> new Element("x").setAttribute("a", "bad\u0001")),
                new PairedCall("setAttribute(1a, v)", () -> new XmlElement("x").setAttribute("1a", "v"),
                        () -> new Element("x").setAttribute("1a", "v")),
                new PairedCall("setAttribute(a:b, v)", () -> new XmlElement("x").setAttribute("a:b", "v"),
                        () -> new Element("x").setAttribute("a:b", "v")),
                new PairedCall("setAttribute(xmlns, v)", () -> new XmlElement("x").setAttribute("xmlns", "v"),
                        () -> new Element("x").setAttribute("xmlns", "v")),
                new PairedCall("setText(bad\\u0001)", () -> new XmlElement("x").setText("bad\u0001"),
                        () -> new Element("x").setText("bad\u0001")),
                new PairedCall("element 1x", () -> new XmlElement("1x"), () -> new Element("1x")),
                new PairedCall("setAttribute(a, lone high surrogate)", () -> new XmlElement("x").setAttribute("a", "\uD83D"),
                        () -> new Element("x").setAttribute("a", "\uD83D")),
                new PairedCall("comment a--b", () -> new XmlComment("a--b"), () -> new Comment("a--b")),
                new PairedCall("CDATA a]]>b", () -> new XmlCdata("a]]>b"), () -> new CDATA("a]]>b")),
                // B11: the name is checked before the value
                new PairedCall("setAttribute(1a, null)", () -> new XmlElement("x").setAttribute("1a", null),
                        () -> new Element("x").setAttribute("1a", null)),
                new PairedCall("setAttribute(xmlns, null)", () -> new XmlElement("x").setAttribute("xmlns", null),
                        () -> new Element("x").setAttribute("xmlns", null)),
                new PairedCall("attribute(1a, null)", () -> new XmlAttribute("1a", null), () -> new Attribute("1a", null)),
                new PairedCall("attribute(xmlns, null)", () -> new XmlAttribute("xmlns", null), () -> new Attribute("xmlns", null)),
                new PairedCall("attribute(1a, null, p=u)", () -> new XmlAttribute("1a", null, XmlNamespace.of("p", "u")),
                        () -> new Attribute("1a", null, Namespace.getNamespace("p", "u"))),
                new PairedCall("attribute(null, null)", () -> new XmlAttribute(null, null), () -> new Attribute(null, null)),
                new PairedCall("attribute(a, null, default namespace)", () -> new XmlAttribute("a", null, XmlNamespace.of("u")),
                        () -> new Attribute("a", null, Namespace.getNamespace("u"))),
                new PairedCall("attribute(1a, v, default namespace)", () -> new XmlAttribute("1a", "v", XmlNamespace.of("u")),
                        () -> new Attribute("1a", "v", Namespace.getNamespace("u"))),
                new PairedCall("attribute(a, bad\\u0001, default namespace)",
                        () -> new XmlAttribute("a", "bad\u0001", XmlNamespace.of("u")),
                        () -> new Attribute("a", "bad\u0001", Namespace.getNamespace("u"))),
                // B30 nulls
                new PairedCall("setAttribute(a, null)", () -> new XmlElement("x").setAttribute("a", null),
                        () -> new Element("x").setAttribute("a", null)),
                new PairedCall("attribute(null, v)", () -> new XmlAttribute(null, "v"), () -> new Attribute(null, "v")),
                new PairedCall("element null", () -> new XmlElement(null), () -> new Element(null)),
                new PairedCall("addContent(null)", () -> new XmlElement("x").addContent((XmlContent) null),
                        () -> new Element("x").addContent((Content) null)),
                new PairedCall("addNamespaceDeclaration(null)", () -> new XmlElement("x").addNamespaceDeclaration(null),
                        () -> new Element("x").addNamespaceDeclaration(null)),
                new PairedCall("setNamespace(null)", () -> new XmlElement("x").setNamespace(null).getNamespaceURI(),
                        () -> new Element("x").setNamespace(null).getNamespaceURI()),
                new PairedCall("comment null", () -> new XmlComment(null), () -> new Comment(null)),
                new PairedCall("PI null target", () -> new XmlProcessingInstruction(null, "d"), () -> new ProcessingInstruction(null, "d")),
                new PairedCall("PI null data", () -> new XmlProcessingInstruction("p", null),
                        () -> new ProcessingInstruction("p", (String) null)),
                // the default namespace declared on a no-namespace element
                new PairedCall("addNamespaceDeclaration of a default namespace on a no-namespace element",
                        () -> new XmlElement("e").addNamespaceDeclaration(XmlNamespace.of("urn:d")),
                        () -> new Element("e").addNamespaceDeclaration(Namespace.getNamespace("urn:d"))),
                // B27, refused
                new PairedCall("setNamespace over an earlier declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    return e.setNamespace(XmlNamespace.of("p", "u2")).getNamespaceURI();
                }, () -> {
                    Element e = new Element("e");
                    e.addNamespaceDeclaration(Namespace.getNamespace("p", "u1"));
                    return e.setNamespace(Namespace.getNamespace("p", "u2")).getNamespaceURI();
                }),
                new PairedCall("setNamespace over an attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .setNamespace(XmlNamespace.of("p", "u2")).getNamespaceURI(),
                        () -> new Element("e").setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u1")))
                                .setNamespace(Namespace.getNamespace("p", "u2")).getNamespaceURI()),
                new PairedCall("addNamespaceDeclaration over the element's namespace",
                        () -> new XmlElement("e", XmlNamespace.of("p", "u1")).addNamespaceDeclaration(XmlNamespace.of("p", "u2")),
                        () -> new Element("e", Namespace.getNamespace("p", "u1")).addNamespaceDeclaration(Namespace.getNamespace("p", "u2"))),
                new PairedCall("addNamespaceDeclaration of NONE in a default namespace",
                        () -> new XmlElement("e", XmlNamespace.of("u")).addNamespaceDeclaration(XmlNamespace.NONE),
                        () -> new Element("e", Namespace.getNamespace("u")).addNamespaceDeclaration(Namespace.NO_NAMESPACE)),
                new PairedCall("addNamespaceDeclaration over an earlier declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    return e.addNamespaceDeclaration(XmlNamespace.of("p", "u2"));
                }, () -> {
                    Element e = new Element("e");
                    e.addNamespaceDeclaration(Namespace.getNamespace("p", "u1"));
                    return e.addNamespaceDeclaration(Namespace.getNamespace("p", "u2"));
                }),
                new PairedCall("addNamespaceDeclaration over an attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .addNamespaceDeclaration(XmlNamespace.of("p", "u2")),
                        () -> new Element("e").setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u1")))
                                .addNamespaceDeclaration(Namespace.getNamespace("p", "u2"))),
                new PairedCall("setAttribute over the element's namespace",
                        () -> new XmlElement("e", XmlNamespace.of("p", "u1"))
                                .setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u2"))).getAttributes().size(),
                        () -> new Element("e", Namespace.getNamespace("p", "u1"))
                                .setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u2"))).getAttributes().size()),
                new PairedCall("setAttribute over a declaration", () -> {
                    XmlElement e = new XmlElement("e");
                    e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                    return e.setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u2"))).getAttributes().size();
                }, () -> {
                    Element e = new Element("e");
                    e.addNamespaceDeclaration(Namespace.getNamespace("p", "u1"));
                    return e.setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u2"))).getAttributes().size();
                }),
                new PairedCall("setAttribute over another attribute's prefix",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("y", "1", XmlNamespace.of("p", "u1")))
                                .setAttribute(new XmlAttribute("x", "2", XmlNamespace.of("p", "u2"))).getAttributes().size(),
                        () -> new Element("e").setAttribute(new Attribute("y", "1", Namespace.getNamespace("p", "u1")))
                                .setAttribute(new Attribute("x", "2", Namespace.getNamespace("p", "u2"))).getAttributes().size()),
                new PairedCall("setAttribute over the prefix of the attribute of the same local name",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .setAttribute(new XmlAttribute("x", "2", XmlNamespace.of("p", "u2"))).getAttributes().size(),
                        () -> new Element("e").setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u1")))
                                .setAttribute(new Attribute("x", "2", Namespace.getNamespace("p", "u2"))).getAttributes().size()),
                new PairedCall("an attribute in a default namespace", () -> new XmlAttribute("x", "1", XmlNamespace.of("u1")).getValue(),
                        () -> new Attribute("x", "1", Namespace.getNamespace("u1")).getValue()),
                // B27, allowed
                new PairedCall("default namespace element with a no-namespace attribute",
                        () -> new XmlElement("e", XmlNamespace.of("u1")).setAttribute("x", "1").toXml(XmlFormat.raw()),
                        () -> new XMLOutputter().outputString(new Element("e", Namespace.getNamespace("u1")).setAttribute("x", "1"))),
                new PairedCall("child redeclaring its parent's prefix", () -> {
                    XmlElement parent = new XmlElement("e", XmlNamespace.of("p", "u2"));
                    parent.addContent(new XmlElement("c", XmlNamespace.of("p", "u1")));
                    return parent.toXml(XmlFormat.raw());
                }, () -> {
                    Element parent = new Element("e", Namespace.getNamespace("p", "u2"));
                    parent.addContent(new Element("c", Namespace.getNamespace("p", "u1")));
                    return new XMLOutputter().outputString(parent);
                }),
                new PairedCall("same prefix and URI on element and attribute",
                        () -> new XmlElement("e", XmlNamespace.of("p", "u1"))
                                .setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1"))).toXml(XmlFormat.raw()),
                        () -> new XMLOutputter().outputString(new Element("e", Namespace.getNamespace("p", "u1"))
                                .setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u1"))))),
                new PairedCall("prefixed and plain attributes of one local name",
                        () -> new XmlElement("e").setAttribute(new XmlAttribute("x", "1", XmlNamespace.of("p", "u1")))
                                .setAttribute("x", "2").toXml(XmlFormat.raw()),
                        () -> new XMLOutputter().outputString(new Element("e")
                                .setAttribute(new Attribute("x", "1", Namespace.getNamespace("p", "u1"))).setAttribute("x", "2"))),
                new PairedCall("the same declaration twice", () -> {
                    XmlElement e = new XmlElement("e");
                    return e.addNamespaceDeclaration(XmlNamespace.of("p", "u1")) + " " + e.addNamespaceDeclaration(XmlNamespace.of("p", "u1"));
                }, () -> {
                    Element e = new Element("e");
                    return e.addNamespaceDeclaration(Namespace.getNamespace("p", "u1")) + " "
                            + e.addNamespaceDeclaration(Namespace.getNamespace("p", "u1"));
                }));
    }

    private static List<String[]> namespacePairs() {
        return XmlElementUnitTest.namespaceCases()
                .map(arguments -> new String[] {(String) arguments.get()[0], (String) arguments.get()[1]})
                .toList();
    }

    private static final String[] NAME_ALPHABET = {
        "a", "Z", "x", "m", "l", "s", "1", "-", ".", "_", ":", "\u0300", "\u00b7", "\u0660", "\u3007", "\u00e9", "\u0e46",
        "\u2028", " ", "\u0001", "\uD83D", "\uD83D\uDE00", "\uFFFE", "\u4e00", "\u0f39", "\u06dd"};
    private static final String[] VALUE_ALPHABET = {
        "a", " ", "-", "--", "]", "]]>", "?", "?>", ">", "<", "&", "\t", "\n", "\r", "\u0000", "\u0001", "\u0085", "\u2028",
        "\uD83D", "\uDE00", "\uD83D\uDE00", "\uFFFE", "\uFFFF", "\u00e9", "#", "1", "$"};

    private static String randomString(Random random, String[] alphabet) {
        StringBuilder value = new StringBuilder();
        int length = random.nextInt(7);
        for (int i = 0; i < length; i++) {
            value.append(alphabet[random.nextInt(alphabet.length)]);
        }
        return value.toString();
    }

    private static List<PairedCall> nameCalls(String name) {
        String shown = describeInput(name);
        return List.of(
                new PairedCall("element " + shown, () -> new XmlElement(name).getName(), () -> new Element(name).getName()),
                new PairedCall("element in prefix " + shown, () -> new XmlElement("e", name, "urn:x").getQualifiedName(),
                        () -> new Element("e", name, "urn:x").getQualifiedName()),
                new PairedCall("attribute " + shown, () -> new XmlAttribute(name, "v").getQualifiedName(),
                        () -> new Attribute(name, "v").getQualifiedName()),
                new PairedCall("setAttribute name " + shown, () -> new XmlElement("e").setAttribute(name, "v").getAttributes().size(),
                        () -> new Element("e").setAttribute(name, "v").getAttributes().size()),
                new PairedCall("namespace prefix " + shown, () -> XmlNamespace.of(name, "urn:x").prefix(),
                        () -> Namespace.getNamespace(name, "urn:x").getPrefix()),
                new PairedCall("PI target " + shown, () -> new XmlProcessingInstruction(name, "d").target(),
                        () -> new ProcessingInstruction(name, "d").getTarget()),
                // with a null second argument, so the order of the checks is compared too (B11)
                new PairedCall("attribute with a null value " + shown, () -> new XmlAttribute(name, null).getName(),
                        () -> new Attribute(name, null).getName()),
                new PairedCall("setAttribute with a null value " + shown,
                        () -> new XmlElement("e").setAttribute(name, null).getAttributes().size(),
                        () -> new Element("e").setAttribute(name, null).getAttributes().size()),
                new PairedCall("PI target with null data " + shown, () -> new XmlProcessingInstruction(name, null).target(),
                        () -> new ProcessingInstruction(name, (String) null).getTarget()),
                new PairedCall("namespace prefix with a null URI " + shown, () -> XmlNamespace.of(name, null).uri(),
                        () -> Namespace.getNamespace(name, null).getURI()),
                new PairedCall("element with prefix p and a null URI " + shown, () -> new XmlElement(name, "p", null).getName(),
                        () -> new Element(name, "p", null).getName()));
    }

    private static final String[] DOCUMENT_TEXTS = {
        "", " ", "\t", "\r", "\n", "\r\n", " \t\r\n", "x", " x ", "\u00a0", "\u0085", "\u2028", null};

    private static List<PairedCall> pairedDocumentCalls() {
        List<PairedCall> calls = new ArrayList<>(List.of(
                new PairedCall("document with a null root", () -> allFormats(new XmlDocument(null)),
                        () -> allFormats(new Document((Element) null))),
                new PairedCall("root of a document with a null root", () -> new XmlDocument(null).getRootElement().getName(),
                        () -> new Document((Element) null).getRootElement().getName()),
                new PairedCall("getContent of an empty document", () -> new XmlDocument().getContent().size(),
                        () -> new Document().getContent().size()),
                new PairedCall("getContent of a comment-only document",
                        () -> new XmlDocument().addContent(new XmlComment("c")).getContent().size(),
                        () -> new Document().addContent(new Comment("c")).getContent().size()),
                new PairedCall("getContent after the root is detached", () -> {
                    XmlDocument document = new XmlDocument(new XmlElement("r")).addContent(new XmlComment("c"));
                    document.detachRootElement();
                    return document.getContent().size();
                }, () -> {
                    Document document = new Document(new Element("r")).addContent(new Comment("c"));
                    document.detachRootElement();
                    return document.getContent().size();
                }),
                new PairedCall("getContent after removeContent", () -> {
                    XmlDocument document = new XmlDocument(new XmlElement("r"));
                    document.removeContent();
                    return document.getContent().size();
                }, () -> {
                    Document document = new Document(new Element("r"));
                    document.removeContent();
                    return document.getContent().size();
                }),
                new PairedCall("output after the root is detached", () -> {
                    XmlDocument document = new XmlDocument(new XmlElement("r")).addContent(new XmlComment("c"));
                    document.detachRootElement();
                    return allFormats(document);
                }, () -> {
                    Document document = new Document(new Element("r")).addContent(new Comment("c"));
                    document.detachRootElement();
                    return allFormats(document);
                }),
                new PairedCall("white space, comment, instruction and root", () -> allFormats(new XmlDocument()
                        .addContent(new XmlComment("c")).addContent(new XmlText("\n ")).addContent(new XmlProcessingInstruction("p", "d"))
                        .addContent(new XmlText("\t")).addContent(new XmlElement("r")).addContent(new XmlText(" "))
                        .addContent(new XmlComment("z"))),
                        () -> allFormats(new Document().addContent(new Comment("c")).addContent(new Text("\n "))
                                .addContent(new ProcessingInstruction("p", "d")).addContent(new Text("\t")).addContent(new Element("r"))
                                .addContent(new Text(" ")).addContent(new Comment("z")))),
                new PairedCall("a second root after white space", () -> new XmlDocument().addContent(new XmlText(" "))
                        .addContent(new XmlElement("a")).addContent(new XmlElement("b")).getContent().size(),
                        () -> new Document().addContent(new Text(" ")).addContent(new Element("a")).addContent(new Element("b"))
                                .getContent().size())));
        for (String text : DOCUMENT_TEXTS) {
            String shown = describeInput(text);
            calls.add(new PairedCall("text " + shown + " after the root",
                    () -> allFormats(new XmlDocument(new XmlElement("r")).addContent(new XmlText(text))),
                    () -> allFormats(new Document(new Element("r")).addContent(new Text(text)))));
            calls.add(new PairedCall("text " + shown + " before the root",
                    () -> allFormats(new XmlDocument().addContent(new XmlText(text)).addContent(new XmlElement("r"))),
                    () -> allFormats(new Document().addContent(new Text(text)).addContent(new Element("r")))));
            calls.add(new PairedCall("text " + shown + " alone", () -> allFormats(new XmlDocument().addContent(new XmlText(text))),
                    () -> allFormats(new Document().addContent(new Text(text)))));
            calls.add(new PairedCall("text " + shown + " counted with the root",
                    () -> new XmlDocument(new XmlElement("r")).addContent(new XmlText(text)).getContent().size(),
                    () -> new Document(new Element("r")).addContent(new Text(text)).getContent().size()));
            calls.add(new PairedCall("CDATA " + shown + " after the root",
                    () -> allFormats(new XmlDocument(new XmlElement("r")).addContent(new XmlCdata(text))),
                    () -> allFormats(new Document(new Element("r")).addContent(new CDATA(text)))));
        }
        return calls;
    }

    private static String allFormats(XmlDocument document) {
        return String.join(" | ", STYLES.stream().map(style -> style.name() + ": " + document.toXml(style.ours())).toList());
    }

    private static String allFormats(Document document) {
        return String.join(" | ", STYLES.stream()
                .map(style -> style.name() + ": " + new XMLOutputter(style.jdom().get()).outputString(document)).toList());
    }

    private static List<PairedCall> valueCalls(String value) {
        String shown = describeInput(value);
        return List.of(
                new PairedCall("text " + shown, () -> new XmlText(value).getValue(), () -> new Text(value).getValue()),
                new PairedCall("CDATA " + shown, () -> new XmlCdata(value).getValue(), () -> new CDATA(value).getValue()),
                new PairedCall("comment " + shown, () -> new XmlComment(value).getValue(), () -> new Comment(value).getValue()),
                new PairedCall("PI data " + shown, () -> new XmlProcessingInstruction("p", value).data(),
                        () -> new ProcessingInstruction("p", value).getData()),
                new PairedCall("setAttribute value " + shown, () -> new XmlElement("e").setAttribute("a", value).getAttributeValue("a"),
                        () -> new Element("e").setAttribute("a", value).getAttributeValue("a")),
                new PairedCall("setText " + shown, () -> new XmlElement("e").setText(value).getText(),
                        () -> new Element("e").setText(value).getText()),
                new PairedCall("namespace URI " + shown, () -> XmlNamespace.of("p", value).uri(),
                        () -> Namespace.getNamespace("p", value).getURI()),
                new PairedCall("default namespace URI " + shown, () -> XmlNamespace.of(value).uri(),
                        () -> Namespace.getNamespace(value).getURI()));
    }
}
