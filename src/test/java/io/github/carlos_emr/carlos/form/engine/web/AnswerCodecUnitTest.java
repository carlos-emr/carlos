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
package io.github.carlos_emr.carlos.form.engine.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.store.Answer;
import io.github.carlos_emr.carlos.form.engine.store.AnswerPatch;
import io.github.carlos_emr.carlos.form.engine.store.Answers;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
class AnswerCodecUnitTest {
    private static ObjectNode object(String text) {
        return (ObjectNode) WebFixture.json(text);
    }

    private static AnswerPatch patch(String set, String rows) throws RequestRefused {
        return AnswerCodec.patch(object(set), object(rows));
    }

    @Test
    void shouldKeepEveryStateApart_inBothDirections() throws RequestRefused {
        var answers = new Answers(Map.of("a", Answer.NULL, "b", Answer.BLANK, "c", Answer.YES, "d", new Answer(Answer.State.UNREPRESENTED, "")), Map.of());

        assertThat(AnswerCodec.answers(answers)).isEqualTo(WebFixture.json(
                "{'values':{'a':['NULL',null],'b':['BLANK',''],'c':['VALUE','true'],'d':['UNREPRESENTED','']},'rows':{}}"));
        assertThat(patch("{'a':null,'b':'','c':true,'d':false,'e':'x'}", "{}").values())
                .isEqualTo(Map.of("a", Answer.NULL, "b", Answer.BLANK, "c", Answer.YES, "d", Answer.NO, "e", new Answer(Answer.State.VALUE, "x")));
    }

    @Test
    void shouldKeepTheExactText_withSpacesLineEndsAndRareCharacters() throws RequestRefused {
        String text = "  \u00e9 e\u0301 \r\n\t\u2028\u2029 \ud83e\ude7a </script> &amp; 007.50 ";
        ObjectNode set = WebFixture.JSON.createObjectNode().put("note", text);

        Answer answer = AnswerCodec.patch(set, WebFixture.JSON.createObjectNode()).values().get("note");

        assertThat(answer.text()).isEqualTo(text);
        assertThat(AnswerCodec.values(Map.of("note", answer)).get("note").get(1).textValue()).isEqualTo(text);
    }

    @Test
    void shouldKeepRowsWithTheirKeys_inTheOrderSent() throws RequestRefused {
        AnswerPatch patch = patch("{}", "{'items':[{'key':'7'},{'key':'new-1','set':{'itemName':'b'}},{'key':'3','set':{'itemName':null}}],'gone':[]}");

        assertThat(patch.rows().get("items")).containsExactly(new Answers.Row("7", Map.of()), new Answers.Row("new-1", Map.of("itemName", Answer.of("b"))),
                new Answers.Row("3", Map.of("itemName", Answer.NULL)));
        assertThat(patch.rows().get("gone")).isEqualTo(List.of());
        assertThat(AnswerCodec.changes(patch)).isEqualTo(WebFixture.json(
                "{'set':{},'rows':{'items':[{'key':'7','set':{}},{'key':'new-1','set':{'itemName':'b'}},{'key':'3','set':{'itemName':null}}],'gone':[]}}"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'a':1}", "{'a':1.50}", "{'a':['SECRET']}", "{'a':{'b':1}}", "{'../a':'SECRET'}", "{'':'SECRET'}", "{'a b':'SECRET'}", "{'1a':'SECRET'}"})
    void shouldRefuseAnAnswer_withAnUnsafeNameOrValue(String set) {
        assertThatThrownBy(() -> patch(set, "{}")).isInstanceOf(RequestRefused.class).hasMessageNotContaining("SECRET");
    }

    /** Nothing can store them, but only its question can say that to the clinician, in the language of the form. */
    @ParameterizedTest
    @ValueSource(strings = {"FAKE\\u0000", "\\ud83e", "\\ude7a\\ud83e", "\\u0001"})
    void shouldPassOnAnAnswer_withACharacterThatCannotBeStored(String written) throws RequestRefused {
        Answer answer = Answer.of(WebFixture.json("'" + written + "'").textValue());

        AnswerPatch patch = patch("{'a':'" + written + "'}", "{'items':[{'key':'1','set':{'b':'" + written + "'}}]}");

        assertThat(patch).isEqualTo(new AnswerPatch(Map.of("a", answer), Map.of("items", List.of(new Answers.Row("1", Map.of("b", answer))))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'items':{}}", "{'items':[{}]}", "{'items':[1]}", "{'items':[null]}", "{'items':[{'key':1}]}", "{'items':[{'key':''}]}",
            "{'items':[{'key':'../1'}]}", "{'items':[{'key':'1'},{'key':'1'}]}", "{'items':[{'key':'1','set':[]}]}", "{'items':[{'key':'1','other':1}]}",
            "{'items':[{'key':'1','set':{'a':1}}]}", "{'a b':[]}"})
    void shouldRefuseRows_thatAreNotAListOfDistinctKeys(String rows) {
        assertThatThrownBy(() -> patch("{}", rows)).isInstanceOf(RequestRefused.class);
    }

    @Test
    void shouldKeepNumbersOfAnOperationExact_withoutBinaryRounding() throws RequestRefused {
        ObjectNode input = JsonBody.parse("{\"input\":{\"n\":0.10,\"big\":12345678901234567890,\"l\":[\"a\",null,{\"b\":true}]}}".getBytes(StandardCharsets.UTF_8),
                Set.of("input")).object("input");

        Map<String, Object> arguments = AnswerCodec.arguments(input);

        assertThat(arguments.get("n")).isEqualTo(new BigDecimal("0.10"));
        assertThat(arguments.get("big")).isEqualTo(new BigDecimal("12345678901234567890"));
        assertThat(arguments.get("l")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST).containsExactly("a", null, Map.of("b", true));
    }

    @ParameterizedTest
    @ValueSource(strings = {"{'n':1e999999999}", "{'n':1e-999999999}", "{'n':[[[[[[[[['deep']]]]]]]]]}", "{'n':'FAKE\\u0000'}", "{'n':['\\ud83e']}"})
    void shouldRefuseInput_thatWouldGrowOrChange(String input) throws RequestRefused {
        ObjectNode read = JsonBody.parse(("{'input':" + input + "}").replace('\'', '"').getBytes(StandardCharsets.UTF_8), Set.of("input")).object("input");

        assertThatThrownBy(() -> AnswerCodec.arguments(read)).isInstanceOf(RequestRefused.class);
    }
}
