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
package io.github.carlos_emr.carlos.form.structured.rourke;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.structured.assembler.StructuredFormViewModelAssembler;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Semantics;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import io.github.carlos_emr.carlos.form.structured.viewmodel.StructuredFormViewModel.Control;
import io.github.carlos_emr.carlos.test.unit.CarlosUnitTestBase;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Synthetic radio groups exercise the two storage editions without importing package content. */
@Tag("unit")
@Tag("form")
class RourkeInitialChoicesUnitTest extends CarlosUnitTestBase {
    private static final String INITIAL = "choice0NotDiscussed";
    private static final String OTHER = "choice0Ok";
    private static final String SECOND_INITIAL = "choice1NotDiscussed";
    private static final String SECOND_OTHER = "choice1Ok";
    private static final String REMARKS = "c_birthRemarks";
    private static final Semantics HINT = new Semantics(FormBindings.ValueType.PLAIN, 0, 0, 0, false, true,
            FormBindings.Enter.DEFAULT, FormBindings.DoubleClick.DEFAULT, "");

    private static FormBindings bindings(RourkeEdition edition) {
        var fields = new ArrayList<Field>();
        fields.add(new Field(REMARKS, Kind.TEXTAREA, 1, false, null, List.of()));
        fields.add(new Field("p3_immunization", Kind.TEXTAREA, 3, false, null, List.of()));
        fields.add(new Field("p4_immunization", Kind.TEXTAREA, 4, false, null, List.of()));
        var groups = new ArrayList<Set<String>>();
        for (int index = 0; index < edition.groups; index++) {
            String group = "choice" + index;
            String selected = group + "Ok";
            boolean hinted = index < edition.groups - 1;
            String second = group + (hinted ? "NotDiscussed" : "Other");
            fields.add(new Field(selected, Kind.RADIO, 1, false, group, List.of()));
            fields.add(new Field(second, Kind.RADIO, 1, false, group, List.of(), hinted ? HINT : Semantics.PLAIN));
            groups.add(Set.of(selected, second));
        }
        return new FormBindings("rourke-" + edition.year, edition.year, fields, groups, List.of(), 2,
                List.of(FormBindings.Action.SAVE), new FormBindings.Completion(0, 0));
    }

    private static RourkeSnapshot opening(RourkeEdition edition, int source, int latest, Map<String, Boolean> flags) {
        var columns = new HashMap<>(Map.of("archived", "0", REMARKS, ""));
        if (edition.noteKeys.isEmpty()) {
            columns.put("p3_immunization", "");
            columns.put("p4_immunization", "");
        }
        return new RourkeSnapshot(12, source, latest, new LegacyFormValues(columns, flags, Map.of()), Map.of(), edition);
    }

    private static Map<String, String> posted() {
        return new HashMap<>(Map.of("formCreated", "", "studyID", "", "confirmedIncomplete", "", REMARKS, "Edited"));
    }

