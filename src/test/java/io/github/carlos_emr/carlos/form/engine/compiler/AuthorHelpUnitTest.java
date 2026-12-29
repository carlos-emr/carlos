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
import static org.assertj.core.api.Assertions.catchThrowableOfType;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.PackageCompiler.Hint;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** What an author learns from one run, and what a package means that does not say everything. */
@Tag("unit")
@DisplayName("Help for authors")
class AuthorHelpUnitTest {
    @TempDir
    private Path directory;

    private List<String> problems(SamplePackage changed) {
        changed.write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
        assertThat(refusal).isNotNull();
        return refusal.all().stream().map(problem -> problem.toString().replaceFirst("assets/", "").replaceFirst(": .*", "")).toList();
    }

    private List<String> hints(SamplePackage changed) throws SpecException {
        changed.write(directory);
        var found = new ArrayList<Hint>();
        SamplePackage.compiler().compile(directory, found::add);
        return found.stream().map(hint -> hint.file().replaceFirst("assets/", "") + '#' + hint.pointer() + ": " + hint.message()).toList();
    }

    private FormPlan plan(SamplePackage changed) throws SpecException {
        changed.write(directory);
        return SamplePackage.compiler().compile(directory);
    }

    @Test
    @DisplayName("should report the problems of all files that can be read in one run")
    void shouldReportEveryProblem_inOneRun() {
        assertThat(problems(SamplePackage.of("visit-check").set("layout", "/pages/0/items/1/items/8/when", "{'item': 'gone'}")
                .set("layout", "/pages/0/items/2/items/2/commands/doubleClick/name", "'gone'").set("layout", "/navigation/initial", "'gone'").set("registration", "/entries/0/page", "'gone'")
                .set("behaviour", "/prefill/0/item", "'gone'").set("behaviour", "/prefill/1/value", "{'fact': 'gone'}").set("behaviour", "/calculations/0/value/add/0", "{'item': 'gone'}")
                .set("behaviour", "/checks/0/message/text", "'gone'").set("behaviour", "/checks/1/valid", "1")))
                .containsExactlyInAnyOrder("REFERENCE questionnaire.json!native-layout#/layout/pages/0/items/1/items/8/when/item",
                        "REFERENCE questionnaire.json!native-layout#/layout/pages/0/items/2/items/2/commands/doubleClick", "REFERENCE questionnaire.json!native-layout#/layout/navigation/initial",
                        "REFERENCE registration.json#/entries/0/page", "REFERENCE behaviour.json#/prefill/0/item", "REFERENCE behaviour.json#/prefill/1/value/fact",
                        "REFERENCE behaviour.json#/calculations/0/value/add/0/item", "REFERENCE behaviour.json#/checks/0/message/text", "TYPE behaviour.json#/checks/1/valid");
    }

    @Test
    @DisplayName("should report everything that breaks a schema, also in several files and questions")
    void shouldReportEveryPlace_thatBreaksASchema() {
        assertThat(problems(SamplePackage.of("visit-check").set("behaviour", "/script", "'x'").set("behaviour", "/calculations/0/override", "'never'").set("registration", "/window", "{}")
                .set("assets/locale/fr.json", "/more", "1").set("questionnaire", "/item/0/item/1/enableWhen", "[]").set("questionnaire", "/item/1/item/0/item/1/type", "'url'")))
                .containsExactlyInAnyOrder("SCHEMA behaviour.json#/script", "SCHEMA behaviour.json#/calculations/0/override", "SCHEMA registration.json#/window", "SCHEMA locale/fr.json#/more",
                        "SCHEMA questionnaire.json#/item/0/item/1/enableWhen", "SCHEMA questionnaire.json#/item/1/item/0/item/1/type");
    }

