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
package io.github.carlos_emr.carlos.form.engine.store;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.store.FormBackend.Difference;
import io.github.carlos_emr.carlos.form.engine.store.LiveTable.Column;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/** The last look at what a save has read back. Everything that no rule explains stops the save, so each rule accepts one value only. */
@Tag("unit")
class MappedDifferenceUnitTest {
    private static final LocalDateTime SAVED = LocalDateTime.of(2026, 3, 4, 23, 59, 50, 987_000_000);
    private FormPlan plan;
    private MappedLayout layout;

    private static Column column(String name, String type, boolean automatic) {
        return new Column(name, type, false, true, null, automatic, false, type.equals("varchar") ? "utf8mb4" : null, 0, 0, 10, 0);
    }

    private static LiveTable table(String name, Column... columns) {
        var all = new LinkedHashMap<String, Column>();
        for (Column column : columns) all.put(column.name(), column);
        return new LiveTable(name, true, all);
    }

    private static Storage.Field inRow(String linkId, String column, Codec codec, String cleared, String unset) {
        return new Storage.Field(linkId, null, "medicines", List.of(column), codec, null, null, cleared, unset, null, false, Set.of(), false);
    }

    @BeforeEach
    void resolve() throws StorageMismatch {
        FormPlan sample = SamplePackage.plan("visit-check");
        var questions = new java.util.ArrayList<>(sample.questions().values().stream().filter(question -> question.group() != null).toList());
        questions.add(FakePlans.question("box", Type.BOOLEAN));
        questions.add(FakePlans.question("day", Type.DATE));
        questions.add(FakePlans.question("changed", Type.STRING));
        var record = new Storage.RecordColumns("ID", "demographic_no", null, true, new Storage.Moment("day", "date", false, false, "day"),
                new Storage.Moment("changed", "timestamp", true, true, "changed"), null, Set.of(), null);
        var rows = new Storage.Child("medicines", Storage.Child.Kind.ROWS, "visit_id", null, Map.of(), List.of(), null, null, null, "medicines", null, null, 0, 0, null, false);
        var fields = new LinkedHashMap<String, Storage.Field>();
        fields.put("box", FakePlans.field("box", Codec.FLAG, "zero", "zero"));
        fields.put("medicineDaily", inRow("medicineDaily", "daily", Codec.FLAG, "null", "zero"));
        fields.put("medicineName", inRow("medicineName", "name", Codec.TEXT, "null", "null"));
        plan = FakePlans.with(sample, "ef".repeat(32), questions,
                new Storage(Storage.Backend.MAPPED, "fakeVisits", record, Map.of("medicines", rows), fields, Map.of(), List.of(), false));
        var tables = mock(LiveTableLoader.class);
        when(tables.find(anyString())).thenReturn(Optional.empty());
        when(tables.find("formFakeVisits")).thenReturn(Optional.of(table("formFakeVisits", column("ID", "int", true), column("demographic_no", "int", false),
                column("box", "tinyint", false), column("day", "date", false), column("changed", "datetime", false))));
        when(tables.find("formFakeRows")).thenReturn(Optional.of(table("formFakeRows", column("id", "int", true), column("visit_id", "int", false),
                column("name", "varchar", false), column("daily", "tinyint", false))));
        var relations = Map.of("record", new HistorySource.Relation("formFakeVisits", "ID", "demographic_no", null, "day", "changed", null, Map.of()),
                "medicines", new HistorySource.Relation("formFakeRows", null, null, "visit_id", null, null, null, Map.of()));
        layout = MappedLayout.resolve(plan, new HistorySource("fakeVisits", "FAKE", Set.of(), null, relations, false, new HistorySource.Access(List.of(), Set.of(), false),
                HistorySource.Listing.LISTED, HistorySource.Write.APPEND, 0), tables);
    }

    private boolean isExplained(boolean isEdit, Difference difference) {
        return isExplained(isEdit, null, difference);
    }

    private boolean isExplained(boolean isEdit, LocalDate openedOn, Difference difference) {
        var base = isEdit ? mock(StoredRecord.class) : null;
        // Nothing in the base record is answered, so an answer that is sent with an edit is one of the clinician.
        if (isEdit) when(base.answers()).thenReturn(Answers.EMPTY);
        var revision = new Revision(1, base, new Answers(Map.of(), Map.of()), AnswerPatch.NONE, Map.of(), "999998", 128, null, SAVED, "save", false, "en", null, openedOn);
        return MappedStore.unexplained(plan, layout, revision, List.of(difference)).isEmpty();
    }

