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

import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.NativeFormAdapter.Opening;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@Tag("form")
class NativeFormPageAssemblerUnitTest {
    private static Opening opening(boolean readOnly) {
        var stored = new LegacyFormValues(Map.of("inr1", "2.3"), Map.of(), Map.of());
        return new Opening("", "", "fingerprint", stored, Set.of(),
                Map.of("labRows", List.of("dates"), "labSuggestions", List.of("new"), "labWarning", "review",
                        "initialAnswers", Map.of("a_formDate", "2024/02/29"), "consultationUrl", "/consult"),
                Map.of(), readOnly);
    }

    @Test
    void onlyEditableDraftsReceiveTransientLabResultsAndWarnings() {
        var editing = opening(false);
        assertEquals(editing.context(), NativeFormPageAssembler.projectContext(editing, Map.of(), "editor"));
        var expected = Map.of("labRows", List.of("dates"));
        assertEquals(expected, NativeFormPageAssembler.projectContext(editing, Map.of(), ""));
        assertEquals(expected, NativeFormPageAssembler.projectContext(opening(true), Map.of(), "editor"));
        assertEquals("2.3", editing.values().columns().get("inr1"));
        assertTrue(editing.context().containsKey("labSuggestions"));
        assertTrue(editing.context().containsKey("initialAnswers"));
    }
}
