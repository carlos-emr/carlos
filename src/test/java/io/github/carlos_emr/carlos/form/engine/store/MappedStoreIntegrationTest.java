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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.OTHER_PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PROVIDER;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Codec;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Item;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Reason;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Beginning;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestReporter;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Rows of FAKE original relations before and after a save, seen by SQL of its own, under each {@code sql_mode}. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class MappedStoreIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30, 987_000_000);
    private static final String SHAPES = "formFakeShapes";
    private static final String MARKS = "formFakeShapeMarks";
    private static final String CELLS = "formFakeShapeCells";
    private static final String WIDE = "formFakeWide";
    /** The declared column that every new record of the sample gets a value for. */
    private static final Map<String, String> VERSION = Map.of("layout_version", "2");

    @Parameter
    String mode;
    @TempDir
    Path directory;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.close();
    }

    // ---- one wide row

    private FormPlan wide() {
        database.table(FakePlans.WIDE_TABLE);
        database.grant(FakePlans.source("fakeWide", WIDE, "append"));
        return FakePlans.wide();
    }

    /** A row with values that earlier releases have left behind and that a conversion through the driver would change. */
    private int legacyWideRow() {
        int id = database.sql("""
                SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR INSERT INTO formFakeWide (demographic_no, provider_no, formCreated, formEdited, w_latin, w_utf3, w_utf4, w_char, w_flag, w_nullflag, w_word, w_int, w_dec, w_double, w_float,
                    w_free, w_date, w_stamp, w_moment, w_time, w_dmy, w_code, w_number, w_opaque, x_note, x_hidden, x_bits, x_zero, x_year, x_enum, x_blob, x_required, x_count, x_moment, x_fine)
                VALUES (?, 7, '0000-00-00', '2019-11-03 01:30:00', 'é  ', 'line 1\\r\\nline 2 é "q" ''s''', '\\u{1F600} \\\\ 100% ', 'ab', 2, NULL, 'x', -5, 1.50, 0.1, 0.1,
                    'about 4', '0000-00-00', '2020-02-31 00:00:00', '2020-01-02 03:04:05', '27:00:00', '1/2/2020', 'z', 7, x'00FF27', 'FAKE kept note', 'FAKE hidden', b'10101',
                    '0000-00-00 00:00:00', 1999, '', x'0001', '', 0, '2019-11-03 01:30:00', '2020-01-02 03:04:05.000100')""".replace("\\u{1F600}", "\uD83D\uDE00"), PATIENT);
        var fillers = FakePlans.fillers();
        for (int i = 0; i < fillers.size(); i++) {
            String value = i % 4 == 0 ? null : i % 4 == 1 ? "" : i % 4 == 2 ? "v" + i + " " : "\u00A0\u20AC" + i;
            database.sql("UPDATE formFakeWide SET formEdited = formEdited, " + fillers.get(i) + " = ? WHERE ID = ?", value, id);
        }
        return id;
    }

    @Test
    void shouldCopyEveryByte_whenOneAnswerChanges() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        var original = database.only(WIDE, "ID = " + id);
        var base = read(plan, id);

        var saved = save(plan, base, Map.of("w_int", Answer.of("12")), Map.of());

        var copy = database.only(WIDE, "ID = " + saved.ref().id());
        assertThat(copy).hasSizeGreaterThan(180).hasSameSizeAs(original);
        assertThat(differences(original, copy)).containsExactlyInAnyOrder("ID", "provider_no", "formEdited", "w_int", "x_sum");
        assertThat(database.rows("SELECT w_int, provider_no, x_sum, CAST(formEdited AS CHAR) AS t FROM formFakeWide WHERE ID = ?", saved.ref().id()))
                .containsExactly(row("w_int", "12", "provider_no", PROVIDER, "x_sum", "13", "t", "2026-03-04 10:20:30"));
        assertThat(database.only(WIDE, "ID = " + id)).isEqualTo(original);
        var expected = new HashMap<>(base.answers().values());
        expected.put("w_int", Answer.of("12"));
        assertThat(saved.answers().values()).isEqualTo(expected);
        assertThat(read(plan, saved.ref().id())).isEqualTo(saved);
        assertThat(database.pooledMode()).isEqualTo(database.persistence.sessionMode());
    }

    @Test
    void shouldShowStoredText_whenTypeCannotExpressIt() {
        FormPlan plan = wide();
        var answers = read(plan, legacyWideRow()).answers().values();

        assertThat(answers).containsEntry("w_latin", Answer.of("é  ")).containsEntry("w_char", Answer.of("ab")).containsEntry("w_nullflag", Answer.NULL)
                .containsEntry("w_flag", kept("2")).containsEntry("w_word", kept("x")).containsEntry("w_free", kept("about 4")).containsEntry("w_date", kept("0000-00-00"))
                .containsEntry("w_stamp", kept("2020-02-31 00:00:00")).containsEntry("w_time", Answer.of("27:00:00")).containsEntry("w_dmy", kept("1/2/2020"))
                .containsEntry("w_code", kept("z")).containsEntry("w_number", kept("7")).containsEntry("w_dec", Answer.of("1.50")).containsEntry("w_double", Answer.of("0.1")).containsEntry("w_float", Answer.of("0.1"))
                .containsEntry("w_utf4", Answer.of("\uD83D\uDE00 \\ 100% ")).containsEntry("f001", Answer.NULL).containsEntry("f002", Answer.BLANK).containsEntry("f004", Answer.of("\u00A0\u20AC3"));
    }

    @Test
    void shouldReturnValuesWithoutQuestion_forDisplay() {
        FormPlan plan = wide();
        var undisplayed = read(plan, legacyWideRow()).undisplayed();

        assertThat(undisplayed).contains(new StoredRecord.Undisplayed("x_note", "FAKE note", "FAKE kept note"), new StoredRecord.Undisplayed("x_year", null, "1999"),
                new StoredRecord.Undisplayed("x_blob", null, "[2 bytes]"), new StoredRecord.Undisplayed("x_bits", null, "21"));
        assertThat(undisplayed).extracting(StoredRecord.Undisplayed::column).doesNotContain("x_required", "w_int", "provider_no", "ID");
        // A package cannot hide what is stored.
        assertThat(undisplayed).contains(new StoredRecord.Undisplayed("x_hidden", "FAKE hidden", "FAKE hidden", false, KeptGroup.DETAILS));
        assertThat(undisplayed).contains(new StoredRecord.Undisplayed("x_zero", null, "0000-00-00 00:00:00", true, KeptGroup.ANSWERS));
    }

    @Test
    void shouldStoreEachConversion_forNewRecord() {
        FormPlan plan = wide();
        var answers = new LinkedHashMap<String, Answer>();
        answers.put("w_latin", Answer.of("na\u00EFve \u20AC "));
        answers.put("w_utf3", Answer.of("\u4E2D \"q\" 's' \\ \r\n\t"));
        answers.put("w_utf4", Answer.of("\uD83D\uDC69\u200D\u2695\uFE0F '; DROP TABLE x; --"));
        answers.put("w_char", Answer.of(" ab"));
        answers.put("w_flag", Answer.YES);
        answers.put("w_nullflag", Answer.NO);
        answers.put("w_word", Answer.YES);
        answers.put("w_int", Answer.of("-32768"));
        answers.put("w_dec", Answer.of("-999.99"));
        answers.put("w_double", Answer.of("0.1"));
        answers.put("w_float", Answer.of("36.6"));
        answers.put("w_free", Answer.of("007.50"));
        answers.put("w_date", Answer.of("2024-02-29"));
        answers.put("w_stamp", Answer.of("2024-02-29"));
        answers.put("w_moment", Answer.of("2024-02-29 09:05"));
        answers.put("w_time", Answer.of("9:05"));
        answers.put("w_dmy", Answer.of("2024-02-29"));
        answers.put("w_code", Answer.of("B"));
        answers.put("w_number", Answer.of("2"));

        var saved = save(plan, null, answers, Map.of());

        var row = database.rows("SELECT *, CAST(formEdited AS CHAR) AS t, HEX(x_enum) AS e FROM formFakeWide WHERE ID = ?", saved.ref().id()).getFirst();
        assertThat(row).containsEntry("w_latin", "na\u00EFve \u20AC ").containsEntry("w_utf3", "\u4E2D \"q\" 's' \\ \r\n\t").containsEntry("w_utf4", "\uD83D\uDC69\u200D\u2695\uFE0F '; DROP TABLE x; --")
                .containsEntry("w_char", " ab").containsEntry("w_word", "on").containsEntry("w_int", "-32768").containsEntry("w_dec", "-999.99").containsEntry("w_free", "007.50")
                .containsEntry("w_date", "2024-02-29").containsEntry("w_time", "09:05:00").containsEntry("w_dmy", "29/02/2024").containsEntry("w_code", "B").containsEntry("w_number", "2")
                .containsEntry("demographic_no", Integer.toString(PATIENT)).containsEntry("provider_no", PROVIDER).containsEntry("formCreated", "2026-03-04").containsEntry("t", "2026-03-04 10:20:30")
                .containsEntry("x_required", "").containsEntry("x_count", "0").containsEntry("x_note", null).containsEntry("f001", null).containsEntry("w_opaque", null);
        assertThat(row.get("w_stamp")).startsWith("2024-02-29 00:00:00");
        assertThat(row.get("w_moment")).startsWith("2024-02-29 09:05:00");
        assertThat(database.one("SELECT CONCAT(w_flag, w_nullflag) FROM formFakeWide WHERE ID = ?", saved.ref().id())).isEqualTo("10");
        assertThat(saved.created()).isEqualTo(LocalDate.of(2026, 3, 4).atStartOfDay());
        assertThat(saved.edited()).isEqualTo(LocalDateTime.of(2026, 3, 4, 10, 20, 30));
        assertThat(saved.answers().values()).containsEntry("w_float", Answer.of("36.6")).containsEntry("w_moment", Answer.of("2024-02-29 09:05:00")).containsEntry("w_dmy", Answer.of("2024-02-29"));
    }

    /** Each of these would be changed without a word by a server with {@code sql_mode=''}. */
    @Test
    void shouldRefuseAnswer_whenColumnCannotHoldItExactly() {
        FormPlan plan = wide();
        var base = read(plan, legacyWideRow());
        var refused = new LinkedHashMap<String, Map<Answer, Reason>>();
        refused.put("w_latin", Map.of(Answer.of("12345678901"), Reason.TOO_LONG, Answer.of("\uD83D\uDE00"), Reason.UNSUPPORTED_CHARACTER, Answer.of("\u4E2D"), Reason.UNSUPPORTED_CHARACTER));
        refused.put("w_utf3", Map.of(Answer.of("a\uD83D\uDE00"), Reason.UNSUPPORTED_CHARACTER, Answer.of("\uD83D"), Reason.UNSUPPORTED_CHARACTER, Answer.of("\u4E2D".repeat(21846)), Reason.TOO_LONG));
        refused.put("w_char", Map.of(Answer.of("abcdef"), Reason.TOO_LONG, Answer.of("ab def "), Reason.TOO_LONG));
        refused.put("w_int", Map.of(Answer.of("32768"), Reason.OUT_OF_RANGE, Answer.of("-32769"), Reason.OUT_OF_RANGE, Answer.of("1.5"), Reason.WRONG_TYPE, Answer.of("99999999999999999999"), Reason.OUT_OF_RANGE));
        refused.put("w_dec", Map.of(Answer.of("1.005"), Reason.OUT_OF_RANGE, Answer.of("1000"), Reason.OUT_OF_RANGE));
        refused.put("w_double", Map.of(Answer.of("0.12345678901234567890"), Reason.OUT_OF_RANGE));
        refused.put("w_float", Map.of(Answer.of("16777217"), Reason.OUT_OF_RANGE));
        refused.put("w_free", Map.of(Answer.of("12345678901"), Reason.TOO_LONG, Answer.of("about 5"), Reason.WRONG_TYPE));
        refused.put("w_date", Map.of(Answer.of("2023-02-29"), Reason.WRONG_TYPE, Answer.of("0000-00-00"), Reason.WRONG_TYPE, Answer.of("2023-1-1"), Reason.WRONG_TYPE));
        refused.put("w_moment", Map.of(Answer.of("2023-02-29 10:00"), Reason.WRONG_TYPE, Answer.of("2023-02-28 25:00"), Reason.WRONG_TYPE, Answer.of("soon"), Reason.WRONG_TYPE));
        refused.put("w_time", Map.of(Answer.of("24:00"), Reason.WRONG_TYPE, Answer.of("noon"), Reason.WRONG_TYPE));
        refused.put("w_code", Map.of(Answer.of("C"), Reason.NOT_AN_OPTION, Answer.of("a"), Reason.NOT_AN_OPTION));
        refused.put("w_opaque", Map.of(Answer.of("x"), Reason.NOT_AVAILABLE));

        refused.forEach((linkId, answers) -> answers.forEach((answer, reason) -> {
            for (var each : new StoredRecord[] {base, null}) {
                assertThat(refusal(plan, each, Map.of(linkId, answer)).items()).as(linkId).extracting(Item::linkId, Item::rowKey, Item::reason).containsExactly(tuple(linkId, null, reason));
            }
        }));

        assertThat(refusal(plan, base, Map.of("w_int", Answer.of("x"), "w_dec", Answer.of("1000"))).items()).hasSize(2);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeWide")).isEqualTo("1");
    }

    /** Otherwise the clinician has to find out by trying how much has to go. */
    @Test
    void shouldNameTheLimit_whenTextIsTooLong() {
        FormPlan plan = wide();
        String accents = "\u00E9".repeat(32768);

        assertThat(refusal(plan, null, Map.of("w_utf4", Answer.of(accents), "w_latin", Answer.of("12345678901"))).items()).containsExactlyInAnyOrder(
                new Item("w_utf4", null, Reason.TOO_LONG, new StoreRefusal.Size(65536, 65535, true)), new Item("w_latin", null, Reason.TOO_LONG, new StoreRefusal.Size(11, 10, false)));
        String longest = accents.substring(1) + "e";
        assertThat(database.one("SELECT w_utf4 FROM formFakeWide WHERE ID = ?", save(plan, null, Map.of("w_utf4", Answer.of(longest)), Map.of()).ref().id())).isEqualTo(longest);
    }

    /** No is an answer. The table has a No for every new row, but nobody has said it. */
    @Test
    void shouldStoreNoAnswer_whenNobodyAnsweredYesOrNo() throws Exception {
        wide();
        database.sql("ALTER TABLE formFakeWide ADD y_word char(1) DEFAULT 'N', ADD y_flag tinyint(1) DEFAULT 0, ADD y_must char(1) NOT NULL DEFAULT 'N', ADD y_count tinyint(1) NOT NULL DEFAULT 0");
        database.tables.forget();
        FormPlan plan = yesNo(null, "y_word", "y_flag");

        var untouched = save(plan, null, Map.of(), Map.of());
        var chosen = save(plan, untouched, Map.of("y_word", Answer.YES, "y_flag", Answer.NO), Map.of());
        var emptied = save(plan, chosen, Map.of("y_word", Answer.NULL, "y_flag", Answer.NULL), Map.of());

        assertThat(List.of(untouched, chosen, emptied)).extracting(record ->
                database.one("SELECT CONCAT_WS('|', COALESCE(y_word, 'NULL'), COALESCE(y_flag + 0, 'NULL')) FROM formFakeWide WHERE ID = ?", record.ref().id())).containsExactly("NULL|NULL", "Y|0", "NULL|NULL");
        for (var record : List.of(untouched, emptied)) assertThat(record.answers().values()).isEqualTo(Map.of("y_word", Answer.NULL, "y_flag", Answer.NULL));

        // A column that needs a value: the administrator reads what the package has to state, and nobody can open the form before.
        for (String required : List.of("y_must", "y_count")) {
            assertThatThrownBy(() -> database.mapped.verify(yesNo(null, required))).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> {
                assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_TYPE);
                assertThat(mismatch.getMessage()).contains(required, "unset and cleared");
            });
            FormPlan stated = yesNo("zero", required);
            database.mapped.verify(stated);
            assertThat(save(stated, null, Map.of(), Map.of()).answers().values()).isEqualTo(Map.of(required, Answer.NO));
        }
    }

    private static FormPlan yesNo(String rule, String... columns) {
        var fields = new LinkedHashMap<String, Storage.Field>();
        for (String column : columns) fields.put(column, new Storage.Field(column, column, null, List.of(), null, "Y", "N", rule, rule, null, false, Set.of(), false));
        return FakePlans.with(SamplePackage.plan("shape-map"), "ce".repeat(32), fields.keySet().stream().map(column -> FakePlans.question(column, Type.BOOLEAN)).toList(),
                new Storage(Storage.Backend.MAPPED, "fakeWide", FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null), Map.of(), fields, Map.of(), List.of(), false));
    }

    /**
     * The original page took 1/6/2026, stored it as typed, and calculated with it. The day is read, and the text stays in its column or
     * cell until this question is edited. The other texts are no day of this order, and they stay too.
     */
    @Test
    void shouldReadDateWithOneDigit_andKeepItsTextUntilItIsEdited() {
        FormPlan sample = shapes();
        database.sql("ALTER TABLE formFakeShapes ADD d_one varchar(10), ADD d_mixed varchar(10), ADD d_two varchar(10), ADD d_never varchar(10), ADD d_year varchar(10)");
        database.tables.forget();
        var fields = new LinkedHashMap<String, Storage.Field>();
        for (String column : List.of("d_one", "d_mixed", "d_two", "d_never", "d_year")) fields.put(column, oneDigit(column, column, null, List.of()));
        for (int cell = 1; cell <= 3; cell++) fields.put("d_cell" + cell, oneDigit("d_cell" + cell, null, "cells", List.of("7", "7", "" + cell)));
        var questions = new ArrayList<>(fields.keySet().stream().map(linkId -> FakePlans.question(linkId, Type.DATE)).toList());
        questions.add(FakePlans.question("remark", Type.STRING));
        fields.put("remark", FakePlans.field("remark", Codec.TEXT, null, null));
        var old = sample.storage();
        FormPlan plan = FakePlans.with(sample, "ce".repeat(32), questions, new Storage(old.backend(), old.source(), old.record(), old.children(), fields, Map.of(), List.of(), false));
        int id = legacyShape(PATIENT);
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, d_one = '1/6/2026', d_mixed = '01/6/2026', d_two = '15/06/2026', d_never = '31/2/2026', d_year = '1/6/26' WHERE ID = ?", id);
        database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) VALUES (?, 7, 7, 1, '2/6/2026'), (?, 7, 7, 2, '3/6/2026'), (?, 7, 7, 2, '4/6/2026'), (?, 7, 7, 3, '5/6/2026'), (?, 7, 7, 3, '05/06/2026')", id, id, id, id, id);

        var base = read(plan, id);
        assertThat(base.answers().values()).containsEntry("d_one", Answer.of("2026-06-01")).containsEntry("d_mixed", Answer.of("2026-06-01")).containsEntry("d_two", Answer.of("2026-06-15"))
                .containsEntry("d_never", kept("31/2/2026")).containsEntry("d_year", kept("1/6/26"))
                .containsEntry("d_cell1", Answer.of("2026-06-02")).containsEntry("d_cell2", kept("3/6/2026 | 4/6/2026")).containsEntry("d_cell3", Answer.of("2026-06-05"));
        assertThat(base.oneDigitTexts()).isEqualTo(Map.of("d_one", "1/6/2026", "d_mixed", "01/6/2026", "d_cell1", "2/6/2026", "d_cell3", "5/6/2026"));

        var other = save(plan, base, Map.of("remark", Answer.of("new")), Map.of());

        assertThat(differences(database.only(SHAPES, "ID = " + id), database.only(SHAPES, "ID = " + other.ref().id()))).containsExactlyInAnyOrder("ID", "provider_no", "formEdited", "remark");
        assertThat(childBytes(CELLS, other.ref().id())).isEqualTo(childBytes(CELLS, id)).hasSize(9);
        assertThat(other.oneDigitTexts()).isEqualTo(base.oneDigitTexts());

        var edited = save(plan, other, Map.of("d_one", Answer.of("2026-07-08"), "d_cell1", Answer.of("2026-07-09")), Map.of());

        assertThat(differences(database.only(SHAPES, "ID = " + other.ref().id()), database.only(SHAPES, "ID = " + edited.ref().id()))).contains("ID", "d_one").isSubsetOf("ID", "formEdited", "d_one");
        assertThat(database.one("SELECT d_one FROM formFakeShapes WHERE ID = ?", edited.ref().id())).isEqualTo("08/07/2026");
        assertThat(database.rows("SELECT content FROM formFakeShapeCells WHERE shape_id = ? AND page_no = 7 AND row_no = 7 ORDER BY col_no, id", edited.ref().id())).extracting(row -> row.get("content"))
                .containsExactly("09/07/2026", "3/6/2026", "4/6/2026", "5/6/2026", "05/06/2026");
        assertThat(edited.oneDigitTexts()).isEqualTo(Map.of("d_mixed", "01/6/2026", "d_cell3", "5/6/2026"));
    }

    private static Storage.Field oneDigit(String linkId, String column, String child, List<String> key) {
        return new Storage.Field(linkId, column, child, key, Codec.DATE_TEXT, null, null, null, null, "dd/MM/yyyy", false, Set.of(), false, Set.of(), true);
    }

    /** The database would take 1:2:3 as three seconds past two minutes past one. Nobody can tell whether that was meant, so the clinician is asked. */
    @Test
    void shouldRefuseTime_withoutTwoDigitsForTheMinutes() {
        FormPlan plan = wide();
        for (String text : List.of("1:2:3", "1:2", "25:00", "10")) assertThat(refusal(plan, null, Map.of("w_time", Answer.of(text))).items()).as(text).containsExactly(new Item("w_time", null, Reason.WRONG_TYPE));

        assertThat(save(plan, null, Map.of("w_time", Answer.of("1:02")), Map.of()).answers().values()).containsEntry("w_time", Answer.of("01:02:00"));
    }

    /** The driver can give a tinyint(1) as true and false. The rule of a package names the number that is stored. */
    @Test
    void shouldReadStoredNumber_forARecordThatIsArchived() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_archived tinyint(1) NOT NULL DEFAULT 0");
        database.tables.forget();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/record/readOnlyWhen", "{'column':'x_archived','not':['0']}"), directory);
        int id = legacyShape(PATIENT);

        assertThat(read(plan, id).readOnly()).isFalse();
        assertThat(save(plan, read(plan, id), Map.of("remark", Answer.of("new")), Map.of()).readOnly()).isFalse();
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, x_archived = 1 WHERE ID = ?", id);
        var archived = read(plan, id);
        assertThat(archived.readOnly()).isTrue();
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(plan, archived, Map.of("remark", Answer.of("x")), Map.of())).code()).isEqualTo(Code.READ_ONLY);
    }

    @Test
    void shouldRequireActiveStatus_forEveryArchiveColumnEvenWithoutAPackageRule() {
        var plan = shapes();
        int id = legacyShape(PATIENT);
        assertThat(read(plan, id).readOnly()).isFalse();
        database.sql("ALTER TABLE formFakeShapes ADD Archived tinyint(1), ADD import_archived_archived tinyint(1)");
        database.tables.forget();
        for (Integer[] status : new Integer[][] {{null, 0}, {0, null}, {1, 0}, {0, 1}, {0, -1}, {7, 0}}) {
            database.sql("UPDATE formFakeShapes SET formEdited = formEdited, Archived = ?, import_archived_archived = ? WHERE ID = ?", status[0], status[1], id);
            var original = read(plan, id);
            assertThat(original.readOnly()).as("direct %s, preserved %s", status[0], status[1]).isTrue();
            assertThat(database.mapped.latest(plan, PATIENT).orElseThrow()).isEqualTo(original);
            assertThat(database.commit(() -> database.mapped.lock(plan, PATIENT, original.ref()))).contains(original);
            assertThat(refusal(plan, original, Map.of("remark", Answer.of("change"))).code()).isEqualTo(Code.READ_ONLY);
        }
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, Archived = 0, import_archived_archived = 0 WHERE ID = ?", id);
        var opened = read(plan, id);
        assertThat(opened.readOnly()).isFalse();
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = 1 WHERE ID = ?", id);
        assertThat(refusal(plan, opened, Map.of("remark", Answer.of("change"))).code()).isEqualTo(Code.ALTERED);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("1");
    }

    @Test
    void shouldLeaveImportedStatusOnItsOriginalRow_andAllowNewNativeRecords() {
        var plan = shapes();
        database.sql("ALTER TABLE formFakeShapes ADD archived tinyint(1), ADD import_archived_archived tinyint(1), ADD import_archived_other varchar(10)");
        database.tables.forget();
        int id = legacyShape(PATIENT);
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, archived = 0, import_archived_archived = 0, import_archived_other = 'kept' WHERE ID = ?", id);
        var original = read(plan, id);
        var changed = save(plan, original, Map.of("remark", Answer.of("changed")), VERSION);
        var fresh = save(plan, null, Map.of("remark", Answer.of("new")), VERSION);
        assertThat(database.one("SELECT import_archived_archived + 0 FROM formFakeShapes WHERE ID = ?", id)).isEqualTo("0");
        assertThat(database.one("SELECT import_archived_other FROM formFakeShapes WHERE ID = ?", changed.ref().id())).isEqualTo("kept");
        for (var saved : List.of(changed, fresh)) {
            int key = saved.ref().id();
            assertThat(saved.readOnly()).isFalse();
            assertThat(read(plan, key).readOnly()).isFalse();
            assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes WHERE ID = ? AND archived = 0 AND import_archived_archived IS NULL", key)).isEqualTo("1");
            assertThat(save(plan, saved, Map.of("remark", Answer.of("again")), VERSION).readOnly()).isFalse();
            database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = 1 WHERE ID = ?", key);
            assertThat(read(plan, key).readOnly()).isTrue();
            database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = NULL, archived = NULL WHERE ID = ?", key);
            assertThat(read(plan, key).readOnly()).isTrue();
        }
    }

    /** Three characters for a blood pressure. The earlier programs stored "90 " here like every other answer. */
    @Test
    void shouldSaveWithoutBlanksAtTheEnd_inRealFixedLengthColumn() {
        database.table("CREATE TABLE formFakeAnnual LIKE formAnnual");
        database.grant(FakePlans.source("fakeAnnual", "formFakeAnnual", "append"));
        var record = FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null);
        FormPlan plan = FakePlans.with(SamplePackage.plan("shape-map"), "ce".repeat(32), List.of(FakePlans.question("bplTop", Type.STRING)), new Storage(Storage.Backend.MAPPED, "fakeAnnual",
                record, Map.of(), Map.of("bplTop", FakePlans.field("bplTop", Codec.TEXT, null, null)), Map.of(), List.of(), false));
        assertThat(database.one("SELECT COLUMN_TYPE FROM information_schema.COLUMNS WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = 'formFakeAnnual' AND COLUMN_NAME = 'bplTop'")).isEqualTo("char(3)");

        var sent = StoreDatabase.revision(null, new Answers(Map.of("bplTop", Answer.of("90 ")), Map.of()), Map.of(), NOW);
        var saved = database.save(database.mapped, plan, sent);

        assertThat(database.one("SELECT HEX(bplTop) FROM formFakeAnnual WHERE ID = ?", saved.ref().id())).isEqualTo("3930");
        assertThat(read(plan, saved.ref().id()).answers().values()).isEqualTo(Map.of("bplTop", Answer.of("90")));
        assertThat(database.mapped.unexplained(plan, sent, List.of(new FormBackend.Difference("bplTop", Answer.of("90 "), Answer.of("90"), true)))).isEmpty();
        assertThat(database.mapped.unexplained(plan, sent, List.of(new FormBackend.Difference("bplTop", Answer.of("90 "), Answer.of("9"), true)))).hasSize(1);
        var emptied = save(plan, saved, Map.of("bplTop", Answer.of("   ")), Map.of());
        assertThat(database.rows("SELECT bplTop FROM formFakeAnnual WHERE ID = ?", emptied.ref().id())).containsExactly(row("bplTop", ""));
    }

    /** A new date is asked for. An old zero date is a stored value: it stays until somebody enters a date. */
    @Test
    void shouldKeepZeroDate_untilItIsAnswered() {
        wide();
        database.sql("SET STATEMENT sql_mode='' FOR ALTER TABLE formFakeWide ADD w_day date NOT NULL DEFAULT '0000-00-00', ADD w_since datetime NOT NULL DEFAULT '0000-00-00 00:00:00'");
        database.tables.forget();
        FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null), FakePlans.question("w_day", Type.DATE), FakePlans.question("w_since", Type.DATE));
        var day = new Item("w_day", null, Reason.CANNOT_BE_EMPTY);
        var since = new Item("w_since", null, Reason.CANNOT_BE_EMPTY);
        assertThat(refusal(plan, null, Map.of("w_int", Answer.of("5"))).items()).containsExactlyInAnyOrder(day, since);
        int id = legacyWideRow();
        var original = database.only(WIDE, "ID = " + id);
        var base = read(plan, id);
        assertThat(base.answers().values()).containsEntry("w_day", kept("0000-00-00")).containsEntry("w_since", kept("0000-00-00 00:00:00"));

        var other = save(plan, base, Map.of("w_int", Answer.of("12")), Map.of());
        assertThat(differences(original, database.only(WIDE, "ID = " + other.ref().id()))).containsExactlyInAnyOrder("ID", "provider_no", "formEdited", "w_int", "x_sum");
        assertThat(other.answers().values()).containsEntry("w_day", kept("0000-00-00")).containsEntry("w_since", kept("0000-00-00 00:00:00"));

        for (Answer empty : List.of(Answer.NULL, Answer.BLANK)) {
            assertThat(refusal(plan, base, Map.of("w_day", empty)).items()).containsExactly(day);
            assertThat(refusal(plan, base, Map.of("w_since", empty)).items()).containsExactly(since);
        }
        var dated = save(plan, base, Map.of("w_day", Answer.of("2024-02-29")), Map.of());
        assertThat(database.rows("SELECT CAST(w_day AS CHAR) AS w_day, CAST(w_since AS CHAR) AS w_since FROM formFakeWide WHERE ID = ?", dated.ref().id()))
                .containsExactly(row("w_day", "2024-02-29", "w_since", "0000-00-00 00:00:00"));
    }

    @Test
    void shouldStampDateOfNewRecord_whenItsColumnCannotBeEmpty() {
        wide();
        database.sql("ALTER TABLE formFakeWide MODIFY formCreated date NOT NULL");
        database.tables.forget();
        FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, "w_created"), null), FakePlans.question("w_created", Type.DATE));

        var stamped = save(plan, null, Map.of("w_int", Answer.of("5")), Map.of());
        var chosen = save(plan, null, Map.of("w_created", Answer.of("2024-02-29")), Map.of());

        assertThat(List.of(stamped, chosen)).extracting(this::createdOf).containsExactly("2026-03-04", "2024-02-29");
        // The clinician has removed the date. The record must not get one that nobody entered.
        for (StoredRecord base : new StoredRecord[] {null, chosen}) for (Answer empty : List.of(Answer.NULL, Answer.BLANK)) {
            assertThat(refusal(plan, base, Map.of("w_created", empty)).items()).containsExactly(new Item("w_created", null, Reason.CANNOT_BE_EMPTY));
        }
    }

    private String createdOf(StoredRecord record) {
        return database.one("SELECT CAST(formCreated AS CHAR) FROM formFakeWide WHERE ID = ?", record.ref().id());
    }

    private StoredRecord saveOpenedOn(LocalDate day, LocalDateTime saved, FormPlan plan, StoredRecord base, Map<String, Answer> changes) {
        return database.save(database.mapped, plan, new Revision(PATIENT, base, changed(base, changes), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, saved, "save", false, "en", null, day));
    }

    /** The original programs show the day of the opening on the page and store it. It is the day of the visit, also when the note is finished after midnight. */
    @Test
    void shouldStoreDayOfOpening_whenSaveIsAfterMidnight() {
        wide();
        var day = LocalDate.of(2026, 3, 3);
        for (String item : new String[] {null, "w_created"}) {
            // Another hour each time, because two records of a patient never have the same second.
            var saved = LocalDateTime.of(2026, 3, 4, item == null ? 0 : 1, 10, 20);
            FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, item), null),
                    item == null ? new io.github.carlos_emr.carlos.form.engine.plan.Question[0] : new io.github.carlos_emr.carlos.form.engine.plan.Question[] {FakePlans.question(item, Type.DATE)});

            var record = saveOpenedOn(day, saved, plan, null, Map.of("w_int", Answer.of("5")));

            assertThat(createdOf(record)).isEqualTo("2026-03-03");
            assertThat(record.created()).isEqualTo(day.atStartOfDay());
            assertThat(record.edited()).isEqualTo(saved);
            if (item != null) assertThat(record.answers().values()).containsEntry(item, Answer.of("2026-03-03"));
            // Every later revision keeps that day, whenever its own window was opened.
            var next = saveOpenedOn(LocalDate.of(2026, 3, 9), saved.plusDays(5), plan, record, Map.of("w_int", Answer.of("6")));
            assertThat(createdOf(next)).isEqualTo("2026-03-03");
            assertThat(createdOf(saveOpenedOn(null, saved, plan, null, Map.of("w_int", Answer.of("5"))))).isEqualTo("2026-03-04");
        }
    }

    @Test
    void shouldLeaveDateOfNewRecordEmpty_whenClinicianHasRemovedIt() {
        wide();
        FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, "w_created"), null), FakePlans.question("w_created", Type.DATE));
        for (Answer removed : List.of(Answer.NULL, Answer.BLANK)) {
            var record = saveOpenedOn(LocalDate.of(2026, 3, 3), NOW, plan, null, Map.of("w_created", removed));
            assertThat(createdOf(record)).isNull();
            assertThat(record.answers().values()).containsEntry("w_created", Answer.NULL);
        }
    }

    /** A column with the time says when the record was written, not which day was on the page. */
    @Test
    void shouldStoreMomentOfSave_whenColumnOfCreationHasTheTime() {
        wide();
        FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("x_fine", "timestamp", false, false, null), null));

        var record = saveOpenedOn(LocalDate.of(2026, 3, 3), LocalDateTime.of(2026, 3, 4, 0, 10, 20), plan, null, Map.of("w_int", Answer.of("5")));

        assertThat(database.one("SELECT CAST(x_fine AS CHAR) FROM formFakeWide WHERE ID = ?", record.ref().id())).isEqualTo("2026-03-04 00:10:20.000000");
    }

    /** The page has a date for a column that also holds the time. The time stays as long as the day does. */
    @Test
    void shouldShowTheDay_andKeepTheTimeOfCreation() {
        wide();
        String time = "SELECT CAST(x_fine AS CHAR) FROM formFakeWide WHERE ID = ?";
        for (String codec : new String[] {null, "timestamp"}) {
            FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("x_fine", codec, false, false, "w_made"), null), FakePlans.question("w_made", Type.DATE));
            var base = read(plan, legacyWideRow());
            assertThat(base.answers().values()).containsEntry("w_made", Answer.of("2020-01-02"));

            var other = save(plan, base, Map.of("w_int", Answer.of("12"), "w_made", Answer.of("2020-01-02")), Map.of());
            var moved = save(plan, base, Map.of("w_made", Answer.of("2021-05-06")), Map.of());

            assertThat(List.of(other, moved)).extracting(record -> database.one(time, record.ref().id())).containsExactly("2020-01-02 03:04:05.000100", "2021-05-06 00:00:00.000000");
            // Opened before midnight and saved after it: the column has the moment of the save.
            var saved = LocalDateTime.of(2026, 3, codec == null ? 4 : 5, 0, 10, 20);
            var sent = new Revision(PATIENT, null, changed(null, Map.of("w_int", Answer.of("5"))), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, saved, "save", false, "en", null, saved.toLocalDate().minusDays(1));
            var record = database.save(database.mapped, plan, sent);
            assertThat(database.one(time, record.ref().id())).isEqualTo(saved.toLocalDate() + " 00:10:20.000000");
            var day = Answer.of(saved.toLocalDate().toString());
            assertThat(record.answers().values()).containsEntry("w_made", day);
            assertThat(unexplained(plan, sent, null, day)).isEmpty();
            assertThat(unexplained(plan, sent, null, Answer.of(saved.toLocalDate().minusDays(1).toString()))).hasSize(1);
        }
    }

    private List<FormBackend.Difference> unexplained(FormPlan plan, Revision sent, Answer before, Answer stored) {
        String linkId = plan.storage().record().created().item() != null ? plan.storage().record().created().item() : plan.storage().record().edited().item();
        return database.mapped.unexplained(plan, sent, List.of(new FormBackend.Difference(linkId, before, stored, sent.base() == null)));
    }

    /** A question that shows the time of the last change must not hold that time back. A date that the clinician has entered stays for this save. */
    @Test
    void shouldGiveEachRevisionItsOwnTime_whenAQuestionShowsIt() {
        wide();
        for (Type type : List.of(Type.STRING, Type.DATE)) {
            boolean isDay = type == Type.DATE;
            var record = new Storage.RecordColumns("ID", "demographic_no", "provider_no", true, new Storage.Moment("formCreated", "date", false, false, null),
                    new Storage.Moment("formEdited", "timestamp", true, false, "w_changed"), null, Set.of(), null);
            FormPlan plan = FakePlans.wide(record, FakePlans.question("w_changed", type));
            var base = read(plan, legacyWideRow());
            var old = Answer.of(isDay ? "2019-11-03" : "2019-11-03 01:30:00");
            assertThat(base.answers().values()).containsEntry("w_changed", old);

            var sent = new Revision(PATIENT, base, changed(base, Map.of("w_int", Answer.of("12"))), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en");
            var edited = database.save(database.mapped, plan, sent);
            var now = Answer.of(isDay ? "2026-03-04" : "2026-03-04 10:20:30");
            assertThat(savedAt(edited)).isEqualTo("2026-03-04 10:20:30");
            assertThat(edited.answers().values()).containsEntry("w_changed", now);
            // The check of the whole save accepts this one difference and no other.
            assertThat(unexplained(plan, sent, old, now)).isEmpty();
            assertThat(unexplained(plan, sent, old, Answer.of("2026-03-05"))).hasSize(1);
            assertThat(unexplained(plan, sent, Answer.of("2025-01-02"), now)).hasSize(1);

            var later = saveOpenedOn(null, NOW.plusDays(3), plan, edited, Map.of("w_int", Answer.of("13")));
            var typed = saveOpenedOn(null, NOW.plusDays(4), plan, later, Map.of("w_changed", Answer.of(isDay ? "2025-01-02" : "2025-01-02 03:04")));
            var next = saveOpenedOn(null, NOW.plusDays(5), plan, typed, Map.of("w_int", Answer.of("14")));
            assertThat(List.of(later, typed, next)).extracting(this::savedAt)
                    .containsExactly("2026-03-07 10:20:30", isDay ? "2025-01-02 00:00:00" : "2025-01-02 03:04:00", "2026-03-09 10:20:30");
        }
    }

    private String savedAt(StoredRecord record) {
        return database.one("SELECT CAST(formEdited AS CHAR) FROM formFakeWide WHERE ID = ?", record.ref().id());
    }

    @Test
    void shouldKeepAuthorOfFirstRevision_whenPackageSaysSo() {
        wide();
        database.sql("ALTER TABLE formFakeWide ADD x_first varchar(6)");
        database.tables.forget();
        var record = new Storage.RecordColumns("ID", "demographic_no", "x_first", false, new Storage.Moment("formCreated", "date", false, false, null),
                new Storage.Moment("formEdited", "timestamp", true, true, null), null, Set.of(), null);
        FormPlan plan = FakePlans.wide(record);

        var first = saveBy("000137", plan, null);
        var second = saveBy("246", plan, first);

        assertThat(List.of(first, second)).extracting(StoredRecord::author).containsExactly("000137", "000137");
        assertThat(database.one("SELECT x_first FROM formFakeWide WHERE ID = ?", second.ref().id())).isEqualTo("000137");
        assertThat(database.one("SELECT provider_no FROM native_form_ledger WHERE demographic_no = ? AND record_id = ?", PATIENT, second.ref().id())).isEqualTo("246");
    }

    private StoredRecord saveBy(String provider, FormPlan plan, StoredRecord base) {
        return database.save(database.mapped, plan, new Revision(PATIENT, base, changed(base, Map.of("w_int", Answer.of(base == null ? "5" : "6"))), AnswerPatch.NONE, Map.of(), provider, 128, null, NOW, "save", false, "en"));
    }

    /** The column of the author is a number here, as in most of the old relations. */
    @Test
    void shouldRefuseSave_whenColumnCannotHoldTheProvider() {
        FormPlan plan = wide();

        for (String provider : List.of("dr7", "7a", " 7", "")) {
            assertThat(catchThrowableOfType(StoreRefusal.class, () -> saveBy(provider, plan, null)).code()).as(provider).isEqualTo(Code.UNAVAILABLE);
        }
        assertThat(database.one("SELECT COUNT(*) FROM formFakeWide")).isEqualTo("0");
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
    }

    @Test
    void shouldKeepSpellingOfCode_untilItIsAnswered() {
        wide();
        database.sql("ALTER TABLE formFakeWide ADD w_status varchar(10)");
        database.tables.forget();
        var plain = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), null), FakePlans.question("w_status", Type.CHOICE, "High", "Low"));
        var fields = new LinkedHashMap<>(plain.storage().fields());
        fields.put("w_status", new Storage.Field("w_status", "w_status", null, List.of(), Codec.CODE, null, null, null, null, null, true, Set.of(), false));
        var storage = plain.storage();
        FormPlan plan = FakePlans.with(plain, "ca".repeat(32), List.copyOf(plain.questions().values()), new Storage(storage.backend(), storage.source(), storage.record(), storage.children(), fields, storage.columns(), storage.retained(), false));

        for (String text : List.of("hIgH", "Delayed")) {
            int id = legacyWideRow();
            database.sql("UPDATE formFakeWide SET formEdited = formEdited, w_status = ? WHERE ID = ?", text, id);
            var base = read(plan, id);
            assertThat(base.answers().values()).containsEntry("w_status", text.equals("hIgH") ? Answer.of("High") : kept(text));
            var other = save(plan, base, Map.of("w_int", Answer.of("12")), Map.of());
            assertThat(database.one("SELECT w_status FROM formFakeWide WHERE ID = ?", other.ref().id())).isEqualTo(text);
            var answered = save(plan, other, Map.of("w_status", Answer.of("Low")), Map.of());
            assertThat(database.one("SELECT w_status FROM formFakeWide WHERE ID = ?", answered.ref().id())).isEqualTo("Low");
        }
    }

    /** Without its own number the record would be record 0, and its rows would belong to every such record. */
    @Test
    void shouldRefuseSave_whenDatabaseGivesNoNumber() {
        FormPlan plan = shapes();
        database.sql("ALTER TABLE formFakeShapes MODIFY ID int(10) NOT NULL DEFAULT 0");
        database.tables.forget();

        assertThat(refusal(plan, null, Map.of("remark", Answer.of("r"), "circleSeen", Answer.YES, "edgeTop", Answer.of("x"))).code()).isIn(Code.ALTERED, Code.UNAVAILABLE);

        assertThat(shapeRows()).isEqualTo("000");
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
    }

    @Test
    void shouldRefuseWrite_withoutSuitableTransaction() {
        FormPlan plan = shapes();
        var revision = StoreDatabase.revision(null, new Answers(Map.of("remark", Answer.of("one"), "circleSeen", Answer.YES, "edgeTop", Answer.of("3")), Map.of()), VERSION, NOW);

        database.refusesOutsideOfTransaction(database.mapped, plan, revision);

        assertThat(shapeRows()).isEqualTo("000");
        assertThat(database.save(database.mapped, plan, revision).answers().values()).containsEntry("remark", Answer.of("one"));
        assertThat(shapeRows()).isEqualTo("111");
    }

    /** Number of rows in the three relations of the shapes. */
    private String shapeRows() {
        return database.one("SELECT CONCAT((SELECT COUNT(*) FROM formFakeShapes), (SELECT COUNT(*) FROM formFakeShapeMarks), (SELECT COUNT(*) FROM formFakeShapeCells))");
    }

    /** Rows that were left behind under the number that a new record gets would show up in it as if they had been written there. */
    @ParameterizedTest
    @CsvSource({"formFakeShapeMarks,010", "formFakeShapeCells,001"})
    void shouldRefuseNewRecord_whenItsNumberHasRowsAlready(String table, String left) {
        FormPlan plan = shapes();
        int next = legacyShape(PATIENT) + 1;
        database.sql("DELETE FROM formFakeShapeMarks");
        database.sql("DELETE FROM formFakeShapeCells");
        database.sql("DELETE FROM formFakeShapes");
        if (table.equals(MARKS)) database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, 'FakeShapes', 'square', 1)", next);
        else database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) VALUES (?, 9, 9, 9, 'FAKE left behind')", next);
        var orphan = database.only(table, "shape_id = " + next);

        assertThat(refusal(plan, null, Map.of("remark", Answer.of("r"))).code()).isEqualTo(Code.ALTERED);

        assertThat(shapeRows()).isEqualTo(left);
        assertThat(database.only(table, "shape_id = " + next)).isEqualTo(orphan);
    }

    /** The value of the declared column could not be read for this save, for example because the chart did not answer. */
    @Test
    void shouldKeepColumnOfBase_whenSaveHasNoValueForIt() {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/columns/layout_version/set", "'revision'"), directory);
        var base = read(plan, legacyShape(PATIENT));
        String version = "SELECT layout_version FROM formFakeShapes WHERE ID = ?";

        var kept = save(plan, base, Map.of("remark", Answer.of("one")), Map.of());
        assertThat(database.one(version, kept.ref().id())).isEqualTo("1");
        var given = save(plan, kept, Map.of("remark", Answer.of("two")), VERSION);
        assertThat(database.one(version, given.ref().id())).isEqualTo("2");
        // A new record has nothing to keep. That is a fault of the caller and must not become an empty column.
        assertThatThrownBy(() -> save(plan, null, Map.of("remark", Answer.of("new")), Map.of())).isInstanceOf(IllegalArgumentException.class);
    }

    private static final Storage.SavedPage PAGES = new Storage.SavedPage("c_page", Map.of("first", "pg1", "second", "pg2"));

    private FormPlan paged(String column) {
        wide();
        database.sql("ALTER TABLE formFakeWide ADD c_page " + column);
        database.tables.forget();
        return FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), PAGES));
    }

    private StoredRecord saveOn(FormPlan plan, StoredRecord base, String page) {
        return database.save(database.mapped, plan, new Revision(PATIENT, base, changed(base, Map.of("w_int", Answer.of("5"))), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en", page));
    }

    @Test
    void shouldKeepPageOfLastSave_inItsColumn() {
        FormPlan plan = paged("varchar(4) CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT 'pg1'");

        var created = saveOn(plan, null, "second");
        var copied = saveOn(plan, created, null);
        var moved = saveOn(plan, copied, "first");
        // A page without a code, for example one that a later release has added.
        var unnamed = saveOn(plan, saveOn(plan, null, "second"), "third");
        var preset = saveOn(plan, null, null);

        assertThat(List.of(created, copied, moved, unnamed, preset)).extracting(StoredRecord::page).containsExactly("second", "second", "first", "second", "first");
        assertThat(List.of(created, copied, moved, unnamed, preset)).extracting(record -> database.one("SELECT c_page FROM formFakeWide WHERE ID = ?", record.ref().id()))
                .containsExactly("pg2", "pg2", "pg1", "pg2", "pg1");
        assertThat(read(plan, moved.ref().id()).page()).isEqualTo("first");
        assertThat(read(plan, preset.ref().id())).isEqualTo(preset);
    }

    @Test
    void shouldNameNoPage_forOtherTextOfItsColumn() {
        FormPlan plan = paged("varchar(4) CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT NULL");
        int id = legacyWideRow();

        for (String text : new String[] {"PG1", "pg/1", "/pg1", "pg\u00E9", "/", " ", "", null}) {
            database.sql("UPDATE formFakeWide SET formEdited = formEdited, c_page = ? WHERE ID = ?", text, id);
            var base = read(plan, id);
            assertThat(base.page()).as(text).isNull();
            assertThat(base.undisplayed()).extracting(StoredRecord.Undisplayed::column).doesNotContain("c_page");
            var next = saveOn(plan, base, null);
            assertThat(next.page()).isNull();
            assertThat(database.one("SELECT n.c_page <=> b.c_page AND CAST(n.c_page AS BINARY) <=> CAST(b.c_page AS BINARY) FROM formFakeWide n JOIN formFakeWide b ON b.ID = ? WHERE n.ID = ?", id, next.ref().id())).isEqualTo("1");
        }
    }

    /** An old record can say by this code on which edition of the form it was written, so a condition has to read it. */
    @Test
    void shouldShowStoredPage_inTheQuestionThatReadsIt() {
        paged("varchar(12) CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT NULL");
        FormPlan plan = FakePlans.wide(FakePlans.wideRecord(new Storage.Moment("formCreated", "date", false, false, null), new Storage.SavedPage("c_page", PAGES.codes(), "w_page")), FakePlans.question("w_page", Type.STRING));
        for (String text : new String[] {"pg1", "edition 1998", "pg2/", "", null}) {
            int id = legacyWideRow();
            database.sql("UPDATE formFakeWide SET formEdited = formEdited, c_page = ? WHERE ID = ?", text, id);
            Answer shown = text == null ? Answer.NULL : text.isEmpty() ? Answer.BLANK : Answer.of(text);
            var base = read(plan, id);
            assertThat(base.answers().values()).containsEntry("w_page", shown);
            assertThat(base.undisplayed()).extracting(StoredRecord.Undisplayed::column).doesNotContain("c_page");

            // The answers of the save still have the last page. Turning a page is no edit of an answer.
            var moved = saveOn(plan, base, "second");
            assertThat(moved.answers().values()).containsEntry("w_page", Answer.of("pg2"));
            assertThat(unexplainedPage(plan, base, "second", shown, Answer.of("pg2"))).isEmpty();
            assertThat(unexplainedPage(plan, base, "second", shown, Answer.of("other"))).hasSize(1);

            var kept = saveOn(plan, base, "third");
            assertThat(kept.answers().values()).containsEntry("w_page", shown);
            assertThat(unexplainedPage(plan, base, "third", Answer.of("typed"), shown)).isEmpty();
            assertThat(unexplainedPage(plan, base, "third", shown, Answer.of("other"))).hasSize(1);
        }
        var first = database.save(database.mapped, plan, new Revision(PATIENT, null, new Answers(Map.of("w_int", Answer.of("5"), "w_page", Answer.of("pg2")), Map.of()), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en", "first"));
        assertThat(first.answers().values()).containsEntry("w_page", Answer.of("pg1"));
    }

    private List<FormBackend.Difference> unexplainedPage(FormPlan plan, StoredRecord base, String page, Answer sent, Answer stored) {
        var revision = new Revision(PATIENT, base, base.answers(), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en", page);
        return database.mapped.unexplained(plan, revision, List.of(new FormBackend.Difference("w_page", sent, stored, false)));
    }

    /** Earlier programs stored the address part of the page together with its slash and opened that page. The column stays as it is. */
    @ParameterizedTest
    @ValueSource(strings = {"pg2", "pg2 ", " pg2", "pg2/", " pg2/ ", "pg2///"})
    void shouldNameThePage_forCodeWithSlashesOrBlanks(String text) {
        FormPlan plan = paged("varchar(8) CHARACTER SET latin1 COLLATE latin1_swedish_ci DEFAULT NULL");
        int id = legacyWideRow();
        database.sql("UPDATE formFakeWide SET formEdited = formEdited, c_page = ? WHERE ID = ?", text, id);

        var base = read(plan, id);
        var kept = saveOn(plan, base, null);
        var moved = saveOn(plan, kept, "first");

        assertThat(List.of(base, kept, moved)).extracting(StoredRecord::page).containsExactly("second", "second", "first");
        assertThat(List.of(kept, moved)).extracting(record -> database.one("SELECT HEX(c_page) FROM formFakeWide WHERE ID = ?", record.ref().id()))
                .containsExactly(java.util.HexFormat.of().withUpperCase().formatHex(text.getBytes(java.nio.charset.StandardCharsets.US_ASCII)), "706731");
    }

    @ParameterizedTest
    @CsvSource({"varchar(2),COLUMN_TYPE", "date,COLUMN_TYPE", "int,COLUMN_TYPE", "varchar(10) AS (w_latin) VIRTUAL,COLUMN_TYPE"})
    void shouldReportMismatch_whenColumnCannotHoldThePage(String column, StorageMismatch.Reason reason) {
        FormPlan plan = paged(column);

        assertThat(catchThrowableOfType(StorageMismatch.class, () -> database.mapped.verify(plan)).reason()).isEqualTo(reason);
        database.sql("ALTER TABLE formFakeWide DROP c_page");
        database.tables.forget();
        assertThat(catchThrowableOfType(StorageMismatch.class, () -> database.mapped.verify(plan)).reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING);
    }

    @Test
    void shouldClearByDeclaredRule_whenAnswerIsRemoved() {
        FormPlan plan = wide();
        var filled = save(plan, null, Map.of("w_utf3", Answer.of("a"), "w_utf4", Answer.of("b"), "w_flag", Answer.YES, "w_nullflag", Answer.YES, "w_word", Answer.YES, "w_dec", Answer.of("1"),
                "w_date", Answer.of("2024-01-01"), "w_dmy", Answer.of("2024-01-01")), Map.of());

        var cleared = save(plan, filled, Map.of("w_utf3", Answer.NULL, "w_utf4", Answer.NULL, "w_flag", Answer.NULL, "w_nullflag", Answer.NULL, "w_word", Answer.NO, "w_dec", Answer.NULL,
                "w_date", Answer.NULL, "w_dmy", Answer.NULL), Map.of());

        assertThat(database.rows("SELECT w_utf3, w_utf4, w_flag + 0 AS w_flag, w_nullflag + 0 AS w_nullflag, w_word, w_dec, w_date, w_dmy FROM formFakeWide WHERE ID = ?", cleared.ref().id()))
                .containsExactly(row("w_utf3", "", "w_utf4", null, "w_flag", "0", "w_nullflag", null, "w_word", null, "w_dec", null, "w_date", null, "w_dmy", ""));
    }

    @Test
    void shouldTellBlankFromMissing_forText() {
        FormPlan plan = wide();
        var blank = save(plan, null, Map.of("w_utf4", Answer.of("x")), Map.of());
        assertThat(blank.answers().values()).containsEntry("w_latin", Answer.BLANK).containsEntry("w_utf3", Answer.NULL);

        var trailing = save(plan, blank, Map.of("w_utf4", Answer.of("x ")), Map.of());

        assertThat(trailing.answers().values()).containsEntry("w_utf4", Answer.of("x "));
        assertThat(database.one("SELECT HEX(w_utf4) FROM formFakeWide WHERE ID = ?", trailing.ref().id())).isEqualTo("7820");
    }

    @Test
    void shouldRollBack_whenDatabaseChangesWrittenValue() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        var original = database.only(WIDE, "ID = " + id);
        var base = read(plan, id);
        // A trigger does what a permissive server or a failing disk would do: the statement succeeds with another value.
        for (String change : List.of("w_latin = 'other'", "x_note = CONCAT(NEW.x_note, ' ')", "w_int = 13", "x_moment = NEW.x_moment + INTERVAL 1 HOUR", "w_flag = 1", "x_blob = x'0002'",
                "x_zero = '2020-01-01 00:00:00'", "f002 = NULL", "x_bits = 1")) {
            database.sql("CREATE OR REPLACE TRIGGER formFakeWide_change BEFORE INSERT ON formFakeWide FOR EACH ROW SET NEW." + change);

            var refusal = refusal(plan, base, Map.of("w_int", Answer.of("12")));

            assertThat(refusal.code()).as(change).isEqualTo(Code.ALTERED);
            assertThat(refusal.getMessage()).as(change).contains(change.substring(0, change.indexOf(' ')));
            assertThat(database.one("SELECT COUNT(*) FROM formFakeWide")).as(change).isEqualTo("1");
        }
        assertThat(database.only(WIDE, "ID = " + id)).isEqualTo(original);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
    }

    @Test
    void shouldKeepUnknownColumn_whenSchemaGrows() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        read(plan, id);
        database.sql("ALTER TABLE formFakeWide ADD COLUMN x_later varchar(20) DEFAULT 'none'");
        database.sql("UPDATE formFakeWide SET formEdited = formEdited, x_later = 'FAKE later ' WHERE ID = ?", id);

        // Opened with the columns of before. The save sees the new one and nothing is written without it.
        assertThat(refusal(plan, read(plan, id), Map.of("w_int", Answer.of("3"))).code()).isEqualTo(Code.ALTERED);
        var saved = save(plan, read(plan, id), Map.of("w_int", Answer.of("3")), Map.of());

        assertThat(database.one("SELECT x_later FROM formFakeWide WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE later ");
        assertThat(saved.undisplayed()).contains(new StoredRecord.Undisplayed("x_later", null, "FAKE later "));

        database.sql("ALTER TABLE formFakeWide DROP COLUMN x_later, DROP COLUMN x_hidden");
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(plan, id)).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(read(plan, id).answers().values()).containsEntry("w_word", kept("x"));
    }

    /** The import can keep the number of the record in OSCAR 19. It is no answer; what a form lost is one. */
    @Test
    void shouldShowOnlyTheAnswer_whenTheImportKeptTheNumberOfTheRecordToo() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        database.sql("ALTER TABLE formFakeWide ADD COLUMN import_archived_ID int(10) NULL, ADD COLUMN import_archived_extra varchar(20) NULL");
        database.sql("UPDATE formFakeWide SET formEdited = formEdited, import_archived_ID = ID, import_archived_extra = 'FAKE lost' WHERE ID = ?", id);
        database.tables.forget();

        assertThat(read(plan, id).undisplayed()).contains(new StoredRecord.Undisplayed("import_archived_extra", null, "FAKE lost"))
                .extracting(StoredRecord.Undisplayed::column).doesNotContain("import_archived_ID");
    }

    /** The names of a live relation are the only ones that become part of a statement. One has everything that could end it, the other is a number without quotes. */
    @Test
    void shouldReadAndCopy_whenLiveNameHoldsSql() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        String name = "x`; DROP TABLE formFakeWide; -- '\" ? :p";
        String quoted = "`" + name.replace("`", "``") + "`";
        database.sql("ALTER TABLE formFakeWide ADD COLUMN " + quoted + " varchar(20) DEFAULT NULL, ADD COLUMN `1e5` varchar(20) DEFAULT NULL");
        database.sql("UPDATE formFakeWide SET formEdited = formEdited, " + quoted + " = 'FAKE odd', `1e5` = 'FAKE digits' WHERE ID = ?", id);
        database.tables.forget();

        var saved = save(plan, read(plan, id), Map.of("w_int", Answer.of("3")), Map.of());

        assertThat(saved.undisplayed()).contains(new StoredRecord.Undisplayed(name, null, "FAKE odd"), new StoredRecord.Undisplayed("1e5", null, "FAKE digits"));
        assertThat(database.one("SELECT " + quoted + " FROM formFakeWide WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE odd");
        assertThat(database.one("SELECT `1e5` FROM formFakeWide WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE digits");
    }

    @Test
    void shouldReportMismatch_whenColumnOrTypeIsMissing() {
        FormPlan plan = wide();
        int id = legacyWideRow();
        database.sql("ALTER TABLE formFakeWide MODIFY w_int date DEFAULT NULL");
        database.tables.forget();
        assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_TYPE));
        // The report compares an older presentation this way, and it has to name the column.
        assertThatThrownBy(() -> database.mapped.verifyReadable(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_TYPE))
                .hasMessageContaining("w_int");
        database.sql("ALTER TABLE formFakeWide DROP COLUMN x_sum, DROP COLUMN w_int");
        database.tables.forget();
        assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING));
        assertThatThrownBy(() -> read(plan, id)).isInstanceOfSatisfying(StoreRefusal.class, refusal -> assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE));
    }

    @Test
    void shouldOnlyRead_whenRelationIsNotTransactional() throws Exception {
        database.table(FakePlans.WIDE_TABLE.replace("ENGINE=InnoDB", "ENGINE=MyISAM"));
        database.grant(FakePlans.source("fakeWide", WIDE, "append"));
        FormPlan plan = FakePlans.wide();
        var base = read(plan, legacyWideRow());

        database.mapped.verifyReadable(plan);
        assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.ENGINE));
        assertThat(refusal(plan, base, Map.of("w_int", Answer.of("3"))).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeWide")).isEqualTo("1");
    }

    @Test
    void shouldRecoverWritableWithoutCacheReset_afterTableEngineIsRepaired() throws Exception {
        database.table(FakePlans.WIDE_TABLE.replace("ENGINE=InnoDB", "ENGINE=MyISAM"));
        database.grant(FakePlans.source("fakeWide", WIDE, "append"));
        FormPlan plan = FakePlans.wide();
        var base = read(plan, legacyWideRow());

        // Read-only checks cache the non-transactional table; verify refuses writes.
        database.mapped.verifyReadable(plan);
        assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.ENGINE));
        database.mapped.verifyReadable(plan);

        // Repair the engine in MariaDB without calling database.tables.forget() or restarting.
        database.sql("ALTER TABLE formFakeWide ENGINE=InnoDB");

        database.mapped.verify(plan);
        var saved = save(plan, base, Map.of("w_int", Answer.of("3")), Map.of());
        assertThat(saved.answers().values().get("w_int")).isEqualTo(Answer.of("3"));
        assertThat(database.one("SELECT COUNT(*) FROM formFakeWide")).isEqualTo("2");
    }

    /** A save that fails later could not take back what it has written here: the marks would stay without their record. */
    @ParameterizedTest
    @CsvSource({"formFakeShapeMarks,MyISAM", "formFakeShapeMarks,Aria", "formFakeShapeMarks,VIEW", "formFakeShapeCells,MyISAM", "formFakeShapeCells,Aria", "formFakeShapeCells,VIEW"})
    void shouldOnlyRead_whenChildRelationIsNotTransactional(String table, String engine) throws Exception {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        if (engine.equals("VIEW")) {
            database.sql("RENAME TABLE " + table + " TO " + table + "Base");
            database.sql("CREATE VIEW " + table + " AS SELECT * FROM " + table + "Base");
        } else {
            database.sql("ALTER TABLE " + table + " ENGINE=" + engine);
        }
        database.tables.forget();
        try {
            var base = read(plan, id);
            assertThat(base.answers().values()).containsEntry("circleSeen", kept("2")).containsEntry("edgeTop", Answer.of("top \u4E2D "));
            database.mapped.verifyReadable(plan);
            assertThat(catchThrowableOfType(StorageMismatch.class, () -> database.mapped.verify(plan)).reason()).isEqualTo(StorageMismatch.Reason.ENGINE);
            for (StoredRecord from : new StoredRecord[] {null, base}) assertThat(refusal(plan, from, Map.of("remark", Answer.of("r"))).code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(shapeRows()).isEqualTo("154");
        } finally {
            if (engine.equals("VIEW")) {
                database.sql("DROP VIEW " + table);
                database.sql("RENAME TABLE " + table + "Base TO " + table);
            }
        }
    }

    @Test
    void shouldRefuseWrite_withoutGrant() {
        database.table(FakePlans.WIDE_TABLE);
        database.grant(FakePlans.source("fakeWide", WIDE, "none"));
        FormPlan plan = FakePlans.wide();
        assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.NOT_GRANTED));
        assertThat(refusal(plan, null, Map.of()).code()).isEqualTo(Code.UNAVAILABLE);
    }

    // ---- flags, cells, a coded column

    private FormPlan shapes() {
        database.script("/native-forms/samples/tables.sql");
        database.grant("/native-forms/samples/inventory.json");
        return SamplePackage.plan("shape-map");
    }

    /** A record that an earlier release has written, with flags and cells that it no longer understands. */
    private int legacyShape(int patient) {
        int id = database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, formCreated, formEdited, measured_on, shape_size, outline, edge_sum, area, remark, layout_version, old_label) "
                + "VALUES (?, '7', '2015-01-02', '2015-01-02 10:00:00', '0000-00-00', '9', 1, 'n/a', 'about 4', 'O''Neil \"x\"  ', '1', 'FAKE old')", patient);
        for (Object[] mark : new Object[][] {{"circle", 2}, {"square", null}, {"unknown", 1}, {"Circle", 0}}) {
            database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, 'FakeShapes', ?, ?)", id, mark[0], mark[1]);
        }
        database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, 'Other', 'circle', 1)", id);
        database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) VALUES (?, 1, 1, 1, 'top \u4E2D '), (?, 1, 1, 2, ''), (?, 9, 9, 9, 'FAKE far'), (?, 9, 9, 8, NULL)", id, id, id, id);
        return id;
    }

    private List<Map<String, String>> childBytes(String table, int owner) {
        return database.bytes(table, "shape_id = " + owner + " ORDER BY " + table + ".id").stream().map(row -> {
            var copy = new TreeMap<>(row);
            copy.remove("id");
            copy.remove("shape_id");
            return (Map<String, String>) copy;
        }).toList();
    }

    /** Some forms have a row for every tick. Time that grows with the square of the rows makes such a record look like a hanging program. */
    @Test
    void shouldReadAndSaveInTime_whenRecordHasThousandsOfCells() {
        FormPlan sample = shapes();
        var fields = new LinkedHashMap<String, Storage.Field>();
        for (int cell = 0; cell < 8000; cell++) {
            fields.put("cell" + cell, new Storage.Field("cell" + cell, null, "cells", List.of("" + cell / 400, "" + cell / 20 % 20, "" + cell % 20), Codec.TEXT, null, null, null, null, null, false, Set.of(), false));
        }
        var old = sample.storage();
        FormPlan plan = FakePlans.with(sample, "ce".repeat(32), fields.keySet().stream().map(linkId -> FakePlans.question(linkId, Type.STRING)).toList(),
                new Storage(old.backend(), old.source(), old.record(), old.children(), fields, Map.of(), List.of(), false));
        int id = legacyShape(PATIENT);
        database.sql("DELETE FROM formFakeShapeCells WHERE shape_id = ?", id);
        database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) SELECT ?, seq DIV 400, seq DIV 20 MOD 20, seq MOD 20, CONCAT('c', seq) FROM seq_0_to_7999", id);
        // Once before, so that only the work on the rows is measured.
        read(plan, id);

        var base = assertTimeout(Duration.ofSeconds(5), () -> read(plan, id));
        var saved = assertTimeout(Duration.ofSeconds(20), () -> save(plan, base, Map.of("cell7000", Answer.of("other")), Map.of()));

        assertThat(base.answers().values()).hasSize(8000).containsEntry("cell7999", Answer.of("c7999"));
        assertThat(saved.answers().values()).hasSize(8000).containsEntry("cell7000", Answer.of("other")).containsEntry("cell7001", Answer.of("c7001"));
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapeCells WHERE shape_id = ?", saved.ref().id())).isEqualTo("8000");
    }

    @Test
    void shouldCopyChildRows_whenOneAnswerOfRecordChanges() {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        var base = read(plan, id);
        assertThat(base.answers().values()).containsEntry("circleSeen", kept("2")).containsEntry("squareSeen", Answer.NULL).containsEntry("edgeTop", Answer.of("top \u4E2D "))
                .containsEntry("edgeLeft", Answer.BLANK).containsEntry("shapeSize", kept("9")).containsEntry("area", kept("about 4")).containsEntry("measuredOn", kept("0000-00-00"));
        assertThat(base.undisplayed()).extracting(StoredRecord.Undisplayed::text).containsExactlyInAnyOrder("FAKE old", "1", "0", "FAKE far", "1");
        var original = database.only(SHAPES, "ID = " + id);

        var saved = save(plan, base, Map.of("remark", Answer.of("new")), Map.of());

        assertThat(differences(original, database.only(SHAPES, "ID = " + saved.ref().id()))).containsExactlyInAnyOrder("ID", "provider_no", "formEdited", "remark");
        assertThat(childBytes(CELLS, saved.ref().id())).isEqualTo(childBytes(CELLS, id)).hasSize(4);
        var marks = childBytes(MARKS, id);
        assertThat(marks).hasSize(5);
        // Rows of another class have the same owner number by chance. They are not part of this record.
        assertThat(childBytes(MARKS, saved.ref().id())).isEqualTo(marks.subList(0, 4));
        assertThat(database.only(SHAPES, "ID = " + id)).isEqualTo(original);
    }

    @Test
    void shouldReplaceOnlyEditedChildRows_forFlagsAndCells() {
        FormPlan plan = shapes();
        var base = read(plan, legacyShape(PATIENT));

        var saved = save(plan, base, Map.of("squareSeen", Answer.YES, "edgeTop", Answer.NULL, "edgeLeft", Answer.of("left ' ")), Map.of());

        assertThat(database.rows("SELECT field_name, val FROM formFakeShapeMarks WHERE shape_id = ? ORDER BY id", saved.ref().id())).containsExactly(
                row("field_name", "circle", "val", "2"), row("field_name", "square", "val", "1"), row("field_name", "unknown", "val", "1"), row("field_name", "Circle", "val", "0"));
        assertThat(database.rows("SELECT CONCAT(page_no, row_no, col_no) AS place, content FROM formFakeShapeCells WHERE shape_id = ? ORDER BY id", saved.ref().id())).containsExactly(
                row("place", "112", "content", "left ' "), row("place", "999", "content", "FAKE far"), row("place", "998", "content", null));
        assertThat(saved.answers().values()).containsEntry("circleSeen", kept("2")).doesNotContainKey("edgeTop");

        var again = save(plan, saved, Map.of("circleSeen", Answer.NO, "edgeTop", Answer.of("back")), Map.of());
        assertThat(database.one("SELECT GROUP_CONCAT(val ORDER BY id) FROM formFakeShapeMarks WHERE shape_id = ? AND BINARY field_name = 'circle'", again.ref().id())).isEqualTo("0");
        assertThat(database.one("SELECT content FROM formFakeShapeCells WHERE shape_id = ? AND page_no = 1 AND row_no = 1 AND col_no = 1", again.ref().id())).isEqualTo("back");
    }

    @Test
    void shouldWriteNoChildRow_forUnansweredQuestions() {
        FormPlan plan = shapes();

        var saved = save(plan, null, Map.of("circleSeen", Answer.YES), VERSION);

        assertThat(database.rows("SELECT form_class, field_name, val FROM formFakeShapeMarks WHERE shape_id = ?", saved.ref().id()))
                .containsExactly(row("form_class", "FakeShapes", "field_name", "circle", "val", "1"));
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapeCells WHERE shape_id = ?", saved.ref().id())).isEqualTo("0");
        assertThat(database.rows("SELECT layout_version, outline + 0 AS outline, shape_size, edge_sum, remark, area FROM formFakeShapes WHERE ID = ?", saved.ref().id()))
                .containsExactly(row("layout_version", "2", "outline", "0", "shape_size", null, "edge_sum", "", "remark", "", "area", null));
        assertThat(saved.answers().values()).doesNotContainKeys("squareSeen", "edgeTop").containsEntry("outline", Answer.NO);
    }

    @Test
    void shouldRollBack_whenDatabaseChangesChildRow() {
        FormPlan plan = shapes();
        var base = read(plan, legacyShape(PATIENT));
        for (String[] change : new String[][] {{CELLS, "content = CONCAT(NEW.content, '.')"}, {MARKS, "val = 1"}, {MARKS, "field_name = 'square'"}}) {
            database.sql("CREATE OR REPLACE TRIGGER formFake_change BEFORE INSERT ON " + change[0] + " FOR EACH ROW SET NEW." + change[1]);
            assertThat(refusal(plan, base, Map.of("remark", Answer.of("new"))).code()).as(change[1]).isEqualTo(Code.ALTERED);
            database.sql("DROP TRIGGER formFake_change");
        }
        assertThat(database.one("SELECT CONCAT((SELECT COUNT(*) FROM formFakeShapes), (SELECT COUNT(*) FROM formFakeShapeMarks), (SELECT COUNT(*) FROM formFakeShapeCells))")).isEqualTo("154");
    }

    @Test
    void shouldUseRelationThatFits_forShortAndLongValues() {
        database.table("CREATE TABLE formFakeShapeNotes (id int NOT NULL AUTO_INCREMENT PRIMARY KEY, shape_id int NOT NULL, page_no int NOT NULL, row_no int NOT NULL, col_no int NOT NULL, "
                + "content varchar(100) DEFAULT NULL) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        database.script("/native-forms/samples/tables.sql");
        var inventory = (com.fasterxml.jackson.databind.node.ObjectNode) SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'append','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'marks':{'table':'formFakeShapeMarks','owner':'shape_id','match':{'form_class':'FakeShapes'}},'cells':{'table':'formFakeShapeCells','owner':'shape_id'},
                 'notes':{'table':'formFakeShapeNotes','owner':'shape_id'}}}]}""");
        database.grant(inventory);
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/children/cells/longer", "'notes'")
                .set("storage", "/children/notes", "{'kind':'cells','owner':'shape_id','key':['page_no','row_no','col_no'],'value':'content'}"), directory);
        String places = "SELECT CONCAT((SELECT COUNT(*) FROM formFakeShapeCells WHERE shape_id = r.ID), (SELECT COUNT(*) FROM formFakeShapeNotes WHERE shape_id = r.ID)) FROM formFakeShapes r WHERE ID = ?";

        var small = save(plan, null, Map.of("edgeTop", Answer.of("s".repeat(60))), VERSION);
        assertThat(database.one(places, small.ref().id())).isEqualTo("10");
        var large = save(plan, small, Map.of("edgeTop", Answer.of("l".repeat(61))), VERSION);
        assertThat(database.one(places, large.ref().id())).isEqualTo("01");
        assertThat(large.answers().values()).containsEntry("edgeTop", Answer.of("l".repeat(61)));
        var smaller = save(plan, large, Map.of("edgeTop", Answer.of("s")), VERSION);
        assertThat(database.one(places, smaller.ref().id())).isEqualTo("01");
        var gone = save(plan, smaller, Map.of("edgeTop", Answer.NULL), VERSION);
        assertThat(database.one(places, gone.ref().id())).isEqualTo("00");
        assertThat(refusal(plan, small, Map.of("edgeTop", Answer.of("l".repeat(101)))).items()).containsExactly(new Item("edgeTop", null, Reason.TOO_LONG, new StoreRefusal.Size(101, 100, false)));
    }

    /** Shape map whose remark is kept in the table of the original pages for texts without a column. */
    private FormPlan notes(boolean granted) throws Exception {
        database.script("/native-forms/samples/tables.sql");
        var inventory = (com.fasterxml.jackson.databind.node.ObjectNode) SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'append','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'marks':{'table':'formFakeShapeMarks','owner':'shape_id','match':{'form_class':'FakeShapes'}},'cells':{'table':'formFakeShapeCells','owner':'shape_id'},
                 'texts':{'table':'native_form_note','owner':'form_id','patient':'demographic_no','match':{'form_class':'Rourke2017'}}}}]}""");
        if (!granted) ((com.fasterxml.jackson.databind.node.ObjectNode) inventory.at("/sources/0/relations")).remove("texts");
        database.grant(inventory);
        return FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/children/texts", "{'kind':'cells','owner':'form_id','patient':'demographic_no','match':{'form_class':'Rourke2017'},"
                + "'key':['note_key'],'value':'note_text','author':'lastUpdateUser','edited':'lastUpdateDate','optional':true}").set("storage", "/fields/remark", "{'child':'texts','key':['p3_immunization'],'codec':'text'}"), directory);
    }

    /** An older release of a package can meet a relation that the site has described since. */
    @Test
    void shouldShowAndCopyRows_ofARelationThatThePackageDoesNotKnow() {
        FormPlan plan = marks("'form_class':'Other'");
        int id = legacyShape(PATIENT);
        for (Object[] row : new Object[][] {{"Other", "FAKE far", 3}, {"Other", "FAKE far", null}, {"Third", "FAKE foreign", 4}}) {
            database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, ?, ?, ?)", id, row[0], row[1], row[2]);
        }
        var base = read(plan, id);
        assertThat(base.undisplayed()).filteredOn(value -> value.column().startsWith("extra")).extracting(StoredRecord.Undisplayed::column, StoredRecord.Undisplayed::text)
                .containsExactly(tuple("extra[1].field_name", "circle"), tuple("extra[1].val", "1"), tuple("extra[2].field_name", "FAKE far"), tuple("extra[2].val", "3"), tuple("extra[3].field_name", "FAKE far"));

        var saved = save(plan, base, Map.of("remark", Answer.of("new")), VERSION);

        String marks = "SELECT CONCAT_WS('|', form_class, field_name, COALESCE(val, '-')) AS mark FROM formFakeShapeMarks WHERE shape_id = ? AND form_class <> 'Third' ORDER BY id";
        assertThat(database.rows(marks, saved.ref().id())).isEqualTo(database.rows(marks, id)).hasSize(7);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapeMarks WHERE shape_id = ? AND form_class = 'Third'", saved.ref().id())).isEqualTo("0");
        database.sql("UPDATE formFakeShapeMarks SET val = 9 WHERE shape_id = ? AND form_class = 'Other' LIMIT 1", id);
        assertThat(refusal(plan, base, Map.of("remark", Answer.of("other"))).code()).isEqualTo(Code.ALTERED);
        assertThat(save(plan, null, Map.of("remark", Answer.of("first")), VERSION).undisplayed()).noneMatch(value -> value.column().startsWith("extra"));
    }

    @Test
    void shouldCopyRowsOnce_whenTwoRelationsHaveThem() {
        FormPlan covered = marks("'form_class':'FakeShapes','field_name':'circle'");
        var base = read(covered, legacyShape(PATIENT));

        var saved = save(covered, base, Map.of("remark", Answer.of("new")), VERSION);

        String count = "SELECT COUNT(*) FROM formFakeShapeMarks WHERE form_class = 'FakeShapes' AND shape_id = ?";
        assertThat(database.one(count, saved.ref().id())).isEqualTo(database.one(count, base.ref().id())).isEqualTo("4");
        // Here nobody knows which rows the package has no place for.
        FormPlan partly = marks("");
        assertThat(catchThrowableOfType(StorageMismatch.class, () -> database.mapped.verifyReadable(partly)).reason()).isEqualTo(StorageMismatch.Reason.NOT_GRANTED);
    }

    /** The site grants the relation of the marks once more, for rows with this match. */
    private FormPlan marks(String match) {
        FormPlan plan = shapes();
        database.grant(SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'append','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'extra':{'table':'formFakeShapeMarks','owner':'shape_id','match':{%s}}}}]}""".formatted(match)));
        return plan;
    }

    private void note(String form, int patient, int record, String key, String text) {
        database.sql("INSERT INTO native_form_note (form_class, demographic_no, form_id, note_key, note_text, lastUpdateUser) VALUES (?, ?, ?, ?, ?, '7')", form, patient, record, key, text);
    }

    /** Both programs have to read what the other one wrote, and a later revision has to keep it. */
    @Test
    void shouldShareTextsWithOriginalPages_whenAnswerHasNoColumn() throws Exception {
        FormPlan plan = notes(true);
        int id = legacyShape(PATIENT);
        note("Rourke2017", PATIENT, id, "p3_immunization", "line 1\r\nline 2 \u00E9 ");
        note("Rourke2017", PATIENT, id, "p4_immunization", "FAKE other box");
        note("Other", PATIENT, id, "p3_immunization", "FAKE other form");
        note("Rourke2017", OTHER_PATIENT, id, "p4_immunization", "FAKE other patient");

        var base = read(plan, id);
        assertThat(base.answers().values()).containsEntry("remark", Answer.of("line 1\r\nline 2 \u00E9 "));
        assertThat(base.undisplayed()).extracting(StoredRecord.Undisplayed::text).contains("FAKE other box").doesNotContain("FAKE other form", "FAKE other patient");
        var unchanged = save(plan, base, Map.of("edgeTop", Answer.of("x")), VERSION);
        var edited = save(plan, unchanged, Map.of("remark", Answer.of("typed in the new form")), VERSION);

        assertThat(originalNotes(id)).isEqualTo(Map.of("p3_immunization", "line 1\r\nline 2 \u00E9 ", "p4_immunization", "FAKE other box"));
        assertThat(originalNotes(unchanged.ref().id())).isEqualTo(originalNotes(id));
        assertThat(originalNotes(edited.ref().id())).isEqualTo(Map.of("p3_immunization", "typed in the new form", "p4_immunization", "FAKE other box"));
        assertThat(database.rows("SELECT lastUpdateUser AS u, CAST(lastUpdateDate AS CHAR) AS d FROM native_form_note WHERE form_class = 'Rourke2017' AND note_key = 'p3_immunization' AND form_id = ?", edited.ref().id()))
                .containsExactly(row("u", PROVIDER, "d", "2026-03-04 10:20:30"));
    }

    /** Rows from before the original pages kept these texts have none. That is not an empty text, which somebody has cleared. */
    @Test
    void shouldTellMissingTextFromEmptyOne_whenAnswerHasNoColumn() throws Exception {
        FormPlan plan = notes(true);
        int without = legacyShape(PATIENT);
        int empty = legacyShape(PATIENT);
        note("Rourke2017", PATIENT, empty, "p3_immunization", "");

        assertThat(read(plan, without).answers().values()).doesNotContainKey("remark");
        assertThat(read(plan, empty).answers().values()).containsEntry("remark", Answer.BLANK);
        var stillWithout = save(plan, read(plan, without), Map.of("edgeTop", Answer.of("x")), VERSION);
        var stillEmpty = save(plan, read(plan, empty), Map.of("edgeTop", Answer.of("x")), VERSION);
        assertThat(originalNotes(stillWithout.ref().id())).isEmpty();
        assertThat(originalNotes(stillEmpty.ref().id())).isEqualTo(Map.of("p3_immunization", ""));
    }

    @Test
    void shouldSayUnavailable_whenSiteDoesNotGrantTheTexts() throws Exception {
        FormPlan plan = notes(false);
        int id = legacyShape(PATIENT);
        note("Rourke2017", PATIENT, id, "p3_immunization", "FAKE stored");

        assertThat(database.mapped.unavailable(plan)).containsExactly("remark");
        var base = read(plan, id);
        assertThat(base.answers().values()).doesNotContainKey("remark");
        assertThat(refusal(plan, base, Map.of("remark", Answer.of("x"))).items()).containsExactly(new Item("remark", null, Reason.NOT_AVAILABLE));
        assertThat(originalNotes(id)).isEqualTo(Map.of("p3_immunization", "FAKE stored"));
    }

    private Map<String, String> originalNotes(int id) throws Exception {
        // The statement with which the original pages read these texts.
        var notes = new LinkedHashMap<String, String>();
        database.rows("SELECT note_key, note_text FROM native_form_note WHERE form_class = 'Rourke2017' AND demographic_no = ? AND form_id = ?", PATIENT, id)
                .forEach(note -> notes.put(note.get("note_key"), note.get("note_text")));
        return notes;
    }

    @Test
    void shouldShowZero_unlessPackageDeclaresItEmpty() {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_score tinyint(4), ADD x_box tinyint(1), ADD x_declared tinyint(1)");
        database.tables.forget();
        int id = legacyShape(PATIENT);
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, x_score = 0, x_box = 0, x_declared = 0 WHERE ID = ?", id);
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/retained/-", "{'column':'x_declared','label':'Box','default':'0'}"), directory);

        assertThat(read(plan, id).undisplayed()).filteredOn(value -> value.column().startsWith("x_"))
                .containsExactly(new StoredRecord.Undisplayed("x_score", null, "0"), new StoredRecord.Undisplayed("x_box", null, "0"));
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, x_declared = 1 WHERE ID = ?", id);
        assertThat(read(plan, id).undisplayed()).contains(new StoredRecord.Undisplayed("x_declared", "Box", "1"));
    }

    /** Nobody has typed it, but it is stored, for example a name that the chart had at that time. */
    @Test
    void shouldShowColumn_thatTheSaveSets() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_name varchar(12), ADD x_sex varchar(2)");
        database.tables.forget();
        var content = SamplePackage.of("shape-map").set("storage", "/columns/x_name", "{'set':'create','value':{'slice':[{'fact':'patient.lastName'},0,12]}}")
                .set("storage", "/columns/x_sex", "{'set':'create','value':{'slice':[{'fact':'patient.sex'},0,2]}}").set("storage", "/retained/-", "{'column':'x_sex','label':'Sex','group':'details'}");
        FormPlan plan = FakePlans.compile(content, directory);
        var name = new StoredRecord.Undisplayed("x_name", null, "FAKE-One", false, KeptGroup.DETAILS);
        var sex = new StoredRecord.Undisplayed("x_sex", "Sex", "F", false, KeptGroup.DETAILS);

        // The constant 2 in layout_version is the same in every record of this package and says nothing.
        var first = save(plan, null, Map.of("remark", Answer.of("one")), Map.of("layout_version", "2", "x_name", "FAKE-One", "x_sex", "F"));
        assertThat(first.undisplayed()).containsExactly(name, sex);
        assertThat(save(plan, first, Map.of("remark", Answer.of("two")), Map.of()).undisplayed()).containsExactly(name, sex);

        // Another program has written another word there.
        assertThat(read(plan, legacyShape(PATIENT)).undisplayed()).contains(new StoredRecord.Undisplayed("layout_version", null, "1", false, KeptGroup.DETAILS));
    }

    /**
     * The value of the save is stored, also when the column or the package has another default. The default only says which value is
     * not shown, in whatever spelling the column gives it back.
     */
    @Test
    void shouldStoreValueOfTheSave_whenColumnHasAnotherDefault() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_none char(1) DEFAULT 'O', ADD x_must char(1) NOT NULL DEFAULT 'O', ADD x_word varchar(5), ADD x_sex varchar(2) DEFAULT 'O', "
                + "ADD x_size decimal(7,3), ADD x_day date, ADD x_noon datetime, ADD x_printed varchar(12), ADD x_yes varchar(5), ADD x_no tinyint(1)");
        database.tables.forget();
        var content = SamplePackage.of("shape-map").set("storage", "/columns", """
                {'layout_version': {'set':'create','value':'2'}, 'x_none': {'set':'create','value':''}, 'x_must': {'set':'create','value':''}, 'x_word': {'set':'create','value':'W'},
                 'x_sex': {'set':'create','value':{'slice':[{'fact':'patient.sex'},0,2]}}, 'x_size': {'set':'revision','value':2.5}, 'x_day': {'set':'create','value':'2001-02-03'},
                 'x_noon': {'set':'create','value':'2001-02-03'}, 'x_printed': {'set':'create','value':'2001-02-03','codec':'dateText'}, 'x_yes': {'set':'create','value':true}, 'x_no': {'set':'create','value':false}}""");
        FormPlan plan = FakePlans.compile(content, directory.resolve("constants"));
        FormPlan named = FakePlans.compile(content.set("storage", "/retained/-", "{'column':'x_word','default':'O'}").set("storage", "/retained/-", "{'column':'x_sex','default':'O'}"), directory.resolve("named"));
        var values = new HashMap<>(Map.of("layout_version", "2", "x_none", "", "x_must", "", "x_word", "W", "x_size", "2.5", "x_day", "2001-02-03", "x_noon", "2001-02-03", "x_printed", "2001-02-03", "x_yes", "true", "x_no", "false"));
        values.put("x_sex", null);
        String stored = "SELECT CONCAT_WS('|', COALESCE(x_none, 'NULL'), x_must, x_word, COALESCE(x_sex, 'NULL'), x_size, x_day, x_noon, x_printed, x_yes, x_no) FROM formFakeShapes WHERE ID = ?";

        for (FormPlan each : List.of(plan, named)) {
            var first = save(each, null, Map.of("remark", Answer.of("one")), values);
            var second = save(each, first, Map.of("remark", Answer.of("two")), Map.of("x_size", "2.5"));
            for (var record : List.of(first, second)) {
                assertThat(database.one(stored, record.ref().id())).isEqualTo("NULL||W|NULL|2.500|2001-02-03|2001-02-03 00:00:00|2001-02-03|true|0");
                // Only the package that calls another word usual shows the W.
                assertThat(record.undisplayed()).extracting(StoredRecord.Undisplayed::column, StoredRecord.Undisplayed::text)
                        .containsExactlyElementsOf(each == plan ? List.of() : List.of(tuple("x_word", "W")));
            }
        }
        // A row of another program has the defaults of the table.
        int legacy = legacyShape(PATIENT);
        assertThat(read(plan, legacy).undisplayed()).extracting(StoredRecord.Undisplayed::column).contains("x_none", "x_must", "x_sex");
        assertThat(read(named, legacy).undisplayed()).extracting(StoredRecord.Undisplayed::column).contains("x_none", "x_must").doesNotContain("x_sex");
    }

    /** Otherwise only the patient with a long name would find out, and nobody could save the form for this patient. */
    @Test
    void shouldNotOfferForm_whenColumnIsShorterThanTheTextOfThePackage() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_name varchar(60) CHARACTER SET latin1, ADD x_wide varchar(60) CHARACTER SET utf8mb4, ADD x_small tinytext CHARACTER SET utf8mb4, ADD x_free text CHARACTER SET utf8mb4");
        database.tables.forget();
        // A tinytext has 255 bytes. A character can need four of them.
        for (var column : Map.of("x_name", 60, "x_wide", 60, "x_small", 63, "x_free", 16383).entrySet()) {
            for (int more = 0; more <= 1; more++) {
                FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/columns/" + column.getKey(),
                        "{'set':'create','value':{'slice':[{'fact':'patient.lastName'},0," + (column.getValue() + more) + "]}}"), directory.resolve(column.getKey() + more));
                if (more == 0) {
                    database.mapped.verify(plan);
                    String longest = "\u00E9".repeat(column.getValue());
                    int id = save(plan, null, Map.of("remark", Answer.of("r")), Map.of("layout_version", "2", column.getKey(), longest)).ref().id();
                    assertThat(database.one("SELECT " + column.getKey() + " FROM formFakeShapes WHERE ID = ?", id)).isEqualTo(longest);
                } else {
                    assertThatThrownBy(() -> database.mapped.verify(plan)).as(column.getKey()).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> {
                        assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_TYPE);
                        assertThat(mismatch.getMessage()).contains(column.getKey());
                    });
                }
            }
        }
    }

    /** A part of the number of a person is the number of somebody else, and so is one with a question mark. An older number is not the one of this save. */
    @Test
    void shouldLeaveColumnEmpty_whenItCannotHoldANumberWhole() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_none varchar(10) CHARACTER SET latin1, ADD x_must varchar(10) CHARACTER SET latin1 NOT NULL, ADD x_first varchar(10) CHARACTER SET latin1, ADD x_name varchar(10) CHARACTER SET latin1");
        database.tables.forget();
        String hin = "'value':{'fact':'patient.hin'}}";
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/columns/x_none", "{'set':'revision'," + hin).set("storage", "/columns/x_must", "{'set':'revision'," + hin)
                .set("storage", "/columns/x_first", "{'set':'create'," + hin).set("storage", "/columns/x_name", "{'set':'create','value':{'slice':[{'fact':'patient.lastName'},0,10]}}"), directory);
        database.mapped.verify(plan);
        String stored = "SELECT CONCAT_WS('|', COALESCE(x_none, 'NULL'), x_must, COALESCE(x_first, 'NULL'), x_name) FROM formFakeShapes WHERE ID = ?";
        var fits = Map.of("layout_version", "2", "x_none", "9876543210", "x_must", "9876543210", "x_first", "9876543210", "x_name", "FAKE-\u0141");

        assertThat(database.mapped.withheld(plan, fits)).isEmpty();
        var first = save(plan, null, Map.of("remark", Answer.of("one")), fits);
        assertThat(database.one(stored, first.ref().id())).isEqualTo("9876543210|9876543210|9876543210|FAKE-?");

        for (String number : List.of("98765432101", "987654321\u0141")) {
            var later = Map.of("x_none", number, "x_must", number);
            assertThat(database.mapped.withheld(plan, later)).containsExactlyInAnyOrder("x_none", "x_must");
            assertThat(database.one(stored, save(plan, first, Map.of("remark", Answer.of(number.length() + "")), later).ref().id())).isEqualTo("NULL||9876543210|FAKE-?");
            var all = Map.of("layout_version", "2", "x_none", number, "x_must", number, "x_first", number, "x_name", "FAKE");
            assertThat(database.mapped.withheld(plan, all)).containsExactlyInAnyOrder("x_none", "x_must", "x_first");
            assertThat(database.one(stored, save(plan, null, Map.of("remark", Answer.of("new")), all).ref().id())).isEqualTo("NULL||NULL|FAKE");
        }
    }

    /** The name of a patient can have letters that an old table does not know. The chart has them, and nobody can edit this copy. */
    @Test
    void shouldSaveQuestionMark_forCharacterThatASetColumnCannotHold() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_name varchar(12) CHARACTER SET latin1");
        database.tables.forget();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/columns/x_name", "{'set':'create','value':{'slice':[{'fact':'patient.lastName'},0,12]}}"), directory);

        var saved = save(plan, null, Map.of("remark", Answer.of("r")), Map.of("layout_version", "2", "x_name", "FAKE-\u0141\u00E9\uD83D\uDE00"));

        assertThat(database.one("SELECT x_name FROM formFakeShapes WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE-?\u00E9?");
        assertThat(saved.undisplayed()).containsExactly(new StoredRecord.Undisplayed("x_name", null, "FAKE-?\u00E9?", false, KeptGroup.DETAILS));
        // What a clinician types is refused as before.
        assertThat(refusal(plan, saved, Map.of("remark", Answer.of("\u0141"))).items()).containsExactly(new Item("remark", null, Reason.UNSUPPORTED_CHARACTER));
    }

    @Test
    void shouldShowDateThatIsNone_unlessPackageDeclaresItEmpty() {
        shapes();
        database.sql("SET STATEMENT sql_mode='' FOR ALTER TABLE formFakeShapes ADD x_seen date, ADD x_moment datetime, ADD x_odd date, ADD x_fine date, ADD x_day date NOT NULL DEFAULT '0000-00-00', "
                + "ADD x_time datetime NOT NULL DEFAULT '0000-00-00 00:00:00'");
        database.tables.forget();
        int id = legacyShape(PATIENT);
        database.sql("SET STATEMENT sql_mode='ALLOW_INVALID_DATES' FOR UPDATE formFakeShapes SET formEdited = formEdited, x_seen = '0000-00-00', x_moment = '0000-00-00 00:00:00', "
                + "x_odd = '2020-02-31', x_fine = '2020-02-29' WHERE ID = ?", id);
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/retained/-", "{'column':'x_day','label':'Day','default':'0000-00-00'}")
                .set("storage", "/retained/-", "{'column':'x_time','label':'Time','default':'0000-00-00 00:00:00'}"), directory);

        assertThat(read(plan, id).undisplayed()).filteredOn(value -> value.column().startsWith("x_")).containsExactly(new StoredRecord.Undisplayed("x_seen", null, "0000-00-00", true, KeptGroup.ANSWERS),
                new StoredRecord.Undisplayed("x_moment", null, "0000-00-00 00:00:00", true, KeptGroup.ANSWERS), new StoredRecord.Undisplayed("x_odd", null, "2020-02-31", true, KeptGroup.ANSWERS),
                new StoredRecord.Undisplayed("x_fine", null, "2020-02-29"));
        // The same columns without a declaration.
        assertThat(read(SamplePackage.plan("shape-map"), id).undisplayed()).contains(new StoredRecord.Undisplayed("x_day", null, "0000-00-00", true, KeptGroup.ANSWERS),
                new StoredRecord.Undisplayed("x_time", null, "0000-00-00 00:00:00", true, KeptGroup.ANSWERS));
    }

    @Test
    void shouldShowAndCopyExtraColumn_besideCellAnswer() {
        FormPlan plan = shapes();
        database.sql("ALTER TABLE formFakeShapeCells ADD x_note varchar(20)");
        database.tables.forget();
        int id = legacyShape(PATIENT);
        database.sql("UPDATE formFakeShapeCells SET x_note = 'FAKE beside ' WHERE shape_id = ? AND page_no = 1 AND col_no = 1", id);
        var expected = new StoredRecord.Undisplayed("cells[1, 1, 1].x_note", null, "FAKE beside ");
        assertThat(read(plan, id).undisplayed()).contains(expected);

        assertThat(save(plan, read(plan, id), Map.of("edgeTop", Answer.of("other")), Map.of()).undisplayed()).contains(expected);
    }

    @Test
    void shouldNotReopenFinishedRecord_whenSubmissionMakesItReadOnly() throws Exception {
        shapes();
        database.sql("ALTER TABLE formFakeShapes ADD x_state varchar(10)");
        database.tables.forget();
        String finish = "{'submissions':{'finalise':{'complete':true,'readOnlyAfter':true}}}";
        FormPlan open = FakePlans.compile(SamplePackage.of("shape-map").set("behaviour", "/lifecycle", finish), directory.resolve("open"));
        assertThatThrownBy(() -> database.mapped.verify(open)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING));

        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("behaviour", "/lifecycle", finish).set("storage", "/record/readOnlyWhen", "{'column':'x_state','not':['draft']}")
                .set("storage", "/columns/x_state", "{'set':'revision','value':'draft'}"), directory.resolve("closed"));
        database.mapped.verify(plan);
        var draft = database.save(database.mapped, plan, finished(null, "draft", "save"));
        assertThat(draft.readOnly()).isFalse();
        // The column would say that it can still be edited.
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.save(database.mapped, plan, finished(draft, "draft", "finalise"))).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("1");

        var saved = database.save(database.mapped, plan, finished(draft, "final", "finalise"));

        assertThat(saved.readOnly()).isTrue();
        assertThat(read(plan, saved.ref().id()).readOnly()).isTrue();
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.save(database.mapped, plan, finished(saved, "draft", "save"))).code()).isEqualTo(Code.READ_ONLY);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("2");
    }

    /** The original forms sort by this moment and name the XML copy after it. A site records the same moments with and without copies. */
    @Test
    void shouldGiveEachRevisionItsOwnSecond_forOnePatient() throws Exception {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/record/edited/oncePerSecond", "true").set("storage", "/xmlArchive", "true"), directory.resolve("package"));
        for (boolean copies : new boolean[] {false, true}) {
            database.sql("DELETE FROM formFakeShapes");
            withCopies(copies, java.nio.file.Files.createDirectory(directory.resolve("copies " + copies)), () -> {
                var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
                var second = save(plan, first, Map.of("remark", Answer.of("two")), VERSION);
                var other = database.save(database.mapped, plan, new Revision(OTHER_PATIENT, null, new Answers(Map.of("remark", Answer.of("FAKE other")), Map.of()), AnswerPatch.NONE, VERSION, PROVIDER, 128, null, NOW, "save", false, "en"));
                assertThat(List.of(first, second, other)).extracting(this::editedOf).containsExactly("2026-03-04 10:20:30", "2026-03-04 10:20:31", "2026-03-04 10:20:30");
                assertThat(second.edited()).isEqualTo(LocalDateTime.of(2026, 3, 4, 10, 20, 31));

                // The clock was set back by 20 seconds after the base was saved. The next revision must still come after it.
                var afterClock = save(plan, editedAt(plan, second, "2026-03-04 10:20:50"), Map.of("remark", Answer.of("three")), VERSION);
                assertThat(editedOf(afterClock)).isEqualTo("2026-03-04 10:20:51");
                // A wrong date is not followed, and it does not hide the newer revision.
                var afterWrongDate = save(plan, editedAt(plan, afterClock, "2031-01-01 00:00:00"), Map.of("remark", Answer.of("four")), VERSION);
                // Second 51 is free in the relation again, but the copy of the revision before still has it in its name and is never written over.
                assertThat(editedOf(afterWrongDate)).isEqualTo("2026-03-04 10:20:" + (copies ? "52" : "51"));
                assertThat(database.mapped.latest(plan, PATIENT).orElseThrow().ref()).isEqualTo(afterWrongDate.ref());
                assertThat(editedOf(afterClock)).isEqualTo("2031-01-01 00:00:00");
            });
        }
    }

    private String editedOf(StoredRecord record) {
        return database.one("SELECT CAST(formEdited AS CHAR) FROM formFakeShapes WHERE ID = ?", record.ref().id());
    }

    private StoredRecord editedAt(FormPlan plan, StoredRecord record, String moment) {
        database.sql("UPDATE formFakeShapes SET formEdited = ? WHERE ID = ?", moment, record.ref().id());
        return read(plan, record.ref().id());
    }

    @Test
    void shouldWriteOneXmlCopyPerRevision_whenSiteKeepsCopies() throws Exception {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/xmlArchive", "true"), directory.resolve("package"));
        Path copies = java.nio.file.Files.createDirectory(directory.resolve("copies"));
        withCopies(false, copies, () -> save(plan, null, Map.of("remark", Answer.of("no copy")), VERSION));
        assertThat(copies).isEmptyDirectory();

        withCopies(true, copies, () -> {
            var first = save(plan, null, Map.of("remark", Answer.of("one < two & \u00E9")), VERSION);
            var second = save(plan, first, Map.of("remark", Answer.of("changed")), VERSION);
            database.transaction.executeWithoutResult(status -> {
                database.ledger.lockPatient(PATIENT);
                database.mapped.append(plan, StoreDatabase.revision(second, changed(second, Map.of("remark", Answer.of("rolled back"))), VERSION, NOW));
                status.setRollbackOnly();
            });

            // The row without a copy has the second 30.
            String name = SHAPES + "_" + PATIENT + "_202603041020";
            assertThat(copies.toFile().list()).containsExactlyInAnyOrder(name + "31.xml", name + "32.xml");
            assertThat(xml(copies.resolve(name + "31.xml"))).containsEntry("ID", "" + first.ref().id()).containsEntry("remark", "one < two & \u00E9").containsEntry("demographic_no", "" + PATIENT);
            assertThat(xml(copies.resolve(name + "32.xml"))).containsEntry("ID", "" + second.ref().id()).containsEntry("remark", "changed");
            // Every column of the row, in its order, and a NULL is not an empty text.
            for (var saved : Map.of("31.xml", first, "32.xml", second).entrySet()) {
                var row = database.rows("SELECT * FROM formFakeShapes WHERE ID = ?", saved.getValue().ref().id()).getFirst();
                assertThat(row).hasSize(13).containsValue(null).containsValue("");
                assertThat(xml(copies.resolve(name + saved.getKey()))).containsExactlyEntriesOf(row);
            }
            assertThat(List.of(first, second)).extracting(this::editedOf).containsExactly("2026-03-04 10:20:31", "2026-03-04 10:20:32");
        });
    }

    private static LocalDateTime second(int second) {
        return LocalDateTime.of(2026, 3, 4, 10, 20, second);
    }

    /** The moment of a save is the one of the application. The clock and the zone of the database say nothing about it. */
    @ParameterizedTest
    @ValueSource(strings = {"-07:30", "+12:45"})
    void shouldStoreMomentOfApplication_whenDatabaseHasAnotherZone(String zone) throws Exception {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/record/edited/oncePerSecond", "true").set("storage", "/xmlArchive", "true"), directory.resolve("package"));
        Path copies = java.nio.file.Files.createDirectory(directory.resolve("copies"));
        // The pool gives the same connection again as long as nobody else has one.
        database.commit(() -> database.persistence.em.createNativeQuery("SET SESSION time_zone = ?").setParameter(1, zone).executeUpdate());
        database.sql("SET SESSION time_zone = ?", zone);

        withCopies(true, copies, () -> {
            var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
            var second = save(plan, first, Map.of("remark", Answer.of("two")), VERSION);

            assertThat(database.commit(() -> database.persistence.em.createNativeQuery("SELECT @@SESSION.time_zone").getSingleResult())).isEqualTo(zone);
            assertThat(List.of(first, second, read(plan, second.ref().id()))).extracting(StoredRecord::edited).containsExactly(second(30), second(31), second(31));
            assertThat(List.of(first, second)).extracting(this::editedOf).containsExactly("2026-03-04 10:20:30", "2026-03-04 10:20:31");
            assertThat(database.mapped.latest(plan, PATIENT).orElseThrow().ref()).isEqualTo(second.ref());
            String name = SHAPES + "_" + PATIENT + "_202603041020";
            assertThat(copies.toFile().list()).containsExactlyInAnyOrder(name + "30.xml", name + "31.xml");
            assertThat(xml(copies.resolve(name + "31.xml")).get("formEdited")).startsWith("2026-03-04 10:20:31");
        });
    }

    /** The copy is written after the commit, as the original forms do it: a full disk must not cost the clinician the record. */
    @Test
    void shouldKeepRecord_whenXmlCopyCannotBeWritten() throws Exception {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/xmlArchive", "true"), directory.resolve("package"));
        Path missing = directory.resolve("missing");

        // The part that runs after the commit is a class of its own without a name.
        try (var log = io.github.carlos_emr.carlos.test.logging.LogCapture.forLogger(io.github.carlos_emr.carlos.form.NativeFormArchive.class.getName() + "$1")) {
            withCopies(true, missing, () -> {
                var saved = save(plan, null, Map.of("remark", Answer.of("FAKE kept")), VERSION);
                assertThat(database.one("SELECT remark FROM formFakeShapes WHERE ID = ?", saved.ref().id())).isEqualTo("FAKE kept");
                assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE native_table = ? AND record_id = ?", SHAPES, saved.ref().id())).isEqualTo("1");
            });
            assertThat(log.messages()).singleElement().asString().startsWith("Unable to archive committed native form XML").doesNotContain("" + PATIENT).doesNotContain("FAKE");
        }
        assertThat(missing).doesNotExist();
    }

    /** The name of a copy has the second of the save, so a row with another one would have no copy of its own. */
    @Test
    void shouldKeepNeitherRowNorCopy_whenDatabaseMovesTheTime() throws Exception {
        shapes();
        FormPlan plan = FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/xmlArchive", "true"), directory.resolve("package"));
        Path copies = java.nio.file.Files.createDirectory(directory.resolve("copies"));
        database.sql("CREATE OR REPLACE TRIGGER formFake_change BEFORE INSERT ON formFakeShapes FOR EACH ROW SET NEW.formEdited = NEW.formEdited + INTERVAL 1 SECOND");

        withCopies(true, copies, () -> assertThat(refusal(plan, null, Map.of("remark", Answer.of("r"))).code()).isEqualTo(Code.ALTERED));

        assertThat(copies).isEmptyDirectory();
        assertThat(shapeRows()).isEqualTo("000");
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
    }

    private interface Steps {
        void run() throws Exception;
    }

    private static void withCopies(boolean enabled, Path target, Steps steps) throws Exception {
        var properties = io.github.carlos_emr.CarlosProperties.getInstance();
        var before = new LinkedHashMap<String, String>();
        for (String name : List.of("save_as_xml", "form_record_path")) before.put(name, properties.getProperty(name));
        try {
            properties.setProperty("save_as_xml", "" + enabled);
            properties.setProperty("form_record_path", target.toString());
            steps.run();
        } finally {
            before.forEach((name, value) -> {
                if (value == null) properties.remove(name);
                else properties.setProperty(name, value);
            });
        }
    }

    /** Text of each column in a copy. */
    private static Map<String, String> xml(Path copy) throws Exception {
        var factory = javax.xml.parsers.DocumentBuilderFactory.newInstance();
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        var fields = factory.newDocumentBuilder().parse(copy.toFile()).getElementsByTagName("Row").item(0).getChildNodes();
        var row = new LinkedHashMap<String, String>();
        for (int i = 0; i < fields.getLength(); i++) if (fields.item(i) instanceof org.w3c.dom.Element field) row.put(field.getTagName(), field.hasAttribute("sqlNull") ? null : field.getTextContent());
        return row;
    }

    private static Revision finished(StoredRecord base, String state, String submission) {
        return new Revision(PATIENT, base, base == null ? new Answers(Map.of("remark", Answer.of("r")), Map.of()) : base.answers(), AnswerPatch.NONE, Map.of("layout_version", "2", "x_state", state),
                PROVIDER, 128, null, NOW, submission, submission.equals("finalise"), "en");
    }

    @Test
    void shouldTellOriginalWriter_whenEngineHasRowsOrSourceIsFrozen() throws Exception {
        FormPlan plan = shapes();
        legacyShape(PATIENT);
        assertThat(database.directory.isWrittenByEngine(SHAPES)).isFalse();
        assertThat(database.directory.isWrittenByEngine("formFakeNowhere")).isFalse();
        // Today's structured forms write the same kind of ledger row, but register no release. Their own writer must stay allowed. Being allowed to write is not enough either.
        ledgerRow(PATIENT, legacyShape(PATIENT), "MOUNTED", 0, "00".repeat(32));
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE native_table = ? AND origin = 'MOUNTED'", SHAPES)).isEqualTo("1");
        for (String mode : List.of("none", "append")) {
            database.sql("UPDATE native_form_source SET write_mode = ? WHERE source_key = 'fakeShapes'", mode);
            assertThat(database.directory.isWrittenByEngine(SHAPES)).as(mode).isFalse();
        }

        save(plan, null, Map.of("remark", Answer.of("r")), VERSION);

        assertThat(database.directory.isWrittenByEngine(SHAPES)).isTrue();
        assertThat(database.directory.isWrittenByEngine(SHAPES.toLowerCase(java.util.Locale.ROOT))).isTrue();
        // A site that takes the permission back still has the engine's records.
        database.sql("UPDATE native_form_source SET write_mode = 'none' WHERE source_key = 'fakeShapes'");
        assertThat(database.directory.isWrittenByEngine(SHAPES)).isTrue();
    }

    /** Another server has asked before, and the save does not pass through it. */
    @Test
    void shouldNoticeFirstSave_ofOtherServer() {
        FormPlan plan = shapes();
        var other = new RecordDirectoryDao(database.persistence, database.tables, database.inventory, database.revisions, database.releases, database.ledger);
        assertThat(other.isWrittenByEngine(SHAPES)).isFalse();
        save(plan, null, Map.of("remark", Answer.of("r")), VERSION);
        assertThat(other.isWrittenByEngine(SHAPES)).isTrue();
    }

    private FormPlan shapesWithOptionalCells() {
        return FakePlans.compile(SamplePackage.of("shape-map").set("storage", "/children/cells/optional", "true"), directory);
    }

    @Test
    void shouldSayUnavailable_whenGrantedRelationIsGone() throws Exception {
        shapes();
        FormPlan plan = shapesWithOptionalCells();
        int id = legacyShape(PATIENT);
        var base = read(plan, id);
        assertThat(database.mapped.unavailable(plan)).isEmpty();
        database.sql("RENAME TABLE formFakeShapeCells TO formFakeShapeCellsAway");
        try {
            // The first statement finds out that the relation is gone.
            assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(plan, id)).code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(read(plan, id).answers().values()).doesNotContainKeys("edgeTop", "edgeLeft").containsEntry("circleSeen", kept("2"));
            assertThat(database.mapped.unavailable(plan)).containsExactlyInAnyOrder("edgeTop", "edgeLeft");
            database.mapped.verifyReadable(plan);
            assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.RELATION_MISSING));
            assertThat(refusal(plan, read(plan, id), Map.of("remark", Answer.of("new"))).code()).isEqualTo(Code.UNAVAILABLE);
            // An inventory that is applied again does not turn the loss into a site that never had the relation.
            database.grant("/native-forms/samples/inventory.json");
            assertThatThrownBy(() -> database.mapped.verify(plan)).isInstanceOf(StorageMismatch.class);
        } finally {
            database.sql("RENAME TABLE formFakeShapeCellsAway TO formFakeShapeCells");
        }
        database.mapped.verify(plan);
        assertThat(read(plan, id)).isEqualTo(base);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("1");
    }

    @Test
    void shouldSaveOtherAnswers_whenSiteNeverHadRelation() throws Exception {
        database.script("/native-forms/samples/tables.sql");
        database.sql("DROP TABLE formFakeShapeCells");
        database.grant("/native-forms/samples/inventory.json");
        FormPlan plan = shapesWithOptionalCells();

        database.mapped.verify(plan);
        assertThat(database.mapped.unavailable(plan)).containsExactlyInAnyOrder("edgeTop", "edgeLeft");
        var saved = save(plan, null, Map.of("remark", Answer.of("r")), VERSION);

        assertThat(saved.answers().values()).containsEntry("remark", Answer.of("r")).doesNotContainKey("edgeTop");
        assertThat(refusal(plan, saved, Map.of("edgeTop", Answer.of("x"))).items()).containsExactly(new Item("edgeTop", null, Reason.NOT_AVAILABLE));
    }

    @Test
    void shouldKeepBothRows_whenOneCellIsStoredTwice() {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) VALUES (?, 1, 1, 1, 'second')", id);
        var base = read(plan, id);
        assertThat(base.answers().values()).containsEntry("edgeTop", kept("top \u4E2D  | second"));

        var other = save(plan, base, Map.of("remark", Answer.of("r")), Map.of());
        assertThat(childBytes(CELLS, other.ref().id())).isEqualTo(childBytes(CELLS, id));
        var edited = save(plan, other, Map.of("edgeTop", Answer.of("one")), Map.of());

        assertThat(database.rows("SELECT content FROM formFakeShapeCells WHERE shape_id = ? AND page_no = 1 AND col_no = 1", edited.ref().id())).containsExactly(row("content", "one"));
    }

    @Test
    void shouldRefuseRecord_ofAnotherPatient() {
        FormPlan plan = shapes();
        int id = legacyShape(OTHER_PATIENT);
        var ref = new RecordRef("fakeShapes", id);

        assertThat(database.mapped.read(plan, PATIENT, ref)).isEmpty();
        assertThat(database.<Object>commit(() -> database.mapped.lock(plan, PATIENT, ref))).isEqualTo(java.util.Optional.empty());
        assertThat(database.mapped.latest(plan, PATIENT)).isEmpty();
        assertThat(database.mapped.latestRef(plan, PATIENT)).isEmpty();
        assertThat(database.mapped.read(plan, OTHER_PATIENT, new RecordRef("other", id))).isEmpty();
        var theirs = database.mapped.read(plan, OTHER_PATIENT, ref).orElseThrow();
        var mixed = new Revision(PATIENT, theirs, theirs.answers(), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en");
        assertThatThrownBy(() -> database.save(database.mapped, plan, mixed)).isInstanceOf(IllegalArgumentException.class);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("1");
    }

    @Test
    void shouldRefuseEdit_whenBaseRowHasChanged() {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        var base = read(plan, id);
        database.sql("UPDATE formFakeShapeCells SET content = 'top \u4E2D' WHERE shape_id = ? AND col_no = 1", id);

        assertThat(refusal(plan, base, Map.of("remark", Answer.of("new"))).code()).isEqualTo(Code.ALTERED);
    }

    /** Neither change is visible in an answer: 2 and 3 are both no tick, and the other mark has no question. */
    @ParameterizedTest
    @ValueSource(strings = {"circle", "unknown"})
    void shouldRefuseEdit_whenRawMarkHasChanged(String mark) {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        var base = read(plan, id);
        database.sql("UPDATE formFakeShapeMarks SET val = val + 1 WHERE shape_id = ? AND form_class = 'FakeShapes' AND BINARY field_name = ?", id, mark);

        assertThat(refusal(plan, base, Map.of("remark", Answer.of("new"))).code()).isEqualTo(Code.ALTERED);
        assertThat(save(plan, read(plan, id), Map.of("remark", Answer.of("new")), Map.of()).ref().id()).isGreaterThan(id);
    }

    @Test
    void shouldPointToNewestRevision_afterEachSave() {
        FormPlan plan = shapes();
        var first = read(plan, legacyShape(PATIENT));
        assertThat(first.latest()).isTrue();
        // The clock of this save is behind the one of the base record.
        var second = database.save(database.mapped, plan, StoreDatabase.revision(first, first.answers(), VERSION, LocalDateTime.of(2010, 1, 1, 0, 0)));

        assertThat(database.mapped.latest(plan, PATIENT).orElseThrow().ref()).isEqualTo(second.ref());
        assertThat(database.mapped.latestRef(plan, PATIENT)).contains(second.ref());
        assertThat(database.mapped.newest(plan, PATIENT, first.ref())).isEqualTo(second.ref());
        assertThat(database.mapped.newest(plan, PATIENT, second.ref())).isEqualTo(second.ref());
        assertThat(read(plan, first.ref().id()).latest()).isFalse();
        assertThat(second).isEqualTo(read(plan, second.ref().id()));
        assertThat(read(plan, second.ref().id())).satisfies(record -> {
            assertThat(record.manifest()).isEqualTo(plan.manifest());
            assertThat(record.origin()).isEqualTo("unknown");
            assertThat(record.latest()).isTrue();
        });
    }

    /** The words and the marks of a record follow the program that began it. An edit here does not make it a record of this program. */
    @Test
    void shouldNameOriginOfFirstRevision_afterEdits() throws Exception {
        FormPlan plan = shapes();
        int verified = legacyShape(PATIENT);
        ledgerRow(PATIENT, verified, "OSCAR19", null, plan.manifest());
        // Answered to the words of an earlier CARLOS, so it is no record that this engine began.
        int earlier = legacyShape(PATIENT);
        ledgerRow(PATIENT, earlier, "CARLOS", null, plan.manifest());
        int plain = legacyShape(PATIENT);
        HistorySource source = database.inventory.find("fakeShapes").orElseThrow();
        var origins = new HashMap<Integer, String>();
        for (Integer id : new Integer[] {verified, earlier, plain, null}) {
            String origin = id == null ? "carlos" : id == verified ? "oscar19" : "unknown";
            var first = id == null ? save(plan, null, Map.of("remark", Answer.of("one")), VERSION) : read(plan, id);
            var second = save(plan, first, Map.of("remark", Answer.of("two")), VERSION);
            var third = save(plan, second, Map.of("remark", Answer.of("three")), VERSION);
            assertThat(first.revisionOrigin()).isEqualTo(origin);
            assertThat(List.of(first, second, third)).allSatisfy(record -> assertThat(record.beginning().isEarlierProgram()).isEqualTo(id != null));
            assertThat(List.of(second, third, read(plan, second.ref().id()), read(plan, third.ref().id()))).extracting(StoredRecord::revisionOrigin).containsOnly("carlos");
            for (StoredRecord record : List.of(first, second, third, read(plan, second.ref().id()), read(plan, third.ref().id()))) {
                assertThat(record.origin()).isEqualTo(origin);
                origins.put(record.ref().id(), origin);
            }
        }
        assertThat(database.directory.sourceRecords(source, PATIENT)).hasSize(12).allSatisfy(record -> assertThat(record.origin()).isEqualTo(origins.get(record.ref().id())));
        // A damaged row of the ledger cannot say it, and the list still shows the record.
        int damaged = legacyShape(PATIENT);
        ledgerRow(PATIENT, damaged, "MOUNTED", damaged, plan.manifest());
        assertThat(database.directory.sourceRecords(source, PATIENT)).filteredOn(record -> record.ref().id() == damaged).singleElement().extracting(RecordSummary::origin).isEqualTo("unknown");
    }

    // ---- release of the first revision

    @Test
    void shouldNameFirstRelease_throughChainOfThree() {
        FormPlan plan = shapes();
        FormPlan next = FakePlans.release("shape-map", "2.2.0", directory);

        var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
        var second = save(next, first, Map.of("remark", Answer.of("two")), VERSION);
        var third = save(next, second, Map.of("remark", Answer.of("three")), VERSION);
        var separate = save(next, null, Map.of("remark", Answer.of("other visit")), VERSION);

        assertThat(next.manifest()).isNotEqualTo(plan.manifest());
        var expected = new Beginning(plan.manifest(), "2.1.0");
        for (StoredRecord record : List.of(first, second, third)) {
            assertThat(record.beginning()).isEqualTo(expected);
            // The release that reads the record has no influence.
            assertThat(read(next, record.ref().id()).beginning()).isEqualTo(expected);
            assertThat(read(plan, record.ref().id()).beginning()).isEqualTo(expected);
        }
        assertThat(third.manifest()).isEqualTo(next.manifest());
        assertThat(read(plan, separate.ref().id()).beginning()).isEqualTo(new Beginning(next.manifest(), "2.2.0"));
    }

    @Test
    void shouldNameEarlierProgram_whenItsRecordIsEditedTwice() {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);

        var old = read(plan, id);
        var first = save(plan, old, Map.of("remark", Answer.of("one")), VERSION);
        var second = save(plan, first, Map.of("remark", Answer.of("two")), VERSION);

        assertThat(List.of(old, first, second, read(plan, first.ref().id()), read(plan, second.ref().id()))).extracting(StoredRecord::beginning).containsOnly(Beginning.EARLIER_PROGRAM);
        assertThat(second.manifest()).isEqualTo(plan.manifest());
        // A verified import has a release in the ledger too, but the earlier program wrote the row.
        ledgerRow(PATIENT, id, "OSCAR19", null, plan.manifest());
        assertThat(read(plan, id).manifest()).isEqualTo(plan.manifest());
        assertThat(read(plan, id).beginning()).isEqualTo(Beginning.EARLIER_PROGRAM);
        assertThat(read(plan, second.ref().id()).beginning()).isEqualTo(Beginning.EARLIER_PROGRAM);
    }

    @Test
    void shouldFollowOwnChart_whenChartsAreMerged() {
        FormPlan plan = shapes();
        FormPlan next = FakePlans.release("shape-map", "2.2.0", directory);
        var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
        var second = save(next, first, Map.of("remark", Answer.of("two")), VERSION);
        var third = save(next, second, Map.of("remark", Answer.of("three")), VERSION);
        // Rows of the other chart with the same numbers, as an import can bring them, and one that this chart does not have.
        ledgerRow(OTHER_PATIENT, first.ref().id(), "MOUNTED", 0, next.manifest());
        ledgerRow(OTHER_PATIENT, second.ref().id(), "MOUNTED", 0, next.manifest());
        int merge = database.sql("INSERT INTO demographic_merged (demographic_no, merged_to, deleted) VALUES (?, ?, 0)", PATIENT, OTHER_PATIENT);
        try {
            // Records of a merged chart keep their own patient number and are read under it.
            assertThat(read(plan, third.ref().id()).beginning()).isEqualTo(new Beginning(plan.manifest(), "2.1.0"));
            assertThat(database.mapped.read(plan, OTHER_PATIENT, third.ref())).isEmpty();
            var other = database.save(database.mapped, next, new Revision(OTHER_PATIENT, null, new Answers(Map.of("remark", Answer.of("FAKE other")), Map.of()), AnswerPatch.NONE, VERSION,
                    PROVIDER, 128, null, NOW, "save", false, "en"));
            assertThat(other.beginning()).isEqualTo(new Beginning(next.manifest(), "2.2.0"));
        } finally {
            database.sql("DELETE FROM demographic_merged WHERE id = ?", merge);
        }
    }

    @Test
    void shouldFollowWholeChain_whenItIsLongerThanTheServerLimit(TestReporter reporter) {
        // A recursive statement stops here without an error.
        assertThat(database.one("SELECT @@max_recursive_iterations")).isEqualTo("1000");
        FormPlan plan = shapes();
        FormPlan longitudinal = FakePlans.compile(SamplePackage.of("shape-map").set("registration", "/capture", "'longitudinal'"), directory.resolve("longitudinal"));
        for (int revisions : new int[] {1001, 5000}) {
            var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
            int start = first.ref().id();
            int last = revisions(start, revisions);
            assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ? AND record_id BETWEEN ? AND ?", PATIENT, start, last)).isEqualTo(Integer.toString(revisions));

            long begun = System.nanoTime();
            var newest = read(plan, last);
            long opened = System.nanoTime();
            assertThat(database.mapped.newest(plan, PATIENT, first.ref())).isEqualTo(newest.ref());
            long searched = System.nanoTime();
            assertThat(database.mapped.latest(longitudinal, PATIENT).orElseThrow().ref()).isEqualTo(newest.ref());
            long listed = System.nanoTime();
            reporter.publishEntry(Map.of("revisions", Integer.toString(revisions), "read, ms", ms(begun, opened), "newest, ms", ms(opened, searched), "latest of the patient, ms", ms(searched, listed)));

            assertThat(newest.beginning()).isEqualTo(new Beginning(plan.manifest(), "2.1.0"));
            assertThat(newest.latest()).isTrue();
            assertThat(read(plan, start).latest()).isFalse();
            assertThat(read(plan, last - 1).latest()).isFalse();
            var saved = save(plan, newest, Map.of("remark", Answer.of("after all")), VERSION);
            assertThat(saved.beginning()).isEqualTo(newest.beginning());
            assertThat(database.mapped.newest(plan, PATIENT, first.ref())).isEqualTo(saved.ref());
        }
    }

    @Test
    void shouldNameNoRevision_whenLedgerHasCircle() throws Exception {
        FormPlan plan = shapes();
        var first = save(plan, null, Map.of("remark", Answer.of("one")), VERSION);
        var separate = save(plan, null, Map.of("remark", Answer.of("other")), VERSION);
        int start = first.ref().id() + 10;
        database.sql("INSERT INTO formFakeShapes (ID, demographic_no, remark) VALUES (?, ?, 'first')", start, PATIENT);
        ledgerRow(PATIENT, start, "MOUNTED", first.ref().id(), plan.manifest());
        int last = revisions(start, 3);
        assertThat(database.mapped.newest(plan, PATIENT, first.ref()).id()).isEqualTo(last);

        database.sql("UPDATE native_form_ledger SET source_id = ? WHERE demographic_no = ? AND record_id = ?", last, PATIENT, start);

        for (int id : new int[] {start, start + 1, last}) {
            assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.mapped.newest(plan, PATIENT, new RecordRef("fakeShapes", id))).code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(plan, id)).code()).isEqualTo(Code.UNAVAILABLE);
        }
        // Of all records of the patient, a separate older one must not pass for the newest either.
        FormPlan longitudinal = FakePlans.compile(SamplePackage.of("shape-map").set("registration", "/capture", "'longitudinal'"), directory.resolve("longitudinal"));
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.mapped.latest(longitudinal, PATIENT)).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.mapped.newest(longitudinal, PATIENT, separate.ref())).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(database.directory.sourceRecords(database.inventory.find("fakeShapes").orElseThrow(), PATIENT)).filteredOn(record -> record.ref().id() >= start).hasSize(3).noneMatch(RecordSummary::latest);
        // Other records of the patient are not affected.
        assertThat(database.mapped.newest(plan, PATIENT, separate.ref())).isEqualTo(separate.ref());
        assertThat(read(plan, separate.ref().id())).isEqualTo(separate);
    }

    /** Adds revisions after {@code start} until the line has this many, each with a row and a ledger entry, and returns the last one. */
    private int revisions(int start, int count) {
        database.sql("INSERT INTO formFakeShapes (ID, demographic_no, provider_no, formCreated, formEdited, remark, layout_version) "
                + "SELECT ? + seq, ?, ?, '2026-03-04', '2026-03-04 10:20:30', 'edited', '2' FROM seq_1_to_" + (count - 1), start, PATIENT, PROVIDER);
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                + "SELECT 'formFakeShapes', ?, ? + seq, 'shape-map', 'legacy', UNHEX(REPEAT('cd', 32)), 'MOUNTED', 128, ?, UUID(), ? + seq - 1, UNHEX(REPEAT('ab', 32)), ? FROM seq_1_to_" + (count - 1),
                PATIENT, start, PROVIDER, start, PROVIDER);
        return start + count - 1;
    }

    private static String ms(long from, long to) {
        return Long.toString(java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(to - from));
    }

    @Test
    void shouldNotAnswerEarlierProgram_whenLedgerCannotTell() throws Exception {
        FormPlan plan = shapes();
        int id = legacyShape(PATIENT);
        // Written by the structured form of an earlier CARLOS release: the manifest is all that is known.
        ledgerRow(PATIENT, id, "MOUNTED", 0, UNREGISTERED);
        assertThat(read(plan, id).beginning()).isEqualTo(new Beginning(UNREGISTERED, null)).matches(Beginning::isEarlierProgram);
        // No release of this engine wrote it, so none is asked for to open it.
        assertThat(read(plan, id).manifest()).isNull();
        assertThat(database.directory.sourceRecords(database.inventory.find("fakeShapes").orElseThrow(), PATIENT)).filteredOn(record -> record.ref().id() == id)
                .extracting(RecordSummary::manifest, RecordSummary::formKey).containsExactly(tuple(null, null));

        int damaged = legacyShape(PATIENT);
        ledgerRow(PATIENT, damaged, "MOUNTED", damaged, plan.manifest());
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(plan, damaged)).code()).isEqualTo(Code.UNAVAILABLE);
        var unread = new StoredRecord(new RecordRef("fakeShapes", 1), PATIENT, "7", null, null, null, "unknown", new Answers(Map.of(), Map.of()), List.of(), "f", true, false, null);
        assertThatThrownBy(unread::beginning).isInstanceOf(IllegalStateException.class);
    }

    /** No test registers a release with this manifest. Releases stay in the database after a test. */
    private static final String UNREGISTERED = "5c".repeat(32);

    private void ledgerRow(int patient, int record, String origin, Integer base, String manifest) {
        boolean mounted = origin.equals("MOUNTED");
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                + "VALUES ('formFakeShapes', ?, ?, 'shape-map', 'legacy', UNHEX(?), ?, 128, ?, ?, ?, UNHEX(?), ?)", patient, record, manifest, origin, PROVIDER,
                mounted ? java.util.UUID.randomUUID().toString() : null, base, mounted ? "ab".repeat(32) : null, PROVIDER);
    }

    // ---- repeated rows

    private FormPlan visits() {
        database.table("CREATE TABLE formFakeVisits (ID int NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, provider_no varchar(6), formCreated date, formEdited timestamp NULL, "
                + "patientName varchar(120), birthDate date, visitDate date, tobaccoNever tinyint(1), tobaccoFormer tinyint(1), tobaccoCurrent tinyint(1), comfortScore int, mobilityScore int, "
                + "totalScore int, medicineChanged tinyint(1), changeNote text, contactMethod varchar(10), nextVisitWeeks decimal(4,1), comments text) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        database.table("CREATE TABLE formFakeVisitMedicines (id int NOT NULL AUTO_INCREMENT PRIMARY KEY, visit_id int NOT NULL, position int, name varchar(100), dose varchar(20), started date, "
                + "daily tinyint(1) NOT NULL DEFAULT 0, source_note varchar(50) DEFAULT NULL) ENGINE=InnoDB DEFAULT CHARSET=latin1");
        database.grant(SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeVisits','label':'FAKE','names':['FakeVisits'],'write':'append','relations':{
                 'record':{'table':'formFakeVisits','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'medicines':{'table':'formFakeVisitMedicines','owner':'visit_id'}}}]}"""));
        var fields = new StringBuilder("{");
        for (String column : List.of("patientName", "birthDate", "visitDate", "tobaccoNever", "tobaccoFormer", "tobaccoCurrent", "comfortScore", "mobilityScore", "totalScore", "medicineChanged",
                "changeNote", "contactMethod", "nextVisitWeeks", "comments")) fields.append("'%s':{'column':'%s'},".formatted(column, column));
        fields.append("""
                'medicineName':{'child':'medicines','key':['name']},'medicineDose':{'child':'medicines','key':['dose']},
                'medicineStart':{'child':'medicines','key':['started']},'medicineDaily':{'child':'medicines','key':['daily'],'unset':'zero','cleared':'zero'}}""");
        return FakePlans.compile(SamplePackage.of("visit-check").file("assets/storage.json", """
                {"format":1,"backend":"mapped","source":"fakeVisits","record":{"id":"ID","patient":"demographic_no","author":{"column":"provider_no"},
                 "created":{"column":"formCreated"},"edited":{"column":"formEdited"}},"children":{"medicines":{"kind":"rows","owner":"visit_id","order":"position","group":"medicines"}},
                 "fields":%s}""".formatted(fields.toString().replace('\'', '"')).getBytes()), directory);
    }

    private static Answers.Row medicine(String key, String name, String dose) {
        return new Answers.Row(key, Map.of("medicineName", Answer.of(name), "medicineDose", Answer.of(dose)));
    }

    private List<String> medicines(StoredRecord record) {
        return database.rows("SELECT CONCAT_WS('|', position, name, dose, daily + 0, COALESCE(source_note, '-')) AS line FROM formFakeVisitMedicines WHERE visit_id = ? ORDER BY position, id", record.ref().id())
                .stream().map(row -> row.get("line")).toList();
    }

    @Test
    void shouldKeepOrderAndKeys_forRepeatedRows() {
        FormPlan plan = visits();
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("c")), Map.of("medicines", List.of(medicine("new-1", "FAKE A", "1"), medicine("new-2", "FAKE B", "2")))));
        assertThat(medicines(first)).containsExactly("1|FAKE A|1|0|-", "2|FAKE B|2|0|-");
        database.sql("UPDATE formFakeVisitMedicines SET source_note = 'FAKE hidden ' WHERE visit_id = ? AND position = 2", first.ref().id());
        first = read(plan, first.ref().id());
        assertThat(keys(first)).isEqualTo(database.rows("SELECT id FROM formFakeVisitMedicines WHERE visit_id = ? ORDER BY position", first.ref().id()).stream().map(row -> row.get("id")).toList());
        assertThat(first.undisplayed()).containsExactly(new StoredRecord.Undisplayed("medicines[" + keys(first).get(1) + "].source_note", null, "FAKE hidden "));

        var rows = first.answers().rows().get("medicines");
        var second = save(plan, first, new Answers(first.answers().values(), Map.of("medicines", List.of(rows.get(1), medicine("new-1", "FAKE C", "3")))));

        assertThat(medicines(second)).containsExactly("2|FAKE B|2|0|FAKE hidden ", "3|FAKE C|3|0|-");
        assertThat(keys(second)).hasSize(2).doesNotContainAnyElementsOf(keys(first));
        assertThat(medicines(first)).hasSize(2);

        var turned = second.answers().rows().get("medicines");
        var third = save(plan, second, new Answers(second.answers().values(), Map.of("medicines", List.of(turned.get(1), turned.get(0)))));
        assertThat(medicines(third)).containsExactly("1|FAKE C|3|0|-", "2|FAKE B|2|0|FAKE hidden ");
        var none = save(plan, third, new Answers(third.answers().values(), Map.of("medicines", List.of())));
        assertThat(medicines(none)).isEmpty();
    }

    /** The comparison after a save, with what the database really stores in the row of a flag that nobody has touched. */
    @Test
    void shouldExplainAnUntouchedFlag_inNewAndAddedRows() {
        FormPlan plan = visits();
        var answers = new Answers(Map.of("comments", Answer.of("c")), Map.of("medicines", List.of(medicine("new-1", "FAKE A", "1"))));
        var first = save(plan, null, answers);
        Answer stored = first.answers().rows().get("medicines").getFirst().values().get("medicineDaily");
        assertThat(stored).isEqualTo(Answer.NO);
        var revision = StoreDatabase.revision(null, answers, Map.of(), NOW);
        var untouched = new FormBackend.Difference("medicineDaily", null, stored, true);
        var ticked = new FormBackend.Difference("medicineDaily", Answer.YES, stored, true);
        var other = new FormBackend.Difference("medicineDaily", null, Answer.YES, true);
        assertThat(database.mapped.unexplained(plan, revision, List.of(untouched, ticked, other))).containsExactly(ticked, other);

        var row = first.answers().rows().get("medicines").getFirst();
        var second = save(plan, first, new Answers(first.answers().values(), Map.of("medicines", List.of(row, medicine("new-2", "FAKE B", "2")))));
        assertThat(second.answers().rows().get("medicines")).extracting(each -> each.values().get("medicineDaily")).containsExactly(Answer.NO, Answer.NO);
        // The clinician has emptied the text of a copied row, so a text that is still there is not explained by anything.
        var kept = new FormBackend.Difference("medicineDose", Answer.NULL, Answer.of("1"), false);
        assertThat(database.mapped.unexplained(plan, StoreDatabase.revision(first, first.answers(), Map.of(), NOW), List.of(untouched, kept))).containsExactly(kept);
    }

    /** The database gives a column its own default when the package leaves it out. */
    @Test
    void shouldKnowTheDefault_ofALiveColumn() {
        database.table("CREATE TABLE formFakeDefaults (ID int NOT NULL AUTO_INCREMENT PRIMARY KEY, a int NOT NULL DEFAULT 0, b varchar(20) DEFAULT 'FAKE it''s', c int DEFAULT NULL, "
                + "d int NOT NULL, e datetime DEFAULT current_timestamp(), f decimal(4,1) NOT NULL DEFAULT -1.5, g varchar(5) NOT NULL DEFAULT '') ENGINE=InnoDB DEFAULT CHARSET=utf8mb4");
        var columns = database.tables.find("formFakeDefaults").orElseThrow().columns();
        assertThat(columns.values().stream().map(column -> column.name() + "=" + column.initial().isKnown() + ":" + column.initial().text())).containsExactly("ID=true:null", "a=true:0",
                "b=true:FAKE it's", "c=true:null", "d=true:null", "e=false:null", "f=true:-1.5", "g=true:");
        assertThat(columns.get("d").defaulted()).isFalse();
        assertThat(columns.get("c").defaulted()).isFalse();
    }

    /** What a window does that stays open: it moves, removes and adds rows, saves, and edits one of them with the keys of that save. */
    @Test
    void shouldEditTheRowThatIsMeant_afterReorderDeleteAndAdd() {
        FormPlan plan = visits();
        for (boolean numbered : new boolean[] {true, false}) {
            // Without a number of their own the rows are told apart by their position.
            if (!numbered) database.sql("ALTER TABLE formFakeVisitMedicines DROP COLUMN id, ADD UNIQUE KEY place (visit_id, position)");
            var first = save(plan, null, new Answers(Map.of("comments", Answer.of("c")),
                    Map.of("medicines", List.of(medicine("new-1", "FAKE A", "1"), medicine("new-2", "FAKE B", "2"), medicine("new-3", "FAKE C", "3")))));
            var rows = first.answers().rows().get("medicines");

            var second = save(plan, first, new Answers(first.answers().values(), Map.of("medicines", List.of(rows.get(2), medicine("new-4", "FAKE D", "4"), rows.get(0)))));
            assertThat(lines(second)).containsExactly("FAKE C|3", "FAKE D|4", "FAKE A|1");
            assertThat(keys(second)).hasSize(3).doesNotHaveDuplicates().doesNotContainAnyElementsOf(keys(first));

            // A window that still has the keys of the first revision cannot reach any row.
            for (var old : rows) {
                assertThatThrownBy(() -> save(plan, second, new Answers(second.answers().values(), Map.of("medicines", List.of(old))))).isInstanceOf(IllegalArgumentException.class)
                        .hasMessage("Unknown or repeated row in medicines");
            }
            var edited = second.answers().rows().get("medicines");
            var third = save(plan, second, new Answers(second.answers().values(), Map.of("medicines", List.of(edited.get(0), edited.get(1), dose(edited.get(2), "1.5")))));
            var fourth = save(plan, third, Map.of("comments", Answer.of("only this")), Map.of());

            assertThat(lines(third)).containsExactly("FAKE C|3", "FAKE D|4", "FAKE A|1.5");
            assertThat(lines(fourth)).isEqualTo(lines(third));
            assertThat(keys(fourth)).doesNotContainAnyElementsOf(keys(third));
            assertThat(lines(first)).containsExactly("FAKE A|1", "FAKE B|2", "FAKE C|3");
        }
    }

    private static Answers.Row dose(Answers.Row row, String dose) {
        var values = new HashMap<>(row.values());
        values.put("medicineDose", Answer.of(dose));
        return new Answers.Row(row.key(), values);
    }

    private List<String> lines(StoredRecord record) {
        return database.rows("SELECT CONCAT(name, '|', dose) AS line FROM formFakeVisitMedicines WHERE visit_id = ? ORDER BY position", record.ref().id()).stream().map(row -> row.get("line")).toList();
    }

    private static List<String> keys(StoredRecord record) {
        return record.answers().rows().get("medicines").stream().map(Answers.Row::key).toList();
    }

    @Test
    void shouldRefuseRevision_whenRowsOrAnswersAreMissing() {
        FormPlan plan = visits();
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("c")), Map.of("medicines", List.of(medicine("new-1", "FAKE A", "1")))));
        var values = first.answers().values();
        var fewer = new HashMap<>(values);
        fewer.remove("comments");

        assertThatThrownBy(() -> save(plan, first, new Answers(values, Map.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, new Answers(fewer, first.answers().rows()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, new Answers(values, Map.of("medicines", List.of(medicine("9", "x", "1")))))).isInstanceOf(IllegalArgumentException.class);
        var tooLong = new Answers(values, Map.of("medicines", List.of(medicine("new-1", "FAKE", "d".repeat(21)))));
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(plan, first, tooLong)).items()).containsExactly(new Item("medicineDose", "new-1", Reason.TOO_LONG, new StoreRefusal.Size(21, 20, false)));
    }

    // ---- helpers

    private StoredRecord read(FormPlan plan, int id) {
        return database.mapped.read(plan, PATIENT, new RecordRef(plan.storage().source(), id)).orElseThrow();
    }

    private static Answer kept(String text) {
        return new Answer(State.UNREPRESENTED, text);
    }

    private static Answers changed(StoredRecord base, Map<String, Answer> changes) {
        if (base == null) return new Answers(changes, Map.of());
        var values = new LinkedHashMap<>(base.answers().values());
        values.putAll(changes);
        return new Answers(values, base.answers().rows());
    }

    private StoredRecord save(FormPlan plan, StoredRecord base, Map<String, Answer> changes, Map<String, String> columns) {
        return database.save(database.mapped, plan, StoreDatabase.revision(base, changed(base, changes), columns, NOW));
    }

    private StoredRecord save(FormPlan plan, StoredRecord base, Answers answers) {
        return database.save(database.mapped, plan, StoreDatabase.revision(base, answers, Map.of(), NOW));
    }

    private StoreRefusal refusal(FormPlan plan, StoredRecord base, Map<String, Answer> changes) {
        var refusal = catchThrowableOfType(StoreRefusal.class, () -> save(plan, base, changes, VERSION));
        assertThat(refusal).as(changes.keySet().toString()).isNotNull();
        return refusal;
    }

    private static List<String> differences(Map<String, String> one, Map<String, String> other) {
        return one.keySet().stream().filter(name -> !java.util.Objects.equals(one.get(name), other.get(name))).collect(Collectors.toCollection(ArrayList::new));
    }

    private static Map<String, String> row(String... pairs) {
        var row = new LinkedHashMap<String, String>();
        for (int i = 0; i < pairs.length; i += 2) row.put(pairs[i], pairs[i + 1]);
        return row;
    }
}
