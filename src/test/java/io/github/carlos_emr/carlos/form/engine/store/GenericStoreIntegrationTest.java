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

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import io.github.carlos_emr.carlos.form.engine.plan.Question.Type;
import io.github.carlos_emr.carlos.form.engine.store.Answer.State;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Code;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Item;
import io.github.carlos_emr.carlos.form.engine.store.StoreRefusal.Reason;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormDraft;
import io.github.carlos_emr.carlos.form.model.nativeforms.NativeFormRelease;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.commons.codec.digest.DigestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** Revisions in the engine tables, compared with SQL of its own, under each {@code sql_mode}. */
@Tag("integration")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.STRICT, StoreDatabase.TRADITIONAL})
class GenericStoreIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30, 987_654_321);
    private static final String HOSTILE = "\uD83D\uDE00 \u4E2D e\u0301 \"q\" 's' \\ \r\n\t; DROP TABLE x; -- </script> ";
    private final FormPlan plan = SamplePackage.plan("visit-check");

    @Parameter
    String mode;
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

    private static Answers.Row medicine(String key, String name, String start) {
        return new Answers.Row(key, Map.of("medicineName", Answer.of(name), "medicineStart", Answer.of(start)));
    }

    private StoredRecord save(FormPlan form, StoredRecord base, Answers answers) {
        return database.save(database.generic, form, StoreDatabase.revision(base, answers, Map.of(), NOW));
    }

    private static Answers changed(StoredRecord base, Map<String, Answer> changes) {
        var values = new LinkedHashMap<>(base.answers().values());
        values.putAll(changes);
        return new Answers(values, base.answers().rows());
    }

    private StoredRecord read(StoredRecord record) {
        return database.generic.read(plan, PATIENT, record.ref()).orElseThrow();
    }

    private StoredRecord complete(FormPlan form, StoredRecord base, Answers answers) {
        return database.save(database.generic, form, new Revision(PATIENT, base, answers, AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", true, "en"));
    }

    @Test
    void shouldCompareCompletedAnswers_onlyWithinTheExportedInstanceAndBeforeItsRevision(@TempDir Path directory) {
        var next = FakePlans.release("visit-check", "9.9.0", directory);
        var pending = save(plan, null, new Answers(Map.of("changeNote", Answer.of("draft")), Map.of()));
        var first = complete(plan, pending, changed(pending, Map.of("changeNote", Answer.of("one"))));
        var same = complete(next, first, first.answers());
        var edit = save(next, same, changed(same, Map.of("changeNote", Answer.of("two"))));
        var corrected = complete(next, edit, edit.answers());
        var separate = complete(next, null, first.answers());

        assertThat(database.generic.amended(plan, read(first))).isFalse();
        assertThat(database.generic.amended(next, same)).isFalse();
        assertThat(database.generic.amended(next, edit)).isFalse();
        assertThat(database.generic.amended(next, corrected)).isTrue();
        assertThat(database.generic.amended(next, separate)).isFalse();
    }

    @Test
    void shouldNameFirstRelease_throughChainOfThree(@TempDir Path directory) {
        FormPlan next = FakePlans.release("visit-check", "9.9.0", directory);
        var first = save(plan, null, new Answers(Map.of("changeNote", Answer.of("one")), Map.of()));
        var second = save(next, first, changed(first, Map.of("changeNote", Answer.of("two"))));
        var third = save(next, second, changed(second, Map.of("changeNote", Answer.of("three"))));

        var expected = new StoredRecord.Beginning(plan.manifest(), plan.release());
        assertThat(next.manifest()).isNotEqualTo(plan.manifest());
        assertThat(List.of(first, second, third, read(first), read(second), read(third))).extracting(StoredRecord::beginning).containsOnly(expected);
        assertThat(read(third).manifest()).isEqualTo(next.manifest());
        assertThat(save(next, null, first.answers()).beginning()).isEqualTo(new StoredRecord.Beginning(next.manifest(), "9.9.0"));
    }

    private List<String> projection(int revision) {
        return database.rows("""
                SELECT CONCAT_WS('|', link_id, row_key, ordinal, answer_state, COALESCE(value_text, '~'), COALESCE(value_decimal, '~'), COALESCE(value_date, '~'), COALESCE(value_code, '~')) AS line
                  FROM native_form_answer WHERE revision_id = ? ORDER BY row_key, ordinal, link_id""", revision).stream().map(row -> row.get("line")).toList();
    }

    @Test
    void shouldStoreExactAnswers_withTypedCopy() throws Exception {
        var answers = new Answers(Map.of("comments", Answer.of(HOSTILE), "comfortScore", Answer.of("007.50"), "totalScore", Answer.NULL, "patientName", Answer.BLANK, "tobaccoNever", Answer.YES,
                "visitDate", Answer.of("2024-02-29"), "birthDate", Answer.of("0999-01-01"), "contactMethod", Answer.of("mail"), "mobilityScore", Answer.of("1234567890123456789012345678901234567890.5")),
                Map.of("medicines", List.of(medicine("new-7", "FAKE A", "2020-01-01"), medicine("new-1", "FAKE B", null))));

        var saved = save(plan, null, answers);

        int id = saved.ref().id();
        assertThat(saved.ref().source()).isEqualTo("visit-check");
        assertThat(database.releases.all()).containsEntry(plan.manifest(),
                new RecordDirectory.SavedRelease(plan.id(), plan.release(), plan.title()));
        assertThat(database.releases.label(plan.id())).contains(plan.title());
        assertThat(database.releases.accessByManifest(plan.manifest())).isPresent().isEqualTo(database.releases.access(plan.id()));
        var release = database.jpa.em.createQuery("select r from NativeFormRelease r where r.manifestSha256 = :manifest", NativeFormRelease.class)
                .setParameter("manifest", java.util.HexFormat.of().parseHex(plan.manifest())).getSingleResult();
        assertThat(release.releaseId()).isPositive();
        assertThat(release.edition()).isEqualTo(plan.edition());
        assertThat(release.specification()).isEqualTo(plan.specification());
        assertThat(release.languageTag()).isEqualTo(plan.language());
        assertThat(projection(id)).containsExactlyInAnyOrder("comments||0|VALUE|" + HOSTILE + "|~|~|~", "comfortScore||0|VALUE|007.50|7.500000000000|~|~", "totalScore||0|NULL|~|~|~|~",
                "patientName||0|BLANK||~|~|~", "tobaccoNever||0|VALUE|true|~|~|~", "visitDate||0|VALUE|2024-02-29|~|2024-02-29|~", "birthDate||0|VALUE|0999-01-01|~|~|~",
                "contactMethod||0|VALUE|mail|~|~|mail", "mobilityScore||0|VALUE|1234567890123456789012345678901234567890.5|~|~|~", "medicineName|r1|1|VALUE|FAKE A|~|~|~",
                "medicineStart|r1|1|VALUE|2020-01-01|~|2020-01-01|~", "medicineName|r2|2|VALUE|FAKE B|~|~|~", "medicineStart|r2|2|NULL|~|~|~|~");
        var row = database.rows("""
                SELECT r.revision_no, r.previous_no, r.provider_no, r.security_no, CAST(r.recorded_at AS CHAR) AS recorded, CAST(i.created_at AS CHAR) AS created, r.submission, r.is_complete,
                       r.language_tag, r.snapshot, LOWER(HEX(r.snapshot_sha256)) AS digest, LOWER(HEX(l.manifest_sha256)) AS manifest, l.form_release, i.form_key, i.demographic_no
                  FROM native_form_revision r JOIN native_form_instance i USING (instance_id) JOIN native_form_release l USING (release_id) WHERE r.revision_id = ?""", id).getFirst();
        assertThat(row).containsEntry("revision_no", "1").containsEntry("previous_no", null).containsEntry("provider_no", PROVIDER).containsEntry("security_no", "128")
                .containsEntry("recorded", "2026-03-04 10:20:30.987654").containsEntry("created", "2026-03-04 10:20:30.987654").containsEntry("submission", "save").containsEntry("language_tag", "en")
                .containsEntry("manifest", plan.manifest()).containsEntry("form_release", plan.release()).containsEntry("form_key", "visit-check").containsEntry("demographic_no", Integer.toString(PATIENT));
        assertThat(DigestUtils.sha256Hex(row.get("snapshot").getBytes(StandardCharsets.UTF_8))).isEqualTo(row.get("digest"));
        var snapshot = new ObjectMapper().readTree(row.get("snapshot"));
        assertThat(snapshot.at("/answers/comments").textValue()).isEqualTo(HOSTILE);
        assertThat(snapshot.at("/answers/totalScore").isNull()).isTrue();
        assertThat(snapshot.at("/groups/medicines/rows/1/answers/medicineName").textValue()).isEqualTo("FAKE B");
        assertThat(saved.answers().values()).isEqualTo(answers.values());
        assertThat(saved.answers().rows().get("medicines")).extracting(Answers.Row::key).containsExactly("r1", "r2");
        assertThat(read(saved)).isEqualTo(saved);
        assertThat(saved.manifest()).isEqualTo(plan.manifest());
        assertThat(saved.latest()).isTrue();

        // A revision must keep the original text if a typed copy would round it.
        var precise = Answer.of("7.1234567890123");
        var next = save(plan, saved, changed(saved, Map.of("comfortScore", precise)));
        assertThat(projection(next.ref().id())).contains("comfortScore||0|VALUE|7.1234567890123|~|~|~");
        assertThat(read(next).answers().values()).containsEntry("comfortScore", precise);
    }

    @Test
    void shouldAddRevision_whenAnswerChanges() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one"), "comfortScore", Answer.of("1")), Map.of("medicines",
                List.of(medicine("new-1", "FAKE A", null), medicine("new-2", "FAKE B", null)))));
        var before = database.bytes("native_form_revision", "revision_id = " + first.ref().id());
        var rows = first.answers().rows().get("medicines");

        var second = save(plan, first, new Answers(changed(first, Map.of("comfortScore", Answer.NULL)).values(), Map.of("medicines", List.of(rows.get(1)))));
        var third = save(plan, second, new Answers(second.answers().values(), Map.of("medicines", List.of(medicine("new-1", "FAKE C", null), rows.get(1)))));

        assertThat(second.answers().values()).containsEntry("comments", Answer.of("one")).containsEntry("comfortScore", Answer.NULL);
        // The key of a removed row never comes back.
        assertThat(third.answers().rows().get("medicines")).extracting(Answers.Row::key).containsExactly("r3", "r2");
        assertThat(database.rows("SELECT revision_no, previous_no FROM native_form_revision WHERE demographic_no = ? ORDER BY revision_id", PATIENT).toString())
                .isEqualTo("[{revision_no=1, previous_no=null}, {revision_no=2, previous_no=1}, {revision_no=3, previous_no=2}]");
        assertThat(database.bytes("native_form_revision", "revision_id = " + first.ref().id())).isEqualTo(before);
        assertThat(read(first)).satisfies(record -> {
            assertThat(record.latest()).isFalse();
            assertThat(record.answers()).isEqualTo(first.answers());
        });
        assertThat(database.generic.newest(plan, PATIENT, first.ref())).isEqualTo(third.ref());
        assertThat(database.generic.latest(plan, PATIENT).orElseThrow()).isEqualTo(third);
        assertThat(database.generic.latestRef(plan, PATIENT)).contains(third.ref());
        assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
    }

    @Test
    void shouldKeepUnknownAnswers_whenDefinitionChanges() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one"), "comfortScore", Answer.of("4"), "contactMethod", Answer.of("mail")),
                Map.of("medicines", List.of(medicine("new-1", "FAKE A", null)))));
        var questions = new ArrayList<>(plan.questions().values());
        questions.removeIf(question -> question.linkId().equals("comfortScore") || question.linkId().equals("contactMethod") || "medicines".equals(question.group()));
        questions.add(FakePlans.question("contactMethod", Type.CHOICE, "phone"));
        questions.add(FakePlans.question("fresh", Type.STRING));
        var form = FakePlans.with(plan, "ef".repeat(32), questions, plan.storage());

        var shown = database.generic.read(form, PATIENT, first.ref()).orElseThrow();
        assertThat(shown.answers().values()).containsEntry("contactMethod", new Answer(State.UNREPRESENTED, "mail")).doesNotContainKey("comfortScore");
        assertThat(shown.undisplayed()).extracting(StoredRecord.Undisplayed::column).contains("comfortScore", "medicines[r1].medicineName");
        var second = save(form, shown, new Answers(changed(shown, Map.of("comments", Answer.of("two"), "fresh", Answer.of("new"))).values(), shown.answers().rows()));

        var again = read(second);
        assertThat(again.answers().values()).containsEntry("comments", Answer.of("two")).containsEntry("comfortScore", Answer.of("4")).containsEntry("contactMethod", Answer.of("mail"));
        assertThat(again.answers().rows()).isEqualTo(first.answers().rows());
        assertThat(again.undisplayed()).containsExactly(new StoredRecord.Undisplayed("fresh", null, "new"));
        assertThat(again.manifest()).isEqualTo("ef".repeat(32));
        assertThat(database.one("SELECT COUNT(*) FROM native_form_release WHERE manifest_sha256 IN (UNHEX(?), UNHEX(?))", plan.manifest(), "ef".repeat(32))).isEqualTo("2");
    }

    @Test
    void shouldRefuseAnswer_whenTypeOrTextIsWrong() {
        var faults = Map.of("comfortScore", Answer.of("1,5"), "visitDate", Answer.of("2023-02-29"), "contactMethod", Answer.of("fax"), "comments", Answer.of("\uD83D"), "tobaccoNever", Answer.of("yes"),
                "changeNote", new Answer(State.UNREPRESENTED, "x"));
        var refusal = catchThrowableOfType(StoreRefusal.class, () -> save(plan, null, new Answers(faults, Map.of("medicines", List.of(medicine("new-1", "a", "soon"))))));

        assertThat(refusal.code()).isEqualTo(Code.NOT_STORABLE);
        assertThat(refusal.items()).containsExactlyInAnyOrder(new Item("comfortScore", null, Reason.WRONG_TYPE), new Item("visitDate", null, Reason.WRONG_TYPE), new Item("contactMethod", null, Reason.NOT_AN_OPTION),
                new Item("comments", null, Reason.UNSUPPORTED_CHARACTER), new Item("tobaccoNever", null, Reason.WRONG_TYPE), new Item("changeNote", null, Reason.WRONG_TYPE),
                new Item("medicineStart", "new-1", Reason.WRONG_TYPE));
        assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
    }

    @Test
    void shouldRefuseRevision_whenAnswerOrRowIsLost() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one"), "comfortScore", Answer.of("4")), Map.of("medicines", List.of(medicine("new-1", "FAKE A", null)))));
        var values = first.answers().values();
        var fewer = new HashMap<>(values);
        fewer.remove("comments");

        assertThatThrownBy(() -> save(plan, first, new Answers(fewer, first.answers().rows()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, new Answers(values, Map.of()))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, new Answers(values, Map.of("medicines", List.of(new Answers.Row("r1", Map.of())))))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, new Answers(values, Map.of("medicines", List.of(medicine("r9", "x", null)))))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> save(plan, first, changed(first, Map.of("nothing", Answer.of("x"))))).isInstanceOf(IllegalArgumentException.class);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
    }

    @Test
    void shouldRollBack_whenDatabaseChangesWrittenValue() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one"), "comfortScore", Answer.of("4")), Map.of()));
        try {
            database.sql("CREATE OR REPLACE TRIGGER native_form_fake_change BEFORE INSERT ON native_form_instance "
                    + "FOR EACH ROW SET NEW.created_at = NEW.created_at + INTERVAL 1 MICROSECOND");
            var changedTime = catchThrowableOfType(StoreRefusal.class, () -> save(plan, null, first.answers()));
            assertThat(changedTime.code()).isEqualTo(Code.ALTERED);
            assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
            database.sql("DROP TRIGGER native_form_fake_change");
            for (String[] change : new String[][] {{"native_form_answer", "value_text = CONCAT(NEW.value_text, ' ')"}, {"native_form_answer", "value_decimal = NEW.value_decimal + 1"},
                    {"native_form_answer", "answer_state = IF(NEW.answer_state = 'NULL', 'BLANK', NEW.answer_state), NEW.value_text = COALESCE(NEW.value_text, '')"},
                    {"native_form_revision", "security_no = NEW.security_no + 1"},
                    {"native_form_revision", "submission = 'other'"}, {"native_form_revision", "recorded_at = NEW.recorded_at + INTERVAL 1 MICROSECOND"},
                    {"native_form_revision", "snapshot = REPLACE(NEW.snapshot, 'one', 'two')"}}) {
                database.sql("CREATE OR REPLACE TRIGGER native_form_fake_change BEFORE INSERT ON " + change[0] + " FOR EACH ROW BEGIN IF NEW.demographic_no = " + PATIENT + " THEN SET NEW." + change[1] + "; END IF; END");
                var refusal = catchThrowableOfType(StoreRefusal.class, () -> save(plan, first, changed(first, Map.of("totalScore", Answer.NULL))));
                assertThat(refusal).as(change[1]).isNotNull();
                assertThat(refusal.code()).as(change[1]).isIn(Code.ALTERED, Code.UNAVAILABLE);
                database.sql("DROP TRIGGER native_form_fake_change");
            }
        } finally {
            database.sql("DROP TRIGGER IF EXISTS native_form_fake_change");
        }
        assertThat(database.one("SELECT CONCAT((SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?), (SELECT COUNT(*) FROM native_form_answer WHERE demographic_no = ?))", PATIENT, PATIENT)).isEqualTo("12");
    }

    @Test
    void shouldRefuseRecord_ofAnotherPatient() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one")), Map.of()));

        assertThat(database.generic.read(plan, OTHER_PATIENT, first.ref())).isEmpty();
        assertThat(database.generic.latest(plan, OTHER_PATIENT)).isEmpty();
        assertThat(database.generic.latestRef(plan, OTHER_PATIENT)).isEmpty();
        assertThat(database.<Object>commit(() -> database.generic.lock(plan, OTHER_PATIENT, first.ref()))).isEqualTo(java.util.Optional.empty());
        assertThat(database.generic.read(plan, PATIENT, new RecordRef("other", first.ref().id()))).isEmpty();
        var mixed = new Revision(OTHER_PATIENT, first, first.answers(), AnswerPatch.NONE, Map.of(), PROVIDER, 128, null, NOW, "save", false, "en");
        assertThatThrownBy(() -> database.save(database.generic, plan, mixed)).isInstanceOf(IllegalArgumentException.class);
        String owner = database.one("SELECT instance_id FROM native_form_revision WHERE revision_id = ?", first.ref().id());
        // The database refuses it too, whatever a program does.
        assertThatThrownBy(() -> database.sql("INSERT INTO native_form_answer (revision_id, demographic_no, link_id, row_key, ordinal, answer_state, lastUpdateUser) VALUES (?, ?, 'x', '', 0, 'NULL', 'x')",
                first.ref().id(), OTHER_PATIENT)).hasCauseInstanceOf(java.sql.SQLException.class);
        assertThatThrownBy(() -> database.sql("UPDATE native_form_instance SET demographic_no = ? WHERE instance_id = ?", OTHER_PATIENT, owner)).hasCauseInstanceOf(java.sql.SQLException.class);
    }

    @Test
    void shouldRefuseSecondEdit_ofSameBase() {
        var first = save(plan, null, new Answers(Map.of("comments", Answer.of("one")), Map.of()));
        save(plan, first, changed(first, Map.of("comments", Answer.of("two"))));

        var refusal = catchThrowableOfType(StoreRefusal.class, () -> save(plan, first, changed(first, Map.of("comments", Answer.of("other")))));

        assertThat(refusal.code()).isEqualTo(Code.ALTERED);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = ?", PATIENT)).isEqualTo("2");
    }

    @Test
    void shouldRefuseDamagedSnapshot_onReadAndWhenComparingAnAmendment() {
        var first = complete(plan, null, new Answers(Map.of("comments", Answer.of("one")), Map.of()));
        var second = complete(plan, first, changed(first, Map.of("comments", Answer.of("two"))));
        database.sql("SET SESSION check_constraint_checks=0");
        database.sql("UPDATE native_form_revision SET snapshot = REPLACE(snapshot, 'one', 'two') WHERE revision_id = ?", first.ref().id());
        database.sql("SET SESSION check_constraint_checks=1");

        assertThat(catchThrowableOfType(StoreRefusal.class, () -> read(first)).code()).isEqualTo(Code.ALTERED);
        assertThat(catchThrowableOfType(StoreRefusal.class, () -> database.generic.amended(plan, second)).code()).isEqualTo(Code.ALTERED);
    }

    @Test
    void shouldRefuseWrite_withoutSuitableTransaction() {
        var revision = StoreDatabase.revision(null, new Answers(Map.of("comments", Answer.of("one")), Map.of()), Map.of(), NOW);

        database.refusesOutsideOfTransaction(database.generic, plan, revision);

        assertThat(database.one("SELECT COUNT(*) FROM native_form_instance WHERE demographic_no = ?", PATIENT)).isEqualTo("0");
        assertThat(database.save(database.generic, plan, revision).answers().values()).containsEntry("comments", Answer.of("one"));
    }

    // ---- drafts and deliveries

    @Test
    void shouldReturnDraft_asItWasKept() {
        // A draft also has what cannot be saved yet, such as half of a surrogate pair.
        var patch = new AnswerPatch(Map.of("comments", Answer.of(HOSTILE), "comfortScore", Answer.NULL, "patientName", Answer.BLANK, "visitDate", new Answer(State.UNREPRESENTED, "1/2")),
                Map.of("medicines", List.of(medicine("r2", "FAKE \ud83e", null), medicine("new-1", "\u0000", "2020-01-01"))));
        var base = new RecordRef("visit-check", 12);
        var draft = new DraftStore.Draft(base, "ab".repeat(32), plan.manifest(), LocalDate.of(2026, 3, 4), LocalDateTime.of(2026, 3, 4, 10, 0, 0, 123_456_000), patch);
        var fresh = new DraftStore.Draft(null, null, plan.manifest(), LocalDate.of(2026, 3, 5), LocalDateTime.of(2026, 3, 5, 10, 0), AnswerPatch.NONE);
        database.commit(() -> {
            database.drafts.keep(128, PROVIDER, PATIENT, "visit-check", new DraftStore.Draft(base, "00", plan.manifest(), LocalDate.of(2026, 3, 3), NOW.withNano(0), AnswerPatch.NONE));
            assertThat(database.drafts.find(128, PATIENT, "visit-check")).singleElement()
                    .satisfies(stored -> assertThat(stored.fingerprint()).isEqualTo("00"));
            // Hold the original entity in Hibernate's persistence context through the native upsert.
            var key = new NativeFormDraft.Key(128, PATIENT, "visit-check", base.source(), base.id());
            var managed = database.jpa.em.find(NativeFormDraft.class, key);
            assertThat(managed).isNotNull();
            assertThat(database.jpa.em.contains(managed)).isTrue();
            assertThat(database.jpa.em.find(NativeFormDraft.class,
                    new NativeFormDraft.Key(128, OTHER_PATIENT, "visit-check", base.source(), base.id()))).isNull();
            database.drafts.keep(128, PROVIDER, PATIENT, "visit-check", draft);
            assertThat(database.drafts.find(128, PATIENT, "visit-check")).containsExactly(draft);
            database.drafts.keep(128, PROVIDER, PATIENT, "visit-check", fresh);
            database.drafts.keep(129, PROVIDER, PATIENT, "visit-check", fresh);
            return null;
        });

        assertThat(database.drafts.find(128, PATIENT, "visit-check")).containsExactly(fresh, draft);
        assertThat(database.drafts.find(128, OTHER_PATIENT, "visit-check")).isEmpty();
        database.commit(() -> {
            database.drafts.discard(128, PATIENT, "visit-check", null);
            return null;
        });
        assertThat(database.drafts.find(128, PATIENT, "visit-check")).containsExactly(draft);
        assertThat(database.drafts.find(129, PATIENT, "visit-check")).containsExactly(fresh);
    }

    /** Two windows of one user on the same record have one place for a draft. Neither may lose what was typed in it without a word. */
    @Test
    void shouldKeepDraftOfOtherWindow_untilItIsTakenOver() {
        var base = new RecordRef("visit-check", 12);
        LocalDateTime start = LocalDateTime.of(2026, 3, 4, 10, 0, 0, 123_456_000);
        for (RecordRef record : new RecordRef[] {null, base}) {
            var first = draft(record, "first", start);
            var second = draft(record, "second", start.plusNanos(1_000));
            var later = draft(record, "later", start.plusMinutes(1));
            assertThat(keep(first, null)).isTrue();
            assertThat(keep(second, null)).isFalse();
            var differentDay = new DraftStore.Draft(record, first.fingerprint(), first.manifest(), first.openingDay().plusDays(1),
                    first.kept(), first.patch());
            assertThat(keep(differentDay, null)).isFalse();
            assertThat(keep(second, start.minusNanos(1_000))).isFalse();
            assertThat(drafts(record)).containsExactly(first);

            // The first window goes on. The second one has taken over the draft and is refused from then on.
            assertThat(keep(later, first.kept())).isTrue();
            assertThat(keep(second, first.kept())).isFalse();
            assertThat(drafts(record)).containsExactly(later);
            // The answer to the last request was lost and the window sends it again.
            assertThat(keep(later, later.kept())).isTrue();

            assertThat(discard(record, first.kept())).isFalse();
            assertThat(drafts(record)).containsExactly(later);
            assertThat(discard(record, later.kept())).isTrue();
            assertThat(discard(record, later.kept())).isFalse();
            assertThat(drafts(record)).isEmpty();
            // The draft that this window names was discarded elsewhere. What is typed here is still worth keeping.
            assertThat(keep(second, later.kept())).isTrue();
            assertThat(drafts(record)).containsExactly(second);
        }
        assertThat(database.drafts.find(128, PATIENT, "visit-check")).hasSize(2);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_draft WHERE demographic_no = ?", PATIENT)).isEqualTo("2");
    }

    /** One statement decides: a check before it would let both windows find the place free. */
    @Test
    void shouldKeepOneDraft_whenTwoWindowsSaveAtOnce() throws Exception {
        LocalDateTime start = LocalDateTime.of(2026, 3, 4, 10, 0);
        try (var windows = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 20; round++) {
                LocalDateTime kept = start.plusMinutes(round);
                LocalDateTime before = round == 0 ? null : drafts(null).getFirst().kept();
                var gate = new java.util.concurrent.CyclicBarrier(2);
                var saves = new java.util.ArrayList<java.util.concurrent.Future<Boolean>>();
                for (int window = 1; window <= 2; window++) {
                    var draft = draft(null, "window " + window, kept.plusSeconds(window));
                    saves.add(windows.submit(() -> {
                        gate.await();
                        return keep(draft, before);
                    }));
                }
                boolean one = saves.get(0).get();
                boolean two = saves.get(1).get();
                assertThat(one ^ two).as("round %d", round).isTrue();
                assertThat(drafts(null)).containsExactly(draft(null, one ? "window 1" : "window 2", kept.plusSeconds(one ? 1 : 2)));
            }
        }
    }

    private DraftStore.Draft draft(RecordRef base, String text, LocalDateTime kept) {
        return new DraftStore.Draft(base, base == null ? null : Integer.toHexString(text.hashCode()), plan.manifest(), kept.toLocalDate(), kept, new AnswerPatch(Map.of("comments", Answer.of(text)), Map.of()));
    }

    private List<DraftStore.Draft> drafts(RecordRef base) {
        return database.drafts.find(128, PATIENT, "visit-check").stream().filter(draft -> java.util.Objects.equals(draft.base(), base)).toList();
    }

    private boolean keep(DraftStore.Draft draft, LocalDateTime replaces) {
        return database.commit(() -> database.drafts.keep(128, PROVIDER, PATIENT, "visit-check", draft, replaces));
    }

    private boolean discard(RecordRef base, LocalDateTime kept) {
        return database.commit(() -> database.drafts.discard(128, PATIENT, "visit-check", base, kept));
    }

    @Test
    void shouldStoreDeliveryOnce_perEffect() {
        var receipt = java.util.UUID.randomUUID();
        var sent = new DeliveryStore.Delivery(receipt, "notify", "message.send@1", PATIENT, 128, PROVIDER, new RecordRef("visit-check", 3), DeliveryStore.State.ACKNOWLEDGED, "ab".repeat(32),
                "{\"text\":\"" + "\uD83D\uDE00" + "\"}", null);
        var other = new DeliveryStore.Delivery(receipt, "letter", "message.send@1", PATIENT, 128, PROVIDER, null, DeliveryStore.State.FAILED, "ab".repeat(32), null, "{\"id\":1}");
        database.commit(() -> {
            database.deliveries.write(sent);
            database.deliveries.write(other);
            return null;
        });

        assertThat(database.deliveries.find(receipt)).containsExactly(sent, other);
        assertThatThrownBy(() -> database.commit(() -> {
            database.deliveries.write(sent);
            return null;
        })).isInstanceOf(StoreRefusal.class);
        assertThat(database.deliveries.find(java.util.UUID.randomUUID())).isEmpty();
    }
}
