/*
 * Copyright (c) 2026 CARLOS Contributors.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 */
package io.github.carlos_emr.carlos.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;
import javax.xml.transform.TransformerFactory;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** Keep application and library transformers on the same JDK provider in tests and production. */
@Tag("unit")
class TransformerProviderUnitTest {
    private static final Pattern DISCOVERY = Pattern.compile(
            "TransformerFactory\\s*\\.\\s*newInstance\\s*\\(|import\\s+static\\s+javax\\.xml\\.transform\\.TransformerFactory\\.(?:newInstance|\\*)");
    private static final Pattern SOURCE = Pattern.compile(".*\\.(java|jsp|jspx|jspf|tag|tagx)");

    @Test
    void shouldHaveNoCompetingProvidersEvenInTestScope() throws IOException {
        ClassLoader loader = getClass().getClassLoader();
        assertThat(Collections.list(loader.getResources("META-INF/services/javax.xml.transform.TransformerFactory")))
                .isEmpty();
        assertThatThrownBy(() -> Class.forName("net.sf.saxon.TransformerFactoryImpl", false, loader))
                .isInstanceOf(ClassNotFoundException.class);
        assertThat(TransformerFactory.newInstance().getClass()).isEqualTo(TransformerFactory.newDefaultInstance().getClass());
    }

    @Test
    void shouldNeverDiscoverTransformersInApplicationSources() throws IOException {
        List<Path> violations = new ArrayList<>();
        try (var paths = Files.walk(Path.of("src/main"))) {
            for (Path file : paths.filter(Files::isRegularFile)
                    .filter(path -> SOURCE.matcher(path.toString()).matches()).toList()) {
                if (DISCOVERY.matcher(Files.readString(file, java.nio.charset.StandardCharsets.ISO_8859_1)).find()) {
                    violations.add(file);
                }
            }
        }
        assertThat(violations).as("Use DomXml or select the JDK transformer explicitly").isEmpty();
    }
}
