/*
 * SPDX-License-Identifier: AGPL-3.0-or-later
 * Copyright (C) 2026 CARLOS Contributors
 */
package io.github.carlos_emr.carlos.utility.xml.tree;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Keeps JDOM out of CARLOS (#5482) and keeps XML tree nodes out of shared state. The Maven enforcer
 * rule {@code ban-obsolete-jdom} stops the jar; this test stops a JDOM package reference in
 * {@code src/main/java}, {@code src/main/webapp} (JSPs included) and {@code src/test/java}, a
 * dependency declaration or a lock-file entry, and a field declared {@code private}, {@code protected}, {@code public} or {@code static} in
 * {@code src/main/java} that holds a tree node or parser. It does not read {@code src/main/resources},
 * package-private fields or JSP {@code <%! %>} declarations; reviewers check those by hand.
 *
 * <p>Paths are relative to the Maven module root, which is the working directory under Surefire.
 * Each scan asserts how many files it walked, so a wrong working directory cannot pass by finding
 * nothing. Reads source text only; no XML is parsed here.
 */
@Tag("unit")
@DisplayName("JDOM removal policy")
class JdomRemovalPolicyUnitTest {

    /** Built in two pieces so that this file does not contain the text it forbids. */
    private static final String FORBIDDEN_PACKAGE = "org." + "jdom";

    private static final String FORBIDDEN_ARTIFACT_JDOM2 = "<artifactId>" + "jdom2" + "</artifactId>";

    private static final String FORBIDDEN_ARTIFACT_JDOM1 = "<artifactId>" + "jdom" + "</artifactId>";

    private static final String FORBIDDEN_GROUP = "<groupId>" + "org." + "jdom" + "</groupId>";

    /**
     * A field declared on one line with at least one of {@code private}, {@code protected},
     * {@code public}, {@code static}, {@code transient} or {@code volatile}, optionally after
     * same-line annotations (simple or qualified), where a tree type ({@code XmlElement},
     * {@code XmlDocument}, {@code XmlTreeParser} or {@code XmlContent}) appears anywhere in the
     * declared type before the field name, generics and array brackets included
     * ({@code Map<String, XmlDocument> CACHE}, {@code XmlElement items[]}). {@code final} may
     * follow one of those modifiers, as in {@code private static final}, but does not start a
     * match, so a {@code final} local such as {@code final XmlElement child = ...;} is not a field.
     * A {@code (} before the name keeps methods and constructors out, and a line that starts with
     * the type keeps locals and parameters out. Not caught, so a reviewer checks them: a bare
     * package-private field (no access, static, transient or volatile modifier, {@code final}-only
     * fields included), a declaration split over several lines, and a JSP {@code <%! %>}
     * declaration.
     */
    private static final Pattern TREE_NODE_FIELD = Pattern.compile(
            "^\\s*(?:@[\\w.]+(?:\\([^)]*\\))?\\s+)*(?:private|protected|public|static|transient|volatile)\\b"
                    + "[^(=;]*\\bXml(?:Element|Document|TreeParser|Content)\\b[^(=;]*\\s\\w+(?:\\s*\\[\\s*\\])*\\s*[=;]");

    private static final String TREE_PACKAGE_DIRECTORY = "utility/xml/tree/";

    private static final String THIS_FILE = "JdomRemovalPolicyUnitTest.java";

    @Test
    @DisplayName("no source, page or build file names JDOM")
    void shouldFindNoJdomReference_inSourcesPagesOrBuild() throws IOException {
        List<String> offenders = new ArrayList<>();
        int walked = 0;
        for (String root : List.of("src/main/java", "src/main/webapp", "src/test/java")) {
            try (Stream<Path> walk = Files.walk(Path.of(root))) {
                for (Path file : (Iterable<Path>) walk.filter(Files::isRegularFile)::iterator) {
                    if (file.getFileName().toString().equals(THIS_FILE)) {
                        continue;
                    }
                    walked++;
                    if (read(file).contains(FORBIDDEN_PACKAGE)) {
                        offenders.add(file.toString());
                    }
                }
            }
        }
        assertThat(walked).as("files walked under src/main/java, src/main/webapp and src/test/java")
                .isGreaterThan(1_000);

        String pom = read(Path.of("pom.xml"));
        String lock = read(Path.of("dependencies-lock.json"));
        String checksums = read(Path.of(".mvn/checksums/checksums.sha512"));
        assertThat(pom).as("pom.xml size").isNotEmpty();
        assertThat(lock).as("dependencies-lock.json size").isNotEmpty();
        assertThat(checksums).as(".mvn/checksums/checksums.sha512 size").isNotEmpty();
        if (pom.contains(FORBIDDEN_ARTIFACT_JDOM2) || pom.contains(FORBIDDEN_ARTIFACT_JDOM1)
                || pom.contains(FORBIDDEN_GROUP)) {
            offenders.add("pom.xml (declares the dependency)");
        }
        if (lock.toLowerCase(java.util.Locale.ROOT).contains("jdom")) {
            offenders.add("dependencies-lock.json");
        }
        if (checksums.toLowerCase(java.util.Locale.ROOT).contains("jdom")) {
            offenders.add(".mvn/checksums/checksums.sha512");
        }

        assertThat(offenders).as("files that still name JDOM").isEmpty();
    }

    @Test
    @DisplayName("no field outside the tree package holds an XML tree node or parser")
    void shouldHoldNoXmlTreeNode_inAField() throws IOException {
        List<String> offenders = new ArrayList<>();
        int walked = 0;
        try (Stream<Path> walk = Files.walk(Path.of("src/main/java"))) {
            for (Path file : (Iterable<Path>) walk
                    .filter(path -> Files.isRegularFile(path) && path.toString().endsWith(".java"))::iterator) {
                if (file.toString().replace('\\', '/').contains(TREE_PACKAGE_DIRECTORY)) {
                    continue;
                }
                walked++;
                List<String> lines = Files.readAllLines(file, StandardCharsets.ISO_8859_1);
                for (int i = 0; i < lines.size(); i++) {
                    if (TREE_NODE_FIELD.matcher(lines.get(i)).find()) {
                        offenders.add(file + ":" + (i + 1));
                    }
                }
            }
        }
        assertThat(walked).as("Java files walked under src/main/java").isGreaterThan(1_000);
        assertThat(offenders)
                .as("tree nodes and parsers are not thread-safe: create them where they are used")
                .isEmpty();
    }

    @Test
    @DisplayName("the field pattern matches a modifier-declared holder and not a method or local")
    void shouldMatchOnlyFieldDeclarations_inTheFieldPattern() {
        assertThat(TREE_NODE_FIELD.matcher(
                        "    private static final Map<String, XmlDocument> CACHE = null;").find())
                .isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    @Deprecated private XmlElement root;").find()).isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    @jakarta.annotation.Nullable private XmlElement root;").find())
                .isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    static XmlTreeParser PARSER;").find()).isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    transient XmlDocument cached;").find()).isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    volatile XmlContent current;").find()).isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    private XmlElement items[];").find()).isTrue();
        assertThat(TREE_NODE_FIELD.matcher("    public XmlDocument parse(InputStream in)").find())
                .isFalse();
        assertThat(TREE_NODE_FIELD.matcher("        XmlElement child = root.getChild(\"x\");").find())
                .isFalse();
        assertThat(TREE_NODE_FIELD.matcher("    void use(XmlElement element)").find()).isFalse();
        assertThat(TREE_NODE_FIELD.matcher("        final XmlElement child = root.getChild(\"x\");").find())
                .isFalse();
        assertThat(TREE_NODE_FIELD.matcher("final XmlDocument doc = parser.parse(in);").find()).isFalse();
    }

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
    }
}
