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
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoredRecord.Undisplayed;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** A FAKE frozen source whose records hold a list of medicines as JSON text in one column and know only the day of a save. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {"blob", "mediumtext"})
class ListColumnIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30);
    private static final String STORED = """
            {"version": 1, "providerNo": "007", "entries": [
              {"what": "FAKE b \\u00e9 \u4e2d", "how much": "", "since": null, "why": "FAKE pain", "days": 7},
              {"what": "FAKE a", "how much": 2.50, "since": {"time": 1, "zone": [0]}, "daily": true}, {}]}""";

    @Parameter
    String type;
    @TempDir
    Path directory;
    private StoreDatabase database;
    private FormPlan plan;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        plan = FakePlans.withList(directory);
        database.table(FakePlans.listTable(plan, type));
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) database.close();
    }

    private int row(int patient, String edited, Object drugs) {
        return database.sql("INSERT INTO formFakeVisits (demographic_no, provider_no, formCreated, formEdited, comments, drugs) VALUES (?, 7, '2014-01-01', ?, 'FAKE comment', ?)", patient, edited, drugs);
    }

    private int row(String drugs) {
        return row(PATIENT, "2015-01-02", drugs);
    }

    private void freeze() {
        database.grant(FakePlans.source("fakeVisits", "formFakeVisits", "frozen"));
    }

    private StoredRecord read(int id) {
        return database.continued.read(plan, PATIENT, new RecordRef("fakeVisits", id)).orElseThrow();
    }

    private StoredRecord save(StoredRecord base, String comment, List<Answers.Row> medicines, LocalDateTime time) {
        var values = new LinkedHashMap<String, Answer>(base == null ? Map.of() : base.answers().values());
        values.put("comments", Answer.of(comment));
        return database.save(database.continued, plan, StoreDatabase.revision(base, new Answers(values, Map.of("medicines", medicines)), Map.of(), time));
    }

    private static List<Answers.Row> medicines(StoredRecord record) {
        return record.answers().rows().get("medicines");
    }

    private static Answers.Row row(String key, Map<String, Answer> answers) {
        return new Answers.Row(key, answers);
    }

    private List<Map<String, String>> source() {
        return database.bytes("formFakeVisits", "1 = 1 ORDER BY ID");
    }

    @Test
    void shouldReadRows_inStoredOrder() throws Exception {
        int id = row(STORED);
        freeze();
        database.continued.verify(plan);

        var record = read(id);

        assertThat(medicines(record)).containsExactly(
                row(id + ".1", Map.of("medicineName", Answer.of("FAKE b \u00e9 \u4e2d"), "medicineDose", Answer.BLANK, "medicineStart", Answer.NULL)),
                row(id + ".2", Map.of("medicineName", Answer.of("FAKE a"), "medicineDose", Answer.of("2.50"), "medicineDaily", Answer.of("true"),
                        "medicineStart", new Answer(State.UNREPRESENTED, "{\"time\": 1, \"zone\": [0]}"))),
                row(id + ".3", Map.of()));
        assertThat(record.undisplayed()).containsExactlyInAnyOrder(new Undisplayed("list.version", null, "1"), new Undisplayed("list.providerNo", null, "007"),
                new Undisplayed("list[" + id + ".1].why", null, "FAKE pain"), new Undisplayed("list[" + id + ".1].days", null, "7"));
        assertThat(record.answers().values()).containsEntry("comments", Answer.of("FAKE comment"));
        assertThat(record.unreadable()).isEmpty();
        assertThat(record.readOnly()).isFalse();
        assertThat(read(id)).isEqualTo(record);
        // The same list in other bytes is another stored record.
        database.sql("UPDATE formFakeVisits SET drugs = ? WHERE ID = ?", STORED + " ", id);
        assertThat(read(id).answers()).isEqualTo(record.answers());
        assertThat(read(id).fingerprint()).isNotEqualTo(record.fingerprint());
    }

    @Test
    void shouldReadList_withoutObjectAroundIt() {
        int id = row("[{\"what\":\"FAKE\"}]");
        freeze();
        assertThat(medicines(read(id))).containsExactly(row(id + ".1", Map.of("medicineName", Answer.of("FAKE"))));
        assertThat(read(id).undisplayed()).isEmpty();
    }

    @Test
    void shouldHaveNoRows_forEmptyList() {
        var ids = new ArrayList<Integer>();
        for (String stored : new String[] {null, "", "[]", "{\"entries\":[]}"}) ids.add(row(stored));
        freeze();
        for (int id : ids) {
            assertThat(medicines(read(id))).isEmpty();
            assertThat(read(id).unreadable()).isEmpty();
            assertThat(read(id).undisplayed()).isEmpty();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"FAKE aspirin 81 mg", "[{\"what\":\"FAKE a\"},{\"what\":\"FAKE b\"", "[{\"what\":\"FAKE a\"},\"FAKE b\"]", "{\"other\":[{\"what\":\"FAKE a\"}]}", " "})
    void shouldShowWholeText_whenItIsNoList(String stored) {
        int id = row(stored);
        freeze();
        assertDamaged(id, stored);
    }

    @Test
    void shouldShowEveryByte_whenTextIsNotUtf8() {
        assumeTrue(type.equals("blob"), "A text column takes no such bytes");
        int id = row(PATIENT, "2015-01-02", "[{\"what\":\"FAKE caf\u00e9\"}]".getBytes(StandardCharsets.ISO_8859_1));
        freeze();
        assertDamaged(id, "[{\"what\":\"FAKE caf\\xE9\"}]");
    }

    private void assertDamaged(int id, String shown) {
        var before = source();
        var record = read(id);
        assertThat(record.unreadable()).containsExactlyInAnyOrder("medicineName", "medicineDose", "medicineStart", "medicineDaily");
        assertThat(record.answers().rows()).doesNotContainKey("medicines");
        assertThat(record.undisplayed()).containsExactly(new Undisplayed("drugs", "Medicines", shown));
        assertThat(record.readOnly()).isTrue();
        assertThat(record.answers().values()).containsEntry("comments", Answer.of("FAKE comment"));
        // Nobody may take it for a record without medicines.
        assertThat(database.continued.excerpts(plan, PATIENT, List.of(record.ref()), Set.of("comments", "medicineDose"))).isEmpty();
        assertThat(database.continued.excerpts(plan, PATIENT, List.of(record.ref()), Set.of("comments"))).containsOnlyKeys(record.ref());
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> save(record, "FAKE new", List.of(), NOW)).code()).isEqualTo(Code.READ_ONLY);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("0");

        // The chart of this patient is not blocked by it.
        var added = save(null, "FAKE new", List.of(row("new-1", Map.of("medicineName", Answer.of("FAKE c")))), NOW);
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow()).isEqualTo(added);
        assertThat(added.unreadable()).isEmpty();
        assertThat(source()).isEqualTo(before);
    }

    @Test
    void shouldContinueList_withoutWritingItsSource() {
        int id = row(STORED);
        freeze();
        var before = source();
        var base = read(id);
        var rows = medicines(base);
        var changed = new LinkedHashMap<>(rows.get(0).values());
        changed.put("medicineDose", Answer.of("FAKE dose"));

        var first = save(base, "FAKE edited", List.of(rows.get(1), row(rows.get(0).key(), changed), row("new-1", Map.of("medicineName", Answer.of("FAKE new")))), NOW);
        var second = save(first, "FAKE again", medicines(first).subList(0, 1), NOW.plusDays(1));

        assertThat(source()).isEqualTo(before);
        assertThat(first.ref().id()).isEqualTo(id + 1);
        assertThat(medicines(first)).extracting(Answers.Row::values).containsExactly(rows.get(1).values(), changed, Map.of("medicineName", Answer.of("FAKE new")));
        // What stood beside the answers of a row stays with it, and goes when the clinician removes the row.
        assertThat(first.undisplayed()).extracting(Undisplayed::text).containsExactlyInAnyOrder("1", "007", "FAKE pain", "7");
        assertThat(medicines(second)).containsExactly(medicines(first).getFirst());
        assertThat(second.undisplayed()).extracting(Undisplayed::text).containsExactlyInAnyOrder("1", "007");
        assertThat(read(second.ref().id())).isEqualTo(second);
        assertThat(medicines(read(id))).isEqualTo(rows);
    }

    /** The old programs wrote the exact number of the clinician only into the text, and a whole number into the column. */
    @Test
    void shouldReadProperty_besideTheList() throws Exception {
        plan = FakePlans.withBeside(directory);
        int exact = row(STORED.replace("\"007\"", "\"0123\""));
        int number = row(STORED.replace("\"007\"", "12"));
        int structure = row(STORED.replace("\"007\"", "[ 7 ]"));
        int nothing = row(STORED.replace("\"007\"", "null"));
        int without = row("{\"entries\": []}");
        int bare = row("[{\"what\":\"FAKE\"}]");
        int empty = row((String) null);
        int damaged = row("{\"providerNo\": \"0123\", \"entries\": [");
        freeze();
        database.continued.verify(plan);

        assertThat(read(exact).answers().values()).containsEntry("patientName", Answer.of("0123"));
        assertThat(read(number).answers().values()).containsEntry("patientName", Answer.of("12"));
        assertThat(read(structure).answers().values()).containsEntry("patientName", new Answer(State.UNREPRESENTED, "[ 7 ]"));
        assertThat(read(nothing).answers().values()).containsEntry("patientName", Answer.NULL);
        for (int id : new int[] {without, bare, empty, damaged}) assertThat(read(id).answers().values()).doesNotContainKey("patientName");
        // It is on the page once, and the other properties stay listed.
        assertThat(read(exact).undisplayed()).extracting(Undisplayed::column).contains("list.version").doesNotContain("list.providerNo");
        assertThat(read(bare).unreadable()).isEmpty();
        assertThat(read(damaged).unreadable()).containsExactlyInAnyOrder("medicineName", "medicineDose", "medicineStart", "medicineDaily", "patientName");
        assertThat(database.continued.excerpts(plan, PATIENT, List.of(read(exact).ref(), read(damaged).ref()), Set.of("patientName"))).containsOnlyKeys(read(exact).ref());
    }

    @Test
    void shouldLeaveProperty_withTheOldRecord() {
        plan = FakePlans.withBeside(directory);
        int id = row(STORED.replace("\"007\"", "\"0123\""));
        freeze();
        var before = source();
        var base = read(id);

        var first = save(base, "FAKE edited", medicines(base), NOW);
        var second = save(first, "FAKE again", medicines(first), NOW.plusDays(1));

        // The author of the continuation is another one, and the old number is still readable.
        for (var continuation : List.of(first, second)) {
            assertThat(continuation.answers().values()).doesNotContainKey("patientName").containsKey("comments");
            assertThat(continuation.undisplayed()).contains(new Undisplayed("list.providerNo", null, "0123"));
            assertThat(read(continuation.ref().id()).answers()).isEqualTo(continuation.answers());
            assertThat(read(continuation.ref().id()).undisplayed()).isEqualTo(continuation.undisplayed());
        }
        assertThat(read(id).answers()).isEqualTo(base.answers());
        assertThat(source()).isEqualTo(before);

        // The save compares what was sent with what is stored. Only this one difference has an explanation.
        var sent = new FormBackend.Difference("patientName", Answer.of("0123"), null, false);
        var other = new FormBackend.Difference("comments", Answer.of("FAKE comment"), null, false);
        var changed = new FormBackend.Difference("patientName", Answer.of("0124"), null, false);
        var revision = StoreDatabase.revision(base, base.answers(), Map.of(), NOW);
        assertThat(database.continued.unexplained(plan, revision, List.of(sent, other, changed))).containsExactly(other, changed);
        assertThat(database.continued.unexplained(plan, StoreDatabase.revision(null, base.answers(), Map.of(), NOW), List.of(sent))).containsExactly(sent);
    }

    @Test
    void shouldStartRecord_forPatientWithOldRows() throws Exception {
        int first = row(STORED);
        int other = row(OTHER_PATIENT, "2016-01-02", STORED);
        freeze();
        var before = source();

        var added = save(null, "FAKE new", List.of(row("new-1", Map.of("medicineName", Answer.of("FAKE only")))), NOW);

        assertThat(added.ref()).isEqualTo(new RecordRef("fakeVisits", other + 1));
        // Nothing of the old list comes along unless the form itself offers it.
        assertThat(medicines(added)).extracting(Answers.Row::values).containsExactly(Map.of("medicineName", Answer.of("FAKE only")));
        assertThat(added.undisplayed()).isEmpty();
        assertThat(added.beginning().release()).isEqualTo(plan.release());
        assertThat(source()).isEqualTo(before);
        assertThat(medicines(read(first))).hasSize(3);
        assertThat(read(first).beginning().isEarlierProgram()).isTrue();
        assertThat(database.continued.latest(plan, OTHER_PATIENT).orElseThrow().ref().id()).isEqualTo(other);
        assertThat(database.directory.sourceRecords(database.directory.source("fakeVisits").orElseThrow(), PATIENT)).extracting(record -> record.ref().id(), RecordSummary::latest)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(added.ref().id(), true), org.assertj.core.groups.Tuple.tuple(first, false));
    }

    /** The old column has the day only, and a computer with a wrong clock can have written any day. */
    @Test
    void shouldFindNewestRecord_whenSourceKnowsOnlyTheDay() throws Exception {
        int wrong = row(PATIENT, "2015-01-02", STORED);
        int morning = row(PATIENT, "2026-03-04", STORED);
        int evening = row(PATIENT, "2026-03-04", STORED);
        freeze();
        assertLatest(evening);
        database.sql("UPDATE formFakeVisits SET formEdited = '2031-01-01' WHERE ID = ?", wrong);
        assertLatest(wrong);

        // An older one is corrected on the same day, and a new one is made after it.
        var corrected = save(read(morning), "FAKE corrected", medicines(read(morning)), NOW);
        assertLatest(corrected.ref().id());
        var added = save(null, "FAKE new", List.of(), NOW.plusMinutes(1));
        assertLatest(added.ref().id());
        var again = save(corrected, "FAKE corrected again", medicines(corrected), NOW.plusMinutes(2));
        assertLatest(again.ref().id());

        assertThat(database.continued.newest(plan, PATIENT, new RecordRef("fakeVisits", morning)).id()).isEqualTo(again.ref().id());
        assertThat(database.continued.newest(plan, PATIENT, new RecordRef("fakeVisits", evening)).id()).isEqualTo(evening);
        assertThat(read(evening).edited()).isEqualTo(LocalDate.of(2026, 3, 4).atStartOfDay());
    }

    /** The store and the list in the chart have to name the same one. */
    private void assertLatest(int id) throws Exception {
        assertThat(database.continued.latest(plan, PATIENT).orElseThrow().ref().id()).isEqualTo(id);
        var records = database.directory.sourceRecords(database.directory.source("fakeVisits").orElseThrow(), PATIENT);
        assertThat(records).filteredOn(RecordSummary::latest).extracting(record -> record.ref().id()).containsExactly(id);
        assertThat(records.getFirst().ref().id()).isEqualTo(id);
    }

    @Test
    void shouldReportMismatch_whenColumnIsMissingOrNoText() {
        row(STORED);
        freeze();
        database.sql("ALTER TABLE formFakeVisits CHANGE drugs medicines_text " + type);
        database.tables.forget();
        assertThatThrownBy(() -> database.continued.verifyReadable(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_MISSING));
        database.sql("ALTER TABLE formFakeVisits ADD drugs int DEFAULT NULL");
        database.tables.forget();
        assertThatThrownBy(() -> database.continued.verifyReadable(plan)).isInstanceOfSatisfying(StorageMismatch.class, mismatch -> assertThat(mismatch.reason()).isEqualTo(StorageMismatch.Reason.COLUMN_TYPE));
    }

    /** Without a strict mode the database had cut a list that was longer than its column. Nothing says so except the text itself. */
    @Test
    void shouldShowWhatIsLeft_whenDatabaseHasCutTheList() {
        assumeTrue(type.equals("blob"), "The other column is long enough");
        String list = "[{\"what\":\"FAKE a\"}" + ",{\"what\":\"FAKE medicine\"}".repeat(3_000) + "]";
        int id = row(list);
        freeze();
        assertThat(database.one("SELECT LENGTH(drugs) FROM formFakeVisits WHERE ID = ?", id)).isEqualTo("65535");
        assertDamaged(id, list.substring(0, 65_535));
    }

    /** Nothing in such a text may cost more than reading it. The column can hold more than the list that is allowed. */
    @Test
    void shouldStayReadable_whenTextIsHugeOrDeep() {
        assumeTrue(type.equals("mediumtext"), "A blob column ends at 64 KiB");
        int deep = row("[{\"what\":" + "[".repeat(500_000));
        int huge = row("[{\"what\":\"" + "x".repeat(2_000_000) + "\"}]");
        freeze();
        for (int id : new int[] {deep, huge}) {
            assertThat(read(id).unreadable()).hasSize(4);
            assertThat(read(id).undisplayed()).singleElement().satisfies(shown -> assertThat(shown.text()).isEqualTo(database.one("SELECT drugs FROM formFakeVisits WHERE ID = ?", id)));
        }
    }
}
