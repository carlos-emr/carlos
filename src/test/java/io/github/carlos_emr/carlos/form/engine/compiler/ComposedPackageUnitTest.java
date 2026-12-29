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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.lifecycle.MessageComposer;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.plan.Registration;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@Tag("unit")
@DisplayName("Packages with several presentations, linked operations and copies")
class ComposedPackageUnitTest {
    private static final String PRESENTED = "[{'alternate': 'earlier', 'origins': ['oscar19']}]";

    @TempDir
    private Path directory;

    private FormPlan compile(SamplePackage content) throws SpecException {
        content.write(directory);
        return SamplePackage.compiler().compile(directory);
    }

    private String refusal(SamplePackage content) {
        var refusal = catchThrowableOfType(SpecException.class, () -> compile(content));
        assertThat(refusal).isNotNull();
        return refusal.toString();
    }

    private static ObjectNode question(ObjectNode root, int page, int index) {
        return (ObjectNode) root.get("item").get(page).get("item").get(index);
    }

    @Test
    @DisplayName("should compile each presentation with its own questions and the same release")
    void shouldCompileAlternate_withOwnQuestions() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check").alternate("earlier", root -> question(root, 0, 0).put("maxLength", 33))
                .set("registration", "/presentations", PRESENTED));
        assertThat(plan.alternates()).containsOnlyKeys("earlier");
        var earlier = plan.alternates().get("earlier");
        assertThat(earlier.questions().get("patientName").maxLength()).isEqualTo(33);
        assertThat(plan.questions().get("patientName").maxLength()).isNotEqualTo(33);
        assertThat(List.of(earlier.id(), earlier.manifest(), earlier.release())).containsExactly(plan.id(), plan.manifest(), plan.release());
        assertThat(earlier.alternates()).isEmpty();
    }

    /** Upper and lower case are two words where the column does not ignore them. */
    @Test
    @DisplayName("should keep the other stored words of a chosen box")
    void shouldKeepOtherWords_ofAChosenBox() throws SpecException {
        var fields = compile(SamplePackage.of("shape-map").set("storage", "/fields/outline",
                "{'column': 'outline', 'codec': 'flagText', 'yes': 'yes', 'readAsYes': ['on', 'ON', '1']}")).storage().fields();
        assertThat(fields.get("outline").readAsYes()).containsExactly("on", "ON", "1");
        assertThat(fields.get("remark").readAsYes()).isEmpty();
    }

    @Test
    @DisplayName("should refuse an alternate that no record reaches")
    void shouldRefuse_forAlternateBehindAnother() throws SpecException {
        var content = SamplePackage.of("shape-map").alternate("first", _ -> { }).alternate("second", _ -> { });
        String entries = "[{'alternate': 'first', 'origins': ['unknown', 'oscar19']%s}, {'alternate': 'second', 'origins': ['unknown']}]";
        assertThat(refusal(content.set("registration", "/presentations", entries.formatted("")))).startsWith("REFERENCE assets/registration.json#/presentations/1: is never used");
        content.set("registration", "/presentations", entries.formatted(", 'when': {'record': 'savedBefore', 'release': '1.0.0'}"));
        assertThat(compile(content).registration().presentations()).extracting(Registration.Presentation::alternate).containsExactly("first", "second");
    }

    /** An edit must not put other words over answers that were given to the old ones. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {'answered': {'item': 'remark'}}                      | "remark"
            {'answered': {'written': 'edgeSum'}}                  | "edgeSum"
            {'derived': 'isLarge'}                                | "area"
            {'record': 'isLatest'}                                | "isLatest"
            {'eq': [{'fact': 'patient.sex'}, 'F']}                | "patient.sex"
            """)
    @DisplayName("should refuse a presentation that something changeable selects")
    void shouldRefusePresentation_thatAnEditCanChange(String when, String name) {
        var content = SamplePackage.of("shape-map").alternate("earlier", _ -> { }).set("behaviour", "/derived", "{'isLarge': {'value': {'gt': [{'item': 'area'}, 9]}}}")
                .set("registration", "/presentations", "[{'alternate': 'earlier', 'origins': ['unknown'], 'when': " + when + "}]");
        assertThat(refusal(content)).startsWith("REFERENCE assets/registration.json#/presentations/0/when: reads " + name + ", which can change");
    }

    @Test
    @DisplayName("should let the stored page of the last save select a presentation, unless the clinician can edit it there")
    void shouldSelectPresentation_byCodeOfThePage() throws SpecException {
        String quiet = "[{'alternate': 'earlier', 'origins': ['unknown'], 'when': {'eq': [{'item': 'remark'}, '1']}}]";
        var content = SamplePackage.of("shape-map").set("layout", "/controls/remark", "{'control': 'readout'}").alternate("earlier", _ -> { }).set("registration", "/presentations", quiet);
        assertThat(compile(content).registration().presentations()).hasSize(1);
        content.attachment("assets/questionnaire-earlier.json", root -> root.withObject("/layout/controls").remove("remark"));
        assertThat(refusal(content)).contains("/presentations/0/when: reads \"remark\"");
    }

    /** Calculations have run before the write, a derived value is read again after it. */
    @Test
    @DisplayName("should refuse a calculation behind an assigned answer, and an assignment for each row of a table")
    void shouldRefuseAssignment_thatLeavesOldResults() throws SpecException {
        var content = SamplePackage.of("episode-note").set("behaviour", "/derived/label", "{'value': {'text': {'item': 'episode'}}}");
        assertThat(compile(content).behaviour().effects().getFirst().assign()).containsOnlyKeys("episode");
        assertThat(refusal(content.set("behaviour", "/calculations/-", "{'item': 'note', 'value': {'derived': 'label'}}")))
                .startsWith("REFERENCE assets/behaviour.json#/effects/0/assign/episode: is read by the calculation or copy of \"note\"");
        assertThat(refusal(SamplePackage.of("visit-check").set("behaviour", "/effects", "[{'id': 'open', 'operation': 'episode.advance@1', 'on': ['save'], "
                + "'edited': ['medicineName'], 'input': {'type': 'FAKE', 'states': ['1'], 'state': '1'}, 'assign': {'totalScore': 1}}]")))
                .startsWith("REFERENCE assets/behaviour.json#/effects/0/assign: ").contains("once for each edited row");
    }

    /** The primary presentation writes one source, the alternate reads an older one. */
    @Test
    @DisplayName("should accept the history of a source that only an alternate reads")
    void shouldAcceptHistory_ofAlternate() throws SpecException {
        var content = SamplePackage.of("shape-map").set("registration", "/history/sources", "['fakeShapes', 'shapes2019']");
        assertThat(refusal(content)).startsWith("REFERENCE assets/registration.json#/history/sources/1: No presentation");
        var older = (ObjectNode) content.json("assets/storage.json");
        content.alternate("earlier", _ -> { }).set("registration", "/presentations", PRESENTED)
                .file("assets/storage-earlier.json", older.put("source", "shapes2019").toString().getBytes(StandardCharsets.UTF_8))
                .attachment("assets/questionnaire-earlier.json", root -> root.withObject("/companions/storage").put("path", "assets/storage-earlier.json"));
        assertThat(compile(content).registration().historySources()).containsExactly("fakeShapes", "shapes2019");
    }

    @Test
    @DisplayName("should refuse a presentation that no origin selects and one with a wrong address")
    void shouldRefuseAlternate_withoutUse() {
        assertThat(refusal(SamplePackage.of("visit-check").alternate("earlier", _ -> { }))).startsWith("REFERENCE assets/registration.json").contains("earlier");
        assertThat(refusal(SamplePackage.of("visit-check").alternate("earlier", root -> root.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/visit-check"))
                .set("registration", "/presentations", PRESENTED)))
                .isEqualTo("SCHEMA assets/questionnaire-earlier.json#/url: must be \"https://carlos-emr.github.io/native-forms/Questionnaire/visit-check-earlier\"");
    }

    /** A part of such a number is the number of somebody else, so a box that is too short stays empty. */
    @Test
    @DisplayName("should never shorten a number of a person, also when a derived value stands between")
    void shouldLeaveNumberOut_whenItDoesNotFit() throws SpecException {
        var content = SamplePackage.of("visit-check").set("behaviour", "/derived/card", "{'value': {'if': [{'answered': {'fact': 'patient.hin'}}, {'fact': 'patient.hin'}, {'fact': 'patient.chartNo'}]}}")
                .set("behaviour", "/prefill/0", "{'item': 'patientName', 'value': {'derived': 'card'}, 'overflow': 'blank'}");
        assertThat(compile(content).behaviour().prefill().getFirst().overflow()).isEqualTo("blank");
        for (String part : List.of("cut", "ellipsis")) {
            assertThat(refusal(content.set("behaviour", "/prefill/0/overflow", "'" + part + "'"))).startsWith("COVERAGE assets/behaviour.json#/prefill/0/overflow: must be \"blank\"");
        }
    }

    /** The store compares this length with the column of the site when the package is installed, not when a patient with a long name comes. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            60  | {'slice': [{'join': [', ', {'fact': 'patient.lastName'}, {'fact': 'patient.firstName'}]}, 0, 60]}
            7   | {'slice': [{'fact': 'patient.lastName'}, 3, 10]}
            0   | {'slice': [{'fact': 'patient.lastName'}, 10, 3]}
            2   | {'slice': ['ab', 0, 10]}
            14  | {'join': [', ', 'FAKE', {'slice': [{'fact': 'patient.lastName'}, -2, 5]}, 'x']}
            13  | {'concat': ['FAKE-é', {'if': [{'record': 'isNew'}, 'ab', {'trim': {'slice': [{'fact': 'patient.lastName'}, 0, 7]}}]}]}
            0   | ''
            0   | {'fact': 'today'}
            """)
    @DisplayName("should know the longest text of a column that the server sets")
    void shouldKnowLongestText_ofAFixedColumn(int longest, String value) throws SpecException {
        var plan = compile(SamplePackage.of("shape-map").set("storage", "/columns/extra", "{'set': 'create', 'value': " + value + "}"));
        assertThat(plan.storage().columns().get("extra").longest()).isEqualTo(longest);
        assertThat(plan.storage().columns().get("layout_version").longest()).isEqualTo(1);
    }

    /** The last entry that applies to a source counts, so the package can name such a column too. */
    @Test
    @DisplayName("should list a column that the server sets among the details, and leave out only a constant")
    void shouldListColumn_thatTheServerSets() throws SpecException {
        String name = "{'set': 'create', 'value': {'slice': [{'fact': 'patient.lastName'}, 0, 9]}}";
        var content = SamplePackage.of("shape-map").set("storage", "/columns", "{'copy': " + name + ", 'word': {'set': 'create', 'value': 'W'}, 'mark': {'set': 'create', 'value': true},"
                + " 'none': {'set': 'create', 'value': false}, 'size': {'set': 'revision', 'value': 2.5}}").set("storage", "/retained", "[]");
        assertThat(compile(content).storage().retained()).extracting(Storage.Retained::column, Storage.Retained::label, Storage.Retained::group, Storage.Retained::defaultValue)
                .containsExactly(tuple("copy", null, KeptGroup.DETAILS, null), tuple("word", null, KeptGroup.DETAILS, "W"), tuple("mark", null, KeptGroup.DETAILS, "true"),
                        tuple("none", null, KeptGroup.DETAILS, "false"), tuple("size", null, KeptGroup.DETAILS, "2.5"));

        var named = compile(content.set("storage", "/retained", "[{'column': 'copy', 'label': 'Name in the chart', 'group': 'details'}, {'column': 'word', 'default': 'S'}]")).storage().retained();
        assertThat(named.subList(5, 7)).extracting(Storage.Retained::column, column -> column.label() == null ? null : column.label().literal(), Storage.Retained::group, Storage.Retained::defaultValue)
                .containsExactly(tuple("copy", "Name in the chart", KeptGroup.DETAILS, null), tuple("word", null, KeptGroup.ANSWERS, "S"));
    }

    @Test
    @DisplayName("should print the line with the patient's name unless the page names the patient itself")
    void shouldKeepPatientLine_onTheScreen() throws SpecException {
        assertThat(SamplePackage.plan("shape-map").printsPatientLine()).isTrue();
        var content = SamplePackage.of("shape-map").set("layout", "/patientLine", "'screen'");
        assertThat(compile(content).printsPatientLine()).isFalse();
        for (String other : List.of("'none'", "'paper'", "'both'", "false", "null")) {
            assertThat(refusal(content.set("layout", "/patientLine", other))).isEqualTo("SCHEMA assets/questionnaire.json!native-layout#/layout/patientLine: must be \"screen\"");
        }
    }

    @Test
    @DisplayName("should open a form with the usual right, or with the one of billing when the package says so")
    void shouldCarryRight_ofTheForm() throws SpecException {
        assertThat(SamplePackage.plan("shape-map").right()).isEqualTo("_form");
        var content = SamplePackage.of("shape-map").set("registration", "/right", "'_billing'");
        assertThat(compile(content).right()).isEqualTo("_billing");
        assertThat(compile(content.set("registration", "/right", "'_form'")).right()).isEqualTo("_form");
    }

    /** Otherwise the origin of a record would decide who can read it. */
    @Test
    @DisplayName("should refuse two presentations of one form with different rights")
    void shouldRefuseRight_thatDependsOnThePresentation() throws SpecException {
        var content = SamplePackage.of("shape-map").set("registration", "/right", "'_billing'").set("registration", "/presentations", PRESENTED).alternate("earlier", _ -> { });
        var plan = compile(content);
        assertThat(plan.alternates().get("earlier").right()).isEqualTo("_billing");
        var usual = (ObjectNode) content.json("assets/registration.json");
        usual.remove("right");
        content.file("assets/registration-earlier.json", usual.toString().getBytes(StandardCharsets.UTF_8))
                .attachment("assets/questionnaire-earlier.json", root -> root.withObject("/companions/registration").put("path", "assets/registration-earlier.json"));
        assertThat(refusal(content)).startsWith("REFERENCE assets/registration-earlier.json#/right: differs from the first presentation");
    }

    @Test
    @DisplayName("should refuse operations that need the result of each other, also through a derived value")
    void shouldRefuseOperations_withCycle() {
        var direct = SamplePackage.of("shape-map").set("behaviour", "/operations/earlierLengths/when", "{'answered': {'result': 'earlierLengths', 'field': 'value'}}");
        assertThat(refusal(direct)).startsWith("CYCLE assets/behaviour.json").contains("earlierLengths");
        var throughValue = SamplePackage.of("shape-map").set("behaviour", "/derived", "{'known': {'value': {'answered': {'result': 'earlierLengths', 'field': 'value'}}}}")
                .set("behaviour", "/operations/earlierLengths/when", "{'derived': 'known'}");
        assertThat(refusal(throughValue)).startsWith("CYCLE assets/behaviour.json").contains("earlierLengths");
    }

    @Test
    @DisplayName("should put calculations, derived values and copies in the order in which they need each other")
    void shouldOrderRules_byDependency() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check")
                .set("behaviour", "/copies", "[{'from': 'totalScore', 'to': 'nextVisitWeeks'}]")
                .set("behaviour", "/calculations/0/value", "{'add': [{'item': 'comfortScore'}, {'derived': 'half'}]}")
                .set("behaviour", "/derived/half", "{'value': {'div': [{'item': 'mobilityScore'}, 2]}}"));
        assertThat(plan.behaviour().order()).containsSubsequence("derived:half", "totalScore", "nextVisitWeeks").doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("should give a page without a layout every question once and a repeat for its group")
    void shouldGenerateRepeat_forGroup() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check"));
        assertThat(plan.groups().get("medicines").maximum()).isEqualTo(20);
        var second = plan.layout().get("pages").get(1).get("items");
        var fields = new ArrayList<String>();
        second.findParents("kind").forEach(node -> {
            if ("field".equals(node.get("kind").textValue())) fields.add(node.get("item").textValue());
        });
        assertThat(fields).containsExactlyInAnyOrderElementsOf(plan.questions().values().stream().filter(question -> question.page().equals("followUp")).map(Question::linkId).toList());
        assertThat(second.findValuesAsText("group")).contains("medicines");
    }

    @Test
    @DisplayName("should accept each step and event of the specification in one package")
    void shouldCompileCommands_withEveryStep() throws SpecException {
        var plan = compile(SamplePackage.of("shape-map")
                .set("behaviour", "/lifecycle", "{'submissions': {'sign': {'then': 'exit'}}, 'completeOn': ['sign']}")
                .set("behaviour", "/commands/all", """
                        {'arguments': {'target': 'item'}, 'steps': [
                          {'do': 'confirm', 'message': 'Go on?'},
                          {'do': 'alert', 'message': 'Note', 'when': {'answered': {'item': 'edgeTop'}}},
                          {'do': 'choose', 'as': 'size', 'title': 'Size', 'options': [{'value': 1, 'label': 'one'}, {'value': 2, 'label': 'two'}]},
                          {'do': 'assign', 'assign': [{'item': {'var': 'target'}, 'value': {'var': 'size'}}]},
                          {'do': 'clear', 'items': ['edgeLeft']},
                          {'do': 'calculate', 'items': ['edgeSum']},
                          {'do': 'invoke', 'operation': 'earlierLengths', 'as': 'found'},
                          {'do': 'focus', 'item': 'remark'},
                          {'do': 'print', 'report': 'map'},
                          {'do': 'submit', 'submission': 'sign'}]}""")
                .set("behaviour", "/events", "[{'on': 'change', 'items': ['edgeTop'], 'command': {'name': 'all', 'with': {'target': 'edgeLeft'}}}]")
                .set("behaviour", "/operations/earlierLengths/load", "'demand'"));
        assertThat(plan.behaviour().submissions().get("sign").complete()).isTrue();
        assertThat(plan.behaviour().submissions().get("saveExit").complete()).isFalse();
        assertThat(((ArrayNode) plan.behaviour().browser().at("/commands/all/steps")).size()).isEqualTo(10);
    }

    /** A clinician cannot correct the target of a copy, so it has to accept whatever the source accepts. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            changeNote    | {'date': {'order': 'day-first'}}  | comments      | {'date': {'order': 'day-first', 'separator': '/'}} | ``
            changeNote    | {'date': {'separator': '-'}}      | birthDate     | {}                                                 | ``
            changeNote    | {'date': {}}                      | comments      | {'date': {'accept': 'partial'}}                    | ``
            contactMethod | {}                                | comments      | {}                                                 | ``
            changeNote    | {'date': {'order': 'day-first'}}  | comments      | {'date': {}}                                       | write a date differently, day-first with / and year-first with /
            changeNote    | {'date': {'separator': '-'}}      | comments      | {'date': {}}                                       | write a date differently, year-first with - and year-first with /
            birthDate     | {}                                | comments      | {'date': {'order': 'day-first'}}                   | write a date differently, year-first with - and day-first with /
            birthDate     | {}                                | comments      | {}                                                 | both need the same control
            changeNote    | {'date': {'accept': 'partial'}}   | comments      | {'date': {}}                                       | accepts texts that the target refuses
            changeNote    | {'date': {'accept': 'text'}}      | comments      | {'date': {'accept': 'partial'}}                    | accepts texts that the target refuses
            changeNote    | {'number': {'accept': 'text'}}    | nextVisitWeeks | {}                                                | accepts texts that the target refuses
            comments      | {}                                | contactMethod | {}                                                 | accepts texts that the target refuses
            """)
    @DisplayName("should refuse a copy whose target reads the text differently")
    void shouldRefuseCopy_unlessNotationIsTheSame(String from, String first, String to, String second, String message) throws SpecException {
        var content = SamplePackage.of("visit-check").set("layout", "/controls/" + from, first).set("layout", "/controls/" + to, second)
                .set("behaviour", "/copies", "[{'from': '" + from + "', 'to': '" + to + "'}]");
        if (message.isEmpty()) assertThat(compile(content).behaviour().copies()).hasSize(1);
        else assertThat(refusal(content)).startsWith("TYPE assets/behaviour.json#/copies/0: ").contains(message);
    }

    @Test
    @DisplayName("should keep several conditional copies to one question in document order and refuse a second unconditional one")
    void shouldKeepCopies_inDocumentOrder() throws SpecException {
        String copies = "[{'from': 'comments', 'to': 'changeNote', 'when': {'item': 'tobaccoNever'}}, {'from': 'contactMethod', 'to': 'changeNote', 'when': {'item': 'tobaccoFormer'}}]";
        var plan = compile(SamplePackage.of("visit-check").set("behaviour", "/copies", copies));
        assertThat(plan.behaviour().copies()).extracting(copy -> copy.from()).containsExactly("comments", "contactMethod");
        assertThat(refusal(SamplePackage.of("visit-check").set("behaviour", "/copies", "[{'from': 'comments', 'to': 'changeNote'}, {'from': 'contactMethod', 'to': 'changeNote'}]")))
                .isEqualTo("REFERENCE assets/behaviour.json#/copies/1/to: \"changeNote\" already follows something else");
    }

    /** Without this a refusal or a printed table would show the link id, although the label has a translation. */
    @Test
    @DisplayName("should leave the wording open when only the label of the control can be translated")
    void shouldKeepWordingOpen_whenLabelIsTranslated() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check")
                .edit(SamplePackage.QUESTIONNAIRE, root -> {
                    question(root, 0, 6).remove("text");
                    question(root, 0, 7).remove("text");
                    question(root, 1, 2).remove("text");
                    question(root, 1, 3).remove("text");
                })
                .set("layout", "/controls/comfortScore/label", "{'text': 'comfortLabel'}")
                .set("layout", "/controls/mobilityScore/label", "'FAKE mobility'")
                .set("layout", "/controls/nextVisitWeeks/label", "{'text': 'weeksLabel'}")
                .set("locale/en", "/messages/comfortLabel", "'FAKE comfort'").set("locale/fr", "/messages/comfortLabel", "'FAKE confort'")
                .set("locale/en", "/messages/weeksLabel", "'FAKE weeks'").set("locale/fr", "/messages/weeksLabel", "'FAKE semaines'"));
        assertThat(plan.questions().get("comfortScore").text()).isNull();
        assertThat(plan.questions().get("mobilityScore").text()).isEqualTo("FAKE mobility");
        var composer = new MessageComposer();
        assertThat(composer.question(plan, "fr", "comfortScore", 0)).isEqualTo("FAKE confort");
        assertThat(composer.question(plan, "en", "comfortScore", 0)).isEqualTo("FAKE comfort");
        assertThat(composer.question(plan, "fr", "comments", 0)).isEqualTo("comments");
        // The generated page gets the wording that can be translated, and the link id as a last resort.
        var page = plan.layout().get("pages").get(1).get("items");
        assertThat(page.findValues("text").toString()).contains("{\"text\":\"weeksLabel\"}");
        assertThat(page.toString()).contains("\"for\":\"comments\",\"classes\":[\"nf-label\"],\"items\":[\"comments\"]");
    }

    /** The original pages took both from the message files of CARLOS. The stored code and the display of the option stay as they are. */
    @Test
    @DisplayName("should take the words of a choice and of a tooltip from the locale files")
    void shouldTranslateWords_ofChoicesAndTooltips() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check").set("layout", "/controls/contactMethod/control", "'radio'")
                .set("layout", "/controls/medicineDose", "{'suggestions': [{'label': {'text': 'byLetter'}, 'value': 'FAKE once'}]}")
                .set("layout", "/pages/0/items/0/attributes", "{'title': {'text': 'visitDateHint'}, 'aria-label': 'FAKE heading'}"));
        assertThat(plan.questions().get("contactMethod").options()).extracting(Question.Option::display).containsExactly("Telephone", "Letter", "At the next visit");
        // The generated buttons take the words too, and the display where the package has none.
        assertThat(plan.layout().at("/pages/1/items").toString()).contains("\"option\":\"mail\"},\" \",{\"kind\":\"text\",\"text\":{\"text\":\"byLetter\"}}]", "\"option\":\"visit\"},\" At the next visit\"]");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /controls/contactMethod/choices/fax            | 'Fax'                        | REFERENCE | is not an option of "contactMethod"
            /controls/comments                             | {'choices': {'phone': 'Telephone'}} | REFERENCE | is not an option of "comments"
            /controls/contactMethod/choices/phone          | {'text': 'nowhere'}          | REFERENCE | The wording "nowhere" is missing in the locale file for en
            /controls/contactMethod/choices/phone          | {'text': 'ageAtVisit'}       | REFERENCE | needs a value for {years}
            /controls/contactMethod/choices/phone          | {'value': {'item': 'comments'}} | SCHEMA | text
            /controls/contactMethod/blank                  | {'text': 'nowhere'}          | REFERENCE | The wording "nowhere" is missing in the locale file for en
            /controls/medicineDose                         | {'suggestions': [{'label': {'text': 'nowhere'}, 'value': 'FAKE'}]} | REFERENCE | The wording "nowhere" is missing
            /pages/0/items/0/attributes                    | {'title': {'text': 'nowhere'}} | REFERENCE | The wording "nowhere" is missing in the locale file for en
            /pages/0/items/0/attributes                    | {'width': {'text': 'notChosen'}} | SCHEMA | must be
            """)
    @DisplayName("should refuse words for a choice or a tooltip that nobody could show")
    void shouldRefuseWords_thatNobodyCanShow(String place, String words, String code, String message) {
        assertThat(refusal(SamplePackage.of("visit-check").set("layout", place, words))).startsWith(code).contains(message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', nullValues = "ok", textBlock = """
            'report': 'map', 'pages': 'choose'                         | {'one': {'label': 'One', 'sheets': ['front']}, 'two': {'label': 'Two', 'sheets': ['front']}} | ok
            'report': 'map', 'pages': 'choose'                         | {'one': {'label': 'One', 'sheets': ['front']}} | needs a report with at least two selections
            'report': 'map', 'pages': 'choose', 'selection': 'one'     | {'one': {'label': 'One', 'sheets': ['front']}, 'two': {'label': 'Two', 'sheets': ['front']}} | leaves nothing to choose
            'report': 'map', 'pages': 'ask'                            | {'one': {'label': 'One', 'sheets': ['front']}, 'two': {'label': 'Two', 'sheets': ['front']}} | belongs to a report, the other ways to the screen
            'pages': 'choose'                                          | {'one': {'label': 'One', 'sheets': ['front']}} | belongs to a report, the other ways to the screen
            'pages': 'ask'                                             | {'one': {'label': 'One', 'sheets': ['front']}} | ok
            """)
    @DisplayName("should let the user choose only where a report has several selections")
    void shouldOfferSelections_ofAReport(String step, String selections, String message) throws SpecException {
        var content = SamplePackage.of("shape-map").set("reports", "/reports/map/selections", selections).set("behaviour", "/commands/printMap/steps/0", "{'do': 'print', " + step + "}");
        if (message == null) assertThat(compile(content).behaviour()).isNotNull();
        else assertThat(refusal(content)).startsWith("REFERENCE").contains("/commands/printMap/steps/0/pages: ", message);
    }

    /** The browser and the compiler each have a list. This compares them with each other and with the specification. */
    @Test
    @DisplayName("should know the same built-in commands as the browser and the specification")
    void shouldAcceptBuiltInCommands_ofTheBrowser() throws Exception {
        var list = Pattern.compile("const BUILT_IN = \\{(.+?)}", Pattern.DOTALL).matcher(Files.readString(Path.of("src/main/webapp/js/native-form/commands.js")));
        assertThat(list.find()).isTrue();
        var names = Pattern.compile("(\\w+):").matcher(list.group(1)).results().map(name -> name.group(1)).toList();
        var documented = Files.readString(Path.of("docs/native-forms/spec/README.md"));
        for (var name : names) {
            boolean row = name.startsWith("row");
            assertThat(documented).as(name).contains("`" + name + "`");
            String button = "{'kind': 'button', 'label': 'FAKE', 'command': {'name': '" + name + "'" + (row ? ", 'with': {'group': 'medicines'}" : name.equals("page") ? ", 'with': {'page': 'followUp'}" : "") + "}}";
            // A row button other than Add belongs to a row.
            var content = SamplePackage.of("visit-check");
            if (row && !name.equals("rowAdd")) button = "{'kind': 'repeat', 'group': 'medicines', 'items': [" + button + "]}";
            assertThat(compile(content.set("layout", "/pages/0/items/-", button))).as(name).isNotNull();
            assertThat(refusal(SamplePackage.of("visit-check").set("behaviour", "/commands/" + name, "{'steps': [{'do': 'stop'}]}"))).as(name).contains("is a command of CARLOS");
        }
        assertThat(refusal(SamplePackage.of("visit-check").set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'FAKE', 'command': 'reset'}"))).contains("Unknown command \"reset\"");
    }

    /** A package can choose the list in which a stored value without a visible place is shown, but it cannot hide one. */
    @Test
    @DisplayName("should show a stored value without a visible place with the answers unless the package calls it a detail")
    void shouldShowWithAnswers_whenGroupIsMissing() throws SpecException {
        var plan = compile(SamplePackage.of("shape-map").set("storage", "/retained",
                "[{'column': 'old_label', 'label': 'Earlier label'}, {'column': 'old_flag', 'default': '0', 'group': 'answers'}, {'column': 'old_class', 'group': 'details'}]"));
        assertThat(plan.storage().retained()).filteredOn(column -> column.column().startsWith("old_")).extracting(column -> column.group())
                .containsExactly(KeptGroup.ANSWERS, KeptGroup.ANSWERS, KeptGroup.DETAILS);
        assertThat(refusal(SamplePackage.of("shape-map").set("storage", "/retained/0/group", "'none'")))
                .isEqualTo("SCHEMA assets/storage.json#/retained/0/group: must be one of \"answers\", \"details\"");
        assertThat(refusal(SamplePackage.of("shape-map").set("storage", "/retained/0/disclose", "false")))
                .isEqualTo("SCHEMA assets/storage.json#/retained/0/disclose: unknown entry \"disclose\"");
    }

    @Test
    @DisplayName("should take the same group for a question whose control is hidden and for no other")
    void shouldReadGroup_ofHiddenQuestion() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check").set("layout", "/controls/comments", "{'control': 'hidden', 'group': 'details'}").set("layout", "/controls/nextVisitWeeks", "{'control': 'hidden'}"));
        assertThat(plan.questions().get("comments")).matches(Question::isHidden).extracting(Question::keptGroup).isEqualTo(KeptGroup.DETAILS);
        assertThat(plan.questions().get("nextVisitWeeks")).matches(Question::isHidden).extracting(Question::keptGroup).isEqualTo(KeptGroup.ANSWERS);
        assertThat(plan.questions().get("changeNote").isHidden()).isFalse();
        assertThat(refusal(SamplePackage.of("visit-check").set("layout", "/controls/changeNote/group", "'details'")))
                .startsWith("TYPE").contains("/layout/controls/changeNote/group: belongs to a question whose control is hidden");
    }

    /** The browser refuses the same values. A package that only the browser refused would be installed and then not open. */
    @Test
    @DisplayName("should accept and refuse the same styles as the browser")
    void shouldTreatStyles_likeTheBrowser() throws Exception {
        for (var style : new ObjectMapper().readTree(getClass().getResource("/native-forms/style-cases.json")).get("cases")) {
            String declaration = "{\"" + style.get("name").textValue() + "\": \"" + style.get("value").textValue() + "\"}";
            var content = SamplePackage.of("visit-check");
            switch (style.get("where").textValue()) {
                case "any" -> content.set("layout", "/pages/0/items/0/style", declaration);
                case "question" -> content.set("layout", "/pages/0/items/1/items/2/style", declaration);
                case "rule" -> content.set("layout", "/styles/-", "{'select': 'td', 'set': " + declaration + "}");
                default -> throw new IllegalArgumentException("Unknown place");
            }
            if (style.get("accepted").booleanValue()) assertThat(compile(content)).as("%s", style).isNotNull();
            else assertThat(refusal(content)).as("%s", style).startsWith("SCHEMA").contains(style.get("name").textValue() + ": ");
        }
        assertThat(refusal(SamplePackage.of("visit-check").set("layout", "/pages/0/items/1/items/2/attributes", "{'type': 'password'}"))).contains("/attributes/type: The question and its control decide the type");
    }

    @Test
    @DisplayName("should refuse a package that rewords a message of CARLOS")
    void shouldRefuseWording_ofCarlos() {
        assertThat(refusal(SamplePackage.of("visit-check").set("locale/fr", "/messages/form.engine.saved", "'FAKE'")))
                .isEqualTo("SCHEMA assets/locale/fr.json#/messages/form.engine.saved: \"form.engine.saved\" is not a valid name here");
    }

    /** A caption that changed keeps its earlier wording over answers that were given to it. */
    @Test
    @DisplayName("should compile wordings for records that began before the package's own release")
    void shouldCompileWording_forEarlierRecords() throws SpecException {
        var before = "{'record': 'savedBefore', 'release': '1.0.0'}";
        var plan = compile(SamplePackage.of("visit-check").set("layout", "/pages/0/items/1/items/8/when", before)
                .set("layout", "/pages/0/items/2/items/-", "{'kind': 'element', 'tag': 'span', 'when': {'not': " + before + "}, 'items': ['Later wording']}"));
        var condition = plan.layoutExpressions().get("/pages/0/items/1/items/8/when");
        assertThat(condition.references()).singleElement().hasToString("Reference[kind=RECORD, name=savedBefore, field=null]");
    }

    @Test
    @DisplayName("should let the calendar write less than a full date into a text that takes it")
    void shouldAcceptCalendar_ofMonthAndYear() throws SpecException {
        for (var date : List.of("{'accept': 'text', 'writes': 'MMM yyyy'}", "{'accept': 'partial', 'writes': 'yyyy/MM'}", "{'accept': 'partial', 'writes': 'yyyy'}")) {
            assertThat(compile(SamplePackage.of("visit-check").set("layout", "/controls/patientName", "{'date': " + date + "}")).questions()).containsKey("patientName");
        }
    }

    @Test
    @DisplayName("should keep a rule for Next apart from one for any other page")
    void shouldKeepMoments_ofChecksAndRequirements() throws SpecException {
        var behaviour = compile(SamplePackage.of("visit-check")
                .set("behaviour", "/checks", "[{'id': 'forward', 'valid': {'answered': {'item': 'comments'}}, 'items': ['comments'], 'on': ['nextPage'], 'message': 'Save?'},"
                        + " {'id': 'both', 'valid': {'answered': {'item': 'comments'}}, 'items': ['comments'], 'on': ['leavePage', 'save'], 'message': 'Save?'}]")
                .set("behaviour", "/dependencies", "[{'items': ['comments'], 'when': {'missing': {'item': 'visitDate'}}, 'effect': 'require', 'on': ['nextPage']}]")).behaviour();
        assertThat(behaviour.checks()).extracting(check -> check.on()).containsExactly(Set.of("nextPage"), Set.of("leavePage", "save"));
        assertThat(behaviour.dependencies()).singleElement().satisfies(rule -> assertThat(rule.on()).containsExactly("nextPage"));
    }

    @Test
    @DisplayName("should let help open beside a form that is only being read")
    void shouldAcceptHelp_inWindowOfItsOwn() throws SpecException {
        assertThat(compile(SamplePackage.of("visit-check")
                .set("behaviour", "/commands/beside", "{'readOnly': true, 'steps': ["
                        + "{'do': 'help', 'title': 'Pictures', 'items': ['Pictures'], 'window': {'width': 640, 'height': 768}}]}")
                .set("behaviour", "/events", "[{'on': 'doubleClick', 'items': ['comments'], 'command': 'beside'}]"))).isNotNull();
    }

    @Test
    @DisplayName("should know the column and the codes of the page that a record was saved on")
    void shouldReadSavedPage_ofMappedRecord() throws SpecException {
        String page = "{'column': 'last_page', 'codes': {'map': 'pg1'}}";
        var record = compile(SamplePackage.of("shape-map").set("storage", "/record/page", page)).storage().record();
        assertThat(record.page().column()).isEqualTo("last_page");
        assertThat(record.page().codes()).containsExactly(java.util.Map.entry("map", "pg1"));
        assertThat(compile(SamplePackage.of("shape-map")).storage().record().page()).isNull();
        assertThat(refusal(SamplePackage.of("shape-map").set("storage", "/record/page", page).set("storage", "/backend", "'continued'"))).contains("/record/page: needs the backend \"mapped\"");
    }

    /** An earlier record can say by the stored code which edition of the form it was written on, so a condition has to read it. */
    @Test
    @DisplayName("should let a question that nobody edits read the code of the saved page without a field of its own")
    void shouldReadSavedPage_throughItsQuestion() throws SpecException {
        String page = "{'column': 'remark', 'codes': {'map': 'pg1'}, 'item': 'remark'}";
        var withField = SamplePackage.of("shape-map").set("layout", "/controls/remark", "{'control': 'readout'}").set("storage", "/record/page", page);
        assertThat(refusal(withField)).contains("/fields/remark: ").contains("has another purpose already");
        var storage = compile(withField.edit("assets/storage.json", json -> json.withObject("/fields").remove("remark"))).storage();
        assertThat(storage.record().page().item()).isEqualTo("remark");
        assertThat(storage.fields()).doesNotContainKey("remark");
    }

    @Test
    @DisplayName("should tell the answer of a hidden question that means nothing from a recorded one")
    void shouldKnowUnrecordedAnswer_ofHiddenQuestion() throws SpecException {
        var questions = compile(SamplePackage.of("visit-check").set("layout", "/controls/tobaccoNever", "{'control': 'hidden', 'default': false}")
                .set("layout", "/controls/comments", "{'control': 'hidden'}")).questions();
        assertThat(questions.get("tobaccoNever").isUnrecorded("false")).isTrue();
        assertThat(questions.get("tobaccoNever").isUnrecorded("true")).isFalse();
        assertThat(questions.get("comments").isUnrecorded("")).isFalse();
        assertThat(questions.get("tobaccoFormer").isUnrecorded("false")).isFalse();
    }

    @Test
    @DisplayName("should tell the browser only the constants with which every new record begins")
    void shouldTellBrowser_whatEveryNewRecordBeginsWith() throws SpecException {
        var plan = compile(SamplePackage.of("visit-check").set("behaviour", "/prefill", "[{'item': 'visitDate', 'value': {'fact': 'today'}}, {'item': 'tobaccoNever', 'value': true},"
                + " {'item': 'changeNote', 'value': 'FAKE', 'when': {'answered': {'fact': 'patient.birthDate'}}}, {'item': 'comments', 'value': 'FAKE', 'record': 'offered'}]"));
        assertThat(plan.behaviour().browser().get("prefill")).isEqualTo(SamplePackage.parse("[{'item': 'tobaccoNever', 'value': true}]"));
        assertThat(compile(SamplePackage.of("visit-check")).behaviour().browser().has("prefill")).isFalse();
    }

    @Test
    @DisplayName("should tell the browser which operations write, and what the package says when one gives nothing")
    void shouldTellBrowser_whichOperationsWrite() throws SpecException {
        var plan = compile(SamplePackage.of("shape-map").set("behaviour", "/operations/addLength",
                "{'operation': 'measurement.append@1', 'load': 'demand', 'unavailable': 'The length was not saved.', 'input': {'type': 'FAKELEN', 'value': {'item': 'remark'}}}"));
        assertThat(plan.behaviour().browser().get("operations")).isEqualTo(SamplePackage.parse(
                "{'earlierLengths': {'load': 'open', 'unavailable': 'Earlier lengths cannot be shown.', 'input': {}}, 'addLength': {'load': 'demand', 'writes': true, 'unavailable': 'The length was not saved.', 'input': {'value': {'item': 'remark'}}}}"));
    }

    /** Otherwise a changed request could name another entry of the chart than the one that the server has read. */
    @Test
    @DisplayName("should take a derived value from the page only when it is made of answers")
    void shouldKeepInput_ofWhatTheServerHasRead() throws SpecException {
        String write = "{'operation': 'measurement.append@1', 'load': 'demand', 'input': {'type': 'FAKELEN', 'value': {'derived': '%s'}}}";
        var behaviour = compile(SamplePackage.of("shape-map")
                .set("behaviour", "/derived", "{'latest': {'value': {'text': {'at': [{'each': [{'result': 'earlierLengths'}, {'var': 'row', 'field': 'value'}]}, 0]}}},"
                        + " 'again': {'value': {'upper': {'derived': 'latest'}}}, 'typed': {'value': {'upper': {'item': 'remark'}}}, 'shown': {'value': {'lower': {'derived': 'typed'}}}}")
                .set("behaviour", "/operations/repeat", write.formatted("again")).set("behaviour", "/operations/add", write.formatted("shown"))).behaviour();
        assertThat(behaviour.operations().get("repeat").arguments()).isEmpty();
        assertThat(behaviour.browser().at("/operations/repeat/input")).isEmpty();
        assertThat(behaviour.operations().get("add").arguments()).containsExactly("value");
        assertThat(behaviour.browser().at("/operations/add/input")).isEqualTo(SamplePackage.parse("{'value': {'derived': 'shown'}}"));
    }

    @Test
    @DisplayName("should tell the browser on which condition an operation is read at the opening")
    void shouldNameCondition_ofOperationOfTheOpening() throws SpecException {
        String condition = "{'not': {'record': 'isNew'}}";
        var operations = compile(SamplePackage.of("shape-map").set("behaviour", "/operations/earlierLengths/when", condition)).behaviour().browser().get("operations");
        assertThat(operations.at("/earlierLengths/when")).isEqualTo(SamplePackage.parse(condition));
    }

    /** Two answers that nobody can type and that a command takes from one row of a list. */
    private static SamplePackage withChosenColleague() {
        return SamplePackage.of("visit-check").set("behaviour", "/operations", "{'colleagues': {'operation': 'directory.provider@1', 'load': 'open', 'input': {}}}")
                .set("manifest.json", "/requires/operations", "['directory.provider@1']")
                .set("behaviour", "/dependencies", "[{'items': ['changeNote'], 'when': {'item': 'medicineChanged'}, 'effect': 'require', 'on': ['save'], 'message': {'text': 'changeNoteNeeded'}}]")
                .set("layout", "/controls/changeNote", "{'control': 'hidden'}").set("layout", "/controls/comments", "{'control': 'hidden'}")
                .set("behaviour", "/commands/pick", """
                        {'steps': [{'do': 'choose', 'as': 'who', 'title': 'FAKE', 'from': {'where': [{'result': 'colleagues'}, {'answered': {'var': 'row', 'field': 'number'}}]},
                                    'label': {'var': 'row', 'field': 'formattedName'}},
                          {'do': 'assign', 'assign': [{'item': 'changeNote', 'value': {'upper': {'var': 'who', 'field': 'formattedName'}}},
                                                      {'item': 'comments', 'value': {'var': 'who', 'field': 'number'}}, {'item': 'visitDate', 'value': {'fact': 'today'}}]}]}""")
                .set("behaviour", "/events", "[{'on': 'change', 'items': ['nextVisitWeeks'], 'command': 'pick'}]");
    }

    @Test
    @DisplayName("should tell the server which answers a command takes together from one row")
    void shouldKeepLookup_ofAnswersNobodyTypes() throws SpecException {
        var lookups = compile(withChosenColleague()).behaviour().lookups();
        assertThat(lookups).singleElement().satisfies(lookup -> {
            assertThat(lookup.operation()).isEqualTo("colleagues");
            assertThat(lookup.variable()).isEqualTo("who");
            assertThat(lookup.values()).containsOnlyKeys("changeNote", "comments");
        });
        assertThat(compile(SamplePackage.of("visit-check")).behaviour().lookups()).isEmpty();
    }

    /** The server refuses what is not here, so an answer that can also come from somewhere else must not be here. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /operations/colleagues/when                | {'not': {'record': 'isNew'}}
            /operations/colleagues/input/query         | {'item': 'patientName'}
            /commands/pick/steps/0/when                | {'answered': {'item': 'patientName'}}
            /commands/pick/steps/1/confirmReplace      | 'Replace?'
            /commands/pick/steps/1/assign/0/when       | {'answered': {'item': 'patientName'}}
            /commands/pick/steps/1/assign/0/ifEmpty    | true
            /commands/pick/steps/1/assign/0/value      | {'item': 'patientName'}
            /commands/pick/steps/-                     | {'do': 'clear', 'items': ['comments']}
            /commands/pick/steps/-                     | {'do': 'assign', 'assign': [{'item': 'comments', 'value': 'FAKE'}]}
            /copies                                    | [{'from': 'patientName', 'to': 'comments'}]
            /dependencies                              | [{'items': ['comments'], 'when': {'answered': {'item': 'patientName'}}, 'effect': 'enable', 'otherwise': 'clear'}]
            """)
    @DisplayName("should leave out a step whose answers can also be other ones")
    void shouldLeaveLookupOut_whenAnotherValueIsPossible(String place, String json) throws SpecException {
        assertThat(compile(withChosenColleague().set("behaviour", place, json)).behaviour().lookups()).isEmpty();
    }

    @Test
    @DisplayName("should leave out a step that shares an answer with one that is left out")
    void shouldLeaveLookupOut_afterAnotherOne() throws SpecException {
        String step = "{'steps': [{'do': 'choose', 'as': 'one', 'title': 'FAKE', 'from': {'result': 'colleagues'}, 'label': {'var': 'row', 'field': 'formattedName'}},"
                + " {'do': 'assign', 'assign': [%s]}]}";
        String name = "{'item': 'changeNote', 'value': {'var': 'one', 'field': 'formattedName'}}";
        var content = withChosenColleague().set("behaviour", "/commands/name", step.formatted(name + ", {'item': 'comments', 'value': {'var': 'one', 'field': 'number'}}"))
                .set("behaviour", "/events/-", "{'on': 'change', 'items': ['nextVisitWeeks'], 'command': 'name'}");
        assertThat(compile(content).behaviour().lookups()).hasSize(2);
        assertThat(compile(content.set("behaviour", "/commands/name", step.formatted(name))).behaviour().lookups()).as("the name of one colleague beside the number of another").isEmpty();
        assertThat(compile(content.set("behaviour", "/commands/pick/steps/-", "{'do': 'clear', 'items': ['comments']}")).behaviour().lookups()).isEmpty();
    }

    /** Nobody could shorten such a text, and the form could never be saved for a patient with a long name. */
    @Test
    @DisplayName("should ask what happens to a long prefilled text that the clinician cannot edit, and only then")
    void shouldAskForOverflow_whenPrefillCannotBeShortened() throws SpecException {
        String prefill = "{'item': 'comments', 'value': {'fact': 'patient.formattedName'}}";
        assertThat(compile(SamplePackage.of("visit-check").set("behaviour", "/prefill/-", prefill)).behaviour().prefill()).last().matches(entry -> entry.overflow().equals("refuse"));
        for (String control : new String[] {"readout", "hidden"}) {
            var locked = SamplePackage.of("visit-check").set("layout", "/controls/comments", "{'control': '" + control + "'}");
            assertThat(refusal(locked.set("behaviour", "/prefill/-", prefill))).as(control).startsWith("COVERAGE").contains("/prefill/3: needs");
            assertThat(compile(locked.set("behaviour", "/prefill/3/overflow", "'ellipsis'")).behaviour().prefill()).last().matches(entry -> entry.overflow().equals("ellipsis"));
        }
        var fixed = SamplePackage.of("visit-check").set("layout", "/controls/comments", "{'control': 'hidden'}");
        assertThat(compile(fixed.set("behaviour", "/prefill/-", "{'item': 'comments', 'value': 'none'}")).behaviour().prefill()).hasSize(4);
        assertThat(refusal(fixed.set("behaviour", "/prefill/3/value", "'" + "x".repeat(2001) + "'"))).startsWith("COVERAGE");
    }

    @ParameterizedTest
    @CsvSource({"yyyy-MM-dd, 10, true", "yyyy-MM-dd, 9, false", "dd/MM/yy, 8, true", "yyyy yyMMdd, 11, true", "MMMM yyyy, 10, false", "dd MMM yyyy, 11, false", "d/M/yyyy, 8, false"})
    @DisplayName("should know the length of a prefilled date in figures")
    void shouldKnowLength_ofPrefilledDate(String pattern, int limit, boolean fits) {
        var locked = SamplePackage.of("visit-check").set("layout", "/controls/comments", "{'control': 'hidden'}").set("questionnaire", "/item/1/item/3/maxLength", Integer.toString(limit))
                .set("behaviour", "/prefill/-", "{'item': 'comments', 'value': {'format': [{'fact': 'today'}, '" + pattern + "']}}");
        if (fits) assertThatCode(() -> compile(locked)).doesNotThrowAnyException();
        else assertThat(refusal(locked)).startsWith("COVERAGE").contains("/prefill/3: needs");
    }

    @Test
    @DisplayName("should collect commandTargets only from reachable mutating commands across item bindings and help dialogs")
    void shouldCollectCommandTargets_fromReachableMutatingCommandsOnly() throws SpecException {
        var content = SamplePackage.of("visit-check")
                // Unused command mutates patientName: must never widen commandTargets.
                .set("behaviour", "/commands/unusedAssign", "{'steps': [{'do': 'assign', 'assign': [{'item': 'patientName', 'value': 'FAKE'}]}]}")
                // Read-only command and non-mutating focus command naming changeNote: must never widen commandTargets.
                .set("behaviour", "/commands/lookAt", "{'readOnly': true, 'arguments': {'target': 'item'}, 'steps': [{'do': 'focus', 'item': {'var': 'target'}}]}")
                // Reachable mutating command called twice with same-kind item args (deduplicated by signature) and forwarding through help.
                .set("behaviour", "/commands/innerClear", "{'arguments': {'dst': 'item'}, 'steps': [{'do': 'clear', 'items': [{'var': 'dst'}]}]}")
                .set("behaviour", "/commands/openHelp", """
                        {'arguments': {'src': 'item'}, 'steps': [
                          {'do': 'help', 'title': 'FAKE', 'items': [
                            {'kind': 'button', 'label': 'Clear', 'command': {'name': 'innerClear', 'with': {'dst': {'var': 'src'}}}}]}]}""")
                // Calculate without items targets all calculated questions (totalScore).
                .set("behaviour", "/commands/recalc", "{'steps': [{'do': 'calculate'}]}")
                // Rows step assigning medicineDose targets medicineDose only.
                .set("behaviour", "/commands/addMed", "{'steps': [{'do': 'rows', 'group': 'medicines', 'action': 'add', 'assign': {'medicineDose': '5 mg'}}]}")
                // Attach reachable buttons on page 0.
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'Focus', 'command': {'name': 'lookAt', 'with': {'target': 'changeNote'}}}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'Help1', 'command': {'name': 'openHelp', 'with': {'src': 'comments'}}}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'Help2', 'command': {'name': 'openHelp', 'with': {'src': 'visitDate'}}}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'Recalc', 'command': 'recalc'}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'AddMed', 'command': 'addMed'}");

        var targets = compile(content).behaviour().commandTargets();

        assertThat(targets)
                .containsExactlyInAnyOrder("comments", "visitDate", "totalScore", "medicineDose")
                .doesNotContain("patientName", "changeNote", "medicineName");
    }
}
