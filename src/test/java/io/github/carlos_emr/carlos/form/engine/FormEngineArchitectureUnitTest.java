/*
 * Copyright (c) 2026 CARLOS Contributors. All Rights Reserved.
 * SPDX-License-Identifier: AGPL-3.0-or-later
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The engine serves every form by the same rules: what is special about a form belongs in its package. */
@Tag("unit")
@DisplayName("Architecture of the form engine")
class FormEngineArchitectureUnitTest {
    private static final Path JAVA = Path.of("src/main/java/io/github/carlos_emr/carlos/form/engine");
    private static final Path SCRIPTS = Path.of("src/main/webapp/js/native-form");
    private static final Path STYLES = Path.of("src/main/webapp/css/native-form");
    private static final Path SPECIFICATION = Path.of("src/main/resources/native-forms/spec");
    private static final Path SAMPLES = Path.of("src/test/resources/native-forms/samples/authoring");
    private static final Path MIGRATIONS = Path.of("database/mysql/migration");

    private static final Pattern ENGINE_IMPORT = Pattern.compile(
            "^\\s*import\\s+(?:static\\s+)?io\\.github\\.carlos_emr\\.carlos\\.form\\.engine\\.([a-z][a-z0-9_]*)\\.[^;]+;",
            Pattern.MULTILINE);
    private static final Pattern ENGINE_FQN = Pattern.compile(
            "io\\.github\\.carlos_emr\\.carlos\\.form\\.engine\\.([a-z][a-z0-9_]*)\\.[A-Z]");
    private static final Pattern LAZY_USAGE = Pattern.compile(
            "@(?:org\\.springframework\\.context\\.annotation\\.)?Lazy\\b|import\\s+org\\.springframework\\.context\\.annotation\\.Lazy\\s*;");

    /** Legacy pilot form identifiers formerly seeded in the retired format-2 bootstrap catalog. */
    private static final Set<String> RETIRED_PILOT_NAMES = Set.of(
            "2minwalk", "form2minwalk", "2MinWalk", "form2MinWalk",
            "internet-access", "formInternetAccess", "InternetAccess",
            "treatment-preference", "formtreatmentpref", "TreatmentPref", "formTreatmentPref");

    /** Names of forms that are also words of the engine. A new entry needs a reason: "annual" is the planner of the yearly examination, a page of CARLOS. */
    private static final Set<String> WORDS = Set.of("annual");

    /**
     * Exact text that would otherwise match a form name or a forbidden API. Everything else in these classes is checked.
     * WCB is a billing entity and letterhead is the sender at the top of a letter. The JDK ScopedValue factory creates
     * a key without looking up or instantiating any class by name.
     */
    private static final Map<String, List<String>> ALLOWED = Map.of(
            "contract/DeclaredContracts.java", List.of("\"directory.letterhead@1\""),
            "history/ChartOpening.java", List.of("private static final ScopedValue<Request> CURRENT = ScopedValue.newInstance();"),
            "operation/ClaimReportOperation.java", List.of("import io.github.carlos_emr.carlos.entities.WCB;", "var report = new WCB();"),
            "operation/LetterheadOperation.java", List.of("\"consultation_program_letterhead_enabled\""));

    private static final Pattern SEED = Pattern.compile("\\('((?:[^']|'')+)','([^']*)','([^']*)',\\d+\\)");

    @TempDir
    private Path directory;

    @Test
    @DisplayName("should not name any form, address or table of a form")
    void shouldNotNameForms_inEngineSources() throws IOException {
        assertThat(findings(formNames(), JAVA, SCRIPTS, STYLES, SPECIFICATION)).isEmpty();
        for (var entry : ALLOWED.entrySet()) {
            assertThat(Files.readString(JAVA.resolve(entry.getKey()))).as("Every allowed text is still in use").contains(entry.getValue());
        }
    }

    @Test
    @DisplayName("should find the name of a form everywhere but in the text that one class may contain")
    void shouldFindName_outsideOfAllowedText() throws IOException {
        Files.createDirectory(directory.resolve("contract"));
        Files.createDirectory(directory.resolve("operation"));
        for (String file : List.of("contract/DeclaredContracts.java", "operation/ClaimReportOperation.java",
                "operation/LetterheadOperation.java", "operation/OtherOperation.java", "ClaimReportOperation.java")) {
            Files.write(directory.resolve(file), List.of("import io.github.carlos_emr.carlos.entities.WCB;", "var report = new WCB();", "\"directory.letterhead@1\"",
                    "\"consultation_program_letterhead_enabled\"", "case \"wcb\", \"letterhead\" -> new WCB();", "\"formalpha\""));
        }
        assertThat(findings(formNames(), directory)).containsOnlyKeys(Stream.of(
                Stream.of(1, 2, 4, 5, 6).map(line -> "contract/DeclaredContracts.java:" + line),
                Stream.of(3, 4, 5, 6).map(line -> "operation/ClaimReportOperation.java:" + line),
                Stream.of(1, 2, 3, 5, 6).map(line -> "operation/LetterheadOperation.java:" + line),
                Stream.of(1, 2, 3, 4, 5, 6).map(line -> "operation/OtherOperation.java:" + line),
                Stream.of(1, 2, 3, 4, 5, 6).map(line -> "ClaimReportOperation.java:" + line))
                .flatMap(lines -> lines).map(place -> directory.resolve(place).toString()).toList());
    }

