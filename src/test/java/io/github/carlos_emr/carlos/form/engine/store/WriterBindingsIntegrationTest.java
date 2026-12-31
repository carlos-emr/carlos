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

import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.carlos_emr.carlos.form.OriginalFormTable;
import io.github.carlos_emr.carlos.form.StaleFormRevisionException;
import io.github.carlos_emr.carlos.form.engine.catalog.InstalledForms;
import io.github.carlos_emr.carlos.form.engine.catalog.SampleGeneration;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Site decisions on a disposable, migrated database. No package bytes are changed. */
@Tag("integration")
class WriterBindingsIntegrationTest {
    private static final String INVENTORY = "/native-forms/samples/inventory.json";
    private static final String TABLES = "/native-forms/samples/tables.sql";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 8, 10, 30);
    private final FormPlan mapping = SamplePackage.plan("shape-map");
    private StoreDatabase database;
    @TempDir
    Path directory;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.STRICT);
        clearBinding();
    }

    @AfterEach
    void close() throws Exception {
        if (database != null) {
            clearBinding();
            database.close();
        }
    }

    private void clearBinding() {
        database.sql("DELETE FROM native_form_binding WHERE form_key = ?", mapping.id());
    }

    private WriterBindings.Decision activate() {
        return database.inventory.writers(List.of(mapping), null, List.of(), false).get(mapping.id());
    }

    @Test
    void shouldKeepSharedRevisions_whenLegacyTableWasMissing() {
        sharedRevisions(false);
    }

    @Test
    void shouldKeepSharedRevisions_whenLegacyTableWasEmpty() {
        sharedRevisions(true);
    }

    private void sharedRevisions(boolean exists) {
        if (exists) database.script(TABLES);
        database.grant(INVENTORY);
        var decision = activate();
        assertThat(decision).isEqualTo(new WriterBindings.Decision(true, null));
        var plan = mapping.genericWriter();
        assertThat(plan.readerFor("fakeShapes")).isSameAs(mapping);
        assertThat(plan.manifest()).isEqualTo(mapping.manifest());
        assertThat(plan.numbering()).isEqualTo(mapping.id());
        // A second server sees the same database but has no CURRENT file or packages.
        var emptySite = SampleGeneration.open(directory, SamplePackage.compiler(), database.inventory, "ON");
        var originals = new OriginalFormTable(database.directory(), emptySite);
        originals.requireWritable("formFakeShapes");
        var answers = new Answers(Map.of("outline", Answer.of("false"), "remark", Answer.of("")), Map.of());
        var first = database.save(database.generic, plan, StoreDatabase.revision(null, answers, Map.of(), NOW));
        assertThatThrownBy(() -> originals.requireWritable("FORMFAKESHAPES")).isInstanceOf(StaleFormRevisionException.class);
        originals.requireWritable("formFakeShapeMarks");
        originals.requireWritable("formMMSE");
        var changed = new Answers(Map.of("outline", Answer.of("true"), "remark", Answer.of("FAKE")), Map.of());
        var second = database.save(database.generic, plan, StoreDatabase.revision(first, changed, Map.of(), NOW.plusMinutes(1)));
        assertThat(activate()).isEqualTo(decision);
        assertThat(database.inventory.writers(List.of(), null, List.of(), true)).containsEntry(mapping.id(), decision);
        assertThat(database.generic.read(plan, PATIENT, first.ref()).orElseThrow().answers()).isEqualTo(answers);
        assertThat(database.generic.latest(plan, PATIENT).orElseThrow().ref()).isEqualTo(second.ref());
        assertThat(database.generic.read(plan, OTHER_PATIENT, first.ref())).isEmpty();
        assertThat(database.one("SELECT evidence FROM native_form_binding WHERE form_key = ?", mapping.id())).contains(exists ? "empty" : "absent");
        if (!exists) database.script(TABLES);
        database.grant(INVENTORY);
        database.sql("INSERT INTO formFakeShapes (demographic_no) VALUES (?)", OTHER_PATIENT);
        assertThat(activate().problem()).contains("fakeShapes");
        assertThat(database.one("SELECT backend FROM native_form_binding WHERE form_key = ?", mapping.id())).isEqualTo("GENERIC");
        assertThatThrownBy(() -> database.save(database.mapped, mapping, StoreDatabase.revision(null, answers, Map.of(), NOW)))
                .isInstanceOf(StoreRefusal.class).hasMessageContaining("site writer");
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapes")).isEqualTo("1");
    }

    @Test
    void shouldRetainMappedWriter_whenOnlyAnotherPatientHasHistory() {
        database.script(TABLES);
        database.grant(INVENTORY);
        database.sql("INSERT INTO formFakeShapes (demographic_no) VALUES (?)", OTHER_PATIENT);
        assertThat(activate()).isEqualTo(new WriterBindings.Decision(false, null));
        database.sql("DELETE FROM formFakeShapes WHERE demographic_no = ?", OTHER_PATIENT);
        assertThat(activate().problem()).contains("MAPPED");
        assertThat(database.one("SELECT backend FROM native_form_binding WHERE form_key = ?", mapping.id())).isEqualTo("MAPPED");
    }

    @Test
    void shouldRejectAnOrphanedChild_whenNoParentCanIdentifyItsPatient() {
        database.script(TABLES);
        database.grant(INVENTORY);
        database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (17, 'Other', 'circle', 1)");
        var initial = activate();
        assertThat(initial.problem()).isNull();
        database.sql("INSERT INTO formFakeShapeMarks (shape_id, form_class, field_name, val) VALUES (17, 'FakeShapes', 'circle', 1)");
        assertThat(activate().problem()).contains("fakeShapes/marks");
        assertThat(database.one("SELECT COUNT(*) FROM formFakeShapeMarks")).isEqualTo("2");
    }

    @Test
    void shouldReopenAnExactRelease_whenTheReadOnlyCliStartsAfterASave() {
        var generation = new SampleGeneration(directory, 1);
        String digest = generation.add(SamplePackage.of("shape-map"), "active", SampleGeneration::grantShapes);
        generation.use();
        var site = SampleGeneration.open(directory, SamplePackage.compiler(), database.inventory, "ON");
        var plan = site.active(mapping.id()).orElseThrow();
        assertThat(plan.manifest()).isEqualTo(digest);
        assertThat(plan.numbering()).isEqualTo(mapping.id());
        var answers = new Answers(Map.of("remark", Answer.of("FAKE saved text")), Map.of());
        var saved = database.save(database.generic, plan, StoreDatabase.revision(null, answers, Map.of(), NOW));
        var cli = InstalledForms.readOnly(SamplePackage.compiler(), database.inventory, directory.toString(), "ON");
        var pinned = cli.release(saved.manifest()).orElseThrow();
        assertThat(pinned.numbering()).isEqualTo(mapping.id());
        assertThat(cli.reader("fakeShapes").orElseThrow().readerFor("fakeShapes").numbering()).isEqualTo("fakeShapes");
        assertThat(database.generic.read(pinned, PATIENT, saved.ref()).orElseThrow().answers()).isEqualTo(answers);
        assertThat(database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT)).isEqualTo("1");
    }

    @Test
    void shouldUseSharedStorage_whenThereIsNoSourceToFreeze() throws Exception {
        var continued = FakePlans.compile(SamplePackage.of("shape-map").continued(), directory);
        try (var stream = getClass().getResourceAsStream(INVENTORY)) {
            var inventory = new com.fasterxml.jackson.databind.ObjectMapper().readTree(stream);
            ((ObjectNode) inventory.at("/sources/0")).put("write", "frozen");
            database.grant(inventory);
            assertThat(database.inventory.verify(inventory, "ON")).isEmpty();
            assertThat(database.inventory.writers(List.of(continued), inventory, List.of(), false).get(continued.id()))
                    .isEqualTo(new WriterBindings.Decision(true, null));
            assertThat(database.inventory.find("fakeShapes")).isEmpty();
        }
    }

    @Test
    void shouldKeepOriginalAndContinuation_whenReactivatingAFrozenReader() throws Exception {
        database.script(TABLES);
        int id = database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, remark) VALUES (?, '7', 'FAKE old')", PATIENT);
        var continued = FakePlans.compile(SamplePackage.of("shape-map").continued(), directory);
        try (var stream = getClass().getResourceAsStream(INVENTORY)) {
            var inventory = new com.fasterxml.jackson.databind.ObjectMapper().readTree(stream);
            ((ObjectNode) inventory.at("/sources/0")).put("write", "frozen");
            database.grant(inventory);
            assertThat(database.inventory.writers(List.of(continued), inventory, List.of(), false).get(continued.id()))
                    .isEqualTo(new WriterBindings.Decision(false, null));
        }
        var original = database.continued.read(continued, PATIENT, new RecordRef("fakeShapes", id)).orElseThrow();
        var values = new java.util.LinkedHashMap<>(original.answers().values());
        values.put("remark", Answer.of("FAKE updated"));
        var saved = database.save(database.continued, continued, StoreDatabase.revision(original, new Answers(values, Map.of()), Map.of(), NOW));
        assertThat(database.inventory.writers(List.of(continued), null, List.of(), false).get(continued.id()).problem()).isNull();
        assertThat(database.one("SELECT remark FROM formFakeShapes WHERE ID = ?", id)).isEqualTo("FAKE old");
        assertThat(database.continued.read(continued, OTHER_PATIENT, saved.ref())).isEmpty();
        assertThat(database.one("SELECT backend FROM native_form_binding WHERE form_key = ?", mapping.id())).isEqualTo("CONTINUED");
    }

    @Test
    void shouldLeaveNoDecision_whenInventoryIsIncompleteOrRefused() {
        assertThat(activate().problem()).contains("fakeShapes");
        database.grant(INVENTORY);
        assertThat(database.inventory.writers(List.of(mapping), null, List.of("fakeShapes"), false)
                .get(mapping.id()).problem()).contains("refused");
        assertThat(database.inventory.writers(List.of(), null, List.of(), true)).doesNotContainKey(mapping.id());
    }
}
