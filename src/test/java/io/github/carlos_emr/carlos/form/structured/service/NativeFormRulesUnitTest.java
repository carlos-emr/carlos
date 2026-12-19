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
package io.github.carlos_emr.carlos.form.structured.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class NativeFormRulesUnitTest {
    @Test
    void browserAndHostShareTheSameTypedContract() throws IOException {
        try (var stream = getClass().getResourceAsStream("/io/github/carlos_emr/carlos/form/structured/completion-rules.json")) {
            var cases = new ObjectMapper().readTree(stream);
            assertThat(cases.size()).isGreaterThanOrEqualTo(18);
            for (var example : cases) {
                var types = new HashMap<String,Boolean>();
                var flags = new HashMap<String,Boolean>();
                var text = new HashMap<String,String>();
                example.get("fields").properties().forEach(entry -> {
                    var field = entry.getKey();
                    var value = entry.getValue();
                    types.put(field, value.isBoolean());
                    if (value.isBoolean()) flags.put(field, value.booleanValue());
                    else text.put(field, value.textValue());
                });
                var expression = example.get("expression");
                if (example.path("invalid").asBoolean()) {
                    assertThatThrownBy(() -> NativeFormRules.compile(expression, types))
                            .isInstanceOf(IllegalArgumentException.class);
                } else {
                    var rule = NativeFormRules.compile(expression, types);
                    assertThat(rule.applies(example.get("action").textValue(), new LegacyFormValues(text, flags, Map.of())))
                            .isEqualTo(example.get("result").booleanValue());
                }
            }
        }
    }

    @Test
    void validatesEvenUnreachableNodesAndLimitsDepthAndText() throws IOException {
        var mapper = new ObjectMapper();
        var expr = mapper.readTree("true");
        for (int i = 1; i < 12; i++) expr = mapper.createObjectNode().set("!", mapper.createArrayNode().add(expr));
        var nested = mapper.createObjectNode().set("!", mapper.createArrayNode().add(expr));
        assertThatThrownBy(() -> NativeFormRules.compile(nested, Map.of())).isInstanceOf(IllegalArgumentException.class);
        var oversized = mapper.createObjectNode().set("===", mapper.createArrayNode().add("x".repeat(257)).add(""));
        assertThatThrownBy(() -> NativeFormRules.compile(oversized, Map.of())).isInstanceOf(IllegalArgumentException.class);
    }
}
