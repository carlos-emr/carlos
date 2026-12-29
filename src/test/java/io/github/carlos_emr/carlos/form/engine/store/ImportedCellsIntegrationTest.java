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

import static io.github.carlos_emr.carlos.form.engine.store.RealCells.KEY;
import static io.github.carlos_emr.carlos.form.engine.store.RealCells.LONG;
import static io.github.carlos_emr.carlos.form.engine.store.RealCells.SHORT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PROVIDER;
import static org.assertj.core.api.Assertions.assertThat;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Edits of FAKE records that came from other programs, in the real relations of a form with one row for each answer. The rows have
 * what such records really have: no dates, empty texts, other authors, and answers that no page knows. Every row is compared with all its
 * columns, and what is expected is written here row by row.
 */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class ImportedCellsIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 9, 8, 7);
    private static final String OTHER = "999997";
    /** The time of an answer that has none. */
    private static final String NONE = "0000-00-00 00:00:00";
    private static final String DATED = "2019-05-06 10:11:12";

    @Parameter
    String mode;
    private StoreDatabase database;
    private RealCells cells;
    private FormPlan plan;

    @BeforeEach
    void open() {
        plan = SamplePackage.plan("partly-stored");
        database = new StoreDatabase(mode);
        cells = new RealCells(database);
    }

    @AfterEach
    void close() throws Exception {
        if (cells != null) cells.close();
        if (database != null) database.close();
    }

    private int record(String created) {
        return database.sql("INSERT INTO formBCAR2020 (demographic_no, provider_no, formCreated, formEdited) VALUES (?, ?, ?, ?)", PATIENT, OTHER, created, DATED);
    }

    private void cell(String table, int id, int page, String field, String text, String author, String edited) {
        database.sql("INSERT INTO " + table + " (form_id, provider_no, page_no, field, val, field_edited) VALUES (?, ?, ?, ?, ?, ?)", id, author, page, field, text, edited);
    }

    /** A row as {@link RealCells#of} gives it. */
    private String line(String table, int page, String field, String text, String author, String edited) {
        String instant = edited.equals(NONE) ? "0" : database.one("SELECT UNIX_TIMESTAMP(CAST(? AS DATETIME))", edited);
        return String.join("|", table, "" + page, field, HexFormat.of().withUpperCase().formatHex(text.getBytes(StandardCharsets.UTF_8)), author, instant);
    }

    private StoredRecord read(int id) {
        return database.commit(() -> database.mapped.read(plan, PATIENT, new RecordRef(KEY, id))).orElseThrow();
    }

    private StoredRecord edit(StoredRecord base, LocalDateTime recorded, Map<String, Answer> changes) {
        var answers = new HashMap<>(base.answers().values());
        answers.putAll(changes);
        var saved = database.save(database.mapped, plan, StoreDatabase.revision(base, new Answers(answers, base.answers().rows()), Map.of(), recorded));
        assertThat(read(saved.ref().id())).isEqualTo(saved);
        return saved;
    }

    /** @param after the row in its place, empty when it has to go away */
    private static List<String> replaced(List<String> rows, String before, String after) {
        assertThat(rows).contains(before);
        var changed = new ArrayList<String>();
        for (String row : rows) {
            String next = row.equals(before) ? after : row;
            if (!next.isEmpty()) changed.add(next);
        }
        return changed;
    }

    /** An import can bring answers without a time. That is not the same as the first second of 1970, which some programs have really stored. */
    @Test
    void shouldKeepAnswersUndated_untilEachIsEdited() {
        String epoch = database.one("SELECT CAST(FROM_UNIXTIME(1) AS CHAR)");
        int id = record("2019-05-06");
        cell(SHORT, id, 0, "t_patientPhone", "FAKE 555-0100", OTHER, epoch);
        cell(SHORT, id, 1, "t_allergies", "FAKE undated", OTHER, NONE);
        cell(SHORT, id, 1, "t_occupation", "FAKE work", OTHER, DATED);
        cell(LONG, id, 6, "mt_attMedications", "FAKE undated\r\nlong", OTHER, NONE);
        String phone = line(SHORT, 0, "t_patientPhone", "FAKE 555-0100", OTHER, epoch);
        String allergies = line(SHORT, 1, "t_allergies", "FAKE undated", OTHER, NONE);
        String occupation = line(SHORT, 1, "t_occupation", "FAKE work", OTHER, DATED);
        String medicines = line(LONG, 6, "mt_attMedications", "FAKE undated\r\nlong", OTHER, NONE);
        var source = cells.of(id);
        assertThat(source).containsExactly(phone, allergies, occupation, medicines);
        assertThat(phone).endsWith("|1");
        assertThat(allergies).endsWith("|0");
        var head = database.only(KEY, "id = " + id);

        var first = edit(read(id), NOW, Map.of("t_occupation", Answer.of("FAKE other")));
        var second = edit(first, NOW.plusDays(1), Map.of("t_allergies", Answer.of("FAKE edited")));
        var third = edit(second, NOW.plusDays(2), Map.of("mt_attMedications", Answer.of("FAKE edited\r\nlong")));

        var afterFirst = replaced(source, occupation, line(SHORT, 1, "t_occupation", "FAKE other", PROVIDER, "2026-12-23 09:08:07"));
        var afterSecond = replaced(afterFirst, allergies, line(SHORT, 1, "t_allergies", "FAKE edited", PROVIDER, "2026-12-24 09:08:07"));
        var afterThird = replaced(afterSecond, medicines, line(LONG, 6, "mt_attMedications", "FAKE edited\r\nlong", PROVIDER, "2026-12-25 09:08:07"));
        assertThat(cells.of(first.ref().id())).isEqualTo(afterFirst);
        assertThat(cells.of(second.ref().id())).isEqualTo(afterSecond);
        assertThat(cells.of(third.ref().id())).isEqualTo(afterThird);
        assertThat(cells.of(id)).isEqualTo(source);
        assertThat(database.only(KEY, "id = " + id)).isEqualTo(head);
    }

    /** The earlier program reads an answer of page 0 on every page and needs its row, also an empty one. A row of one page goes away with its answer. */
    @Test
    void shouldLeaveEmptyRow_onlyForAnswerOfAllPages() {
        int id = record(null);
        String longer = "FAKE \u00E9\u4E2D\uD83D\uDE00 \r\n  end ";
        cell(SHORT, id, 0, "t_patientAddress", "FAKE street", OTHER, NONE);
        cell(SHORT, id, 1, "t_allergies", "", OTHER, "2018-01-02 03:04:05");
        cell(SHORT, id, 1, "t_occupation", "FAKE work", OTHER, DATED);
        cell(SHORT, id, 7, "FAKE_unknown", "", "", NONE);
        cell(LONG, id, 7, "FAKE_longer", longer, "999996", "2018-01-02 03:04:05");
        var source = cells.of(id);
        assertThat(source).containsExactly(line(SHORT, 0, "t_patientAddress", "FAKE street", OTHER, NONE), line(SHORT, 1, "t_allergies", "", OTHER, "2018-01-02 03:04:05"),
                line(SHORT, 1, "t_occupation", "FAKE work", OTHER, DATED), line(SHORT, 7, "FAKE_unknown", "", "", NONE), line(LONG, 7, "FAKE_longer", longer, "999996", "2018-01-02 03:04:05"));
        var head = database.only(KEY, "id = " + id);
        var base = read(id);
        assertThat(base.created()).isNull();
        // An empty row is an answer that somebody has emptied, no row is a question that nobody has answered.
        assertThat(base.answers().values()).containsEntry("t_allergies", Answer.BLANK).doesNotContainKeys("t_medications", "t_patientCity");
        assertThat(base.undisplayed()).extracting(StoredRecord.Undisplayed::text).containsExactly(longer);

        for (Answer empty : List.of(Answer.NULL, Answer.BLANK)) {
            // Two records of a patient never have the same second.
            boolean first = empty.equals(Answer.NULL);
            var cleared = edit(base, first ? NOW : NOW.plusDays(2), Map.of("t_patientAddress", empty));
            var afterClearing = replaced(source, source.getFirst(), line(SHORT, 0, "t_patientAddress", "", PROVIDER, first ? "2026-12-23 09:08:07" : "2026-12-25 09:08:07"));
            assertThat(cells.of(cleared.ref().id())).isEqualTo(afterClearing);
            assertThat(cleared.answers().values()).containsEntry("t_patientAddress", Answer.BLANK).containsEntry("t_allergies", Answer.BLANK);
            assertThat(cleared.undisplayed()).isEqualTo(base.undisplayed());
            // The day of creation is not known, and an edit does not invent it.
            assertThat(database.one("SELECT formCreated FROM formBCAR2020 WHERE id = ?", cleared.ref().id())).isNull();

            var removed = edit(cleared, NOW.plusDays(first ? 1 : 3), Map.of("t_occupation", empty));
            assertThat(cells.of(removed.ref().id())).isEqualTo(replaced(afterClearing, source.get(2), ""));
            assertThat(removed.answers().values()).doesNotContainKey("t_occupation");
        }
        assertThat(cells.of(id)).isEqualTo(source);
        assertThat(database.only(KEY, "id = " + id)).isEqualTo(head);
    }

    @Test
    void shouldWriteNoRow_whenMissingAnswerStaysEmpty() {
        int id = record("2019-05-06");
        cell(SHORT, id, 1, "t_occupation", "FAKE work", OTHER, DATED);

        var saved = edit(read(id), NOW, Map.of("t_patientCity", Answer.NULL, "t_medications", Answer.NULL, "mt_attMedications", Answer.NULL));

        assertThat(cells.of(saved.ref().id())).containsExactly(line(SHORT, 1, "t_occupation", "FAKE work", OTHER, DATED));
    }

    /** The column of the texts cannot be NULL and the package has no word for "not ticked": the row of the tick goes away, as the earlier program stores it. */
    @Test
    void shouldRemoveRow_whenTickIsTakenAway() {
        var ticks = plan.storage().fields().values().stream().filter(field -> field.yes() != null).limit(2).toList();
        var taken = ticks.getFirst();
        var added = ticks.getLast();
        int id = record("2019-05-06");
        cell(SHORT, id, 1, "t_occupation", "FAKE work", OTHER, DATED);
        cell(SHORT, id, Integer.parseInt(taken.key().getFirst()), taken.key().getLast(), "X", OTHER, DATED);
        var base = read(id);
        assertThat(base.answers().values()).containsEntry(taken.linkId(), Answer.YES).doesNotContainKey(added.linkId());

        for (Answer away : List.of(Answer.NO, Answer.NULL)) {
            var saved = edit(base, NOW, Map.of(taken.linkId(), away));
            assertThat(cells.of(saved.ref().id())).containsExactly(line(SHORT, 1, "t_occupation", "FAKE work", OTHER, DATED));
            assertThat(saved.answers().values()).doesNotContainKey(taken.linkId());
            var sent = StoreDatabase.revision(base, saved.answers(), Map.of(), NOW);
            assertThat(database.mapped.unexplained(plan, sent, List.of(new FormBackend.Difference(taken.linkId(), away, null, false)))).isEmpty();
        }
        var ticked = edit(base, NOW.plusDays(1), Map.of(added.linkId(), Answer.YES));
        assertThat(cells.of(ticked.ref().id())).hasSize(3).containsAll(cells.of(id))
                .contains(line(SHORT, Integer.parseInt(added.key().getFirst()), added.key().getLast(), "X", PROVIDER, "2026-12-24 09:08:07"));
    }

    /** An import has put one answer into both relations. Nobody but the clinician can say which text is right. */
    @Test
    void shouldShowBothTexts_whenRelationsDisagree() {
        int id = record("2019-05-06");
        cell(SHORT, id, 0, "t_patientAddress", "FAKE short street", OTHER, NONE);
        cell(SHORT, id, 1, "t_occupation", "FAKE work", OTHER, DATED);
        cell(LONG, id, 0, "t_patientAddress", "FAKE long street", "999996", "2018-01-02 03:04:05");
        var source = cells.of(id);
        var base = read(id);
        var shown = base.answers().values().get("t_patientAddress");
        assertThat(shown.state()).isEqualTo(Answer.State.UNREPRESENTED);
        assertThat(shown.text()).contains("FAKE short street").contains("FAKE long street");

        String occupation = line(SHORT, 1, "t_occupation", "FAKE other", PROVIDER, "2026-12-23 09:08:07");
        var other = edit(base, NOW, Map.of("t_occupation", Answer.of("FAKE other")));
        assertThat(cells.of(other.ref().id())).isEqualTo(replaced(source, source.get(1), occupation));
        assertThat(other.answers().values()).containsEntry("t_patientAddress", shown);

        var decided = edit(other, NOW.plusDays(1), Map.of("t_patientAddress", Answer.of("FAKE right street")));
        assertThat(cells.of(decided.ref().id())).containsExactly(line(SHORT, 0, "t_patientAddress", "FAKE right street", PROVIDER, "2026-12-24 09:08:07"), occupation);
    }
}
