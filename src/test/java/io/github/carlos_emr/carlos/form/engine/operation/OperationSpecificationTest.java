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
package io.github.carlos_emr.carlos.form.engine.operation;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The page that authors of packages read must say what the program does. */
@Tag("unit")
@DisplayName("Specification of operations")
class OperationSpecificationTest {
    private static final Pattern SECTION = Pattern.compile("(?m)^### `([^`]+)` \\((read|lookup|write), ([^)]*)\\)\\n\\nIn: (.*)\\.\\n(Rows|One row): (.*)\\.$(?:\\nChanges: (.*)\\.$)?");
    private static final Pattern PORT = Pattern.compile("`(=?)([A-Za-z.*]+)([?~!]?): ([a-z]+)`");
    private static final Pattern REMARK = Pattern.compile("new OperationResult[.]Remark\\(\"(\\w+)\"(,?)");
    /** How the page names the right with which the calling form is opened. */
    private static final String FORM = "right of the open form";
    private static final Pattern NAME = Pattern.compile("`([^`]+)`");

    private final String page = read();

    private static String read() {
        try {
            return Files.readString(Path.of("docs/native-forms/spec/operations.md"));
        } catch (IOException failure) {
            throw new IllegalStateException(failure);
        }
    }

    @Test
    void shouldDescribeEveryOperation_asTheProgramDeclaresIt() {
        var written = SECTION.matcher(page).results().collect(Collectors.toMap(section -> section.group(1), section -> List.of(section.group(2), section.group(3),
                new TreeMap<>(ports(section.group(4))), section.group(5), outputs(section.group(6)), names(section.group(7))), (_, _) -> List.of("twice"), TreeMap::new));
        var declared = DeclaredOperations.CONTRACTS.stream().collect(Collectors.toMap(Contract::id, contract -> List.of(lower(contract.kind()),
                needs(contract.privileges(FORM)),
                declared(contract), contract.rows() ? "Rows" : "One row", new TreeMap<>(contract.output().entrySet().stream()
                        .collect(Collectors.toMap(Map.Entry::getKey, output -> lower(output.getValue())))), contract.changes()), (_, _) -> List.of("twice"), TreeMap::new));

        assertThat(written.keySet()).isEqualTo(declared.keySet());
        assertThat(Pattern.compile("(?m)^### ").matcher(page).results().count()).isEqualTo(declared.size());
        declared.forEach((id, contract) -> assertThat(written.get(id)).as(id).isEqualTo(contract));
    }

    @Test
    void shouldDescribeEveryLink_asTheProgramDeclaresIt() {
        var written = new TreeMap<String, List<Object>>();
        for (var cells : table("## Links")) {
            written.put(NAME.matcher(cells.get(0)).results().findFirst().orElseThrow().group(1), List.of(new TreeMap<>(ports(cells.get(1))), cells.get(2)));
        }
        var declared = new TreeMap<String, List<Object>>();
        Links.TARGETS.forEach((target, link) -> declared.put(target, List.of(new TreeMap<>(link.parameters().entrySet().stream()
                .collect(Collectors.toMap(Map.Entry::getKey, port -> notation(port.getValue(), false)))), needs(link.needs(FORM)))));

        assertThat(written).isEqualTo(declared);
    }

    @Test
    void shouldListEveryFact_withItsType() {
        var written = new TreeMap<String, String>();
        for (var cells : table("## Facts")) {
            NAME.matcher(cells.get(0)).results().map(name -> name.group(1)).forEach(name -> assertThat(written.put(name, cells.get(1))).as(name).isNull());
        }
        var declared = new TreeMap<String, String>();
        ChartFacts.names().forEach(name -> declared.put(name, lower(ChartFacts.declared(name.replace("<key>", "example")))));

        assertThat(written).isEqualTo(declared);
    }

    /** A remark is found by its key only when it is needed, so a missing text would be noticed too late. */
    @ParameterizedTest
    @ValueSource(strings = {"en", "fr", "es", "pt_BR", "pl"})
    void shouldHaveText_forEveryRemark(String language) throws IOException {
        var texts = new Properties();
        try (var file = Files.newInputStream(Path.of("src/main/resources/oscarResources_" + language + ".properties"))) {
            texts.load(file);
        }
        var keys = new TreeMap<String, Boolean>();
        try (var sources = Files.list(Path.of("src/main/java", OperationResult.class.getPackageName().split("[.]")))) {
            for (var source : sources.toList()) REMARK.matcher(Files.readString(source)).results().forEach(found -> keys.put(found.group(1), !found.group(2).isEmpty()));
        }
        assertThat(keys).containsEntry("measurementRemoved", true).containsEntry("dueDateUnusable", true).containsEntry("episodeStateKept", false);
        keys.forEach((key, hasArguments) -> assertThat(texts.getProperty("form.engine.operation." + key)).as(key).isNotBlank().doesNotContain("\ufffd")
                .matches(text -> text.contains("{0}") == hasArguments));
    }

    /** A write that forgets it would run before its record has a number. */
    @Test
    void shouldAskForTheRecord_inEveryWriteThatReadsIt() throws Exception {
        try (var sources = Files.list(Path.of("src/main/java", OperationResult.class.getPackageName().split("[.]")))) {
            for (var source : sources.toList()) {
                var text = Files.readString(source);
                if (text.contains("Contract.of(Kind.WRITE")) assertThat(text.contains("boolean needsRecord()")).as(source.getFileName().toString()).isEqualTo(text.contains("context.record()"));
            }
        }
    }

    private static String needs(List<FormOperation.Privilege> all) {
        return all.stream().map(needed -> (needed.object().equals(FORM) ? FORM : '`' + needed.object() + '`') + ' ' + needed.right()).collect(Collectors.joining(", "));
    }

    private List<List<String>> table(String heading) {
        var section = page.substring(page.indexOf("\n" + heading + "\n") + heading.length() + 2);
        section = section.contains("\n## ") ? section.substring(0, section.indexOf("\n## ")) : section;
        return section.lines().filter(line -> line.startsWith("| `")).map(line -> List.of(line.substring(1).split("\\|", -1)).stream().map(String::strip).toList()).toList();
    }

    private static Set<String> names(String text) {
        return text == null ? Set.of() : NAME.matcher(text).results().map(name -> name.group(1)).collect(Collectors.toSet());
    }

    private static Map<String, String> ports(String text) {
        var ports = new LinkedHashMap<String, String>();
        PORT.matcher(text).results().forEach((MatchResult port) -> ports.put(port.group(2), port.group(1) + port.group(3) + ' ' + port.group(4)));
        assertThat(ports).as(text).hasSize((int) text.chars().filter(sign -> sign == '`').count() / 2);
        return ports;
    }

    private static Map<String, String> outputs(String text) {
        var outputs = new TreeMap<String, String>();
        for (var part : text.split("; ")) {
            NAME.matcher(part).results().forEach(name -> outputs.put(name.group(1), part.substring(0, part.indexOf(' '))));
        }
        return outputs;
    }

    private static Map<String, String> declared(Contract contract) {
        return contract.input().entrySet().stream().collect(Collectors.toMap(Map.Entry::getKey,
                port -> notation(port.getValue(), contract.details().contains(port.getKey())), (first, _) -> first, TreeMap::new));
    }

    private static String notation(FormOperation.Port port, boolean detail) {
        return (port.fixed() ? "=" : "") + (detail ? port.required() ? "!" : "~" : port.required() ? "" : "?") + ' ' + lower(port.type());
    }

    private static String lower(Enum<?> value) {
        return value.name().toLowerCase(Locale.ROOT);
    }
}
