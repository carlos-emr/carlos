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

import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Site decisions on a disposable, migrated database. No package bytes are changed. */
@Tag("integration")
class WriterBindingsIntegrationTest {
    private static final String INVENTORY = "/native-forms/samples/inventory.json";
    private static final String TABLES = "/native-forms/samples/tables.sql";
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 8, 8, 10, 30);
    private final FormPlan mapping = SamplePackage.plan("shape-map");
    private StoreDatabase database;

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

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void shouldKeepSharedRevisions_whenLegacyTableWasMissingOrEmpty(boolean exists) {
        if (exists) database.script(TABLES);
        database.grant(INVENTORY);
        var decision = activate();
        assertThat(decision).isEqualTo(new WriterBindings.Decision(true, null));
        var plan = mapping.genericWriter();
        assertThat(plan.readerFor("fakeShapes")).isSameAs(mapping);
        assertThat(plan.manifest()).isEqualTo(mapping.manifest());
        assertThat(plan.numbering()).isEqualTo(mapping.id());
        var answers = new Answers(Map.of("outline", Answer.of("false"), "remark", Answer.of("")), Map.of());
        var first = database.save(database.generic, plan, StoreDatabase.revision(null, answers, Map.of(), NOW));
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
    void shouldLeaveNoDecision_whenInventoryIsIncompleteOrRefused() {
        assertThat(activate().problem()).contains("fakeShapes");
        database.grant(INVENTORY);
        assertThat(database.inventory.writers(List.of(mapping), null, List.of("fakeShapes"), false)
                .get(mapping.id()).problem()).contains("refused");
        assertThat(database.inventory.writers(List.of(), null, List.of(), true)).doesNotContainKey(mapping.id());
    }
}