    @Test
    @DisplayName("should not report what only follows from another problem")
    void shouldReportTheCause_ofProblemsThatFollow() {
        assertThat(problems(SamplePackage.of("visit-check").set("behaviour", "/derived/ageAtVisit/value/age/0/item", "'gone'").set("behaviour", "/derived/late", "{'value': {'gt': [{'derived': 'ageAtVisit'}, 90]}}")))
                .containsExactly("REFERENCE behaviour.json#/derived/ageAtVisit/value/age/0/item");
        assertThat(problems(SamplePackage.of("visit-check").set("behaviour", "/derived/a", "{'value': {'derived': 'b'}}").set("behaviour", "/derived/b", "{'value': {'derived': 'a'}}")
                .set("behaviour", "/derived/c", "{'value': {'derived': 'b'}}"))).containsExactly("CYCLE behaviour.json#/derived/a");
    }

    @Test
    @DisplayName("should accept a package with a hint for what is allowed and hardly meant")
    void shouldGiveHints_withoutRefusing() throws SpecException {
        assertThat(hints(SamplePackage.of("visit-check"))).isEmpty();
        assertThat(hints(SamplePackage.of("visit-check").edit("assets/locale/fr.json", locale -> locale.withObject("/messages").without("byLetter"))
                .set("assets/locale/fr.json", "/messages/ageAtVisit", "'Age inconnu'").set("assets/locale/en.json", "/messages/forgotten", "'FAKE'")
                .set("layout", "/pages/0/items/1/items/8/items/0/text/with/today", "{'fact': 'today'}").edit("assets/questionnaire.json", form -> ((ObjectNode) form.at("/item/1/item/3")).remove("text"))))
                .containsExactlyInAnyOrder("locale/fr.json#/messages: lacks 1 of the texts, which a window in this language shows in en: \"byLetter\"",
                        "locale/fr.json#/messages/ageAtVisit: does not say {years}, which another language of this wording says", "locale/en.json#/messages/forgotten: is used nowhere in the package",
                        "questionnaire.json!native-layout#/layout/pages/0/items/1/items/8/items/0/text/with/today: is used by no language of \"ageAtVisit\"",
                        "questionnaire.json#/item/1/item/3: has neither \"text\" nor a label, so messages can only call it \"comments\"");
    }

    /** An author who declares a command and forgets its button would only hear of it from a clinician. */
    @Test
    @DisplayName("should name every command, operation and link that nothing uses")
    void shouldGiveHints_forUnusedParts() throws SpecException {
        String unused = ": is used nowhere in the package";
        var content = SamplePackage.of("visit-check").set("behaviour", "/commands/forgotten", "{'steps': [{'do': 'open', 'link': 'notes'}]}")
                .set("behaviour", "/links", "{'notes': {'to': 'billing.new'}, 'spare': {'to': 'billing.new'}}")
                .set("behaviour", "/operations", "{'lengths': {'operation': 'measurement.history@1', 'load': 'demand', 'input': {'types': ['FAKELEN']}}, "
                        + "'weights': {'operation': 'measurement.history@1', 'load': 'demand', 'input': {'types': ['FAKEWT']}}}")
                .set("manifest.json", "/requires/operations", "['measurement.history@1']");
        assertThat(hints(content)).containsExactlyInAnyOrder("behaviour.json#/commands/forgotten" + unused, "behaviour.json#/links/spare" + unused, "behaviour.json#/operations/lengths" + unused,
                "behaviour.json#/operations/weights" + unused);
        content.set("behaviour", "/commands/forgotten/steps/-", "{'do': 'invoke', 'operation': 'weights'}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'FAKE', 'command': 'forgotten', 'when': {'gt': [{'countRows': [{'result': 'lengths'}, {'answered': {'var': 'row', 'field': 'value'}}]}, 0]}}");
        assertThat(hints(content)).containsExactly("behaviour.json#/links/spare" + unused);
    }

    /** Both presentations can have one behaviour. What one of them uses is used. */
    @Test
    @DisplayName("should not name what only another presentation of the package uses")
    void shouldGiveNoHint_forPartsOfAnotherPresentation() throws SpecException {
        var content = SamplePackage.of("visit-check").set("behaviour", "/commands/leave", "{'steps': [{'do': 'exit'}]}").alternate("earlier", _ -> { })
                .set("registration", "/presentations", "[{'alternate': 'earlier', 'origins': ['oscar19']}]");
        assertThat(hints(content)).containsExactly("behaviour.json#/commands/leave: is used nowhere in the package");
        content.attachment("assets/questionnaire-earlier.json", root -> root.withArray("/layout/pages/0/items").add(SamplePackage.parse("{'kind': 'button', 'label': 'FAKE', 'command': 'leave'}")));
        assertThat(hints(content)).isEmpty();
    }

