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
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.FormSubmissionValidator.Reason;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.ColumnEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.FlagEdit;
import io.github.carlos_emr.carlos.form.structured.service.LegacyPatchService.State;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Exercise an explicit patch against a complete, immutable historical projection. */
@Tag("unit")
class FormSubmissionValidatorUnitTest {
    private FormBindings form;
    private LegacyFormValues original;
    private LegacyPatchService edits;

    @BeforeEach
    void prepare() throws IOException {
        form = FormBindingParserUnitTest.bindings();
        var columns = Map.of("note", "Synthetic", "name", "Subject", "date", "2024/2/29", "weight", "9", "today", "");
        original = new LegacyFormValues(columns, Map.of("a", true, "c", true, "other", true), Map.of());
        edits = new LegacyPatchService(Set.of("note", "date", "weight"), Set.of("a", "b", "c", "d", "other"),
                form.groups());
    }

    private void reject(LegacyFormValues before, LegacyFormValues after, Reason reason) {
        assertThatThrownBy(() -> FormSubmissionValidator.validate(form, before, after, false, false))
                .isInstanceOfSatisfying(FormSubmissionValidator.Rejected.class,
                        failure -> assertThat(failure.reason()).isEqualTo(reason));
    }

    @Test
    void shouldClearOnlyDeclaredGroups_andCheckEachPageIndependently() {
        FormSubmissionValidator.validate(form, original, original, true, false);
        var reset = edits.apply(original, "1", "1", form.resets().getFirst().keys().stream()
                .map(k -> new FlagEdit(k, State.FALSE)).toList());
        assertThat(reset.flags()).containsExactlyInAnyOrderEntriesOf(
                Map.of("a", false, "b", false, "c", false, "d", false, "other", true));
        reject(original, reset, Reason.INCOMPLETE);
        FormSubmissionValidator.validate(form, original, reset, false, true);
        var otherPage = edits.apply(original, "1", "1", List.of(new FlagEdit("other", State.FALSE)));
        reject(original, otherPage, Reason.INCOMPLETE);
        var blank = edits.apply(original, "1", "1", List.of(new ColumnEdit("note", " ")));
        reject(original, blank, Reason.INCOMPLETE);
        assertThat(original.flags()).containsOnlyKeys("a", "c", "other");
    }

    @Test
    void shouldRejectPartialGroupsDuplicateKeysUnknownMirrorsAndStaleRevisions() {
        for (var invalid : List.of(
                List.of(new FlagEdit("a", State.FALSE)),
                List.of(new FlagEdit("a", State.TRUE), new FlagEdit("b", State.TRUE)),
                List.of(new ColumnEdit("note", "One"), new ColumnEdit("note", "Two")),
                List.of(new ColumnEdit("mirror-2-note", "Forged")),
                List.of(new ColumnEdit("name", "Another")))) {
            assertThatThrownBy(() -> edits.apply(original, "1", "1", invalid))
                    .isInstanceOf(LegacyPatchService.Rejected.class);
        }
        assertThatThrownBy(() -> edits.apply(original, "2", "1", List.of(new ColumnEdit("note", "Three"))))
                .isInstanceOfSatisfying(LegacyPatchService.Rejected.class,
                        failure -> assertThat(failure.reason()).isEqualTo(LegacyPatchService.Reason.STALE));
        assertThat(original.columns()).containsEntry("note", "Synthetic");
    }

    @Test
    void shouldProtectStoredAnomaliesAndRejectNewInvalidValues() {
        var old = new HashMap<>(original.columns());
        old.put("date", "1899/12/31");
        var historical = new LegacyFormValues(old, original.flags(), Map.of());
        var note = edits.apply(historical, "1", "1", List.of(new ColumnEdit("note", "Three")));
        FormSubmissionValidator.validate(form, historical, note, false, false);
        assertThat(note.columns()).containsEntry("date", "1899/12/31").containsEntry("note", "Three");
        reject(original, historical, Reason.INVALID_VALUE);
        var measurement = edits.apply(historical, "1", "1", List.of(new ColumnEdit("weight", "10")));
        reject(historical, measurement, Reason.INVALID_VISIT);
        old.put("name", "Another");
        reject(historical, new LegacyFormValues(old, original.flags(), Map.of()), Reason.READ_ONLY);
        old.remove("name");
        reject(historical, new LegacyFormValues(old, original.flags(), Map.of()), Reason.INVALID_BINDING);
    }

    @Test
    void shouldRetainNullAbsentAndConflictingImportedFlags_onUnrelatedEdits() {
        var flags = new HashMap<>(original.flags());
        flags.put("b", true);
        flags.put("c", null);
        var historical = new LegacyFormValues(original.columns(), flags, Map.of());
        var note = edits.apply(historical, "1", "1", List.of(new ColumnEdit("note", "Three")));
        FormSubmissionValidator.validate(form, historical, note, false, true);
        assertThat(note.flags()).containsExactlyInAnyOrderEntriesOf(flags).doesNotContainKey("d");
        reject(original, historical, Reason.CONFLICT);
    }
}