    private static Answer answer(String text) {
        return text == null ? null : text.equals("NULL") ? Answer.NULL : Answer.of(text);
    }

    /** One rule for a single question and for a question of a row, in a new record, in an edited one, and in a row that an edit has added. */
    @ParameterizedTest
    @CsvSource({"box,false,true,,false,true", "box,false,true,,true,false", "box,false,true,true,false,false", "box,true,false,NULL,false,true", "box,true,false,NULL,true,false",
            "box,true,false,true,false,false", "medicineDaily,false,true,,false,true", "medicineDaily,false,true,,true,false", "medicineDaily,false,true,true,false,false",
            "medicineDaily,true,true,,false,true", "medicineDaily,true,true,true,false,false", "medicineDaily,true,false,NULL,false,false", "medicineDaily,true,false,NULL,NULL,true",
            "medicineName,true,true,FAKE a,FAKE b,false", "medicineName,true,false,FAKE a,NULL,false", "medicineName,false,true,,FAKE b,false"})
    void shouldExplainAFlagThatIsStoredAsZero_andNothingElse(String linkId, boolean isEdit, boolean isNewRow, String sent, String stored, boolean expected) {
        assertThat(isExplained(isEdit, new Difference(linkId, answer(sent), answer(stored), isNewRow))).isEqualTo(expected);
    }

    /** The save was ten seconds before midnight. A second that is taken moves the time of the edit, which can reach the next day. Every revision of this package has a time of its own. */
    @ParameterizedTest
    @CsvSource({"day,false,,2026-03-04,true", "day,false,,2026-03-05,false", "day,false,,2026-03-03,false", "day,false,,2020-01-01,false",
            "day,false,2026-03-01,2026-03-04,false", "day,true,NULL,2026-03-04,false", "day,true,2026-03-01,2026-03-04,false",
            "changed,false,,2026-03-04 23:59:50,true", "changed,false,NULL,2026-03-04 23:59:50,true", "changed,false,,2026-03-04 23:59:52,true", "changed,false,,2026-03-05 00:00:05,true",
            "changed,false,,2026-03-04 23:59:49,false", "changed,false,,2026-03-05 00:00:51,true", "changed,false,,2026-03-05 00:00:52,false", "changed,false,,2020-01-01 10:00:00,false", "changed,true,NULL,2026-03-04 23:59:50,true",
            "changed,true,,2026-03-04 23:59:50,true", "changed,true,2026-03-01 10:00:00,2026-03-04 23:59:50,false", "changed,true,,2026-03-04 23:59:49,false"})
    void shouldExplainTheMomentOfThisSave_unlessTheClinicianHasGivenOne(String linkId, boolean isEdit, String sent, String stored, boolean expected) {
        assertThat(isExplained(isEdit, new Difference(linkId, answer(sent), answer(stored), !isEdit))).isEqualTo(expected);
    }

    /** A clinician who removes the date must not find a date in the record that nobody entered. */
    @ParameterizedTest
    @CsvSource({"2026-03-04", "2026-03-03"})
    void shouldNotExplainADayOfCreation_thatWasRemoved(LocalDate openedOn) {
        for (Answer removed : List.of(Answer.NULL, Answer.BLANK)) {
            assertThat(isExplained(false, openedOn, new Difference("day", removed, Answer.of(openedOn.toString()), true))).isFalse();
        }
    }

    /** The form was opened on the day before the save. */
    @ParameterizedTest
    @CsvSource({"day,2026-03-03,true", "day,2026-03-04,false", "day,2026-03-02,false", "changed,2026-03-04 23:59:50,true", "changed,2026-03-03 23:59:50,false"})
    void shouldExplainTheDayOfOpening_asDayOfCreationOnly(String linkId, String stored, boolean expected) {
        assertThat(isExplained(false, LocalDate.of(2026, 3, 3), new Difference(linkId, null, Answer.of(stored), true))).isEqualTo(expected);
        // An edit has a moment of its own, but the day of creation stays.
        assertThat(isExplained(true, LocalDate.of(2026, 3, 3), new Difference(linkId, null, Answer.of(stored), false))).isEqualTo(expected && linkId.equals("changed"));
    }

    @Test
    void shouldNotExplain_whatHasNoColumn() {
        assertThat(isExplained(false, new Difference("medicineDose", null, Answer.of("0"), true))).isFalse();
    }
}
