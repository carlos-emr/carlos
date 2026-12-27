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

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.spec.SpecException;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Rules that take answers away have to come to an end, on the page as well as in the save. Each line is added to a sound sample. */
@Tag("unit")
@DisplayName("Rules that clear answers")
class ClearingRulesUnitTest {
    @TempDir
    private Path directory;

    /** Adds the entries of each list and object, so that a line shows only the rules that it is about. */
    private void compile(String rules) throws SpecException {
        SamplePackage.of("visit-check").edit("assets/behaviour.json", behaviour -> SamplePackage.parse(rules).properties().forEach(part -> {
            if (part.getValue() instanceof ObjectNode added) ((ObjectNode) behaviour.withObjectProperty(part.getKey())).setAll(added);
            else for (JsonNode entry : part.getValue()) ((ArrayNode) behaviour.withArrayProperty(part.getKey())).add(entry);
        })).write(directory);
        SamplePackage.compiler().compile(directory);
    }

    private String refusal(String rules) {
        var refusal = catchThrowableOfType(SpecException.class, () -> compile(rules));
        assertThat(refusal).isNotNull();
        return refusal.toString();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            2 | {'dependencies': [{'items': ['comments'], 'when': {'missing': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'dependencies': [{'items': ['comments'], 'when': {'missing': {'written': 'comments'}}, 'effect': 'require', 'otherwise': 'clear'}]}
            2 | {'derived': {'isShort': {'value': {'lt': [{'length': {'item': 'comments'}}, 5]}}}, 'dependencies': [{'items': ['comments'], 'when': {'derived': 'isShort'}, 'effect': 'enable', 'otherwise': 'clear'}]}
            2 | {'calculations': [{'item': 'nextVisitWeeks', 'value': {'length': {'item': 'comments'}}}], 'dependencies': [{'items': ['comments'], 'when': {'lt': [{'item': 'nextVisitWeeks'}, 5]}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'dependencies': [{'items': ['comments'], 'when': {'missing': {'item': 'contactMethod'}}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['contactMethod'], 'when': {'answered': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'dependencies': [{'items': ['comments'], 'when': {'missing': {'item': 'contactMethod'}}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['contactMethod'], 'when': {'missing': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            3 | {'dependencies': [{'items': ['nextVisitWeeks'], 'when': {'answered': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['comments'], 'when': {'missing': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'dependencies': [{'items': ['medicineDose'], 'when': {'lt': [{'countRows': {'rows': 'medicines'}}, 3]}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'dependencies': [{'items': ['medicineDose'], 'when': {'missing': {'item': 'medicineDose'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            2 | {'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'dependencies': [{'items': ['tobaccoNever', 'medicineChanged'], 'when': {'not': {'item': 'medicineChanged'}}, 'effect': 'show', 'otherwise': 'clear'}]}
            """)
    @DisplayName("should refuse a rule whose condition follows from the answer that it clears")
    void shouldRefuse_whatWouldNeverComeToAnEnd(int rule, String rules) {
        assertThat(refusal(rules)).startsWith("CYCLE assets/behaviour.json#/dependencies/" + rule + "/when: decides whether").contains("follows from this same answer");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '`', textBlock = """
            /dependencies/2/items/1 | is calculated or copied | {'dependencies': [{'items': ['comments', 'totalScore'], 'when': {'item': 'medicineChanged'}, 'effect': 'show', 'otherwise': 'clear'}]}
            /dependencies/2/items/0 | is calculated or copied | {'copies': [{'from': 'changeNote', 'to': 'comments'}], 'dependencies': [{'items': ['comments'], 'when': {'item': 'medicineChanged'}, 'effect': 'enable', 'otherwise': 'clear'}]}
            /choices/1/members | must clear all of them | {'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'dependencies': [{'items': ['tobaccoNever'], 'when': {'eq': [{'item': 'comfortScore'}, 1]}, 'effect': 'show', 'otherwise': 'clear'}]}
            /choices/1/members | must clear all of them | {'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'dependencies': [{'items': ['tobaccoNever'], 'when': {'eq': [{'item': 'comfortScore'}, 1]}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['medicineChanged'], 'when': {'eq': [{'item': 'comfortScore'}, 2]}, 'effect': 'show', 'otherwise': 'clear'}]}
            /choices/1/members/1 | already follows a calculation or a copy | {'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'copies': [{'from': 'tobaccoFormer', 'to': 'medicineChanged'}]}
            /choices/1/members/0 | already follows a calculation or a copy | {'choices': [{'members': ['medicineChanged', 'tobaccoNever'], 'relation': 'mirror'}], 'calculations': [{'item': 'medicineChanged', 'value': {'answered': {'item': 'comments'}}}]}
            /choices/2/members/0 | is in two choices | {'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}, {'members': ['medicineChanged', 'tobaccoFormer'], 'relation': 'mirror'}]}
            """)
    @DisplayName("should refuse two rules that decide one answer against each other")
    void shouldRefuse_whatTheSaveCouldNotSettle(String place, String reason, String rules) {
        assertThat(refusal(rules)).startsWith("REFERENCE assets/behaviour.json#" + place + ": ").contains(reason);
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "{'dependencies': [{'items': ['comments'], 'when': {'item': 'medicineChanged'}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['nextVisitWeeks'], 'when': {'answered': {'item': 'comments'}}, 'effect': 'show', 'otherwise': 'clear'}]}",
        "{'dependencies': [{'items': ['comments'], 'when': {'missing': {'item': 'comments'}}, 'effect': 'require', 'otherwise': 'keep'}]}",
        "{'dependencies': [{'items': ['comments'], 'when': {'answered': {'item': 'comments'}}, 'effect': 'lock', 'otherwise': 'clear'}]}",
        "{'dependencies': [{'items': ['medicineDose'], 'when': {'answered': {'item': 'medicineName'}}, 'effect': 'show', 'otherwise': 'clear'}]}",
        "{'calculations': [{'item': 'nextVisitWeeks', 'value': 6, 'mode': 'command', 'override': 'allowed'}], 'dependencies': [{'items': ['nextVisitWeeks'], 'when': {'item': 'medicineChanged'}, 'effect': 'show', 'otherwise': 'clear'}]}",
        "{'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'dependencies': [{'items': ['tobaccoNever', 'medicineChanged'], 'when': {'eq': [{'item': 'comfortScore'}, 1]}, 'effect': 'show', 'otherwise': 'clear'}]}",
        "{'choices': [{'members': ['tobaccoNever', 'medicineChanged'], 'relation': 'mirror'}], 'dependencies': [{'items': ['tobaccoNever'], 'when': {'eq': [{'item': 'comfortScore'}, 1]}, 'effect': 'show', 'otherwise': 'clear'}, {'items': ['medicineChanged'], 'when': {'eq': [{'item': 'comfortScore'}, 1]}, 'effect': 'show', 'otherwise': 'clear'}]}"})
    @DisplayName("should accept rules that come to an end")
    void shouldAccept_whatComesToAnEnd(String rules) {
        assertThatCode(() -> compile(rules)).doesNotThrowAnyException();
    }
}
