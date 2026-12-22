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

import io.github.carlos_emr.carlos.form.engine.expression.ValueType;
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
import java.util.TreeSet;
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

    /**
     * Texts that are not the number of a person, a practice, a claim or a telephone: words, codes of a list and identifiers of a
     * record. A new text stands here or among the numbers of its contract, so that nobody forgets to decide.
     */
    private static final Map<String, String> HARMLESS = """
            facts: now.time patient.lastName patient.firstName patient.middleNames patient.preferredName patient.aliases patient.pronoun patient.title patient.fullName
              patient.formattedName patient.birthYear patient.birthMonth patient.birthDay patient.ageText patient.sex patient.gender patient.hinType patient.hinProvince
              patient.rosterStatus patient.patientStatus patient.language patient.spokenLanguage patient.address patient.city patient.province patient.postal
              patient.familyDoctor.name patient.familyDoctor.lastName patient.familyDoctor.firstName
              patient.familyPhysician.name patient.familyPhysician.lastName patient.familyPhysician.firstName
              provider.lastName provider.firstName provider.formattedName provider.title provider.signature provider.specialty provider.specialtyCode
              mrp.lastName mrp.firstName mrp.formattedName mrp.title mrp.signature mrp.specialty mrp.specialtyCode
              clinic.name clinic.address clinic.city clinic.province clinic.postal appointment.reason appointment.location site.province
            measurement.latest@1: type value unit instruction comments id time
            measurement.history@1: type value unit instruction comments id time
            lab.results@1: id code value unit range abnormal status statusText labId origin issue
            medication.list@1: id name summary instructions dose schedule frequency route startText atc provider product directions reason minimumOnly maximumOnly
              writtenQuantity chartQuantity writtenRepeats chartRepeats version listVersion duration durationUnit quantity repeats
            medication.writtenRepeats@1: prescription repeats written
            allergy.list@1: id description type typeCode reaction severity severityCode startText summary listVersion
            issue.list@1: code system description
            note.byIssue@1: issue text provider
            prevention.list@1: id type name category dateText status statusText provider
            form.earlier@1: id row author origin
            form.recorded@1: id
            episode.current@1: id state
            episode.list@1: id state
            document.linked@1: id name status
            careTeam.member@1: name source
            directory.orderingPractitioner@1: name specialty source warning siteWarning
            billing.services@1: code
            billing.claims@1: diagnosis bodyPart side natureOfInjury employer employerAddress employerCity
            billing.employers@1: name address city
            measurement.type@1: type name description instruction rule
            directory.provider@1: lastName firstName formattedName title type specialty
            directory.specialist@1: id lastName firstName formattedName title address specialty warning
            directory.letterhead@1: code kind name address city province postal fullAddress
            code.search@1: code description group note
            preset.answers@1: question issue
            measurement.append@1: id leftOut
            prevention.append@1: id
            prevention.retire@1: id
            episode.advance@1: id state
            encounter.append@1: text
            medication.review@1: id
            requisition.link@1: id
            billing.claimReport@1: id
            """.replaceAll("\\n +", " ").lines().map(line -> line.split(": ", 2)).collect(Collectors.toMap(line -> line[0], line -> line[1]));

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

    /** The compiler refuses to shorten what is marked here, so a name that nobody has decided about could be cut unnoticed. */
    @Test
    void shouldDecideOfEveryText_whetherItIsTheNumberOfSomebody() {
        var numbers = numbers();
        var decided = new TreeMap<String, Set<String>>();
        HARMLESS.forEach((entry, names) -> assertThat(decided.computeIfAbsent(entry, _ -> new TreeSet<>()).addAll(List.of(names.split(" +")))).isTrue());
        numbers.forEach((entry, names) -> names.forEach(name -> assertThat(decided.computeIfAbsent(entry, _ -> new TreeSet<>()).add(name)).as(entry + ' ' + name).isTrue()));

        var texts = new TreeMap<String, Set<String>>();
        texts.put("facts", ChartFacts.names().stream().filter(name -> isText(ChartFacts.declared(name.replace("<key>", "example")))).collect(Collectors.toCollection(TreeSet::new)));
        for (var contract : DeclaredOperations.CONTRACTS) {
            var names = contract.output().entrySet().stream().filter(output -> isText(output.getValue())).map(Map.Entry::getKey).collect(Collectors.toCollection(TreeSet::new));
            if (!names.isEmpty()) texts.put(contract.id(), names);
        }
        assertThat(decided).isEqualTo(texts);
    }

    /** An author reads on the page why the compiler refuses a slice. */
    @Test
    void shouldListTheNumbers_asTheProgramMarksThem() {
        var written = new TreeMap<String, Set<String>>();
        for (var line : page.substring(page.indexOf("\n## Numbers of somebody\n")).split("\n## ")[1].lines().filter(line -> line.startsWith("| ") && !line.startsWith("| Fact or ")).toList()) {
            var cells = line.split("\\|");
            var names = NAME.matcher(cells[2]).results().map(name -> name.group(1)).toList();
            assertThat(written.computeIfAbsent(cells[1].startsWith(" Facts ") ? "facts" : cells[1].strip().replace("`", ""), _ -> new TreeSet<>()).addAll(names)).as(line).isTrue();
        }
        assertThat(written).isEqualTo(numbers());
    }

    private static Map<String, Set<String>> numbers() {
        var result = new TreeMap<String, Set<String>>();
        result.put("facts", ChartFacts.names().stream().filter(name -> ChartFacts.declaredNumber(name.replace("<key>", "example"))).collect(Collectors.toCollection(TreeSet::new)));
        for (var contract : DeclaredOperations.CONTRACTS) if (!contract.numbers().isEmpty()) result.put(contract.id(), new TreeSet<>(contract.numbers()));
        return result;
    }

    private static boolean isText(ValueType type) {
        return type == ValueType.TEXT || type == ValueType.TEXTS;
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
