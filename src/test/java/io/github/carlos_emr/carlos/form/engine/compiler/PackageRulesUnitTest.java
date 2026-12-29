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

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.contract.DeclaredContracts;
import io.github.carlos_emr.carlos.form.engine.expression.DefaultExpressionCompiler;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException.Code;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Each line changes one place of a sound sample, corrects all digests and names the expected refusal. A single quote stands
 * for a double quote.
 */
@Tag("unit")
@DisplayName("Rules of the specification")
class PackageRulesUnitTest {
    @TempDir
    private Path directory;

    private void refuse(String sample, String file, String place, String json, Code code, String pointer, String message) {
        SamplePackage.of(sample).set(file, place, json).write(directory);
        refused(file, place, json, code, pointer, message);
    }

    private void refused(String file, String place, String json, Code code, String pointer, String message) {
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
        assertThat(refusal).as(json).isNotNull();
        assertThat(refusal.toString()).startsWith(code + " assets/" + (file.equals("layout") ? "questionnaire.json!native-layout" : file + ".json")).contains(message);
        assertThat(refusal.pointer()).isEqualTo(pointer == null ? (file.equals("layout") ? "/layout" : "") + place : pointer);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /resourceType                 | 'Patient'                         | SCHEMA      | | must be "Questionnaire"
            /contained                    | []                                | SCHEMA      | | unknown entry "contained"
            /meta/profile                 | []                                | SCHEMA      | | exactly one profile
            /meta/profile/0               | 'https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire' | UNSUPPORTED | /meta/profile | not a supported profile
            /meta/profile/0               | `'https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|2.0.0'` | UNSUPPORTED | /meta/profile | not a supported profile
            /meta/profile/-               | `'https://carlos-emr.github.io/native-forms/StructureDefinition/native-questionnaire|1.0.0'` | SCHEMA | /meta/profile | exactly one profile
            /implicitRules                | 'http://example.org/rules'        | SCHEMA      | | must be
            /modifierExtension            | []                                | SCHEMA      | | exactly one entry
            /modifierExtension/0/valueCanonical | 'http://example.org/other'  | SCHEMA      | | must be
            /extension/-                  | {'url': 'http://example.org/x'}   | SCHEMA      | /extension | must hold the layout and the version algorithm
            /extension/0                  | {'url': 'http://example.org/x'}   | SCHEMA      | | not supported or is repeated
            /url                          | 'https://carlos-emr.github.io/native-forms/Questionnaire/other' | SCHEMA | | must be
            /version                      | '9.9.9'                           | SCHEMA      | | must be "1.0.0"
            /status                       | 'retired'                         | SCHEMA      | | must be "draft" or "active"
            /experimental                 | 'yes'                             | SCHEMA      | | must be boolean
            /item/0/linkId                | 'page-2'                          | SCHEMA      | | must be "page-1"
            /item/0/type                  | 'display'                         | SCHEMA      | /item/0/item | unknown entry "item"
            /item/0/item                  | []                                | SCHEMA      | | at least one entry
            /item/0/item/0/linkId         | 'visitDate'                       | REFERENCE   | /item/0/item/2/linkId | is used twice
            /item/0/item/0/linkId         | 'page-2'                          | REFERENCE   | | is used twice
            /item/0/item/0/linkId         | '../x'                            | SCHEMA      | | not a valid linkId
            /item/0/item/0/type           | 'url'                             | SCHEMA      | | must be one of
            /item/0/item/0/enableWhen     | []                                | SCHEMA      | | unknown entry "enableWhen"
            /item/0/item/0/maxLength      | 0                                 | SCHEMA      | | whole number
            /item/0/item/1/maxLength      | 10                                | SCHEMA      | | unknown entry "maxLength"
            /item/0/item/0/required       | 'yes'                             | SCHEMA      | | must be boolean
            /item/1/item/0/repeats        | false                             | SCHEMA      | | must be true
            /item/1/item/0/item/0/repeats | true                              | SCHEMA      | | unknown entry "repeats"
            /item/1/item/0/item/0/type    | 'group'                           | SCHEMA      | | must be one of
            /item/1/item/0/extension/0/valueInteger | 1001                    | SCHEMA      | | from 1 to 1000
            /item/1/item/1/answerOption   | []                                | SCHEMA      | | at least one entry
            /item/1/item/1/answerOption/1/valueCoding/code | 'phone'          | REFERENCE   | | is used by two options
            /item/1/item/1/answerOption/1/valueCoding/system | 'letters'      | SCHEMA      | | absolute address
            /extension/0/valueAttachment/url         | 'https://example.org/layout.json' | SCHEMA | | unknown entry "url"
            /extension/0/valueAttachment/contentType | 'text/html'            | SCHEMA      | | must be "application/json"
            /extension/1/valueCoding/code            | 'integer'              | SCHEMA      | | must be "semver"
            /title                        | 'Another title'                   | REFERENCE   | /title | differs from the Questionnaire
            """)
    @DisplayName("should refuse a Questionnaire outside the closed profile")
    void shouldRefuse_forQuestionnaire(String place, String json, Code code, String pointer, String message) {
        if (place.equals("/title")) {
            SamplePackage.of("visit-check").set("questionnaire", place, json).write(directory);
            assertThat(catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory)).toString())
                    .isEqualTo("REFERENCE manifest.json#/title: differs from the Questionnaire");
            return;
        }
        refuse("visit-check", "questionnaire", place, json, code, pointer, message);
    }

    @Test
    @DisplayName("should accept an active non-experimental Questionnaire for production publication")
    void shouldCompile_whenQuestionnaireIsActiveAndNonExperimental() {
        SamplePackage.of("visit-check")
                .set("questionnaire", "/status", "'active'")
                .set("questionnaire", "/experimental", "false")
                .write(directory);
        assertThatCode(() -> SamplePackage.compiler().compile(directory)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /pages/0/id                    | 'followUp'                       | REFERENCE | /layout/pages/1/id | is used by two pages
            /pages/-                       | {'id': 'more', 'label': 'More'}  | REFERENCE | /item | one entry for each of the 3 pages
            /controls/nothing              | {'control': 'text'}              | REFERENCE | | Unknown question
            /controls/birthDate            | {'control': 'checkbox'}          | TYPE      | /layout/controls/birthDate/control | cannot show a question of type date
            /controls/birthDate            | {'number': {'min': 1}}           | TYPE      | /layout/controls/birthDate/number | does not fit
            /controls/birthDate            | {'date': {'accept': 'partial'}}  | TYPE      | /layout/controls/birthDate/date/accept | holds a full date
            /controls/birthDate            | {'date': {'accept': 'text'}}     | TYPE      | /layout/controls/birthDate/date/accept | holds a full date
            /controls/birthDate            | {'date': {'writes': 'yyyy'}}     | TYPE      | /layout/controls/birthDate/date/writes | does not fit "accept": "date"
            /controls/patientName          | {'date': {'accept': 'partial', 'writes': 'MMM yyyy'}} | TYPE | /layout/controls/patientName/date/writes | does not fit "accept": "partial"
            /controls/patientName          | {'date': {'accept': 'text', 'writes': 'dd'}} | SCHEMA | /layout/controls/patientName/date/writes | must be one of
            /controls/patientName          | {'newline': 'blank'}             | TYPE      | /layout/controls/patientName/newline | belongs to a text in a textarea
            /controls/patientName          | {'control': 'textarea', 'newline': 'blank', 'date': {'accept': 'text'}} | TYPE | /layout/controls/patientName/newline | belongs to a text in a textarea
            /controls/patientName          | {'control': 'textarea', 'newline': 'none'} | SCHEMA | /layout/controls/patientName/newline | must be one of
            /controls/medicineDose         | {'suggestions': ['FAKE once', {'label': 'FAKE long', 'value': 'FAKE once a day, in the morning, with a glass of water and food'}]} | TYPE | /layout/controls/medicineDose/suggestions/1/value | is longer than the answer
            /controls/medicineDose         | {'suggestions': ['FAKE once', 'FAKE once a day, in the morning, with a glass of water and food']} | TYPE | /layout/controls/medicineDose/suggestions/1 | is longer than the answer
            /pages/0/items/1/items/0/for   | 'gone'                           | REFERENCE | | Unknown question
            /pages/0/items/1/items/0/for   | 'comments'                       | REFERENCE | | is a question of page "followUp"
            /controls/patientName          | {'default': 'x'}                 | TYPE      | /layout/controls/patientName/default | belongs to a question whose control is hidden
            /controls/birthDate            | {'control': 'hidden', 'default': '2026-01-01'} | TYPE | /layout/controls/birthDate/default | does not fit a question of type date
            /controls/tobaccoNever         | {'control': 'hidden', 'default': 'false'} | TYPE | /layout/controls/tobaccoNever/default | does not fit a question of type boolean
            /controls/patientName          | {'control': 'number'}            | TYPE      | | needs "number"
            /controls/tobaccoNever         | {'control': 'radio', 'counter': {'characters': 84}} | TYPE | /layout/controls/tobaccoNever/counter | belongs to a text
            /controls/birthDate            | {'counter': {'characters': 84}}  | TYPE      | /layout/controls/birthDate/counter | belongs to a text
            /controls/totalScore           | {'counter': {'characters': 84}}  | TYPE      | /layout/controls/totalScore/counter | belongs to a text
            /controls/contactMethod        | {'counter': {'lines': 3}}        | TYPE      | /layout/controls/contactMethod/counter | belongs to a text
            /controls/patientName          | {'control': 'readout', 'counter': {'lines': 3}} | TYPE | /layout/controls/patientName/counter | belongs to a text
            /controls/patientName          | {'control': 'number', 'number': {'min': 1}, 'counter': {'lines': 3}} | TYPE | /layout/controls/patientName/counter | belongs to a text
            /controls/changeNote/counter   | {}                               | SCHEMA    | | needs "characters" or "lines"
            /controls/changeNote/counter   | {'message': '{left}'}            | SCHEMA    | | needs "characters" or "lines"
            /controls/changeNote/counter/characters | 0                       | SCHEMA    | | must be at least 1
            /pages/0/items/0/items/0       | {'kind': 'script'}               | SCHEMA    | /layout/pages/0/items/0/items/0/kind | must be one of
            /pages/0/items/0/tag           | 'script'                         | SCHEMA    | | must be one of
            /pages/0/items/0/onclick       | 'x()'                            | SCHEMA    | | unknown entry
            /pages/0/items/1/items/2/item  | 'nothing'                        | REFERENCE | | Unknown question
            /pages/0/items/1/items/2/item  | 'visitDate'                      | COVERAGE  | /layout/pages/0/items/2/items/2/item | has a field already
            /pages/0/items/1/items/2       | 'gone'                           | COVERAGE  | /layout/pages | "patientName" has no field on page "visit"
            /pages/0/items/1/items/2       | {'kind': 'mirror', 'item': 'patientName'} | COVERAGE | /layout/pages | "patientName" has no field on page "visit"
            /pages/0/items/1/items/2/item  | 'comments'                       | REFERENCE | | is a question of page "followUp"
            /pages/0/items/1/items/2/item  | 'medicineName'                   | REFERENCE | | belongs in a repeat of "medicines"
            /pages/0/items/5/items/2       | ' no'                            | COVERAGE  | /layout/pages | has no field for the option "no"
            /pages/0/items/5/items/1/items/0/option | 'maybe'                 | REFERENCE | | Unknown option
            /pages/0/items/1/items/2/option | 'yes'                           | TYPE      | | has no button for each option
            /pages/0/items/1/items/8/when  | {'answerd': 1}                   | SCHEMA    | /layout/pages/0/items/1/items/8/when/answerd | Unknown operator
            /pages/0/items/1/items/8/when  | {'item': 'nothing'}              | REFERENCE | /layout/pages/0/items/1/items/8/when/item | nothing
            /pages/0/items/1/items/8/when  | {'item': 'visitDate'}            | TYPE      | | boolean
            /pages/0/items/1/items/8/when  | {'record': 'savedBefore', 'release': '1.0.1'} | REFERENCE | /layout/pages/0/items/1/items/8/when/release | higher than the release of the package
            /pages/0/items/1/items/8/items/0/text/text | 'gone'               | REFERENCE | | The wording "gone" is missing in the locale file for en
            /pages/0/items/1/items/8/items/0/text/with | {'year': 1}          | REFERENCE | /layout/pages/0/items/1/items/8/items/0/text | needs a value for {years}
            /pages/0/items/2/items/2/commands/doubleClick/name | 'gone'       | REFERENCE | /layout/pages/0/items/2/items/2/commands/doubleClick | Unknown command "gone"
            /pages/0/items/2/items/2/commands/doubleClick/with | {}           | REFERENCE | /layout/pages/0/items/2/items/2/commands/doubleClick | needs the argument "target"
            /pages/0/items/2/items/2/commands/doubleClick/with/more | 1       | REFERENCE | | has no argument "more"
            /pages/0/items/2/items/2/commands/doubleClick/with/target | 'comments' | TYPE | /commands/setToday/steps/0/assign/0/value | Used by assets/questionnaire.json!native-layout#/layout/pages/0/items/2/items/2/commands/doubleClick
            /pages/0/items/3               | {'kind': 'image', 'asset': 'assets/gone.png', 'alt': 'x'} | REFERENCE | /layout/pages/0/items/3/asset | Unknown asset
            /pages/0/items/3               | {'kind': 'image', 'asset': '../../secret.png', 'alt': 'x'} | SCHEMA | /layout/pages/0/items/3/asset | must match
            /pages/0/items/3               | {'kind': 'plot', 'plot': 'gone'} | REFERENCE | /layout/pages/0/items/3/plot | Unknown plot
            /pages/0/items/3               | {'kind': 'repeat', 'group': 'gone', 'items': []} | REFERENCE | /layout/pages/0/items/3/group | Unknown repeating group
            /pages/0/items/2/items/2/commands/doubleClick | {'with': {}}      | SCHEMA    | /layout/pages/0/items/2/items/2/commands/doubleClick | needs "name"
            /pages/0/items/2/items/2/commands/doubleClick | ''                | SCHEMA    | /layout/pages/0/items/2/items/2/commands/doubleClick | must match
            /pages/0/items/3               | {'kind': 'each', 'items': []}    | SCHEMA    | | needs "from"
            /pages/0/items/3               | {'kind': 'each', 'from': null, 'items': []} | TYPE | /layout/pages/0/items/3/from | needs the rows
            /pages/0/items/3               | {'kind': 'each', 'from': {'item': 'visitDate'}, 'items': []} | TYPE | /layout/pages/0/items/3/from | rows
            /pages/0/items/2/items/3/calendar | 'patientName'                 | TYPE      | | not a question for a date
            /pages/0/items/0/style         | {'behavior': 'x'}                | REFERENCE | /layout/pages/0/items/0/style/behavior | not an allowed style property
            /pages/0/items/0/style         | {'background': 'url(x)'}         | SCHEMA    | /layout/pages/0/items/0/style/background | not allowed
            /pages/0/items/0/style         | {'position': 'fixed'}            | SCHEMA    | /layout/pages/0/items/0/style/position | fixed position
            /pages/0/items/0/style         | {'display': 'none'}              | SCHEMA    | /layout/pages/0/items/0/style/display | Use "when"
            /styles/0/select               | '*'                              | SCHEMA    | | not a selector of the specification at character 1
            /styles/0/select               | 'h2 body'                        | SCHEMA    | | at character 4
            /styles/0/select               | 'td:nth-child(2n+1):before'      | SCHEMA    | | not a selector
            /styles/0/select               | 'td, '                           | SCHEMA    | | not a selector
            /styles/0/select               | 'td:is(.a,:not(b)'               | SCHEMA    | | not a selector
            /styles/0/select               | '.a[type=text][href=x]'          | SCHEMA    | | not a selector
            /navigation/initial            | 'gone'                           | REFERENCE | | Unknown page
            /actions                       | {'items': [{'kind': 'field', 'item': 'visitDate'}]} | REFERENCE | /layout/actions/items/0 | A field belongs on a page
            """)
    @DisplayName("should refuse a layout that breaks a rule")
    void shouldRefuse_forLayout(String place, String json, Code code, String pointer, String message) {
        SamplePackage.of("visit-check").set("layout", place, json).write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
        assertThat(refusal).as(place + " " + json).isNotNull();
        assertThat(refusal.toString()).startsWith(code.name()).contains(message);
        assertThat(refusal.pointer()).isEqualTo(pointer == null ? "/layout" + place : pointer);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /format                        | 2                                | SCHEMA      | | must be 1
            /script                        | 'x'                              | SCHEMA      | | unknown entry
            /prefill/0/item                | 'gone'                           | REFERENCE   | | Unknown question
            /prefill/0/item                | 'medicineName'                   | REFERENCE   | | in a repeating group
            /prefill/0/value               | {'fact': 'patient.secret'}       | REFERENCE   | /prefill/0/value/fact | patient.secret
            /prefill/0/value               | {'exec': ['x']}                  | SCHEMA      | /prefill/0/value/exec | Unknown operator "exec"
            /prefill/1/value               | {'fact': 'patient.formattedName'} | TYPE       | | gives text, but "birthDate" takes date
            /prefill/2/overflow            | 'cut'                            | TYPE        | | belongs to a text
            /prefill/0                     | {'item': 'patientName', 'value': {'fact': 'patient.formattedName'}} | COVERAGE | | nobody can shorten the text of "patientName"
            /prefill/0/value               | {'fact': 'patient.hin'}          | COVERAGE    | /prefill/0/overflow | must be "blank" here
            /prefill/0                     | {'item': 'patientName', 'value': {'fact': 'patient.hin'}} | COVERAGE | | needs "overflow" with "blank", because
            /prefill/-                     | {'item': 'comments', 'value': {'fact': 'patient.hin'}, 'overflow': 'cut'} | COVERAGE | /prefill/3/overflow | must be "blank" or "refuse" here
            /prefill/0                     | {'item': 'patientName', 'value': {'join': [' ', 'x', {'fact': 'clinic.phone'}]}, 'overflow': 'cut'} | COVERAGE | /prefill/0/overflow | must be "blank"
            /prefill/0/overflow            | 'refuse'                         | COVERAGE    | /prefill/0 | needs "overflow" with "cut", "ellipsis" or "blank"
            /live                          | [{'item': 'comfortScore', 'value': 1}] | REFERENCE | /live/0/item | is read by the calculation or copy of "totalScore", which is not made again
            /calculations/0/item           | 'gone'                           | REFERENCE   | | Unknown question
            /calculations/0/value          | {'item': 'medicineDose'}         | REFERENCE   | /calculations/0/value/item | medicineDose
            /calculations/0/value          | {'item': 'totalScore'}           | CYCLE       | /calculations/0 | "totalScore" depends on its own result
            /calculations/-                | {'item': 'totalScore', 'value': 1} | REFERENCE | /calculations/1/item | is calculated twice
            /calculations/0/value/add/0    | {'item': 'patientName'}          | TYPE        | | decimal
            /calculations/0/mode           | 'command'                        | COVERAGE    | /calculations/0/mode | needs "override" with "allowed", because this result can be older than the answers
            /calculations/0                | {'item': 'totalScore', 'value': 1, 'mode': 'command'} | COVERAGE | /calculations/0/mode | needs "override" with "allowed"
            /derived/a                     | {'value': {'derived': 'b'}}      | REFERENCE   | /derived/a/value/derived | b
            /calculations/0/value          | {'number': {'written': 'totalScore'}} | CYCLE  | /calculations/0 | "totalScore" depends on its own result
            /derived/ageAtVisit/value      | {'derived': 'ageAtVisit'}        | CYCLE       | /derived/ageAtVisit | depends on its own result
            /derived/ageAtVisit/type       | 'date'                           | TYPE        | /derived/ageAtVisit/value | date
            /choices/0/members/0           | 'comments'                       | TYPE        | | not a yes or no question
            /choices/0/members/0           | 'medicineDaily'                  | REFERENCE   | /choices/0/members | must be in the same row
            /dependencies/0/items/0        | 'gone'                           | REFERENCE   | | Unknown question
            /dependencies/0/when           | {'item': 'comfortScore'}         | TYPE        | | boolean
            /checks/1/id                   | 'visitNotAfterToday'             | REFERENCE   | | is used by two checks
            /checks/0/message/text         | 'gone'                           | REFERENCE   | | is missing in the locale file
            /copies                        | [{'from': 'visitDate', 'to': 'comments'}] | TYPE | /copies/0 | both need the same control
            /copies                        | [{'from': 'comfortScore', 'to': 'totalScore'}] | REFERENCE | /copies/0/to | already follows something else
            /copies                        | [{'from': 'comfortScore', 'to': 'mobilityScore'}, {'from': 'mobilityScore', 'to': 'comfortScore'}] | CYCLE | /copies/0 | depends on its own result
            /commands/save                 | {'steps': [{'do': 'exit'}]}      | REFERENCE   | | is a command of CARLOS
            /commands/setToday/steps/0/assign/0/item | 'totalScore'           | REFERENCE   | | is calculated and locked
            /commands/setToday/steps/0/assign/0/item | {'var': 'gone'}        | REFERENCE   | | neither a question nor an argument
            /commands/setToday/readOnly    | true                             | REFERENCE   | /commands/setToday/steps/0 | cannot assign
            /commands/unused               | {'arguments': {'q': 'item'}, 'steps': [{'do': 'exit'}]} | REFERENCE | | is never used
            /commands/a                    | {'steps': [{'do': 'toggle', 'regions': ['gone'], 'show': true}]} | REFERENCE | /commands/a/steps/0/regions/0 | Unknown region
            /commands/a                    | {'steps': [{'do': 'print', 'report': 'gone'}]} | REFERENCE | /commands/a/steps/0/report | Unknown report
            /commands/a                    | {'steps': [{'do': 'page', 'page': 'gone'}]} | REFERENCE | /commands/a/steps/0/page | Unknown page
            /commands/a                    | {'steps': [{'do': 'open', 'link': 'gone'}]} | REFERENCE | /commands/a/steps/0/link | Unknown link
            /commands/a                    | {'steps': [{'do': 'submit', 'submission': 'gone'}]} | REFERENCE | /commands/a/steps/0/submission | Unknown submission
            /commands/a                    | {'steps': [{'do': 'calculate', 'items': ['comments']}]} | REFERENCE | /commands/a/steps/0/items/0 | has no calculation
            /commands/a                    | {'steps': [{'do': 'rows', 'group': 'medicines', 'action': 'remove'}]} | REFERENCE | /commands/a/steps/0/group | needs a row of "medicines"
            /commands/a                    | {'steps': [{'do': 'invoke', 'operation': 'gone'}]} | REFERENCE | /commands/a/steps/0/operation | Unknown operation
            /commands/a                    | {'steps': [{'do': 'choose', 'as': 'c', 'options': ['a', {'value': 1, 'label': 'one'}]}]} | TYPE | /commands/a/steps/0/options/1/value | another type
            /commands/a                    | {'steps': [{'do': 'choose', 'as': 'c', 'from': null, 'label': 'x'}]} | TYPE | /commands/a/steps/0/from | needs the rows
            /commands/a                    | {'steps': [{'do': 'rows', 'group': 'medicines', 'action': 'fill', 'from': null}]} | TYPE | /commands/a/steps/0/from | needs the rows
            /commands/a                    | {'steps': [{'do': 'assign', 'assign': [{'item': 'comments'}]}]} | SCHEMA | /commands/a/steps/0/assign/0 | "value"
            /prefill/0                     | {'item': 'patientName'}          | SCHEMA      | | "value"
            /prefill                       | [{'item': 'tobaccoNever', 'value': true}, {'item': 'tobaccoCurrent', 'value': true}] | REFERENCE | /choices/0/members | exclude each other
            /events                        | [{'on': 'open'}]                 | SCHEMA      | /events/0 | "command"
            /events                        | [{'on': 'open', 'command': {'with': {}}}] | SCHEMA | /events/0/command | needs "name"
            /events                        | [{'on': 'click', 'command': 'save'}] | SCHEMA  | /events/0 | needs "items"
            /events                        | [{'on': 'open', 'items': ['comments'], 'command': 'save'}] | SCHEMA | /events/0 | cannot have "items"
            /operations                    | {'a': {'operation': 'measurement.history@9'}} | UNSUPPORTED | /operations/a/operation | has no operation measurement.history@9
            /links                         | {'a': {'to': 'http://example.org'}} | SCHEMA   | /links/a/to | must match
            /links                         | {'a': {'to': 'gone'}}            | UNSUPPORTED | /links/a/to | has no link "gone"
            /lifecycle/submissions         | {'save': {}}                     | REFERENCE   | /lifecycle/submissions/save | is a submission of CARLOS
            /lifecycle/confirmSave         | {'saveExit': 'Save and close?', 'gone': 'Save?'} | REFERENCE | /lifecycle/confirmSave/gone | Unknown submission
            /lifecycle/confirmSave         | {'text': 'askSave'}              | REFERENCE   | /lifecycle/confirmSave/text | Unknown submission
            /lifecycle/confirmSave         | 'Save?'                          | SCHEMA      | | must be
            /lifecycle/confirmSave         | {'save': {'text': 'gone'}}       | REFERENCE   | /lifecycle/confirmSave/save/text | "gone" is missing
            /lifecycle/completeOn          | ['gone']                         | REFERENCE   | /lifecycle/completeOn/0 | Unknown submission
            /lifecycle                     | {'autosave': {'mode': 'revision'}, 'completeOn': ['save', 'saveExit']} | REFERENCE | /lifecycle/autosave/mode | A timed save is a "save", which completes this form
            /lifecycle                     | {'autosave': {'mode': 'revision'}, 'readOnlyAfterSave': true} | REFERENCE | /lifecycle/autosave/mode | Use "draft"
            /dependencies/-                | {'items': ['medicineDose'], 'when': {'gt': [{'countRows': ['medicines', {'eq': [{'item': 'medicineName'}, {'stored': 'medicineName'}]}]}, 1]}, 'effect': 'enable', 'otherwise': 'clear'} | REFERENCE | /dependencies/2/when/gt/0/countRows/1/eq/1/stored | cannot be read as it was stored
            """)
    @DisplayName("should refuse behaviour that breaks a rule")
    void shouldRefuse_forBehaviour(String place, String json, Code code, String pointer, String message) {
        refuse("visit-check", "behaviour", place, json, code, pointer, message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /commands/addEntry/steps/0/operation | 'gone' | REFERENCE |  | Unknown operation
            /commands/addEntry/steps/0/operation | 'entries' | REFERENCE |  | changes nothing, so it belongs in a step after the window
            /commands/addEntry/steps/0/input | {'status': 'given', 'provider': 'x'} | REFERENCE | /commands/addEntry/steps/0 | needs the input "date"
            /commands/addEntry/steps/0/input/type | 'OTHER' | TYPE |  | is fixed by the package
            /commands/addEntry/steps/0/input/episodeType | 'OTHER' | TYPE |  | is fixed by the package
            /commands/addEntry/steps/0/input/gone | 'x' | REFERENCE |  | Unknown input
            /commands/addEntry/steps/0/input/date | {'var': 'entry', 'field': 'status'} | TYPE |  | date
            /commands/addEntry/steps/0/input/date | {'var': 'entry', 'field': 'gone'} | REFERENCE | /commands/addEntry/steps/0/input/date/var | gone
            /commands/addEntry/steps/0/sections/1/fields/0/id | 'status' | REFERENCE |  | is used by two fields
            /commands/addEntry/steps/0/sections/0/fields/0/when | {'var': 'entry', 'field': 'isLast'} | REFERENCE | /commands/addEntry/steps/0/sections/0/fields/0/when/var | isLast
            /commands/addEntry/steps/0/sections/0/fields/0/value | {'var': 'entry', 'field': 'provider'} | REFERENCE | /commands/addEntry/steps/0/sections/0/fields/0/value/var | entry
            /commands/addEntry/steps/0/sections/0/fields/1/value | 'soon' | TYPE |  | date
            /commands/addEntry/steps/0/sections/0/fields/1/maxLength | 5 | SCHEMA |  | has no meaning for a field of the type date
            /commands/addEntry/steps/0/sections/0/fields/1/type | 'partialDate' | TYPE | /commands/addEntry/steps/0/sections/0/fields/1/value | text
            /commands/addEntry/steps/0/sections/0/fields/1 | {'id': 'date', 'label': 'x', 'type': 'partialDate', 'value': {'text': {'fact': 'today'}}} | TYPE | /commands/addEntry/steps/0/input/date | date
            /commands/addEntry/steps/0/sections/0/fields/1 | {'id': 'date', 'label': 'x', 'type': 'partialDate', 'maxLength': 10} | SCHEMA | /commands/addEntry/steps/0/sections/0/fields/1/maxLength | has no meaning for a field of the type partialDate
            /commands/addEntry/steps/0/sections/0/fields/1/options | [{'label': 'x', 'value': 'x'}] | SCHEMA |  | has no meaning for a field of the type date
            /commands/addEntry/steps/0/sections/1/fields/1/required | true | SCHEMA |  | has no meaning for a field of the type boolean
            /commands/addEntry/steps/0/sections/0/fields/3 | {'id': 'x', 'label': 'x', 'type': 'choice'} | SCHEMA |  | needs "options" or "from"
            /commands/addEntry/steps/0/sections/0/fields/0/options/1/value | 'given' | REFERENCE |  | is the value of two options
            /commands/addEntry/steps/0/sections/0/fields/2/from/rows | {'derived': 'open'} | TYPE |  | rows is expected
            /commands/addEntry/steps/0/sections/0/fields/2/from/value | {'var': 'row', 'field': 'gone'} | REFERENCE | /commands/addEntry/steps/0/sections/0/fields/2/from/value/var | gone
            /commands/addEntry/steps/0/sections | [] | SCHEMA |  | at least 1
            /commands/addEntry/readOnly | true | REFERENCE | /commands/addEntry/steps/0 | cannot enter
            /effects/0/assign | {'gone': 1} | REFERENCE | /effects/0/assign/gone | Unknown question
            /effects/0/assign | {'expectedOn': {'var': 'row', 'field': 'id'}} | REFERENCE | /effects/0/assign/expectedOn | can be entered by the clinician
            /effects/0/assign | {} | SCHEMA |  | at least 1
            /calculations/- | {'item': 'note', 'value': {'text': {'item': 'episode'}}} | REFERENCE | /effects/0/assign/episode | is read by the calculation or copy of "note"
            /effects/0/assign/episode | {'var': 'row', 'field': 'id'} | TYPE |  | decimal
            /effects/0/assign/episode | {'number': {'var': 'row', 'field': 'gone'}} | REFERENCE | /effects/0/assign/episode/number/var | gone
            /effects/- | {'id': 'again', 'operation': 'episode.advance@1', 'on': ['save'], 'input': {'type': 'B', 'states': ['1'], 'state': '1'}, 'assign': {'episode': 1}} | REFERENCE | /effects/1/assign/episode | is assigned by another effect already
            /effects/- | {'id': 'again', 'operation': 'requisition.link@1', 'on': ['save'], 'input': {'report': '1'}, 'assign': {'episode': 1}} | REFERENCE | /effects/1/assign | needs the saved record
            """)
    @DisplayName("should refuse a window for entries, or an answer that takes the result of a write, that breaks a rule")
    void shouldRefuse_forEntriesOutsideTheRecord(String place, String json, Code code, String pointer, String message) {
        refuse("episode-note", "behaviour", place, json, code, pointer, message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /operations/earlierLengths/input/gone  | 1                        | REFERENCE | | Unknown input
            /operations/earlierLengths/input/types | 'FAKELEN'                | TYPE      | | fixed JSON of type texts
            /operations/earlierLengths/input/types | [1]                      | TYPE      | | fixed JSON of type text
            /operations/earlierLengths/input/limit | {'item': 'area'}         | TYPE      | | fixed JSON of type decimal
            /operations/earlierLengths/input       | {'limit': 1}             | REFERENCE | /operations/earlierLengths | needs the input "types"
            /operations/earlierLengths             | {'operation': 'measurement.history@1', 'load': 'demand', 'input': {'types': ['FAKELEN']}, 'when': true} | REFERENCE | /operations/earlierLengths/when | belongs to the step of the command
            /operations/write                      | {'operation': 'measurement.append@1', 'input': {'type': 'FAKELEN', 'value': 'x'}} | REFERENCE | | needs "load": "demand"
            /effects/0/operation                   | 'measurement.history@1'  | REFERENCE | | does not write anything
            /effects/0/on/0                        | 'gone'                   | REFERENCE | | Unknown submission
            /effects/0/edited/0                    | 'gone'                   | REFERENCE | | Unknown question
            /effects/0/input/date                  | {'item': 'remark'}       | TYPE      | | date
            /prefill/0/value                       | {'result': 'earlierLengths', 'field': 'gone'} | REFERENCE | /prefill/0/value/result | gone
            """)
    @DisplayName("should refuse a wrong use of a clinical operation")
    void shouldRefuse_forOperations(String place, String json, Code code, String pointer, String message) {
        refuse("shape-map", "behaviour", place, json, code, pointer, message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            prevention.retire@1  | {'types': ['FAKE'], 'withExtension': 'FAKE', 'episodeType': 'FAKE'} |
            prevention.retire@1  | {'types': ['FAKE'], 'episodeType': 'FAKE'} | episodeType needs withExtension
            measurement.append@1 | {'definitions': [{'type': 'FAKE', 'name': 'FAKE steps', 'rule': 'FAKE from 0', 'least': 0}]} |
            measurement.append@1 | {'definitions': [{'type': 'FAKE', 'name': 'FAKE steps', 'rule': 'FAKE from 0', 'least': '0'}]} | least of another type
            measurement.latest@1 | {'types': ['FAKE', 'WT'], 'instructions': ['in cm', 'in kg']} |
            measurement.latest@1 | {'types': ['FAKE', 'WT'], 'instructions': ['in cm']} | instructions needs one entry for each of the types
            form.earlier@1 | {'form': 'fake-map', 'fields': ['edgeTop'], 'order': 'created'} |
            form.earlier@1 | {'form': 'fake-map', 'fields': ['edgeTop'], 'order': 'edited'} |
            form.earlier@1 | {'form': 'fake-map', 'fields': ['edgeTop'], 'order': 'newest'} | Unknown value for order
            form.earlier@1 | {'form': 'fake-map', 'fields': ['edgeTop'], 'order': ''} | Unknown value for order
            """)
    @DisplayName("should refuse options that do not fit together when the package is installed")
    void shouldRefuse_forOptionsOfAnOperation(String operation, String input, String message) throws SpecException {
        var uses = "['" + String.join("', '", new TreeSet<>(List.of("measurement.append@1", "measurement.history@1", operation))) + "']";
        SamplePackage.of("shape-map").set("manifest.json", "/requires/operations", uses)
                .set("behaviour", "/operations/extra", "{'operation': '" + operation + "', 'load': 'demand', 'input': " + input + "}").write(directory);
        if (message == null) {
            assertThat(realOperations().compile(directory).behaviour().operations()).containsKey("extra");
            return;
        }
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining(message).returns("/operations/extra/input", SpecException::pointer);
    }

    /** An effect writes while a clinician saves, so nothing that is wrong in the package may get that far. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            [{'type': 'FAKELEN', 'instruction': 'in cm', 'name': 'FAKE length', 'rule': 'FAKE from 0', 'least': 0}] | |
            [{'type': 'FAKELEN', 'rule': 'FAKE from 0'}]                                  |              | definitions has no name
            [{'type': 'FAKELEN', 'name': ' ', 'rule': 'FAKE from 0'}]                     |              | definitions has no name
            [{'type': 'FAKELEN', 'name': 'FAKE length'}]                                  |              | definitions has no rule
            [{'name': 'FAKE length', 'rule': 'FAKE from 0'}]                              |              | definitions has no type
            [{'type': 'FAKELEN', 'name': null, 'rule': 'FAKE from 0'}]                    | /definitions | fixed JSON of type text
            [{'type': 'FAKELEN', 'name': {'item': 'remark'}, 'rule': 'FAKE from 0'}]      | /definitions | fixed JSON of type text
            {'item': 'remark'}                                                            | /definitions | fixed JSON of type rows
            """)
    @DisplayName("should refuse a measurement of the package that is not complete, or that an expression would give")
    void shouldRefuse_forDefinitionOfAnEffect(String definitions, String place, String message) throws SpecException {
        SamplePackage.of("shape-map").set("behaviour", "/effects/0/input/definitions", definitions).write(directory);
        if (message == null) {
            assertThat(realOperations().compile(directory).behaviour().effects()).singleElement().satisfies(effect -> assertThat(effect.input()).containsKey("definitions"));
            return;
        }
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining(message).returns("/effects/0/input" + (place == null ? "" : place), SpecException::pointer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/operations/earlierLengths/input/instructions", "/effects/0/input/instruction"})
    @DisplayName("should ask with which instruction a measurement is read or written, because it tells the unit")
    void shouldRefuse_forMeasurementWithoutInstruction(String place) {
        String input = place.substring(place.lastIndexOf('/') + 1);
        SamplePackage.of("shape-map").edit("assets/behaviour.json", behaviour -> ((ObjectNode) behaviour.at(place.substring(0, place.lastIndexOf('/')))).remove(input)).write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining("needs the input \"" + input + '"').returns(place.substring(0, place.indexOf("/input")), SpecException::pointer);
    }

    /** The layout of the sample shows the value of each row. Only the way to the other field differs. */
    @ParameterizedTest
    @CsvSource({"'', reading", "cm, otherUnit"})
    @DisplayName("should refuse a value of any unit that the package reads without what tells its unit")
    void shouldRefuseValue_whenItsUnitIsOpenAndNotRead(String unit, String field) throws SpecException {
        String input = "/operations/earlierLengths/input/";
        var sample = SamplePackage.of("shape-map").set("behaviour", input + "instructions", "['any']").set("behaviour", input + "units", "['" + unit + "']");
        sample.write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining("leaves open what \"value\" means, so the package has to read \"" + field + "\" as well")
                .returns(Code.COVERAGE, SpecException::code).returns("/operations/earlierLengths/input", SpecException::pointer);

        for (String reading : List.of(
                "{'value': {'at': [{'each': [{'result': 'earlierLengths'}, {'var': 'row', 'field': 'FIELD'}]}, 0]}}",
                "{'value': {'result': 'earlierLengths', 'field': 'FIELD'}}")) {
            sample.set("behaviour", "/derived", "{'unit': " + reading.replace("FIELD", field) + ", 'remark': " + reading.replace("FIELD", "remark") + "}").write(directory);
            assertThat(realOperations().compile(directory).behaviour().derived()).as(reading).containsKey("unit");
        }
        sample.set("behaviour", "/derived", "{}").set("behaviour", input + "instructions", "['unitless']").write(directory);
        assertThat(realOperations().compile(directory).behaviour().derived()).isEmpty();
    }

    /** The label of the list alone is not enough: the step that takes the value over would empty the box without a word. */
    @Test
    @DisplayName("COR-194: should refuse a command that takes over a measured value without a look at its unit")
    void shouldRefuseACommand_thatDoesNotAskWhyAValueIsMissing() throws SpecException {
        String assign = "{'do': 'assign', 'assign': [{'item': 'edgeTop', 'value': {'number': {'var': 'chosen', 'field': 'value'}}}]}";
        String choose = "{'do': 'choose', 'from': {'result': 'earlierLengths'}, 'label': {'var': 'row', 'field': 'reading'}, 'as': 'chosen'}";
        String alert = "{'do': 'alert', 'when': {'answered': {'var': 'chosen', 'field': 'otherUnit'}}, 'stop': true, 'message': {'value': {'concat':"
                + " ['This reading is in ', {'var': 'chosen', 'field': 'otherUnit'}, '. This box is in cm.']}}}";
        var sample = SamplePackage.of("shape-map").set("behaviour", "/operations/earlierLengths/input", "{'types': ['FAKELEN'], 'instructions': ['any'], 'units': ['cm']}")
                .set("behaviour", "/derived", "{'unit': {'value': {'result': 'earlierLengths', 'field': 'otherUnit'}}, 'remark': {'value': {'result': 'earlierLengths', 'field': 'remark'}}}")
                .set("behaviour", "/commands/take", "{'steps': [" + choose + ", " + assign + "]}");
        sample.write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining("takes \"value\" of \"earlierLengths\" without a look at \"otherUnit\", which says why it can be missing")
                .returns(Code.COVERAGE, SpecException::code).returns("/commands/take", SpecException::pointer);

        sample.set("behaviour", "/commands/take", "{'steps': [" + choose + ", " + alert + ", " + assign + "]}").write(directory);
        assertThatCode(() -> realOperations().compile(directory)).doesNotThrowAnyException();
    }

    /** Opening a saved record shows a suggestion and the results made of it, but it never changes a row. */
    @Test
    void shouldRefuseASuggestionForASavedRecord_thatRowsCalculateWith() {
        SamplePackage.of("visit-check").set("behaviour", "/calculations/-", "{'item': 'medicineDose', 'value': {'text': {'item': 'comfortScore'}}}")
                .set("behaviour", "/prefill/-", "{'item': 'comfortScore', 'value': 1, 'record': 'page'}").write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory));
        assertThat(refusal).hasMessageContaining("is read by the calculation or copy of \"medicineDose\", which is not made again in the rows of a saved record");
        assertThat(refusal.pointer()).isEqualTo("/prefill/3/item");
    }

    /** The result behind a button stays as it is while the chart value changes, so what is made of it does not get old either. */
    @Test
    void shouldAcceptALiveAnswer_behindAResultThatOnlyAButtonCalculates() {
        withResultOfALiveAnswer("command", THROUGH_THE_RESULT).write(directory);
        assertThatCode(() -> SamplePackage.compiler().compile(directory)).doesNotThrowAnyException();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            automatic | {'if': [{'anyAnswered': [{'item': 'totalScore'}]}, 'x', null]}
            automatic | {'if': [{'answered': {'derived': 'total'}}, 'x', null]}
            command   | {'if': [{'anyAnswered': [{'item': 'comfortScore'}]}, 'x', null]}
            command   | {'if': [{'anyAnswered': [{'item': 'totalScore'}, {'item': 'comfortScore'}]}, 'x', null]}
            command   | {'if': [{'anyAnswered': [{'item': 'comfortScore'}, {'item': 'totalScore'}]}, 'x', null]}
            """)
    @DisplayName("should refuse a live answer whose value goes into a result by itself on any way")
    void shouldRefuseALiveAnswer_thatAResultFollowsByItself(String mode, String value) {
        withResultOfALiveAnswer(mode, value).write(directory);
        assertThat(catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory)))
                .hasMessageContaining("is read by the calculation or copy of \"changeNote\", which is not made again when the chart value replaces this answer")
                .returns(Code.REFERENCE, SpecException::code).returns("/live/0/item", SpecException::pointer);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'from': 'comfortScore', 'to': 'mobilityScore'}", "{'from': 'comfortScore', 'to': 'mobilityScore', 'when': {'answered': {'item': 'totalScore'}}}"})
    @DisplayName("should refuse a live answer that is copied, also when the copy waits for a result behind a button")
    void shouldRefuseALiveAnswer_thatACopyTakes(String copy) {
        withResultOfALiveAnswer("command", THROUGH_THE_RESULT).set("behaviour", "/calculations/1/value", "{'item': 'comfortScore'}")
                .set("behaviour", "/copies", "[" + copy + "]").write(directory);
        assertThat(catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory)))
                .hasMessageContaining("is read by the calculation or copy of \"mobilityScore\"").returns("/live/0/item", SpecException::pointer);
    }

    private static final String THROUGH_THE_RESULT = "{'if': [{'anyAnswered': [{'item': 'totalScore'}, {'derived': 'total'}]}, 'x', null]}";

    /** The chart gives one answer. A result is made of it, by itself or by a button, and a second one of whatever the value reads. */
    private static SamplePackage withResultOfALiveAnswer(String mode, String value) {
        return SamplePackage.of("visit-check").set("behaviour", "/live", "[{'item': 'comfortScore', 'value': 1}]")
                .set("behaviour", "/derived/total", "{'value': {'item': 'totalScore'}}")
                .set("behaviour", "/commands/add", "{'steps': [{'do': 'calculate', 'items': ['totalScore']}]}")
                .set("behaviour", "/calculations", "[{'item': 'changeNote', 'value': " + value + "}, {'item': 'totalScore', 'mode': '" + mode
                        + "', 'override': 'allowed', 'value': {'add': [{'item': 'comfortScore'}, {'item': 'mobilityScore'}]}}]");
    }

    @Test
    @DisplayName("should refuse a list of medications that does not say which ones")
    void shouldRefuse_forListWithoutScope() {
        SamplePackage.of("shape-map").set("behaviour", "/operations/extra", "{'operation': 'medication.list@1', 'input': {'order': 'newest'}}").write(directory);
        var refusal = catchThrowableOfType(SpecException.class, () -> realOperations().compile(directory));
        assertThat(refusal).hasMessageContaining("needs the input \"scope\"").returns("/operations/extra", SpecException::pointer);
    }

    private static PackageCompiler realOperations() {
        var contracts = new DeclaredContracts();
        return new DefaultPackageCompiler(new DefaultExpressionCompiler(), contracts, contracts);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /record/id                     | 'ID; DROP TABLE x'               | SCHEMA    | | must match
            /record/page                   | {'column': 'last_page', 'codes': {'gone': 'pg1'}} | REFERENCE | /record/page/codes/gone | Unknown page "gone"
            /record/page                   | {'column': 'last_page', 'codes': {'map': 'pg1'}, 'item': 'gone'} | REFERENCE | /record/page/item | Unknown question
            /record/page                   | {'column': 'last_page', 'codes': {'map': 'pg1'}, 'item': 'remark'} | REFERENCE | /record/page/item | can be entered by the clinician
            /record/page                   | {'column': 'last_page', 'codes': {'map': 'pg1'}, 'item': 'outline'} | TYPE | /record/page/item | is not a question with a text
            /record/page                   | {'column': 'last_page', 'codes': {}} | SCHEMA | /record/page/codes | must have
            /record/page                   | {'column': 'last_page', 'codes': {'map': ''}} | SCHEMA | /record/page/codes/map | must have
            /record/page                   | {'column': 'remark', 'codes': {'map': 'pg1'}} | REFERENCE | /fields/remark | has another purpose already
            /fields/gone                   | {'column': 'x'}                  | REFERENCE | | Unknown question
            /fields/remark                 | {'column': 'outline'}            | COVERAGE  | | is stored in the same place as "outline"
            /fields/remark                 | {'column': 'demographic_no'}     | REFERENCE | | has another purpose already
            /fields/edgeLeft/key           | [1, 1, 1]                        | COVERAGE  | /fields/edgeLeft | is stored in the same place as "edgeTop"
            /fields/edgeLeft/key           | [1, 1]                           | SCHEMA    | | does not have the parts
            /fields/edgeLeft/child         | 'gone'                           | REFERENCE | | Unknown child
            /fields/remark                 | {'child': 'marks', 'key': ['remark']} | TYPE | | not a yes or no question
            /fields/remark/codec           | 'flag'                           | TYPE      | | belongs to a yes or no question
            /fields/remark/codec           | 'integer'                        | TYPE      | | belongs to a question of type decimal
            /fields/remark/codec           | 'decimal'                        | TYPE      | | belongs to a question of type decimal
            /fields/remark/codec           | 'date'                           | TYPE      | | belongs to a question of type date
            /fields/outline/codec          | 'flagText'                       | SCHEMA    | /fields/outline | needs "yes"
            /fields/outline/readAsYes      | ['on']                           | SCHEMA    | | belongs to the codec flagText
            /fields/outline                | {'column': 'outline', 'codec': 'flagText', 'yes': 'yes', 'readAsYes': ['on', 'yes']} | REFERENCE | /fields/outline/readAsYes/1 | has a meaning already
            /fields/outline                | {'column': 'outline', 'codec': 'flagText', 'yes': 'yes', 'no': 'no', 'readAsYes': ['no']} | REFERENCE | /fields/outline/readAsYes/0 | has a meaning already
            /fields/outline                | {'column': 'outline', 'codec': 'flagText', 'yes': 'yes', 'ignoreCase': true, 'readAsYes': ['on', 'ON']} | REFERENCE | /fields/outline/readAsYes/1 | has a meaning already
            /fields/area/unset             | 'zero'                           | TYPE      | | a 0 would look like an answer
            /fields/area/cleared           | 'zero'                           | TYPE      | | a 0 would look like an answer
            /fields/shapeSize/cleared      | 'zero'                           | TYPE      | | a 0 would look like an answer
            /fields/remark/unset           | 'zero'                           | TYPE      | | a 0 would look like an answer
            /columns/layout_version2       | {'set': 'create', 'value': {'fact': 'gone'}} | REFERENCE | /columns/layout_version2/value/fact | gone
            /columns/layout_version2       | {'set': 'create', 'value': {'join': [', ', {'fact': 'patient.lastName'}, 'x']}} | COVERAGE | /columns/layout_version2/value | needs "slice" with the length of the column
            /columns/layout_version2       | {'set': 'revision', 'codec': 'text', 'value': {'slice': [{'fact': 'patient.lastName'}, 3]}} | COVERAGE | /columns/layout_version2/value | needs "slice"
            /columns/layout_version2       | {'set': 'create', 'value': {'if': [{'record': 'isNew'}, 'x', {'item': 'remark'}]}} | COVERAGE | /columns/layout_version2/value | needs "slice"
            /columns/remark                | {'set': 'create', 'value': 'x'}  | REFERENCE | | has another purpose already
            /retained/0/column             | 'remark'                         | REFERENCE | | has another purpose already
            /children/marks/group          | 'gone'                           | SCHEMA    | /children/marks | has no group
            """)
    @DisplayName("should refuse storage without exactly one place for each answer")
    void shouldRefuse_forStorage(String place, String json, Code code, String pointer, String message) {
        refuse("shape-map", "storage", place, json, code, pointer, message);
    }

    /** 1/6/2026 is one day or another without the order, and the stored text needs a place on the page. */
    @Test
    @DisplayName("should refuse dates with one digit where nobody could tell the day or see the stored text")
    void shouldRefuseOneDigit_withoutAnOrderOrAPlace() throws SpecException {
        String good = "{'column': 'measured_on', 'codec': 'dateText', 'format': 'dd/MM/yyyy', 'oneDigit': true}";
        for (String wrong : List.of(good.replace("'format': 'dd/MM/yyyy', ", ""), good.replace("dd/MM/yyyy", "typed"), good.replace("dateText", "date"))) {
            refuse("shape-map", "storage", "/fields/measuredOn", wrong, Code.SCHEMA, "/fields/measuredOn/oneDigit", "with the order of day, month and year");
        }
        refuse("shape-map", "storage", "/fields/remark", good.replace("measured_on", "remark"), Code.SCHEMA, "/fields/remark/oneDigit", "needs a date question");

        // A package is the whole directory, so these two have their own.
        SamplePackage.of("shape-map").set("storage", "/fields/measuredOn", good).write(directory.resolve("good"));
        assertThat(SamplePackage.compiler().compile(directory.resolve("good")).storage().fields().get("measuredOn").oneDigit()).isTrue();
        assertThat(SamplePackage.plan("shape-map").storage().fields().get("measuredOn").oneDigit()).isFalse();
        SamplePackage.of("shape-map").set("storage", "/fields/measuredOn", good).edit("assets/storage.json", storage -> {
            storage.put("backend", "continued");
            storage.remove("columns");
        }).write(directory.resolve("continued"));
        assertThat(catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory.resolve("continued"))))
                .hasMessageContaining("backend \"mapped\"").returns("/fields/measuredOn/oneDigit", SpecException::pointer).returns(Code.UNSUPPORTED, SpecException::code);
    }

    /** The save numbers the rows, links them to their record and says who wrote them. An answer in such a column would be replaced. */
    @ParameterizedTest
    @ValueSource(strings = {"visit", "chart", "no", "pos", "writer", "changed", "form"})
    @DisplayName("should refuse a question over a column that every row has for the save")
    void shouldRefuseAQuestion_overAColumnOfTheRowsThemselves(String column) throws SpecException {
        var sample = withList().edit("assets/storage.json", storage -> storage.put("backend", "mapped"))
                .set("storage", "/children", "{'list': {'kind': 'rows', 'owner': 'visit', 'patient': 'chart', 'id': 'no', 'order': 'pos', 'author': 'writer', 'edited': 'changed', 'match': {'form': 'fake'}, 'group': 'medicines'}}");
        for (var key : Map.of("medicineName", "what", "medicineDose", "dose", "medicineStart", "since", "medicineDaily", "daily").entrySet()) {
            sample.set("storage", "/fields/" + key.getKey(), "{'child': 'list', 'key': ['" + key.getValue() + "']}");
        }
        sample.write(directory.resolve("rows"));
        assertThat(SamplePackage.compiler().compile(directory.resolve("rows")).storage().fields().get("medicineDose").key()).containsExactly("dose");

        sample.set("storage", "/fields/medicineDose/key", "['" + column + "']").write(directory.resolve("own"));
        var refusal = catchThrowableOfType(SpecException.class, () -> SamplePackage.compiler().compile(directory.resolve("own")));
        assertThat(refusal).hasMessageContaining("\"" + column + "\" has another purpose already").returns("/fields/medicineDose/key", SpecException::pointer).returns(Code.REFERENCE, SpecException::code);
    }

    /** The visit check as a form whose old records hold their medicines as a list in one column. */
    private static SamplePackage withList() {
        var sample = SamplePackage.of("visit-check");
        var fields = new StringBuilder();
        for (var page : sample.json(SamplePackage.QUESTIONNAIRE).get("item")) {
            for (var item : page.get("item")) {
                if (item.path("item").isEmpty()) fields.append("'%1$s': {'column': '%1$s'},".formatted(item.get("linkId").textValue()));
            }
        }
        // The questions of a list are texts.
        for (int question : new int[] {2, 3}) sample.set("questionnaire", "/item/1/item/0/item/" + question + "/type", "'string'");
        return sample.edit("assets/storage.json", storage -> storage.put("backend", "continued").put("source", "fakeVisits"))
                .set("storage", "/record", "{'id': 'ID', 'patient': 'demographic_no'}")
                .set("storage", "/children", "{'list': {'kind': 'list', 'column': 'drugs', 'group': 'medicines', 'at': 'entries'}}")
                .set("storage", "/fields", "{" + fields + """
                        'medicineName': {'child': 'list', 'key': ['what']}, 'medicineDose': {'child': 'list', 'key': ['how much'], 'codec': 'text'},
                        'medicineStart': {'child': 'list', 'key': ['since']}, 'medicineDaily': {'child': 'list', 'key': ['daily']}}""");
    }

    @Test
    @DisplayName("should read a repeating group from a list in one column of the record")
    void shouldTakeGroup_fromListInColumn() throws SpecException {
        withList().write(directory);
        var storage = SamplePackage.compiler().compile(directory).storage();
        assertThat(storage.children()).containsExactly(Map.entry("list", new Storage.Child("list", Storage.Child.Kind.LIST, null, null, Map.of(), List.of(),
                null, null, null, "medicines", null, null, 0, 0, null, false, "drugs", "entries")));
        assertThat(storage.fields().get("medicineDose").key()).containsExactly("how much");
        assertThat(storage.fields().get("medicineDose").child()).isEqualTo("list");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /backend                       | 'mapped'                          | UNSUPPORTED | /children/list/kind | needs the backend "continued"
            /children/list/group           | 'gone'                            | REFERENCE   | /children/list | needs the repeating group
            /children/list/column          | 'ID'                              | REFERENCE   | | has another purpose already
            /children/list/column          | 'comments'                        | REFERENCE   | /fields/comments | has another purpose already
            /children/list/beside          | {'patientName': 'by'}             | REFERENCE   | /fields/patientName | is read beside a list already
            /children/list/beside          | {'patientName': 'entries'}        | REFERENCE   | /children/list/beside/patientName | holds the list
            /children/list/beside          | {'comments': 'by'}                | REFERENCE   | /children/list/beside/comments | can be entered by the clinician
            /children/list/beside          | {'totalScore': 'by'}              | TYPE        | /children/list/beside/totalScore | is not a question with a text
            /children/list/beside          | {'medicineName': 'by'}            | REFERENCE   | /children/list/beside/medicineName | is in a repeating group
            /children/list/beside          | {'gone': 'by'}                    | REFERENCE   | /children/list/beside/gone | Unknown question
            /children/list                 | {'kind': 'list', 'column': 'drugs', 'group': 'medicines', 'beside': {'patientName': 'by'}} | SCHEMA | /children/list/beside | needs "at"
            /children/more                 | {'kind': 'list', 'column': 'drugs', 'group': 'medicines'} | REFERENCE | /children/more/group | held by another child
            /children/more                 | {'kind': 'rows', 'owner': 'visit', 'group': 'medicines'}  | REFERENCE | /children/more/group | held by another child
            /children/more                 | {'kind': 'cells', 'owner': 'visit', 'key': ['k'], 'value': 'v', 'longer': 'list'} | REFERENCE | /children/more/longer | same kind
            /columns                       | {'other': {'set': 'create', 'value': 'x'}} | UNSUPPORTED | | needs the backend "mapped"
            /retained                      | [{'column': 'drugs'}]             | REFERENCE   | /retained/0/column | has another purpose already
            /fields/medicineDose/key       | ['what']                          | COVERAGE    | /fields/medicineDose | same place as "medicineName"
            /fields/medicineDose/key       | ['what', 'how']                   | SCHEMA      | | does not have the parts
            /fields/medicineDose/key       | [7]                               | SCHEMA      | /fields/medicineDose/key/0 | not the name of a property
            /fields/medicineDose/key       | ['']                              | SCHEMA      | /fields/medicineDose/key/0 | not the name of a property
            /fields/medicineDose/codec     | 'code'                            | SCHEMA      | | no meaning for a list
            /fields/medicineDose/cleared   | 'blank'                           | SCHEMA      | | no meaning for a list
            /fields/medicineDose/sources   | ['a']                             | SCHEMA      | | no meaning for a list
            /fields/medicineDose           | {'column': 'dose'}                | REFERENCE   | | belongs in the rows
            /fields/comments               | {'child': 'list', 'key': ['x']}   | REFERENCE   | | is not repeated
            """)
    @DisplayName("should refuse a list whose text could be lost, written or read by two")
    void shouldRefuse_forListInColumn(String place, String json, Code code, String pointer, String message) {
        withList().set("storage", place, json).write(directory);
        refused("storage", place, json, code, pointer, message);
    }

    @Test
    @DisplayName("should read a property around the list with a question that has no field")
    void shouldTakeQuestion_fromPropertyBesideList() throws SpecException {
        withList().edit("assets/storage.json", storage -> storage.withObject("/fields").remove("patientName")).set("storage", "/children/list/beside", "{'patientName': 'by'}").write(directory);
        var storage = SamplePackage.compiler().compile(directory).storage();
        assertThat(storage.children().get("list").beside()).containsExactly(Map.entry("patientName", "by"));
        assertThat(storage.fields()).doesNotContainKey("patientName");
    }

    @Test
    @DisplayName("should refuse two questions for one property around a list")
    void shouldRefuseSecondQuestion_forPropertyBesideList() {
        withList().set("questionnaire", "/item/1/item/3/readOnly", "true").set("storage", "/children/list/beside", "{'patientName': 'by', 'comments': 'by'}").write(directory);
        refused("storage", "/children/list/beside/comments", "by", Code.COVERAGE, null, "is read by another question already");
    }

    @Test
    @DisplayName("should refuse a question of a list that cannot take every text")
    void shouldRefuse_forTypedQuestionOfList() {
        withList().set("questionnaire", "/item/1/item/0/item/2/type", "'date'").write(directory);
        refused("storage", "/fields/medicineStart", "date", Code.TYPE, null, "needs a question for text");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /reports/map/unplaced                      | []                                   | COVERAGE  | /reports/map | "area" is not repeated on the paper and not listed
            /reports/map/unplaced/0/print              | 'omit'                               | COVERAGE  | /reports/map/unplaced/0 | needs the reason
            /reports/map/unplaced/-                    | {'item': 'remark', 'label': 'x'}     | COVERAGE  | /reports/map/unplaced/1 | has a place on the paper
            /reports/map/sheets/0/marks/2/when         | {'item': 'gone'}                     | REFERENCE | /reports/map/sheets/0/marks/2/when/item | gone
            /reports/map/sheets/0/marks/2/item/0       | 'gone'                               | REFERENCE | | Unknown question
            /reports/map/sheets/0/marks/0              | {'kind': 'plot', 'plot': 'gone'} | REFERENCE | /reports/map/sheets/0/marks/0/plot | Unknown plot
            /reports/map/sheets/0/marks/0              | {'kind': 'rows', 'from': null, 'marks': [{'kind': 'text', 'value': {'var': 'row', 'field': 'x'}, 'x': 10, 'y': 10}], 'step': 10} | TYPE | /reports/map/sheets/0/marks/0/from | needs the rows
            /reports/map/sheets/0/background/asset     | 'assets/gone.pdf'                    | REFERENCE | | Unknown asset
            /reports/map/sheets/0/background/page      | 1                                    | TYPE      | | belongs to a PDF file
            /reports/map/sheets/-                      | {'id': 'front'}                      | REFERENCE | /reports/map/sheets/1/id | is used by two sheets
            /reports/map/sheets/0/body                 | ['x']                                | SCHEMA    | /reports/map/sheets/0 | either "marks" or "body"
            """)
    @DisplayName("should refuse a report that leaves an answer out or names something unknown")
    void shouldRefuse_forReports(String place, String json, Code code, String pointer, String message) {
        refuse("shape-map", "reports", place, json, code, pointer, message);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /entries/1/id                  | 'shape-map'                      | REFERENCE | | is used by two entries
            /entries/1/parameters/preset   | 'small'                          | REFERENCE | | is not a value of the parameter
            /parameters/preset             | {'type': 'integer'}              | REFERENCE | /entries/1/parameters/preset | is not a value of the parameter
            /parameters/preset             | {'type': 'date'}                 | REFERENCE | /entries/1/parameters/preset | is not a value of the parameter
            /entries/1/parameters/gone     | 'x'                              | REFERENCE | | Unknown parameter
            /entries/0/page                | 'gone'                           | REFERENCE | | Unknown page
            /aliases/paths/1/entry         | 'gone'                           | REFERENCE | | Unknown entry
            /aliases/paths/1/query         | {}                               | REFERENCE | /aliases/paths/1 | is the same address
            /aliases/paths/0/path          | '/form/../admin'                 | SCHEMA    | | not allowed
            /attachable                    | 'gone'                           | REFERENCE | | Unknown report
            /history/sources/-             | 'shapes2019'                     | REFERENCE | /history/sources/1 | No presentation of the package stores its records in this source
            /window                        | {'width': 800, 'height': 600}    | SCHEMA    | | unknown entry
            /chartPrint                    | 'map'                            | SCHEMA    | | unknown entry
            /right                         | '_admin'                         | SCHEMA    | | must be one of
            /right                         | '_billing$1'                     | SCHEMA    | | must be one of
            /right                         | ['_form', '_billing']            | SCHEMA    | | must be one of
            /right                         | null                             | SCHEMA    | | must be one of
            /history/badge                 | {'operation': 'gone'}            | REFERENCE | /history/badge/operation | Unknown operation
            /presentations                 | [{'alternate': 'gone', 'origins': ['unknown']}] | REFERENCE | /presentations/0/alternate | Unknown alternate
            /presentations                 | [{'alternate': 'a', 'origins': ['oscar19', 'unmarked']}] | SCHEMA | /presentations/0/origins/1 | must be one of
            /presentations                 | [{'alternate': 'a', 'origins': ['oscar-19.5036']}] | SCHEMA | /presentations/0/origins/0 | must be one of
            """)
    @DisplayName("should refuse a registration that names something unknown")
    void shouldRefuse_forRegistration(String place, String json, Code code, String pointer, String message) {
        refuse("shape-map", "registration", place, json, code, pointer, message);
    }

    /** Without {@code linkedOnly} the list ends at its limit, and a linked report can be behind it. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            medication.list@1 | {}                                          | has no output "linked"
            document.linked@1 | {'kind': 'labReport'}                       | needs "linkedOnly": true
            document.linked@1 | {'kind': 'labReport', 'linkedOnly': false}  | needs "linkedOnly": true
            document.linked@1 | {'kind': 'labReport', 'linkedOnly': true}   |
            """)
    void shouldRefuseABadge_thatCouldMissALinkedReport(String operation, String input, String message) throws SpecException {
        SamplePackage.of("shape-map").set("registration", "/history/badge", "{'operation': 'reports'}")
                .set("behaviour", "/operations/reports", "{'operation': '" + operation + "', 'load': 'open', 'input': " + input + '}')
                .set("manifest.json", "/requires/operations/-", "'" + operation + "'").write(directory);
        if (message == null) assertThat(SamplePackage.compiler().compile(directory).registration().badgeOperation()).isEqualTo("reports");
        else refused("registration", "/history/badge", operation + input, Code.TYPE, "/history/badge/operation", message);
    }
}
