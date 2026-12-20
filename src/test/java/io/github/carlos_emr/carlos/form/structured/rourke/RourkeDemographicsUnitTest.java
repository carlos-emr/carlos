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

import io.github.carlos_emr.carlos.commn.model.Demographic;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Field;
import io.github.carlos_emr.carlos.form.structured.model.FormBindings.Kind;
import io.github.carlos_emr.carlos.form.structured.model.LegacyFormValues;
import io.github.carlos_emr.carlos.form.structured.service.RehabSubmission;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics.BIRTH;
import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics.FSA;
import static io.github.carlos_emr.carlos.form.structured.rourke.RourkeDemographics.NAME;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("unit")
@Tag("form")
class RourkeDemographicsUnitTest {
    private static final String COMMENT = "c_birthRemarks";
    private static final String NEW_NAME = "Example, Sam (Alex)";
    private static final String BIRTH_DAY = "29/02/2020";
    private static final Map<String, String> CHANGES = Map.of(NAME, NEW_NAME, BIRTH, BIRTH_DAY, FSA, "K1A");

    private static Demographic chart() {
        var chart = new Demographic(12, "Sam", "Example");
        chart.setAlias("Alex");
        chart.setPostal("K1A 1A1");
        chart.setYearOfBirth("2020");
        chart.setMonthOfBirth("2");
        chart.setDateOfBirth("29");
        return chart;
    }

    private static FormBindings bindings(RourkeEdition edition) {
        var fields = List.of(new Field(NAME, Kind.TEXT, 1, true, null, List.of()),
                new Field(BIRTH, Kind.TEXT, 1, true, null, List.of()),
                new Field(FSA, Kind.TEXT, 1, false, null, List.of()),
                new Field(COMMENT, Kind.TEXTAREA, 1, false, null, List.of()),
                new Field("p3_immunization", Kind.TEXTAREA, 3, false, null, List.of()),
                new Field("p4_immunization", Kind.TEXTAREA, 4, false, null, List.of()));
        return new FormBindings("rourke-" + edition.year, edition.year, fields, List.of(), List.of(), 2,
                List.of(FormBindings.Action.SAVE), new FormBindings.Completion(0, 0));
    }

    private static RourkeSnapshot baseline(RourkeEdition edition) {
        var row = new HashMap<>(Map.of("archived", "0", NAME, "Original", FSA, "X9X", COMMENT, ""));
        row.put(BIRTH, null);
        if (edition.noteKeys.isEmpty()) {
            row.put("p3_immunization", "");
            row.put("p4_immunization", "");
        }
        return new RourkeSnapshot(12, 4, 4,
                new LegacyFormValues(row, Map.of("imported", true), Map.of()), Map.of(), edition);
    }

