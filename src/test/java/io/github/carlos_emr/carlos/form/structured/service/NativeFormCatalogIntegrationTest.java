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
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.structured.persistence.NativeFormLedger.Release;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("integration")
@Tag("form")
@EnabledIfSystemProperty(named = "carlos.forms.test.root", matches = ".+")
class NativeFormCatalogIntegrationTest {
    private static final String ROOT = System.getProperty("carlos.forms.test.root");
    private static final Path CATALOG = Path.of("docs/native-forms/qualification-catalog.json").toAbsolutePath();

    @Test
    void enforcesIndependentPolicyAndFourthFormWithoutCompiledEnrollment(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        assertThat(registry.lookup("formfalls", ROOT)).isEmpty();
        var d = registry.lookup("formfalls", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(d.bindings().fields()).hasSize(11);
        var empty = new LegacyFormValues(Map.of(), Map.of(), Map.of());
        assertThat(d.requiresCompletion("save", empty)).isFalse();
        assertThat(d.requiresCompletion("saveExit", empty)).isTrue();
        var mapper = new ObjectMapper();
        var catalog = mapper.readTree(CATALOG.toFile());
        var altered = dir.resolve("host.json");
        for (var entry : catalog.path("releases")) {
            if ("falls-history".equals(entry.path("id").textValue())) {
                ((ObjectNode)entry).putArray("manifests").add("0".repeat(64));
            }
        }
        mapper.writeValue(altered.toFile(), catalog);
        assertThatThrownBy(() -> registry.lookup("formfalls", ROOT, altered.toString(), null))
                .isInstanceOf(IOException.class);
        assertThatThrownBy(() -> new NativeFormRegistry().lookup("formfalls", dir.toString(),
                CATALOG.toString(), null)).isInstanceOf(IOException.class);
        assertThatThrownBy(() -> NativeFormCatalog.read(dir, altered.toString())).isInstanceOf(IOException.class);
        Files.writeString(altered, "{\"format\":1,\"format\":1,\"releases\":[]}");
        assertThatThrownBy(() -> registry.lookup("formfalls", ROOT, altered.toString(), null))
                .isInstanceOf(IOException.class);
    }

    @Test
    void verifiedOriginSelectsWordingAndPreservesBoundColumns() throws IOException {
        var d = new NativeFormRegistry().lookup("form2minwalk", ROOT, CATALOG.toString(), null).orElseThrow();
        var historical = NativeFormRegistry.historical(d, Optional.of(new Release("2minwalk-o19", "5036", d.digest())));
        assertThat(historical.bindings().id()).isEqualTo("2minwalk-o19");
        assertThat(historical.json()).contains("5X");
        assertThat(historical.bindings().fields()).extracting("key")
                .containsExactlyInAnyOrderElementsOf(d.bindings().fields().stream().map(field -> (Object)field.key()).toList());
        assertThatThrownBy(() -> NativeFormRegistry.historical(d, Optional.of(new Release("2minwalk", "9999", d.digest()))))
                .isInstanceOf(IOException.class);
    }

    @Test
    void disallowsAmbiguousHistoricalOriginAndBadPageOrder(@TempDir Path dir) throws IOException {
        var registry = new NativeFormRegistry();
        var d = registry.lookup("form2minwalk", ROOT).orElseThrow();
        assertThatThrownBy(() -> NativeFormRegistry.historical(d, Optional.empty())).isInstanceOf(IOException.class);
        var mapper = new ObjectMapper();
        var policy = mapper.readTree(CATALOG.toFile());
        var altered = dir.resolve("host.json");
        for (var row : policy.get("releases")) {
            if (!row.get("id").asText().equals("bc-ar-2020")) continue;
            var views = (com.fasterxml.jackson.databind.node.ArrayNode)row.get("views");
            var one = views.get(0);
            views.set(0, views.get(1));
            views.set(1, one);
            mapper.writeValue(altered.toFile(), policy);
            assertThatThrownBy(() -> registry.lookup("formBCAR2020pg1", ROOT, altered.toString(), null))
                    .isInstanceOf(IOException.class);
            views.remove(1);
            mapper.writeValue(altered.toFile(), policy);
            assertThatThrownBy(() -> registry.lookup("formBCAR2020pg2", ROOT, altered.toString(), null))
                    .isInstanceOf(IOException.class);
        }
    }

    @Test
    void pageDestinationsUseOnlyOrderedHostRoutes() throws IOException {
        var d = new NativeFormRegistry().lookup("formBCAR2020pg4", ROOT, CATALOG.toString(), null).orElseThrow();
        assertThat(d.pageLink("1")).isEqualTo("formBCAR2020pg1.jsp");
        assertThat(d.pageLink("6")).isEqualTo("formBCAR2020Attachments.jsp");
        for (var value : new String[]{"0", "7", "-1", "01", "a.jsp", "1?formId=2"}) {
            assertThatThrownBy(() -> d.pageLink(value)).isInstanceOf(IllegalArgumentException.class);
        }
    }
}
