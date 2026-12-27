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

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.KeptGroup;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** A FAKE source that is not written any more, its continuation in the engine tables, and the one list of both. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.TRADITIONAL})
class ContinuedStoreIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30);

    @Parameter
    String mode;
    private static final com.fasterxml.jackson.databind.ObjectMapper JSON = new com.fasterxml.jackson.databind.ObjectMapper();
    @TempDir
    Path directory;
    private StoreDatabase database;
    private FormPlan plan;
    private int old;
    private int last;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
        database.script("/native-forms/samples/tables.sql");
        old = row(PATIENT, "2015-01-02 10:00:00", "FAKE first");
        database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (?, 'FakeShapes', 'circle', 2), (?, 'FakeShapes', 'gone', 1)", old, old);
        row(OTHER_PATIENT, "2016-01-02 10:00:00", "FAKE other");
        last = row(PATIENT, "2014-01-02 10:00:00", "FAKE second");
        database.grant(inventory("frozen"));
        plan = FakePlans.compile(SamplePackage.of("shape-map").continued(), directory);
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.close();
    }

    private static ObjectNode inventory(String write) {
        return (ObjectNode) SamplePackage.parse("""
                {'format':1,'sources':[{'key':'fakeShapes','label':'FAKE','names':['FakeShapes'],'write':'%s','relations':{
                 'record':{'table':'formFakeShapes','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'marks':{'table':'formFakeShapeMarks','owner':'shape_id','match':{'form_class':'FakeShapes'}},'cells':{'table':'formFakeShapeCells','owner':'shape_id'}}}]}""".formatted(write));
    }

    private int row(int patient, String edited, String remark) {
        return database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, formCreated, formEdited, remark, area, old_label) VALUES (?, '7', '2014-01-01', ?, ?, 'about 4', 'FAKE old')",
                patient, edited, remark);
    }

    private StoredRecord read(int id) {
        return database.continued.read(plan, PATIENT, new RecordRef("fakeShapes", id)).orElseThrow();
    }

    private StoredRecord save(StoredRecord base, Map<String, Answer> changes, LocalDateTime time) {
        var values = new LinkedHashMap<String, Answer>(base == null ? Map.of() : base.answers().values());
        values.putAll(changes);
        return database.save(database.continued, plan, StoreDatabase.revision(base, new Answers(values, Map.of()), Map.of(), time));
    }

    private List<Object> source() {
        return List.of(database.bytes("formFakeShapes", "1 = 1 ORDER BY ID"), database.bytes("formFakeShapeMarks", "1 = 1 ORDER BY id"), database.bytes("formFakeShapeCells", "1 = 1 ORDER BY id"));
    }

    @Test
    void shouldCompareCompletedContinuations_withoutInferringCompletionOfTheFrozenRow() {
        var base = read(old);
        var first = database.save(database.continued, plan, new Revision(PATIENT, base, base.answers(), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", true, "en"));
        var values = new LinkedHashMap<>(first.answers().values());
        values.put("remark", Answer.of("FAKE corrected"));
        var second = database.save(database.continued, plan, new Revision(PATIENT, first, new Answers(values, Map.of()), AnswerPatch.NONE,
                Map.of(), PROVIDER, 128, null, NOW.plusDays(1), "save", true, "en"));

        assertThat(database.continued.amended(plan, base)).isFalse();
        assertThat(database.continued.amended(plan, read(first.ref().id()))).isFalse();
        assertThat(database.continued.amended(plan, read(second.ref().id()))).isTrue();
    }

    @Test
    void shouldContinueRecord_withoutWritingItsSource() throws Exception {
        database.continued.verify(plan);
        var before = source();
        var base = read(old);
        assertThat(base.latest()).isTrue();
        assertThat(base.answers().values()).containsEntry("circleSeen", new Answer(State.UNREPRESENTED, "2")).containsEntry("remark", Answer.of("FAKE first"));

        var first = save(base, Map.of("remark", Answer.of("edited")), NOW);
        var second = save(first, Map.of("circleSeen", Answer.YES), NOW.plusDays(1));

        assertThat(source()).isEqualTo(before);
        assertThat(first.ref()).isEqualTo(new RecordRef("fakeShapes", last + 1));
        assertThat(second.ref()).isEqualTo(new RecordRef("fakeShapes", last + 2));
        assertThat(first.answers().values()).containsEntry("circleSeen", new Answer(State.UNREPRESENTED, "2")).containsEntry("area", new Answer(State.UNREPRESENTED, "about 4"));
        assertThat(first.undisplayed()).extracting(StoredRecord.Undisplayed::text).containsExactlyInAnyOrder("FAKE old", "1");
        assertThat(first.created()).isEqualTo(LocalDateTime.of(2014, 1, 1, 0, 0));
        assertThat(read(old).latest()).isFalse();
        assertThat(read(last + 1).latest()).isFalse();
        assertThat(read(last + 2)).isEqualTo(second);
        assertThat(database.continued.newest(plan, PATIENT, base.ref())).isEqualTo(second.ref());
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow()).isEqualTo(second);
        assertThat(database.continued.latestRef(plan, PATIENT)).contains(second.ref());
        assertThat(database.rows("SELECT native_table, record_id, source_id, form_key FROM native_form_ledger WHERE demographic_no = ? ORDER BY record_id", PATIENT).toString())
                .isEqualTo("[{native_table=formFakeShapes, record_id=%d, source_id=%d, form_key=shape-map}, {native_table=formFakeShapes, record_id=%d, source_id=%d, form_key=shape-map}]"
                        .formatted(last + 1, old, last + 2, last + 1));
        assertThat(database.rows("SELECT source_key, source_record_id FROM native_form_instance WHERE demographic_no = ?", PATIENT).toString())
                .isEqualTo("[{source_key=fakeShapes, source_record_id=" + old + "}]");
    }

    @Test
    void shouldProtectArchivedSources_beforeAndAfterAContinuation() {
        database.sql("ALTER TABLE formFakeShapes ADD import_archived_archived tinyint(1)");
        database.tables.forget();
        assertThat(read(old).readOnly()).isTrue();
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = 1 WHERE ID = ?", old);
        var archived = read(old);
        assertThat(database.continued.latest(plan, PATIENT)).contains(archived);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(archived, Map.of("remark", Answer.of("edited")), NOW)).code()).isEqualTo(Code.READ_ONLY);

        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = 0 WHERE ID = ?", old);
        var first = save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        assertThat(read(first.ref().id()).readOnly()).isFalse();
        assertThat(database.one("SELECT snapshot FROM native_form_revision WHERE source_record_id = ? AND source_key = 'fakeShapes'", first.ref().id()))
                .doesNotContain("import_archived_archived");
        database.sql("UPDATE formFakeShapes SET formEdited = formEdited, import_archived_archived = 7 WHERE ID = ?", old);
        var latest = database.continued.latest(plan, PATIENT).orElseThrow();
        assertThat(latest.readOnly()).isTrue();
        assertThat(read(first.ref().id())).isEqualTo(latest);
        assertThat(database.commit(() -> database.continued.lock(plan, PATIENT, first.ref()))).contains(latest);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(first, Map.of("remark", Answer.of("again")), NOW.plusDays(1))).code()).isEqualTo(Code.READ_ONLY);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
        var fresh = save(null, Map.of("remark", Answer.of("new")), NOW.plusDays(1));
        assertThat(read(fresh.ref().id()).readOnly()).isFalse();
    }

    @Test
    void shouldRefuseWrite_withoutSuitableTransaction() {
        var before = source();
        var base = read(old);
        var values = new LinkedHashMap<>(base.answers().values());
        values.put("remark", Answer.of("edited"));
        var revision = StoreDatabase.revision(base, new Answers(values, Map.of()), Map.of(), NOW);

        database.refusesOutsideOfTransaction(database.continued, plan, revision);

        assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
        assertThat(source()).isEqualTo(before);
        assertThat(database.save(database.continued, plan, revision).answers().values()).containsEntry("remark", Answer.of("edited"));
        assertThat(source()).isEqualTo(before);
    }

    @Test
    void shouldCarryEveryValue_whenRecordContinues() throws Exception {
        database.sql("ALTER TABLE formFakeShapes ADD x_hidden varchar(20), ADD x_score tinyint, ADD x_blob varbinary(5), ADD x_blank varchar(5), ADD x_null int, ADD x_day date");
        database.sql("SET STATEMENT sql_mode='' FOR UPDATE formFakeShapes SET formEdited = formEdited, layout_version = '1', x_hidden = 'FAKE hidden ', x_score = 0, x_blob = x'0001', x_blank = '', x_day = '0000-00-00' WHERE ID = ?", old);
        database.sql("INSERT INTO formFakeShapeCells (shape_id, page_no, row_no, col_no, content) VALUES (?, 9, 9, 9, 'FAKE far'), (?, 1, 1, 1, 'one'), (?, 1, 1, 1, 'two')", old, old, old);
        // The columns were there when the record was opened. A column that comes later is a change of the record and is refused.
        database.tables.forget();
        plan = FakePlans.compile(SamplePackage.of("shape-map").continued()
                .set("storage", "/retained/-", "{'column':'layout_version','group':'details'}").set("storage", "/retained/-", "{'column':'x_hidden','label':'Hidden','group':'details'}"), directory.resolve("hidden"));

        var first = save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        var second = save(first, Map.of("remark", Answer.of("again")), NOW.plusDays(1));

        // Expected values come from the source row by plain SQL. Only questions, number and patient are missing from the list.
        var expected = database.rows("SELECT provider_no, CAST(formEdited AS CHAR) AS formEdited, CAST(formCreated AS CHAR) AS formCreated, layout_version, old_label, x_hidden, "
                + "CAST(x_score AS CHAR) AS x_score, HEX(x_blob) AS x_blob, x_blank, x_null, CAST(x_day AS CHAR) AS x_day FROM formFakeShapes WHERE ID = ?", old).getFirst();
        for (StoredRecord record : List.of(first, second)) {
            var kept = new LinkedHashMap<String, String>();
            JSON.readTree(database.one("SELECT snapshot FROM native_form_revision WHERE source_record_id = ? AND source_key = 'fakeShapes'", record.ref().id())).get("retained")
                    .forEach(value -> kept.merge(value.get("column").textValue(), value.get("text").isNull() ? "NULL" : value.get("text").textValue(), (one, other) -> one + "+" + other));
            expected.forEach((column, text) -> assertThat(kept).as(column).containsEntry(column, text == null ? "NULL" : text));
            assertThat(kept).containsEntry("cells[9, 9, 9]", "FAKE far").containsEntry("cells[1, 1, 1]", "one+two").containsEntry("marks[gone]", "1");
            assertThat(record.answers().values()).containsEntry("edgeTop", new Answer(State.UNREPRESENTED, "one | two"));
            assertThat(record.undisplayed()).extracting(StoredRecord.Undisplayed::text).containsExactlyInAnyOrder("FAKE old", "FAKE hidden ", "0", "[2 bytes]", "0000-00-00", "1", "FAKE far", "1");
            assertThat(record.undisplayed()).filteredOn(value -> value.group() == KeptGroup.DETAILS).containsExactly(new StoredRecord.Undisplayed("layout_version", null, "1", false, KeptGroup.DETAILS),
                    new StoredRecord.Undisplayed("x_hidden", "Hidden", "FAKE hidden ", false, KeptGroup.DETAILS));
        }
    }

    @Test
    void shouldRefuseContinuation_whenGrantedRelationIsGone() {
        plan = FakePlans.compile(SamplePackage.of("shape-map").continued().set("storage", "/children/cells/optional", "true"), directory.resolve("optional"));
        database.sql("RENAME TABLE formFakeShapeCells TO formFakeShapeCellsAway");
        database.tables.forget();
        try {
            assertThat(database.continued.unavailable(plan)).containsExactlyInAnyOrder("edgeTop", "edgeLeft");
            var base = read(old);
            assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(base, Map.of("remark", Answer.of("edited")), NOW)).code()).isEqualTo(Code.UNAVAILABLE);
            assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
        } finally {
            database.sql("RENAME TABLE formFakeShapeCellsAway TO formFakeShapeCells");
        }
    }

    @Test
    void shouldKeepOriginalWriterAway_fromFrozenSource() {
        // Nothing has been continued yet: one more original row would already close the form for everybody.
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
        assertThat(database.directory.isWrittenByEngine("formFakeShapes")).isTrue();
        assertThat(database.directory.isWrittenByEngine("FORMFAKESHAPES")).isTrue();
        assertThat(database.directory.isWrittenByEngine("formFakeShapeMarks")).isFalse();
    }

    @Test
    void shouldNameBeginning_throughFrozenSource() throws Exception {
        var first = save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        var second = save(first, Map.of("remark", Answer.of("again")), NOW.plusDays(1));
        assertThat(List.of(read(old), first, second, read(second.ref().id()))).extracting(StoredRecord::beginning).containsOnly(StoredRecord.Beginning.EARLIER_PROGRAM);

        // The words and the marks of a record follow the program that began it, also after an edit.
        assertThat(List.of(read(old), first, second, read(second.ref().id()))).extracting(StoredRecord::origin).containsOnly("unknown");
        assertThat(List.of(read(old), first, second, read(second.ref().id()))).extracting(StoredRecord::revisionOrigin).containsExactly("unknown", "carlos", "carlos", "carlos");
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, lastUpdateUser) "
                + "VALUES ('formFakeShapes', ?, ?, 'shape-map', 'legacy', UNHEX(?), 'OSCAR19', 128, '7', '7')", PATIENT, old, plan.manifest());
        assertThat(List.of(read(old), read(first.ref().id()), read(second.ref().id()))).extracting(StoredRecord::origin).containsOnly("oscar19");
        assertThat(List.of(read(old), read(first.ref().id()))).extracting(StoredRecord::revisionOrigin).containsExactly("oscar19", "carlos");
        var listed = database.directory.sourceRecords(database.directory.source("fakeShapes").orElseThrow(), PATIENT);
        assertThat(listed).filteredOn(record -> record.ref().id() != last).hasSize(3).extracting(RecordSummary::origin).containsOnly("oscar19");

        var started = save(null, Map.of("remark", Answer.of("new")), NOW);
        assertThat(List.of(started, read(started.ref().id()))).extracting(StoredRecord::origin).containsOnly("carlos");
        assertThat(save(started, Map.of("remark", Answer.of("newer")), NOW.plusDays(1)).beginning()).isEqualTo(new StoredRecord.Beginning(plan.manifest(), "2.1.0"));

        // This engine wrote the row before the site froze the source.
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                + "VALUES ('formFakeShapes', ?, ?, 'shape-map', 'legacy', UNHEX(?), 'MOUNTED', 128, '7', UUID(), 0, UNHEX(REPEAT('ab', 32)), '7')", PATIENT, last, plan.manifest());
        var continued = save(read(last), Map.of("remark", Answer.of("edited")), NOW.plusDays(2));
        assertThat(continued.beginning()).isEqualTo(new StoredRecord.Beginning(plan.manifest(), "2.1.0"));
        assertThat(read(continued.ref().id()).beginning()).isEqualTo(continued.beginning());
    }

    @Test
    void shouldGiveNothing_toAnotherPatient() {
        var base = read(old);
        var continued = save(base, Map.of("remark", Answer.of("edited")), NOW);
        var before = List.of(source(), database.bytes("native_form_revision", "demographic_no = " + PATIENT), database.bytes("native_form_instance", "demographic_no = " + PATIENT));

        for (var record : List.of(base, continued)) {
            assertThat(database.continued.read(plan, OTHER_PATIENT, record.ref())).isEmpty();
            assertThat(database.commit(() -> database.continued.lock(plan, OTHER_PATIENT, record.ref()))).isEmpty();
            assertThat(database.continued.newest(plan, OTHER_PATIENT, record.ref())).isEqualTo(record.ref());
            // The record of one patient under the number of another.
            var stolen = new Revision(OTHER_PATIENT, record, new Answers(record.answers().values(), record.answers().rows()), AnswerPatch.NONE, Map.of(), StoreDatabase.PROVIDER, 128, null, NOW, "save", false, "en");
            assertThatThrownBy(() -> database.save(database.continued, plan, stolen)).isInstanceOf(RuntimeException.class);
        }
        assertThat(database.continued.latest(plan, OTHER_PATIENT).orElseThrow().answers().values()).containsEntry("remark", Answer.of("FAKE other"));

        assertThat(List.of(source(), database.bytes("native_form_revision", "demographic_no = " + PATIENT), database.bytes("native_form_instance", "demographic_no = " + PATIENT))).isEqualTo(before);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", OTHER_PATIENT)).isEqualTo("0");
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", OTHER_PATIENT)).isEqualTo("0");
    }

    /** No save makes such a record. Somebody has moved one of the two rows with a statement of his own. */
    @Test
    void shouldRefuseRecord_thatContinuesAnotherChart() throws Exception {
        var first = save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        String other = database.one("SELECT ID FROM formFakeShapes WHERE demographic_no = ?", OTHER_PATIENT);
        database.sql("UPDATE native_form_instance SET source_record_id = ? WHERE demographic_no = ?", other, PATIENT);

        var refusal = catchThrowableOfType(StoreRefusal.class, () -> read(first.ref().id()));
        assertThat(refusal.code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(refusal).hasMessageContaining("in another chart");
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.continued.latest(plan, PATIENT)).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.commit(() -> database.continued.lock(plan, PATIENT, first.ref()))).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(first, Map.of("remark", Answer.of("again")), NOW.plusDays(1))).code()).isEqualTo(Code.UNAVAILABLE);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
        // The list of the chart still names it, without its answers, and the other patient gets nothing of it.
        assertThat(database.directory.sourceRecords(database.directory.source("fakeShapes").orElseThrow(), PATIENT)).extracting(RecordSummary::ref).contains(first.ref());
        assertThat(database.continued.latest(plan, OTHER_PATIENT).orElseThrow().ref().id()).hasToString(other);

        // The same when the old row was moved. Without the old row nothing says that the record is wrong.
        database.sql("UPDATE native_form_instance SET source_record_id = ? WHERE demographic_no = ?", old, PATIENT);
        assertThat(read(first.ref().id())).isEqualTo(first);
        database.sql("UPDATE formFakeShapes SET demographic_no = ? WHERE ID = ?", OTHER_PATIENT, old);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(first.ref().id())).code()).isEqualTo(Code.UNAVAILABLE);
        database.sql("DELETE FROM formFakeShapes WHERE ID = ?", old);
        assertThat(read(first.ref().id()).answers()).isEqualTo(first.answers());
    }

    @Test
    void shouldRefuseSecondContinuation_ofSameRecord() {
        var base = read(old);
        save(base, Map.of("remark", Answer.of("edited")), NOW);

        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(base, Map.of("remark", Answer.of("other")), NOW)).code()).isEqualTo(Code.ALTERED);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
    }

    @Test
    void shouldFindNewestSave_acrossSourceAndContinuation() throws Exception {
        // The other row has the higher number, but this one was edited later.
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow().ref().id()).isEqualTo(old);
        assertThat(database.continued.latestRef(plan, PATIENT)).contains(database.continued.latest(plan, PATIENT).orElseThrow().ref());

        // The source takes no more rows, so this save came after both of them, although the date in the other row says something else.
        var continued = save(read(last), Map.of("remark", Answer.of("early")), LocalDateTime.of(2014, 5, 5, 0, 0));
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow()).isEqualTo(continued);
        assertThat(database.continued.latestRef(plan, PATIENT)).contains(continued.ref());
        assertThat(continued.latest()).isTrue();
        assertThat(database.directory.sourceRecords(database.directory.source("fakeShapes").orElseThrow(), PATIENT)).first()
                .satisfies(record -> assertThat(record.ref()).isEqualTo(continued.ref()), record -> assertThat(record.latest()).isTrue());
        var added = save(null, Map.of("remark", Answer.of("new")), NOW);

        assertThat(added.ref().id()).isEqualTo(last + 2);
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow()).isEqualTo(added);
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("3");
    }

    @Test
    void shouldListSourceAndContinuation_asOneSource() throws Exception {
        var first = save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        var second = save(first, Map.of("remark", Answer.of("again")), NOW.plusMinutes(1));
        HistorySource source = database.directory.source("fakeShapes").orElseThrow();
        assertThat(source.firstNewId()).isEqualTo(last + 1);

        var records = database.directory.sourceRecords(source, PATIENT);

        assertThat(records).extracting(record -> record.ref().id()).containsExactly(second.ref().id(), first.ref().id(), old, last);
        assertThat(records).extracting(RecordSummary::latest).containsExactly(true, false, false, false);
        assertThat(records).extracting(RecordSummary::origin).containsOnly("unknown");
        assertThat(records).extracting(RecordSummary::formKey).containsExactly("shape-map", "shape-map", null, null);
        assertThat(records.getFirst()).satisfies(record -> {
            assertThat(record.manifest()).isEqualTo(plan.manifest());
            assertThat(record.edited()).isEqualTo(NOW.plusMinutes(1));
            assertThat(record.author()).isEqualTo(PROVIDER);
        });
        assertThat(database.directory.chartRecords(List.of(source), PATIENT).get("fakeShapes").records()).isEqualTo(records);
        assertThat(database.directory.engineRecords(PATIENT)).isEmpty();
        assertThat(database.directory.usage(source)).isEqualTo(new RecordDirectory.Usage(5, NOW.plusMinutes(1)));
        assertThat(database.directory.releaseUsage().get(plan.manifest()).records()).isEqualTo(2);
    }

    @Test
    void shouldShowNothing_whenFrozenSourceGrows() {
        save(read(old), Map.of("remark", Answer.of("edited")), NOW);
        row(PATIENT, "2026-01-01 00:00:00", "FAKE late");

        assertThatThrownBy(() -> database.continued.verify(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.UNAVAILABLE));
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(old)).code()).isEqualTo(Code.UNAVAILABLE);
        HistorySource source = database.directory.source("fakeShapes").orElseThrow();
        assertThatThrownBy(() -> database.directory.sourceRecords(source, PATIENT)).isInstanceOf(StorageMismatch.class);
        assertThat(database.directory.chartRecords(List.of(source), PATIENT).get("fakeShapes").failure()).isNotNull();
        // A repeated inventory does not hide the conflict by moving the mark.
        assertThat(database.inventory.apply(inventory("frozen"), "ON")).hasSize(1);
        assertThat(database.one("SELECT high_water_id FROM native_form_source WHERE source_key = 'fakeShapes'")).isEqualTo(Integer.toString(last));
    }

    @Test
    void shouldStayFrozen_whateverInventorySays() {
        assertThat(database.inventory.apply(inventory("append"), "ON")).extracting(SourceInventory.Problem::source).containsExactly("fakeShapes");
        assertThat(database.inventory.apply(inventory("none"), "ON")).hasSize(1);
        assertThat(database.inventory.apply(inventory("frozen"), "ON")).isEmpty();
        assertThat(database.rows("SELECT write_mode, high_water_id, next_id FROM native_form_source WHERE source_key = 'fakeShapes'").toString())
                .isEqualTo("[{write_mode=frozen, high_water_id=%d, next_id=%d}]".formatted(last, last + 1));
        var mapped = SamplePackage.plan("shape-map");
        assertThatThrownBy(() -> database.mapped.verify(mapped)).isInstanceOf(StorageMismatch.class);
    }

    @Test
    void shouldTakeOverMark_whenNothingContinuedYet() {
        int later = row(PATIENT, "2026-01-01 00:00:00", "FAKE late");

        assertThat(database.inventory.apply(inventory("frozen"), "ON")).isEmpty();

        assertThat(database.inventory.find("fakeShapes").orElseThrow().firstNewId()).isEqualTo(later + 1);
        assertThat(save(null, Map.of("remark", Answer.of("new")), NOW).ref().id()).isEqualTo(later + 1);
    }

    @Test
    void shouldCountDeletedRows_forMark() {
        int gone = row(PATIENT, "2026-01-01 00:00:00", "FAKE late");
        database.sql("DELETE FROM formFakeShapes WHERE ID = ?", gone);

        assertThat(database.inventory.apply(inventory("frozen"), "ON")).isEmpty();

        assertThat(database.inventory.find("fakeShapes").orElseThrow().firstNewId()).isEqualTo(gone + 1);
        assertThat(Set.of("frozen")).contains(database.one("SELECT write_mode FROM native_form_source WHERE source_key = 'fakeShapes'"));
    }
}