    /** A button in the window of a help step is as good as one on the page, also for a command with a question as its argument. */
    @Test
    @DisplayName("should know a command that only a button in a help window uses")
    void shouldFindCommand_behindAHelpWindow() throws SpecException {
        assertThat(hints(SamplePackage.of("visit-check").set("behaviour", "/commands/clearOne", "{'arguments': {'target': 'item'}, 'steps': [{'do': 'clear', 'items': [{'var': 'target'}]}]}")
                .set("behaviour", "/commands/explain", "{'steps': [{'do': 'help', 'title': 'FAKE', 'items': [{'kind': 'button', 'label': 'FAKE', 'command': {'name': 'clearOne', 'with': {'target': 'comments'}}}]}]}")
                .set("layout", "/pages/0/items/-", "{'kind': 'button', 'label': 'FAKE', 'command': 'explain'}"))).isEmpty();
    }

    /** On the added page of a report the reader has nothing but "name: yes". */
    @Test
    @DisplayName("should refuse two options that exclude each other and have one name")
    void shouldRefuseOneName_forTwoOptions() {
        assertThat(problems(SamplePackage.of("visit-check").set("questionnaire", "/item/0/item/5/text", "' never  used Tobacco'"))).containsExactly("REFERENCE behaviour.json#/choices/0/members/2");
        var translated = SamplePackage.of("visit-check");
        for (var question : List.of("tobaccoNever 3 Jamais", "tobaccoFormer 4 Avant", "tobaccoCurrent 5 AVANT")) {
            var part = question.split(" ");
            translated.edit("assets/questionnaire.json", form -> ((ObjectNode) form.at("/item/0/item/" + part[1])).remove("text")).set("layout", "/controls/" + part[0] + "/label", "{'text': '" + part[0] + "'}")
                    .set("assets/locale/en.json", "/messages/" + part[0], "'FAKE " + part[0] + "'").set("assets/locale/fr.json", "/messages/" + part[0], "'" + part[2] + "'");
        }
        assertThat(problems(translated)).containsExactly("REFERENCE behaviour.json#/choices/0/members/2");
    }

    @Test
    @DisplayName("should give one hint for all other questions with one name")
    void shouldGiveOneHint_forQuestionsWithOneName() throws SpecException {
        assertThat(hints(SamplePackage.of("visit-check").set("questionnaire", "/item/0/item/10/text", "'Comments'").set("questionnaire", "/item/1/item/0/item/1/text", "'Comments '")
                .set("behaviour", "/choices/0/relation", "'mirror'").set("questionnaire", "/item/0/item/4/text", "'Uses tobacco now'")))
                .containsExactlyInAnyOrder("questionnaire.json#/item/0/item/10: has the name \"Comments\" like 2 more: \"medicineDose\", \"comments\". A message or the history does not say which one it means",
                        "questionnaire.json#/item/0/item/4: has the name \"Uses tobacco now\" like 1 more: \"tobaccoCurrent\". A message or the history does not say which one it means");
    }

    /** A translation that was only begun lacks hundreds of texts. */
    @Test
    @DisplayName("should name the first missing texts of a translation in one hint")
    void shouldGiveOneHint_forManyMissingTexts() throws SpecException {
        var sample = SamplePackage.of("visit-check").edit("assets/locale/en.json", locale -> {
            for (int i = 1; i <= 25; i++) locale.withObject("/messages").put("more" + i, "FAKE");
        });
        for (int i = 1; i <= 25; i++) sample.set("layout", "/pages/0/items/-", "{'kind': 'text', 'text': {'text': 'more" + i + "'}}");
        assertThat(hints(sample)).singleElement().asString().startsWith("locale/fr.json#/messages: lacks 25 of the texts, which a window in this language shows in en: \"more1\", \"more2\"")
                .endsWith("\"more20\" and others");
    }