    private static List<Control> preview(FormBindings bindings, RourkeSnapshot snapshot) {
        var readable = bindings.fields().stream().map(Field::key).collect(Collectors.toSet());
        return new StructuredFormViewModelAssembler().assemble(bindings, snapshot.values(), readable,
                snapshot.edition().noteKeys).controls();
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldGroupOnlyRecordedInitialChoices_whenDisclosingPrintCoverage(RourkeEdition edition) {
        var fields = bindings(edition);
        var layout = new ObjectMapper().createObjectNode();
        layout.putArray("pages");
        var labels = layout.putObject("unplacedLabels");
        labels.put(INITIAL, "First topic");
        labels.put(SECOND_INITIAL, "Second topic");
        labels.put(OTHER, "Not Discussed");
        var blank = opening(edition, 0, 0, Map.of());
        assertThat(RourkeReport.disclosures(fields, blank.values(), layout).labels()).isEmpty();

        var values = new LegacyFormValues(Map.of("c_riskFactors", "Never include this answer"),
                Map.of(INITIAL, true, SECOND_INITIAL, true, OTHER, true, "legacy", true), Map.of());
        var notice = RourkeReport.disclosures(fields, values, layout);
        assertThat(notice.labels()).containsExactly("Page 1 – Not Discussed", "Page 1 – First topic",
                "Page 1 – Second topic", "Historical risk factors", "Additional historical selections");
        // A contradictory recorded pair stays explicit despite its initial-choice marker.
        assertThat(notice.defaults()).containsExactly(2);

        // A matching label on a different answer cannot conceal it inside the summary.
        labels.put(OTHER, "Second topic");
        var shared = RourkeReport.disclosures(fields, values, layout);
        assertThat(shared.labels()).containsExactly("Page 1 – Second topic", "Page 1 – First topic",
                "Historical risk factors", "Additional historical selections");
        assertThat(shared.defaults()).isEmpty();

        var original = blank.patch(fields, blank.fingerprint(), posted());
        var all = RourkeReport.disclosures(fields, original.values(), layout);
        // posted() also supplies a birth remark. It must stay above every grouped selection.
        assertThat(all.labels()).hasSize(edition.groups).startsWith("Page 1 – birth Remarks");
        assertThat(all.defaults()).containsExactlyElementsOf(
                java.util.stream.IntStream.range(1, edition.groups).boxed().toList());
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldRejectPositiveAnswers_asInitialSelections(RourkeEdition edition) throws IOException {
        var allowed = new Field(INITIAL, Kind.RADIO, 1, false, "choice0", List.of(), HINT);
        var invalid = new Field(OTHER, Kind.RADIO, 1, false, "choice0", List.of(), HINT);
        RourkeAdapter.verifyFlag(edition, allowed);
        assertThatThrownBy(() -> RourkeAdapter.verifyFlag(edition, invalid))
                .isInstanceOf(IOException.class).hasMessage("Unexpected initial discussion selection");
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldPersistOnlyTheVisibleInitialChoices_whenSavingNewVisits(RourkeEdition edition) {
        var bindings = bindings(edition);
        var fresh = opening(edition, 0, 0, Map.of());
        var shown = preview(bindings, fresh).stream().filter(Control::suggested)
                .map(control -> control.field().key()).collect(Collectors.toSet());
        assertThat(shown).hasSize(edition == RourkeEdition.GUIDE_2017 ? 434 : 450);
        assertThat(fresh.values().flags()).isEmpty();

        var saved = fresh.patch(bindings, fresh.fingerprint(), posted()).values();
        assertThat(saved.flags()).containsOnlyKeys(shown);
        assertThat(saved.flags().values()).containsOnly(true);
        assertThat(fresh.values().flags()).isEmpty();
        var reopened = new RourkeSnapshot(12, 1, 1, saved, Map.of(), edition);
        assertThat(preview(bindings, reopened)).noneMatch(Control::suggested);
        assertThat(reopened.report(bindings)).containsEntry(INITIAL, "checked='checked'").doesNotContainKey(OTHER);
        assertThat(reopened.patch(bindings, reopened.fingerprint(), posted()).values().flags()).isEqualTo(saved.flags());
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldRespectExplicitClearAndAlternative_whenStartingAnotherVisit(RourkeEdition edition) {
        var bindings = bindings(edition);
        var fresh = opening(edition, 0, 5, Map.of());
        var edits = posted();
        edits.put(INITIAL, "");
        edits.put(OTHER, "");
        edits.put(SECOND_INITIAL, "");
        edits.put(SECOND_OTHER, "on");
        var saved = fresh.patch(bindings, fresh.fingerprint(), edits).values();
        assertThat(saved.flags()).containsEntry(INITIAL, false).containsEntry(OTHER, false)
                .containsEntry(SECOND_INITIAL, false).containsEntry(SECOND_OTHER, true)
                .containsEntry("choice2NotDiscussed", true).doesNotContainKey("choice2Ok");
        var reopened = new RourkeSnapshot(12, 6, 6, saved, Map.of(), edition);
        assertThat(preview(bindings, reopened)).noneMatch(Control::suggested);
        assertThat(reopened.report(bindings)).doesNotContainKeys(INITIAL, OTHER, SECOND_INITIAL)
                .containsKey(SECOND_OTHER);
        assertThat(reopened.patch(bindings, reopened.fingerprint(), posted()).values().flags()).isEqualTo(saved.flags());
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldPreserveEveryPriorState_whenEditingUnrelatedText(RourkeEdition edition) {
        var bindings = bindings(edition);
        var flags = new HashMap<String, Boolean>();
        flags.put(INITIAL, null);
        flags.put(SECOND_OTHER, false);
        flags.put("choice2NotDiscussed", true);
        flags.put("choice2Ok", true);
        flags.put("unknown", false);
        var history = opening(edition, 4, 5, flags);
        var snapshot = new RourkeSnapshot(12, 4, 5, history.values(), Map.of("unknown", 7), edition);
        var saved = snapshot.patch(bindings, snapshot.fingerprint(), posted());
        assertThat(saved.values().flags()).isEqualTo(flags);
        assertThat(saved.unusual()).isEqualTo(snapshot.unusual());
        assertThat(saved.values().columns()).containsEntry(REMARKS, "Edited");
        assertThat(snapshot.values().columns()).containsEntry(REMARKS, "");
        var absent = opening(edition, 5, 5, Map.of());
        assertThat(preview(bindings, absent)).anyMatch(Control::suggested);
        assertThat(absent.patch(bindings, absent.fingerprint(), posted()).values().flags()).isEmpty();
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void shouldRejectStaleAndInvalidEdits_beforeApplyingInitialChoices(RourkeEdition edition) {
        var bindings = bindings(edition);
        var fresh = opening(edition, 0, 0, Map.of());
        var newer = opening(edition, 0, 1, Map.of());
        var stale = fresh.fingerprint();
        var edits = posted();
        assertThatThrownBy(() -> newer.patch(bindings, stale, edits)).isInstanceOf(RehabSubmission.Stale.class);
        edits.put(OTHER, "on");
        assertThatThrownBy(() -> fresh.patch(bindings, stale, edits)).isInstanceOf(IllegalArgumentException.class);
        edits.put(INITIAL, "on");
        assertThatThrownBy(() -> fresh.patch(bindings, stale, edits)).isInstanceOf(IllegalArgumentException.class);
        assertThat(fresh.values().flags()).isEmpty();
    }
}
