/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-only
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, version 3 of the License.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * CARLOS EMR Project
 * https://github.com/carlos-emr/carlos
 */
package io.github.carlos_emr.carlos.form.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** The engine serves every form by the same rules: what is special about a form belongs in its package. */
@Tag("unit")
@DisplayName("Architecture of the form engine")
class FormEngineArchitectureUnitTest {
    private static final Path JAVA = Path.of("src/main/java/io/github/carlos_emr/carlos/form/engine");
    private static final Path SCRIPTS = Path.of("src/main/webapp/js/native-form");
    private static final Path STYLES = Path.of("src/main/webapp/css/native-form");
    private static final Path SPECIFICATION = Path.of("src/main/resources/native-forms/spec");
    private static final Path SAMPLES = Path.of("src/test/resources/native-forms/samples/authoring");
    private static final Path OLD_CATALOG = Path.of("src/main/resources/native-forms/catalog.json");
    private static final Path MIGRATIONS = Path.of("database/mysql/migration");

    /** Names of forms that are also words of the engine. A new entry needs a reason: "annual" is the planner of the yearly examination, a page of CARLOS. */
    private static final Set<String> WORDS = Set.of("annual");

    /** Uses the directions of a prescription in words, which are written in one place only, a class that is named after a form. */
    private static final Path DIRECTIONS = JAVA.resolve("operation/MedicationReader.java");

    private static final Pattern SEED = Pattern.compile("\\('((?:[^']|'')+)','([^']*)','([^']*)',\\d+\\)");

    @Test
    @DisplayName("should not name any form, address or table of a form")
    void shouldNotNameForms_inEngineSources() throws IOException {
        var names = names();
        assertThat(names).as("The lists that name the forms were found").hasSizeGreaterThan(100).contains("visit-check", "form2minwalk", "formalpha", "vtform")
                .doesNotContain("setupform");
        var pattern = Pattern.compile("(?<![\\p{Alnum}])(?:" + names.stream().map(Pattern::quote).collect(Collectors.joining("|")) + ")(?![\\p{Alnum}])", Pattern.CASE_INSENSITIVE);
        var found = findings(pattern, JAVA, SCRIPTS, STYLES, SPECIFICATION);
        found.entrySet().removeIf(entry -> entry.getKey().startsWith(DIRECTIONS + ":") && entry.getValue().equals("formBPMH"));
        assertThat(found).isEmpty();
    }

    @Test
    @DisplayName("should not use the earlier engine")
    void shouldNotReferToOldEngine_inEngineSources() throws IOException {
        assertThat(findings(Pattern.compile("form\\.structured|(?:js|css)/native-forms/"), JAVA, SCRIPTS, STYLES)).isEmpty();
    }

    @Test
    @DisplayName("should not find classes, beans or code by a name")
    void shouldNotLoadCode_byName() throws IOException {
        assertThat(findings(Pattern.compile("Class\\.forName|\\.loadClass\\(|ClassLoader|java\\.lang\\.reflect|\\.newInstance\\(|MethodHandles|ServiceLoader"
                + "|ScriptEngine|ExpressionParser|SpringUtils|\\.getBean\\(|ProcessBuilder|Runtime\\.getRuntime"), JAVA)).isEmpty();
        assertThat(findings(Pattern.compile("\\beval\\s*\\(|new\\s+Function\\b|\\bimport\\s*\\(|document\\.write|(?:inner|outer)HTML|insertAdjacentHTML|srcdoc"), SCRIPTS)).isEmpty();
    }

    /** Lower-case names from the seeds of the form list, the catalogue of the earlier engine and the test packages. */
    private static Set<String> names() throws IOException {
        var result = new TreeSet<String>();
        for (var release : json(OLD_CATALOG).get("releases")) {
            add(result, release, "id", "formClass", "table");
            release.path("views").forEach(view -> result.add(view.textValue()));
        }
        try (var files = Files.walk(MIGRATIONS)) {
            for (var file : files.filter(path -> path.toString().endsWith(".sql")).toList()) {
                String text = Files.readString(file);
                int start = text.indexOf("INSERT INTO `encounterForm` VALUES");
                if (start < 0) continue;
                var seed = SEED.matcher(text).region(start, text.indexOf(";\n", start));
                while (seed.find()) {
                    result.add(seed.group(1).replace("''", "'"));
                    // A page for several forms gets the name of the form as a parameter.
                    String[] address = seed.group(2).split("[?&]formName=");
                    result.add(address.length > 1 ? address[1].replaceAll("&.*$", "") : address[0].replaceAll("^.*/|[.?].*$", ""));
                    result.add(seed.group(3));
                }
            }
        }
        try (var samples = Files.list(SAMPLES)) {
            for (var sample : samples.toList()) {
                add(result, json(sample.resolve("form.json")), "id", "title");
                add(result, json(sample.resolve("storage.json")).path("record"), "table");
                var aliases = json(sample.resolve("registration.json")).path("aliases");
                for (String kind : List.of("names", "classes")) aliases.path(kind).forEach(name -> result.add(name.textValue()));
            }
        }
        var names = result.stream().map(name -> name.strip().toLowerCase(Locale.ROOT)).filter(name -> name.length() > 2).collect(Collectors.toCollection(TreeSet::new));
        assertThat(names).as("Every allowed word is still the name of a form").containsAll(WORDS);
        names.removeAll(WORDS);
        return names;
    }

    private static void add(Set<String> names, JsonNode node, String... fields) {
        for (String field : fields) if (node.path(field).isTextual()) names.add(node.get(field).textValue());
    }

    private static JsonNode json(Path file) throws IOException {
        return new ObjectMapper().readTree(file.toFile());
    }

    /** Matching text by file and line. */
    private static Map<String, String> findings(Pattern pattern, Path... directories) throws IOException {
        var files = new ArrayList<Path>();
        for (var directory : directories) {
            int before = files.size();
            try (var found = Files.walk(directory)) {
                found.filter(Files::isRegularFile).forEach(files::add);
            }
            assertThat(files.size()).as("Files in " + directory).isGreaterThan(before);
        }
        var result = new LinkedHashMap<String, String>();
        for (var file : files) {
            var lines = Files.readAllLines(file);
            for (int i = 0; i < lines.size(); i++) {
                var match = pattern.matcher(lines.get(i));
                while (match.find()) result.merge(file + ":" + (i + 1), match.group(), (one, other) -> one + ", " + other);
            }
        }
        return result;
    }
}
