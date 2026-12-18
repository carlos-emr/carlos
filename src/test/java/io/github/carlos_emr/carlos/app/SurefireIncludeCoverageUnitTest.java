/**
 * Copyright (c) 2026. CARLOS EMR Project. All Rights Reserved.
 * This software is published under the GPL GNU General Public License.
 * This program is free software; you can redistribute it and/or
 * modify it under the terms of the GNU General Public License
 * as published by the Free Software Foundation; either version 2
 * of the License, or (at your option) any later version.
 * <p>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;
import javax.xml.xpath.XPath;
import javax.xml.xpath.XPathFactory;
import javax.xml.xpath.XPathNodes;

import io.github.carlos_emr.carlos.utility.XmlUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.util.AntPathMatcher;
import org.w3c.dom.Document;

/** Checks the repository's test class names against the Surefire selectors actually configured in the POM. */
@Tag("unit")
class SurefireIncludeCoverageUnitTest {
    private static final String CONFIG = "/project/build/plugins/plugin[artifactId='maven-surefire-plugin']/configuration/";
    private static final List<String> DEFAULT_INCLUDES = List.of("**/Test*.java", "**/*Test.java", "**/*Tests.java", "**/*TestCase.java");

    @Test
    @DisplayName("should not add test classes that the Surefire includes never select")
    void shouldNotAddTestClasses_thatSurefireNeverSelects() throws Exception {
        Path root = Path.of(System.getProperty("user.dir"));
        Path tests = root.resolve("src/test/java");
        assumeTrue(Files.isDirectory(tests), "test source tree not present");
        Set<String> unmatched = unselectedClasses(root, tests);
        try (var baseline = getClass().getResourceAsStream("/surefire-unmatched-baseline.txt")) {
            assertThat(baseline).as("Surefire discovery baseline").isNotNull();
            new String(baseline.readAllBytes(), StandardCharsets.UTF_8).lines().map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#")).forEach(unmatched::remove);
        }
        assertThat(unmatched).as("Test classes outside the pom.xml Surefire includes/excludes").isEmpty();
    }

    @Test
    void detectsBothUnmatchedAndExplicitlyExcludedTestsFromThePom(@TempDir Path root) throws Exception {
        Path tests = Files.createDirectories(root.resolve("src/test/java"));
        Path charts = Files.createDirectory(tests.resolve("charts"));
        for (String name : List.of("ChartHistoryTest", "ChartReaderUnitTest", "ChartWriterUnitTest")) {
            Files.createFile(charts.resolve(name + ".java"));
        }
        Files.writeString(root.resolve("pom.xml"), """
                <project xmlns="http://maven.apache.org/POM/4.0.0"><build><plugins><plugin>
                    <artifactId>maven-surefire-plugin</artifactId><configuration>
                        <includes><include>**/*UnitTest.java</include></includes>
                        <excludes><exclude>**/ChartWriterUnitTest.java</exclude></excludes>
                    </configuration>
                </plugin></plugins></build></project>
                """);
        assertThat(unselectedClasses(root, tests)).containsExactly("charts.ChartHistoryTest", "charts.ChartWriterUnitTest");
    }

    private static Set<String> unselectedClasses(Path root, Path tests) throws Exception {
        Document pom = XmlUtils.createSecureDocumentBuilderFactory().newDocumentBuilder().parse(root.resolve("pom.xml").toFile());
        XPath xpath = XPathFactory.newDefaultInstance().newXPath();
        List<String> configured = patterns(xpath, pom, "includes/include");
        List<String> includes = configured.isEmpty() ? DEFAULT_INCLUDES : configured;
        List<String> excludes = patterns(xpath, pom, "excludes/exclude");
        AntPathMatcher matcher = new AntPathMatcher("/");
        Set<String> unmatched = new TreeSet<>();
        try (Stream<Path> paths = Files.walk(tests)) {
            for (Path file : paths.filter(Files::isRegularFile).toList()) {
                String path = tests.relativize(file).toString().replace(java.io.File.separatorChar, '/');
                if (!path.endsWith("Test.java") && !path.endsWith("Tests.java")) continue;
                if (includes.stream().noneMatch(pattern -> matcher.match(pattern, path))
                        || excludes.stream().anyMatch(pattern -> matcher.match(pattern, path))) {
                    unmatched.add(path.substring(0, path.length() - ".java".length()).replace('/', '.'));
                }
            }
        }
        return unmatched;
    }

    private static List<String> patterns(XPath xpath, Document pom, String path) throws javax.xml.xpath.XPathExpressionException {
        List<String> values = new ArrayList<>();
        for (var node : xpath.evaluateExpression(CONFIG + path, pom, XPathNodes.class)) {
            values.add(node.getTextContent().trim());
        }
        return values;
    }
}
