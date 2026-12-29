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
package io.github.carlos_emr.carlos.form.engine.spec;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assertions.assertAll;

import com.fasterxml.jackson.databind.JsonNode;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@Tag("unit")
@DisplayName("JSON Schema subset of the form specification")
class JsonSchemaUnitTest {
    private static JsonNode json(String text) throws SpecException {
        return StrictJson.read(text.getBytes(StandardCharsets.UTF_8), "test.json");
    }

    @Test
    @DisplayName("should report the same first error as the author tool for every shared case")
    void shouldReportFirstError_forSharedCases() throws Exception {
        JsonNode cases;
        try (var input = getClass().getResourceAsStream("/native-forms/schema-cases.json")) {
            cases = StrictJson.read(input.readAllBytes(), "schema-cases.json").required("cases");
        }
        List<Executable> checks = new ArrayList<>();
        for (var item : cases) {
            var failure = catchThrowableOfType(SpecException.class, () -> JsonSchema.of(item.required("schema").textValue()).check(item.required("value"), "f"));
            checks.add(() -> assertThat(failure == null ? null : failure.pointer() + ": " + failure.getMessage()).as(item.toString())
                    .isEqualTo(item.has("message") ? item.required("pointer").textValue() + ": " + item.required("message").textValue() : null));
        }
        assertThat(checks).hasSizeGreaterThan(35);
        assertAll(checks);
    }

    @ParameterizedTest
    @ValueSource(strings = {"attachment", "behaviour", "inventory", "layout", "locale", "manifest", "policy", "registration", "reports", "storage"})
    @DisplayName("should use only supported keywords and resolvable references in every schema file")
    void shouldCompile_forEverySchemaFile(String name) {
        assertThat(JsonSchema.of(name)).isNotNull();
    }

    @Test
    @DisplayName("should refuse to compile a schema with an unknown keyword or reference")
    void shouldStop_forUnsupportedKeyword() throws Exception {
        var unknown = Map.of("a", json("{\"type\": \"object\", \"patternProperties\": {}}"));
        assertThatThrownBy(() -> JsonSchema.of("a", unknown)).isInstanceOf(IllegalStateException.class).hasMessageContaining("patternProperties");
        var dangling = Map.of("a", json("{\"$ref\": \"#/$defs/none\"}"));
        assertThatThrownBy(() -> JsonSchema.of("a", dangling)).isInstanceOf(IllegalStateException.class).hasMessageContaining("#/$defs/none");
    }

    @Test
    @DisplayName("should preserve escaped and character-class dollars while anchoring unescaped end-of-string dollars")
    void shouldAnchorOnlyUnescapedEndDollar_whenPatternContainsLiteralDollars() throws Exception {
        assertThat(JsonSchema.anchorEnd("^\\$[0-9]+$")).isEqualTo("^\\$[0-9]+\\z");
        assertThat(JsonSchema.anchorEnd("^[$][0-9]+$")).isEqualTo("^[$][0-9]+\\z");
        assertThat(JsonSchema.anchorEnd("^[]$a]+$")).isEqualTo("^[]$a]+\\z");
        assertThat(JsonSchema.anchorEnd("^[^]$]+$")).isEqualTo("^[^]$]+\\z");

        var escapedDollar = JsonSchema.of("a", Map.of("a", json("{\"type\": \"string\", \"pattern\": \"^\\\\$[0-9]+$\"}")));
        escapedDollar.check(json("\"$42\""), "f");
        assertThat(catchThrowableOfType(SpecException.class, () -> escapedDollar.check(json("\"$42\\n\""), "f")))
                .hasMessageContaining("^\\$[0-9]+$");

        var classDollar = JsonSchema.of("a", Map.of("a", json("{\"type\": \"string\", \"pattern\": \"^[$][0-9]+$\"}")));
        classDollar.check(json("\"$99\""), "f");
        assertThat(catchThrowableOfType(SpecException.class, () -> classDollar.check(json("\"$99\\n\""), "f")))
                .hasMessageContaining("^[$][0-9]+$");
    }
}
