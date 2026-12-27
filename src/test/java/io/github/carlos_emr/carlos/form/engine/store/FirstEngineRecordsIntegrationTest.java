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

import static io.github.carlos_emr.carlos.form.engine.store.StoreDatabase.PATIENT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import io.github.carlos_emr.carlos.form.engine.availability.FormAvailability;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.history.FakeForms;
import io.github.carlos_emr.carlos.form.engine.history.HistoryEntry;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.plan.Storage;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Child;
import io.github.carlos_emr.carlos.form.engine.plan.Storage.Field;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * FAKE records of the first structured forms of CARLOS in the real relations of a form that had ticks and notes beside its row. Such a record
 * has a ledger row that names a package which this engine has never saved with and nobody can install any more.
 */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class FirstEngineRecordsIntegrationTest {
    private static final String KEY = "formRourke2017";
    private static final String TICKS = "form_boolean_value";
    private static final String NOTES = "native_form_note";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 9, 8, 7);
    /** Nobody has registered this package. */
    private static final String UNKNOWN = "7e".repeat(32);

    @Parameter
    String mode;
    private StoreDatabase database;
    private RealSource source;
    private final FakeForms site = new FakeForms();

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
        remove();
        source = new RealSource(database, KEY, SamplePackage.parse("""
                {'format':1,'sources':[{'key':'formRourke2017','label':'FAKE','names':['Rourke2017'],'write':'append','relations':{
                 'record':{'table':'formRourke2017','id':'ID','patient':'demographic_no','created':'formCreated','edited':'formEdited','author':'provider_no'},
                 'flags':{'table':'form_boolean_value','owner':'form_id','match':{'form_name':'formRourke2017'}},
                 'notes':{'table':'native_form_note','owner':'form_id','patient':'demographic_no','match':{'form_class':'Rourke2017'}}}}]}"""));
    }

    @AfterEach
    void close() throws Exception {
        if (source != null) {
            remove();
            source.close();
        }
        if (database != null) database.close();
    }

    private void remove() {
        database.sql("DELETE FROM form_boolean_value WHERE form_name = 'formRourke2017' AND form_id IN (SELECT ID FROM formRourke2017 WHERE demographic_no = ?)", PATIENT);
        database.sql("DELETE FROM formRourke2017 WHERE demographic_no = ?", PATIENT);
    }

    /** @param knowsNotes whether the package has a place for the notes of the first engine */
    private FormPlan install(boolean knowsNotes) {
        var record = new Storage.RecordColumns("ID", "demographic_no", "provider_no", true, new Storage.Moment("formCreated", "date", false, false, null),
                new Storage.Moment("formEdited", "timestamp", true, true, null), null, Set.of(), null);
        var children = new LinkedHashMap<String, Child>();
        children.put("flags", new Child("flags", Child.Kind.FLAGS, "form_id", null, Map.of("form_name", KEY), List.of("field_name"), "value", null, null, null, null, null, 0, 0, null, false));
        var fields = new LinkedHashMap<String, Field>();
        for (String column : List.of("c_pName", "c_birthWeight")) fields.put(column, FakePlans.field(column, null, "null", "null"));
        fields.put("tick", cell("tick", "flags", "p1_birthRemarksr1"));
        var questions = new ArrayList<>(List.of(FakePlans.question("c_pName", Type.STRING), FakePlans.question("c_birthWeight", Type.STRING), FakePlans.question("tick", Type.BOOLEAN)));
        if (knowsNotes) {
            children.put("notes", new Child("notes", Child.Kind.CELLS, "form_id", "demographic_no", Map.of("form_class", "Rourke2017"), List.of("note_key"), "note_text", null, null, null,
                    "lastUpdateUser", "lastUpdateDate", 0, 0, null, true));
            fields.put("note", cell("note", "notes", "p3_immunization"));
            questions.add(FakePlans.question("note", Type.TEXT));
        }
        FormPlan plan = FakePlans.with(SamplePackage.plan("shape-map"), (knowsNotes ? "a1" : "a2").repeat(32), questions,
                new Storage(Storage.Backend.MAPPED, KEY, record, children, fields, Map.of(), List.of(), false));
        site.active.put(plan.id(), plan);
        site.releases.put(plan.manifest(), plan);
        site.granted.put(plan.manifest(), Set.of(KEY));
        return plan;
    }

    private static Field cell(String linkId, String child, String key) {
        return new Field(linkId, null, child, List.of(key), null, null, null, "remove", "absent", null, false, Set.of(), false);
    }

    /** What the first engine left after a save. */
    private int saved(int base, String name) {
        int id = database.sql("INSERT INTO formRourke2017 (demographic_no, provider_no, formCreated, formEdited, c_pName, c_birthDate, c_birthWeight, c_lastVisited, p1_pConcern1w, p1_ht1w) "
                + "VALUES (?, '101', '2026-05-04', '2026-05-04 10:11:12', ?, '2026-05-01', '3.4 ', 'p1', ?, '')", PATIENT, name, "FAKE \u00E9 \u20AC\r\n\t\"x\" ");
        for (Object[] tick : new Object[][] {{"p1_birthRemarksr1", 1}, {"p1_birthRemarksr2", null}, {"p9_unknown", 2}}) {
            database.sql("INSERT INTO form_boolean_value (form_name, form_id, field_name, value) VALUES ('formRourke2017', ?, ?, ?)", id, tick[0], tick[1]);
        }
        for (String[] note : new String[][] {{"p3_immunization", "FAKE note \u20AC"}, {"p5_other", "FAKE second\r\nnote "}}) {
            database.sql("INSERT INTO native_form_note (form_class, demographic_no, form_id, note_key, note_text, lastUpdateUser, lastUpdateDate) VALUES ('Rourke2017', ?, ?, ?, ?, '101', '2026-05-04 10:11:12')",
                    PATIENT, id, note[0], note[1]);
        }
        database.sql("INSERT INTO native_form_ledger (native_table, demographic_no, record_id, form_key, edition, manifest_sha256, origin, security_no, provider_no, editor_id, source_id, command_sha256, lastUpdateUser) "
                + "VALUES ('formRourke2017', ?, ?, 'rourke-2017', '2017', UNHEX(?), 'MOUNTED', 128, '101', ?, ?, UNHEX(REPEAT('ab', 32)), '101')", PATIENT, id, UNKNOWN, UUID.randomUUID().toString(), base);
        return id;
    }

    private Map<String, List<Map<String, String>>> rows(int id) {
        return Map.of("record", database.bytes(KEY, "ID = " + id), "ticks", database.bytes(TICKS, "form_name = 'formRourke2017' AND form_id = " + id + " ORDER BY field_name"),
                "notes", database.bytes(NOTES, "form_class = 'Rourke2017' AND form_id = " + id + " ORDER BY note_key"),
                "receipt", database.bytes("native_form_ledger", "native_table = 'formRourke2017' AND record_id = " + id));
    }

    private List<Map<String, String>> without(String owner, List<Map<String, String>> rows) {
        rows.forEach(row -> row.remove(owner));
        return rows;
    }

    private StoredRecord read(FormPlan plan, int id) {
        return database.commit(() -> database.mapped.read(plan, PATIENT, new RecordRef(KEY, id))).orElseThrow();
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void shouldOpenListAndContinueRecord_ofAPackageThatNobodyHas(boolean knowsNotes) {
        FormPlan plan = install(knowsNotes);
        int first = saved(0, "FAKE-One");
        int second = saved(first, "FAKE-Two");
        var before = List.of(rows(first), rows(second));

        // The chart lists both, names the later one as the latest, and the installed form opens them.
        var history = site.history(new FormAvailability(site, database.backends()), database.directory).chart(site.user, PATIENT);
        assertThat(history.records()).extracting(entry -> entry.ref().id(), HistoryEntry::latest, HistoryEntry::problem, HistoryEntry::formId)
                .containsExactly(tuple(second, true, null, plan.id()), tuple(first, false, null, plan.id()));

        var opened = read(plan, second);
        assertThat(opened.answers().values()).containsAllEntriesOf(Map.of("c_pName", Answer.of("FAKE-Two"), "c_birthWeight", Answer.of("3.4 "), "tick", Answer.YES));
        assertThat(opened.latest()).isTrue();
        assertThat(opened.readOnly()).isFalse();
        assertThat(opened.manifest()).isNull();
        assertThat(opened.beginning().isEarlierProgram()).isTrue();
        assertThat(database.commit(() -> database.mapped.newest(plan, PATIENT, new RecordRef(KEY, first)))).isEqualTo(opened.ref());
        // Every note reaches the reader: in its question, or as a text of the record that has none.
        var beside = opened.undisplayed().stream().map(StoredRecord.Undisplayed::text).toList();
        assertThat(beside).contains("FAKE second\r\nnote ", "2", "FAKE \u00E9 \u20AC\r\n\t\"x\" ");
        if (knowsNotes) assertThat(opened.answers().values()).containsEntry("note", Answer.of("FAKE note \u20AC"));
        else assertThat(beside).contains("FAKE note \u20AC", "p3_immunization", "p5_other");

        var values = new LinkedHashMap<>(opened.answers().values());
        values.put("c_pName", Answer.of("FAKE-Three"));
        var saved = database.save(database.mapped, plan, StoreDatabase.revision(opened, new Answers(values, Map.of()), Map.of(), NOW));

        // The rows of the first engine keep every byte, and the new record has everything of them except the edited answer.
        assertThat(List.of(rows(first), rows(second))).isEqualTo(before);
        assertThat(changed(second, saved.ref().id())).containsExactlyInAnyOrder("ID", "provider_no", "formEdited", "c_pName");
        assertThat(without("form_id", rows(saved.ref().id()).get("ticks"))).isEqualTo(without("form_id", rows(second).get("ticks"))).hasSize(3);
        assertThat(without("form_id", rows(saved.ref().id()).get("notes"))).isEqualTo(without("form_id", rows(second).get("notes"))).hasSize(2);
        assertThat(saved.manifest()).isEqualTo(plan.manifest());
        assertThat(read(plan, saved.ref().id())).isEqualTo(saved);
        assertThat(database.commit(() -> database.mapped.newest(plan, PATIENT, new RecordRef(KEY, first)))).isEqualTo(saved.ref());
        // No release is missing because of them.
        assertThat(database.directory.releaseUsage()).containsKey(plan.manifest()).doesNotContainKey(UNKNOWN);
        assertThat(database.directory.earlierUsage()).doesNotContainKey(plan.manifest()).hasEntrySatisfying(UNKNOWN, usage -> assertThat(usage.records()).isEqualTo(2));
    }

    private TreeSet<String> changed(int before, int after) {
        var old = database.only(KEY, "ID = " + before);
        var now = database.only(KEY, "ID = " + after);
        var changed = new TreeSet<>(now.keySet());
        changed.removeIf(column -> Objects.equals(old.get(column), now.get(column)));
        return changed;
    }
}
