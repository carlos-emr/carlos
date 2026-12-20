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

import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Semantics;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class InitialRadioChoicesUnitTest extends CarlosUnitTestBase {
    private static final String FIRST = "first";
    private static final String SECOND = "second";
    private static final Set<String> KEYS = Set.of(FIRST, SECOND);
    private static final Semantics HINT = new Semantics(FormBindings.ValueType.PLAIN, 0, 0, 0, false, true,
            FormBindings.Enter.DEFAULT, FormBindings.DoubleClick.DEFAULT, "");
    private static final Field INITIAL = radio(FIRST, HINT, false);
    private static final Field OTHER = radio(SECOND, Semantics.PLAIN, false);

    private static Field radio(String key, Semantics semantics, boolean readOnly) {
        return new Field(key, Kind.RADIO, 1, readOnly, "group", List.of(), semantics);
    }

    private static FormBindings bindings(Field first, Field second) {
        return new FormBindings("example", "1", List.of(first, second), List.of(KEYS));
    }

    @Test
    void shouldPreserveGenericSparseStorage_withoutAdapterOptIn() {
        var policy = new LegacyPatchService(Set.of(), KEYS, List.of(KEYS));
        var fresh = new LegacyFormValues(Map.of(), Map.of(), Map.of());
        var saved = policy.apply(fresh, "revision", "revision", List.of());
        assertThat(saved.flags()).isEmpty();
        var selected = InitialRadioChoices.forNewRecord(bindings(INITIAL, OTHER), 0, Set.of(),
                key -> !saved.flags().containsKey(key));
        assertThat(selected).containsExactly(FIRST);
        assertThat(saved.flags()).isEmpty();
    }

    @Test
    void shouldIgnoreExistingGroups_evenWithFalseNullOrUnrecognizedStorage() {
        var form = bindings(INITIAL, OTHER);
        var sparse = new HashMap<String, Boolean>();
        sparse.put(SECOND, false);
        assertThat(InitialRadioChoices.forNewRecord(form, 0, Set.of(), key -> !sparse.containsKey(key))).isEmpty();
        sparse.put(SECOND, null);
        assertThat(InitialRadioChoices.forNewRecord(form, 0, Set.of(), key -> !sparse.containsKey(key))).isEmpty();
        var wide = Map.of(FIRST, "0", SECOND, "7");
        assertThat(InitialRadioChoices.forNewRecord(form, 0, Set.of(), key -> "0".equals(wide.get(key)))).isEmpty();
    }

    @Test
    void shouldLeaveChoicesAlone_forHistoryEditsAndReadOnlyGroups() {
        var form = bindings(INITIAL, OTHER);
        assertThat(InitialRadioChoices.forNewRecord(form, 1, Set.of(), _ -> true)).isEmpty();
        assertThat(InitialRadioChoices.forNewRecord(form, 0, KEYS, _ -> true)).isEmpty();
        var locked = bindings(INITIAL, radio(SECOND, Semantics.PLAIN, true));
        assertThat(InitialRadioChoices.forNewRecord(locked, 0, Set.of(), _ -> true)).isEmpty();
    }

    @Test
    void shouldSelectOnlyHintedRadios_withAnExclusiveGroup() {
        var plain = bindings(radio(FIRST, Semantics.PLAIN, false), OTHER);
        assertThat(InitialRadioChoices.forNewRecord(plain, 0, Set.of(), _ -> true)).isEmpty();
        var independent = new FormBindings("example", "1", List.of(
                new Field(FIRST, Kind.CHECKBOX, 1, false, null, List.of(), HINT),
                new Field(SECOND, Kind.RADIO, 1, false, null, List.of(), HINT)), List.of());
        assertThat(InitialRadioChoices.forNewRecord(independent, 0, Set.of(), _ -> true)).isEmpty();
    }

    @Test
    void shouldRefuseAmbiguousHints_beforeSelectingAnAnswer() {
        var ambiguous = bindings(INITIAL, radio(SECOND, HINT, false));
        Set<String> edits = Set.of();
        assertThatThrownBy(() -> InitialRadioChoices.forNewRecord(ambiguous, 0, edits, _ -> true))
                .isInstanceOf(IllegalArgumentException.class).hasMessage("Ambiguous initial radio selection");
    }
}