    private static Map<String, String> edits() {
        return new HashMap<>(Map.of("formCreated", "", "studyID", "", "confirmedIncomplete", "", COMMENT, "Edit"));
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void confirmationAppliesToTheNewRevisionOnly(RourkeEdition edition) {
        var source = baseline(edition);
        var stored = source.values().columns();
        var fields = bindings(edition);
        var proposed = RourkeDemographics.changes(chart(), stored::get);
        assertThat(proposed).isEqualTo(CHANGES);
        var token = RourkeDemographics.version(12, 4, proposed);
        var verified = RourkeDemographics.verified(source, chart(), token);
        var result = source.patch(fields, source.fingerprint(), edits(), verified);
        assertThat(result.values().columns()).containsAllEntriesOf(CHANGES).containsEntry(COMMENT, "Edit");
        assertThat(result.values().flags()).isEqualTo(source.values().flags());
        assertThat(RourkeDemographics.changes(chart(), result.values().columns()::get)).isEmpty();
        assertThat(stored).containsEntry(NAME, "Original").containsEntry(BIRTH, null).containsEntry(FSA, "X9X");
        assertThat(source.report(fields)).containsEntry(NAME, "Original").containsEntry(BIRTH, "");
        var declined = source.patch(fields, source.fingerprint(), edits());
        assertThat(declined.values().columns()).containsEntry(BIRTH, null).containsEntry(FSA, "X9X");
        var manual = edits();
        manual.put(FSA, "Y1Y");
        assertThat(source.patch(fields, source.fingerprint(), manual, verified).values().columns())
                .containsEntry(FSA, "Y1Y").containsEntry(BIRTH, BIRTH_DAY);
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void protectedFieldsCannotBeWrittenEvenWithAnAcceptedProposal(RourkeEdition edition) {
        var source = baseline(edition);
        var fields = bindings(edition);
        var token = RourkeDemographics.version(12, 4, CHANGES);
        var verified = RourkeDemographics.verified(source, chart(), token);
        var fingerprint = source.fingerprint();
        for (var key : List.of(NAME, BIRTH)) {
            var submitted = edits();
            submitted.put(key, CHANGES.get(key));
            assertThatThrownBy(() -> source.patch(fields, fingerprint, submitted, verified))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThatThrownBy(() -> source.patch(fields, fingerprint, submitted))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @ParameterizedTest
    @EnumSource(RourkeEdition.class)
    void explicitFixedWidthEditsMatchCharReadbackAfterValidatingTheOriginalWidth(RourkeEdition edition) {
        var source = baseline(edition);
        var fields = bindings(edition);
        var manual = edits();
        manual.put(FSA, "K1 ");
        var fingerprint = source.fingerprint();
        var result = source.patch(fields, fingerprint, manual, CHANGES);
        assertThat(result.values().columns()).containsEntry(FSA, "K1");
        assertThat(source.values().columns()).containsEntry(FSA, "X9X");
        assertThat(RourkeSchema.normalize(edition, FSA, " A ")).isEqualTo(" A");
        assertThat(RourkeSchema.normalize(edition, FSA, "   ")).isEmpty();
        assertThat(RourkeSchema.normalize(edition, FSA, "A\t ")).isEqualTo("A\t");
        assertThat(RourkeSchema.normalize(edition, FSA, "A\u00a0 ")).isEqualTo("A\u00a0");
        assertThat(RourkeSchema.normalize(edition, NAME, "Example ")).isEqualTo("Example ");
        manual.put(FSA, "K1A ");
        assertThatThrownBy(() -> source.patch(fields, fingerprint, manual, CHANGES))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void chartAndRevisionMustStillMatchAtSave() {
        var source = baseline(RourkeEdition.GUIDE_2017);
        var token = RourkeDemographics.version(12, 4, CHANGES);
        var changed = chart();
        changed.setDateOfBirth("1");
        assertThatThrownBy(() -> RourkeDemographics.verified(source, changed, token))
                .isInstanceOf(RehabSubmission.Stale.class);
        var other = chart();
        other.setDemographicNo(22);
        assertThatThrownBy(() -> RourkeDemographics.verified(source, other, token))
                .isInstanceOf(RehabSubmission.Stale.class);
        var old = new RourkeSnapshot(12, 4, 5, source.values(), Map.of());
        assertThatThrownBy(() -> RourkeDemographics.verified(old, chart(), token))
                .isInstanceOf(RehabSubmission.Stale.class);
        var wrong = RourkeDemographics.version(12, 3, CHANGES);
        assertThatThrownBy(() -> RourkeDemographics.verified(source, chart(), wrong))
                .isInstanceOf(RehabSubmission.Stale.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "13", "invalid"})
    void clearedNameInvalidBirthdayAndShortPostalDoNotReplaceStoredIdentity(String month) {
        var current = chart();
        current.setFirstName(" ");
        current.setPostal("K1A 1 ");
        current.setMonthOfBirth(month);
        assertThat(RourkeDemographics.changes(current, CHANGES::get)).isEmpty();
    }

    @Test
    void onlySkippedConflictsWarnAndOversizedNamesRemainPrivate() {
        var current = chart();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isFalse();
        var other = Map.of(NAME, "Original", BIRTH, "01/01/2020");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, CHANGES)).isFalse();
        current.setAlias("x".repeat(61));
        var changes = RourkeDemographics.changes(current, other::get);
        assertThat(changes).containsExactlyInAnyOrderEntriesOf(Map.of(BIRTH, BIRTH_DAY, FSA, "K1A"));
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, changes)).isTrue();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, Map.of(), changes)).isFalse();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setFirstName(" ");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, other, changes)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " ", "0", "00"})
    void incompleteBirthDateOnlyWarnsWhenAKnownPartDiffers(String day) {
        var current = chart();
        current.setDateOfBirth(day);
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isFalse();
        current.setMonthOfBirth("03");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setMonthOfBirth("02");
        current.setYearOfBirth("2021");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        current.setYearOfBirth(null);
        current.setDateOfBirth("30");
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, CHANGES, Map.of())).isTrue();
        assertThat(RourkeDemographics.skippedIdentityDiffers(current, Map.of(BIRTH, ""), Map.of())).isFalse();
    }

    @Test
    void invalidCivilDatesAreNeverRolledOverAndNamesAreNeverTruncated() {
        var current = chart();
        current.setYearOfBirth("2021");
        current.setAlias("x".repeat(62));
        current.setPostal(null);
        assertThat(RourkeDemographics.changes(current, key -> "historic")).isEmpty();
    }
}