    /** A form that is saved on one day and completed on another has no edited answers when it is completed. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            false | 'items': ['comments'], 'on': ['complete']
            true  | 'items': ['comments'], 'on': ['save', 'complete']
            true  | 'items': ['comments'], 'on': ['save']
            true  | 'items': ['comments']
            false | 'on': ['save']
            false |
            true  | 'items': ['comments'], 'on': ['complete'], 'scope': 'edited'
            false | 'items': ['comments'], 'on': ['save'], 'scope': 'always'
            """)
    @DisplayName("should look at every answer when only the completion makes the check")
    void shouldChooseTheScope_forCheckWithoutOne(boolean editedOnly, String entries) throws SpecException {
        var behaviour = plan(SamplePackage.of("visit-check").set("behaviour", "/checks/-", "{'id': 'said', 'valid': {'answered': {'item': 'comments'}}, 'severity': 'error', 'message': 'FAKE'"
                + (entries == null ? "" : ", " + entries) + "}")).behaviour();
        assertThat(behaviour.checks().getLast().editedOnly()).isEqualTo(editedOnly);
        // The page gets the same decision and has no default of its own.
        assertThat(behaviour.browser().at("/checks/2/scope").textValue()).isEqualTo(editedOnly ? "edited" : "always");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /value                 | 'fax'
            /value/if/2            | {'if': [{'item': 'medicineChanged'}, 'phone', 'fax']}
            /value/first/1         | {'first': [{'item': 'changeNote'}, 'fax']}
            /value/bands/1/0/1     | {'bands': [{'item': 'comfortScore'}, [[0, 'fax'], [5, 'mail']]]}
            /value/bands/2         | {'bands': [{'item': 'comfortScore'}, [[5, 'mail']], 'fax']}
            /value/map/1/a         | {'map': [{'item': 'changeNote'}, {'a': 'fax', 'b': 'mail'}]}
            /value/map/2           | {'map': [{'item': 'changeNote'}, {'a': 'phone', 'b': 'mail'}, 'fax']}
            /value/cases/0/1       | {'cases': [[{'item': 'medicineChanged'}, 'fax'], 'mail']}
            /value/cases/1         | {'cases': [[{'item': 'medicineChanged'}, 'mail'], 'fax']}
            """)
    @DisplayName("should refuse a calculated choice with a result that is no option")
    void shouldRefuse_forResultThatIsNoOption(String place, String value) {
        String calculation = "{'item': 'contactMethod', 'value': " + value + "}";
        assertThat(problems(SamplePackage.of("visit-check").set("behaviour", "/calculations/-", calculation))).containsExactly("REFERENCE behaviour.json#/calculations/1" + place);
        // The same as a derived value that is the whole answer, which is where the author has to correct it.
        assertThat(problems(SamplePackage.of("visit-check").set("behaviour", "/derived/way", "{'value': " + value + "}")
                .set("behaviour", "/calculations/-", "{'item': 'contactMethod', 'value': {'derived': 'way'}}"))).containsExactly("REFERENCE behaviour.json#/derived/way" + place);
    }

    @Test
    @DisplayName("should accept other texts in the conditions of a calculated choice")
    void shouldAcceptOtherTexts_whereTheyAreNoResult() throws SpecException {
        plan(SamplePackage.of("visit-check").set("behaviour", "/calculations/-", "{'item': 'contactMethod', 'value': {'if': [{'eq': [{'item': 'changeNote'}, 'fax']}, 'phone', {'lower': 'MAIL'}]}}"));
        assertThat(directory).isNotEmptyDirectory();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /controls/comfortScore/number/min            | {'min': 11, 'max': 10}
            /controls/comfortScore/number/min            | {'min': 10, 'max': 10, 'exclusiveMin': true}
            /controls/comfortScore/number/max            | {'max': -1, 'signed': false}
            /controls/comfortScore/number/min            | {'min': 100, 'integerDigits': 2}
            /controls/comfortScore/number/max            | {'max': -100, 'integerDigits': 2}
            /controls/birthDate/date/minYear             | {'date': {'minYear': 2030, 'maxYear': 2020}}
            """)
    @DisplayName("should refuse limits that no answer can meet")
    void shouldRefuse_forLimitsWithoutAnAnswer(String pointer, String limits) {
        // The question for the date of birth has no control yet, so its limits come with one.
        String place = pointer.substring(0, pointer.lastIndexOf(limits.startsWith("{'date'") ? "/date/" : "/"));
        assertThat(problems(SamplePackage.of("visit-check").set("layout", place, limits))).containsExactly("SCHEMA questionnaire.json!native-layout#/layout" + pointer);
    }

    @Test
    @DisplayName("should accept limits that leave one answer")
    void shouldAccept_forLimitsWithAnAnswer() throws SpecException {
        var plan = plan(SamplePackage.of("visit-check").set("layout", "/controls/comfortScore/number", "{'min': 10, 'max': 10.0, 'integerDigits': 2}")
                .set("layout", "/controls/mobilityScore/number", "{'min': -100, 'max': 99.5, 'integerDigits': 2}")
                .set("layout", "/controls/birthDate", "{'date': {'minYear': 2020, 'maxYear': 2020}}"));
        assertThat(plan.questions()).containsKey("comfortScore");
    }

    @Test
    @DisplayName("should demand a name for a question whose label is calculated")
    void shouldRefuseCalculatedLabel_withoutText() {
        var sample = SamplePackage.of("visit-check").set("layout", "/controls/comments", "{'label': {'value': {'fact': 'clinic.name'}}}");
        sample.edit("assets/questionnaire.json", form -> ((ObjectNode) form.at("/item/1/item/3")).remove("text"));
        assertThat(problems(sample)).containsExactly("SCHEMA questionnaire.json#/item/1/item/3");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            {'number': {'item': 'medicineDose'}}                 | "medicineDose" belongs to the repeating group "medicines". Read it in a row of this group, or use "column" for all rows
            {'count': {'column': 'medicineChanged'}}             | "medicineChanged" is in no repeating group. Read it with "item"
            {'item': 'gone'}                                     | Unknown item "gone"
            """)
    @DisplayName("should say how a question can be read that cannot be read like this")
    void shouldSayWhatToDo_forQuestionOfAGroup(String value, String message) {
        SamplePackage.of("visit-check").set("behaviour", "/calculations/0/value", value).write(directory);
        assertThat(catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory))).hasMessage(message);
    }

    /** Two people with windows in different languages have to store the same text. */
    @Test
    @DisplayName("should write the month names of an answer in the language of the package")
    void shouldFixTheLanguage_ofMonthNamesThatAreKept() throws SpecException {
        String date = "{'format': [{'item': 'visitDate'}, 'd MMMM yyyy']}";
        var plan = plan(SamplePackage.of("visit-check").set("behaviour", "/derived/kept", "{'value': " + date + "}").set("behaviour", "/derived/seen", "{'value': " + date + "}")
                .set("behaviour", "/calculations/-", "{'item': 'comments', 'value': {'join': [' ', {'derived': 'kept'}, " + date + ", {'format': [{'item': 'visitDate'}, 'yyyy']}]}}")
                .set("behaviour", "/checks/0/message", "{'value': " + date + "}")
                .set("layout", "/pages/0/items/0/items/0", "{'kind': 'text', 'text': {'value': {'derived': 'seen'}}}"));
        var page = plan.behaviour().browser();
        assertThat(page.at("/derived/kept/value/format/2").textValue()).isEqualTo("en");
        assertThat(page.at("/calculations/1/value/join/2/format/2").textValue()).isEqualTo("en");
        assertThat(page.at("/calculations/1/value/join/3/format")).hasSize(2);
        assertThat(page.at("/derived/seen/value/format")).hasSize(2);
        assertThat(page.at("/checks/0/message/value/format")).hasSize(2);
    }
}
