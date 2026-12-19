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
package io.github.carlos_emr.carlos.form.structured.assembler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Tag("unit")
@Tag("form")
class NativeScreenSpecificationUnitTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private static ObjectNode display() throws IOException {
        return (ObjectNode) JSON.readTree("""
                {"title":"Review","fields":{"old12MY":{"type":"checkbox"},"note":{"type":"textarea"}},
                 "pages":[{"label":"First","items":["  In the last  6 months?",{"kind":"cell","items":["Yes"]},
                    {"kind":"field","key":"old12MY"},"  ","Notes"]}]}
                """);
    }

    private static ObjectNode spec() throws IOException {
        return (ObjectNode) JSON.readTree("""
                {"format":1,"accessibleNames":{"old12MY":["/pages/0/items/0","/pages/0/items/1/items/0"]},
                 "textCounters":{"note":{"characters":84,"lines":3}}}
                """);
    }

    private static void rejected(JsonNode spec, JsonNode display) {
        assertThatThrownBy(() -> NativeScreenSpecification.project(spec, display))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void supportsArchivedDefinitionsWithoutScreenAids() throws IOException {
        assertThat(NativeScreenSpecification.project(null, display())).isEmpty();
        assertThat(NativeScreenSpecification.project(display().path("missing"), display())).isEmpty();
        rejected(JSON.nullNode(), display());
    }

    @Test
    void omitsEmptyMetadataFromTheBrowserContext() throws IOException {
        var screen = spec();
        screen.putObject("textCounters");
        assertThat(NativeScreenSpecification.project(screen, display())).containsOnlyKeys("accessibleNames");
        screen.putObject("accessibleNames");
        assertThat(NativeScreenSpecification.project(screen, display())).isEmpty();
        screen = spec();
        screen.putObject("accessibleNames");
        assertThat(NativeScreenSpecification.project(screen, display())).containsOnlyKeys("textCounters");
    }

    @Test
    void resolvesQuestionAndChoiceFromTheLocalizedScreenWithoutMutatingInputs() throws IOException {
        var screen = spec();
        var display = display();
        var presentation = JSON.readTree("""
                {"format":1,"layout":{},"labels":{"/pages/0/items/1/items/0":["global.yes"]},"buttons":{}}
                """);
        new NativeFormLabels(Locale.CANADA_FRENCH).localize(display, presentation);
        var original = display.deepCopy();
        var result = NativeScreenSpecification.project(screen, display);
        assertThat(result).containsExactlyInAnyOrderEntriesOf(Map.of(
                "accessibleNames", Map.of("old12MY", "In the last 6 months? Oui"),
                "textCounters", Map.of("note", Map.of("characters", 84, "lines", 3))));
        assertThat(display).isEqualTo(original);
        assertThat(screen).isEqualTo(spec());
    }

    @Test
    void rejectsBindingsOutsideTheRenderedTextTreeAndDuplicateParts() throws IOException {
        for (var pointer : List.of("/title", "/fields/old12MY/type", "/pages/0/label", "/pages/0/items/01",
                "/pages/1/items/0", "/pages/0/items/1", "/pages/0/items/2/key", "/pages/0/items/3",
                "/pages/0/items/0", "/pages/0/items/99999", "/record/note", "/pages/0/items/-1")) {
            var spec = spec();
            spec.withObject("/accessibleNames").putArray("old12MY").add("/pages/0/items/0").add(pointer);
            rejected(spec, display());
        }
        var spec = spec();
        var parts = spec.withObject("/accessibleNames").putArray("old12MY");
        rejected(spec, display());
        parts.add(0);
        rejected(spec, display());
        parts.removeAll();
        for (int i = 0; i < 17; i++) parts.add("/pages/0/items/" + i);
        rejected(spec, display());
        var display = display();
        display.withArray("/pages/0/items").set(0, "x".repeat(2_048));
        rejected(spec(), display);
    }

    @Test
    void rejectsUnknownFieldsAndUnsupportedSchemaVariants() throws IOException {
        for (var key : List.of("format", "accessibleNames", "textCounters")) {
            var spec = spec();
            spec.remove(key);
            rejected(spec, display());
        }
        rejected(spec().put("format", 2), display());
        rejected(spec().put("format", "1"), display());
        rejected(spec().put("extra", true), display());
        rejected(spec().put("accessibleNames", true), display());
        rejected(spec().put("textCounters", false), display());
        var spec = spec();
        spec.putObject("accessibleNames").putArray("unknown").add("/pages/0/items/0");
        rejected(spec, display());
    }

    @Test
    void restrictsCountersToRealTextareasWithClosedPositiveIntegerBounds() throws IOException {
        for (var key : List.of("old12MY", "unknown")) {
            var spec = spec();
            spec.putObject("textCounters").putObject(key).put("characters", 84).put("lines", 3);
            rejected(spec, display());
        }
        for (var key : List.of("characters", "lines")) {
            var spec = spec();
            var limits = spec.withObject("/textCounters/note");
            limits.remove(key);
            rejected(spec, display());
            limits.put(key, "1");
            rejected(spec, display());
            limits.put(key, 1.5);
            rejected(spec, display());
            limits.put(key, 0);
            rejected(spec, display());
            int max = "characters".equals(key) ? 65_535 : 1_024;
            limits.put(key, max + 1);
            rejected(spec, display());
            limits.put(key, max);
            assertThat(NativeScreenSpecification.project(spec, display())).containsKey("textCounters");
            limits.put("extra", 1);
            rejected(spec, display());
        }
    }
}