    @Test
    @DisplayName("should keep package identities, recipient mappings and edition branches out of CDS export")
    void shouldKeepFormsDeclarative_inExportSources() throws IOException {
        Path export = JAVA.getParent().getParent().resolve("demographic/cdsexport");
        var sources = json(Path.of("src/main/resources/cds-export/form-sources.json"));
        var tables = new TreeSet<String>();
        sources.path("roots").forEach(root -> tables.add(root.asText()));
        sources.path("children").forEach(child -> tables.add(child.path("table").asText()));
        assertThat(tables).isNotEmpty();
        var literals = Pattern.compile("\"(?:" + tables.stream().map(Pattern::quote).collect(Collectors.joining("|")) + ")\"");
        Path dao = JAVA.getParent().getParent().resolve("commn/dao");
        assertThat(findings(literals, export, dao.resolve("CdsExportIndirectPatientScopeReadSupport.java"),
                dao.resolve("CdsExportDataSummaryReadDao.java"))).isEmpty();
        var branches = Pattern.compile("(?:edition|recipient|linkId|formId)\\(\\)\\s*\\.equals\\(\\s*\"|"
                + "\"[^\"]+\"\\.equals\\([^)]*\\.(?:edition|recipient|linkId|formId)\\(|"
                + "switch\\s*\\([^)]*\\.(?:edition|recipient|linkId|formId)\\(|\"form[A-Z][A-Za-z0-9_]*\"");
        var service = export.resolve("service");
        var identities = formNames();
        for (String name : List.of("CdsExportEngineFormComposer", "CdsExportEncounterFormComposer",
                "CdsExportDataSummaryRegistry", "CdsExportDataSummaryPlanner", "CdsExportSavedFormXml")) {
            var file = service.resolve(name + ".java");
            assertThat(findings(identities, file)).isEmpty();
            assertThat(findings(branches, file)).isEmpty();
        }
    }

    /** Any name of a form as a word of its own. */
    private static Pattern formNames() throws IOException {
        var names = names();
        assertThat(names).as("The lists that name the forms were found").hasSizeGreaterThan(100).contains("visit-check", "form2minwalk", "formalpha", "vtform")
                .doesNotContain("setupform");
        return Pattern.compile("(?<![\\p{Alnum}])(?:" + names.stream().map(Pattern::quote).collect(Collectors.joining("|")) + ")(?![\\p{Alnum}])", Pattern.CASE_INSENSITIVE);
    }

    @Test
    @DisplayName("should access form data through the Jakarta persistence context")
    void shouldKeepDirectJdbcOutOfFormPersistence() throws IOException {
        var form = JAVA.getParent();
        var dao = form.getParent().resolve("commn/dao");
        var directAccess = Pattern.compile("java\\.sql\\.(?:Connection|DriverManager|PreparedStatement|Statement|ResultSet|ResultSetMetaData)\\b"
                + "|javax\\.sql\\.DataSource|org\\.springframework\\.jdbc\\.|LegacyJdbcQuery"
                + "|\\.(?:getConnection|prepareStatement|doWork|doReturningWork)\\s*\\(");
        assertThat(findings(directAccess, JAVA, form.resolve("model/nativeforms"), form.resolve("LegacyFormColumns.java"),
                form.resolve("LegacyRourkeRevision.java"), form.resolve("Rourke2009ChoiceHistory.java"),
                dao.resolve("EncounterFormDaoImpl.java"), dao.resolve("FormImportChecks.java"))).isEmpty();
    }

    @Test
    @DisplayName("should not use the earlier engine")
    void shouldNotReferToOldEngine_inEngineSources() throws IOException {
        assertThat(findings(Pattern.compile("form\\.structured|(?:js|css)/native-forms/"), JAVA, SCRIPTS, STYLES)).isEmpty();
    }

    @Test
    @DisplayName("should not find classes, beans or code by a name")
    void shouldNotLoadCode_byName() throws IOException {
        assertThat(findings(Pattern.compile("Class\\.forName|\\.loadClass\\(|ClassLoader|java\\.lang\\.reflect|\\.newInstance\\(|MethodHandles|\\bServiceLoader\\b"
                + "|ScriptEngine|ExpressionParser|SpringUtils|\\.getBean\\(|ProcessBuilder|Runtime\\.getRuntime"), JAVA)).isEmpty();
        assertThat(findings(Pattern.compile("\\beval\\s*\\(|new\\s+Function\\b|\\bimport\\s*\\(|document\\.write|(?:inner|outer)HTML|insertAdjacentHTML|srcdoc"), SCRIPTS)).isEmpty();
    }

