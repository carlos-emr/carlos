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
package io.github.carlos_emr.carlos.form.engine.compiler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

@Tag("unit")
@DisplayName("Packages with several presentations, linked operations and copies")
class ComposedPackageUnitTest {
    private static final String PRESENTED = "[{'alternate': 'earlier', 'origins': ['2019']}]";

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

    @Test
    @DisplayName("should refuse a presentation that no origin selects and one with a wrong address")
    void shouldRefuseAlternate_withoutUse() {
        assertThat(refusal(SamplePackage.of("visit-check").alternate("earlier", _ -> { }))).startsWith("REFERENCE assets/registration.json").contains("earlier");
        assertThat(refusal(SamplePackage.of("visit-check").alternate("earlier", root -> root.put("url", "https://carlos-emr.github.io/native-forms/Questionnaire/visit-check"))
                .set("registration", "/presentations", PRESENTED)))
                .isEqualTo("SCHEMA assets/questionnaire-earlier.json#/url: must be \"https://carlos-emr.github.io/native-forms/Questionnaire/visit-check-earlier\"");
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

    /** A package can choose the list in which a stored value without a visible place is shown, but it cannot hide one. */
    @Test
    @DisplayName("should show a stored value without a visible place with the answers unless the package calls it a detail")
    void shouldShowWithAnswers_whenGroupIsMissing() throws SpecException {
        var plan = compile(SamplePackage.of("shape-map").set("storage", "/retained",
                "[{'column': 'old_label', 'label': 'Earlier label'}, {'column': 'old_flag', 'default': '0', 'group': 'answers'}, {'column': 'old_class', 'group': 'details'}]"));
        assertThat(plan.storage().retained()).extracting(column -> column.group()).containsExactly(KeptGroup.ANSWERS, KeptGroup.ANSWERS, KeptGroup.DETAILS);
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
}
