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
 * rule {@code ban-obsolete-jdom} stops the jar; this test stops a stray import, a dependency
 * declaration or a lock-file entry, and a tree node cached in a field.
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

    private static final String FORBIDDEN_ARTIFACT = "<artifactId>" + "jdom2" + "</artifactId>";

    /**
     * A field declaration of a tree node or its parser: a modifier, then the type, then a name and
     * {@code =} or {@code ;}. {@code final} is not a modifier here, so a {@code final} local does
     * not match. A package-private field is not caught; a reviewer checks those.
     */
    private static final Pattern TREE_NODE_FIELD = Pattern.compile(
            "^\\s*(private|protected|public|static)[^(=]*\\bXml(Element|Document|TreeParser)\\b\\s+\\w+\\s*(=|;)");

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
        assertThat(pom).as("pom.xml size").isNotEmpty();
        assertThat(lock).as("dependencies-lock.json size").isNotEmpty();
        if (pom.contains(FORBIDDEN_ARTIFACT)) {
            offenders.add("pom.xml (declares the dependency)");
        }
        if (lock.toLowerCase(java.util.Locale.ROOT).contains("jdom")) {
            offenders.add("dependencies-lock.json");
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

    private static String read(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1);
    }
}