    @Test
    @DisplayName("should keep the subpackage dependency graph strictly acyclic")
    void shouldHaveAcyclicSubpackageGraph_acrossFormEngine() throws IOException {
        Map<String, Set<String>> graph = new TreeMap<>();
        try (var files = Files.walk(JAVA)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                Path relative = JAVA.relativize(file);
                if (relative.getNameCount() < 2) continue;
                String sourcePkg = relative.getName(0).toString();
                graph.computeIfAbsent(sourcePkg, _ -> new TreeSet<>());
                String source = stripComments(Files.readString(file));
                for (Pattern pattern : List.of(ENGINE_IMPORT, ENGINE_FQN)) {
                    Matcher matcher = pattern.matcher(source);
                    while (matcher.find()) {
                        String targetPkg = matcher.group(1);
                        if (!targetPkg.equals(sourcePkg)) {
                            graph.get(sourcePkg).add(targetPkg);
                            graph.computeIfAbsent(targetPkg, _ -> new TreeSet<>());
                        }
                    }
                }
            }
        }
        assertThat(graph).containsKeys("contract", "status", "compiler", "catalog", "availability", "history", "operation");
        assertThat(tarjanCycles(graph)).as("Inter-package cycles in io.github.carlos_emr.carlos.form.engine.*").isEmpty();
    }

    @Test
    @DisplayName("should not rely on Spring @Lazy proxies inside the form engine")
    void shouldNotUseLazyProxies_inEngineSources() throws IOException {
        List<String> offending = new ArrayList<>();
        try (var files = Files.walk(JAVA)) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).sorted().toList()) {
                if (LAZY_USAGE.matcher(stripComments(Files.readString(file))).find()) {
                    offending.add(JAVA.relativize(file).toString());
                }
            }
        }
        assertThat(offending).as("@Lazy annotations are forbidden in form/engine/**").isEmpty();
    }

    /** Lower-case names from the seeds of the form list, the retired pilot catalog identifiers, and the test packages. */
    private static Set<String> names() throws IOException {
        var result = new TreeSet<>(RETIRED_PILOT_NAMES);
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
                // Without this file the records are in the tables of CARLOS, which have no name of a form.
                var storage = sample.resolve("storage.json");
                if (Files.exists(storage)) add(result, json(storage).path("record"), "table");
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

    /** Matching text by file and line, without the text that is allowed in the file. */
    private static Map<String, String> findings(Pattern pattern, Path... directories) throws IOException {
        var result = new LinkedHashMap<String, String>();
        for (var root : directories) {
            List<Path> files;
            try (var found = Files.walk(root)) {
                files = found.filter(Files::isRegularFile).toList();
            }
            assertThat(files).as("Files in " + root).isNotEmpty();
            for (var file : files) {
                var allowed = ALLOWED.getOrDefault(root.relativize(file).toString(), List.of());
                var lines = Files.readAllLines(file);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i);
                    for (String text : allowed) line = line.replace(text, " ");
                    var match = pattern.matcher(line);
                    while (match.find()) result.merge(file + ":" + (i + 1), match.group(), (one, other) -> one + ", " + other);
                }
            }
        }
        return result;
    }

    private static String stripComments(String source) {
        String withoutBlock = source.replaceAll("(?s)/\\*.*?\\*/", "");
        return withoutBlock.replaceAll("(?m)//.*$", "");
    }

    /** Tarjan's strongly connected components algorithm; returns all components of size > 1 sorted deterministically. */
    private static List<List<String>> tarjanCycles(Map<String, Set<String>> graph) {
        var index = new HashMap<String, Integer>();
        var lowlink = new HashMap<String, Integer>();
        var onStack = new HashSet<String>();
        Deque<String> stack = new ArrayDeque<>();
        List<List<String>> cycles = new ArrayList<>();
        int[] next = {0};

        class Dfs {
            void visit(String node) {
                index.put(node, next[0]);
                lowlink.put(node, next[0]);
                next[0]++;
                stack.push(node);
                onStack.add(node);

                for (String neighbor : graph.getOrDefault(node, Set.of())) {
                    if (!index.containsKey(neighbor)) {
                        visit(neighbor);
                        lowlink.put(node, Math.min(lowlink.get(node), lowlink.get(neighbor)));
                    } else if (onStack.contains(neighbor)) {
                        lowlink.put(node, Math.min(lowlink.get(node), index.get(neighbor)));
                    }
                }

                if (lowlink.get(node).equals(index.get(node))) {
                    List<String> component = new ArrayList<>();
                    String member;
                    do {
                        member = stack.pop();
                        onStack.remove(member);
                        component.add(member);
                    } while (!member.equals(node));
                    if (component.size() > 1) {
                        component.sort(Comparator.naturalOrder());
                        cycles.add(component);
                    }
                }
            }
        }

        var dfs = new Dfs();
        for (String node : graph.keySet()) {
            if (!index.containsKey(node)) dfs.visit(node);
        }
        cycles.sort(Comparator.comparing(List::getFirst));
        return cycles;
    }
}
