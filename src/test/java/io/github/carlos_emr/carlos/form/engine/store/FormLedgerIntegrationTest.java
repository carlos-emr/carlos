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
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.Parameter;
import org.junit.jupiter.params.ParameterizedClass;
import org.junit.jupiter.params.provider.ValueSource;

/** Whole saves as a caller makes them: repeated, concurrent, failed in the middle, and answered too late. */
@Tag("integration")
@EnabledIfSystemProperty(named = StoreDatabase.PROPERTY, matches = ".+")
@ParameterizedClass
@ValueSource(strings = {StoreDatabase.PACKAGED, StoreDatabase.TRADITIONAL})
class FormLedgerIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 3, 4, 10, 20, 30);
    private static final String COUNTS = "SELECT CONCAT_WS(',', (SELECT COUNT(*) FROM formFakeShapes), (SELECT COUNT(*) FROM formFakeShapeMarks), (SELECT COUNT(*) FROM native_form_revision WHERE demographic_no = "
            + PATIENT + "), (SELECT COUNT(*) FROM native_form_answer WHERE demographic_no = " + PATIENT + "), (SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = " + PATIENT + "))";
    private final FormPlan shapes = SamplePackage.plan("shape-map");
    private final FormPlan visit = SamplePackage.plan("visit-check");

    @Parameter
    String mode;
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(mode);
        database.script("/native-forms/samples/tables.sql");
        database.grant("/native-forms/samples/inventory.json");
    }

    @AfterEach
    void close() throws Exception {
        database.close();
    }

    private FormBackend backend(FormPlan plan) {
        return plan == visit ? database.generic : database.mapped;
    }

    private static Revision revision(FormPlan plan, StoredRecord base, String text) {
        String linkId = plan.id().equals("visit-check") ? "comments" : "remark";
        var values = new java.util.LinkedHashMap<String, Answer>(base == null ? Map.of() : base.answers().values());
        values.put(linkId, Answer.of(text));
        if (plan.id().equals("shape-map") && base == null) values.put("circleSeen", Answer.YES);
        return StoreDatabase.revision(base, new Answers(values, Map.of()), Map.of("layout_version", "2"), NOW);
    }

    /** A save in the order of the engine: patient, receipt, newest revision, rows, ledger. Empty when somebody else was first. */
    private Optional<RecordRef> saveOnce(FormPlan plan, Revision revision, UUID id) {
        return database.commit(() -> {
            database.ledger.lockPatient(revision.demographicNo());
            var known = database.ledger.receipt(id);
            if (known.isPresent()) return Optional.of(known.get().result());
            if (revision.base() != null) {
                RecordRef base = revision.base().ref();
                database.ledger.lockPatient(revision.demographicNo());
                if (!backend(plan).newest(plan, PATIENT, base).equals(base)) return Optional.empty();
            }
            var stored = backend(plan).append(plan, revision);
            database.ledger.write(StoreDatabase.receipt(plan, revision, stored.ref(), id));
            return Optional.of(stored.ref());
        });
    }

    @Test
    void shouldReturnFirstResult_forRepeatedReceipt() {
        for (FormPlan plan : List.of(shapes, visit)) {
            UUID id = UUID.randomUUID();
            var revision = revision(plan, null, "one");
            var first = saveOnce(plan, revision, id).orElseThrow();
            String counts = database.one(COUNTS);

            // The answer to the first request was lost, so the browser sends the same request again.
            assertThat(saveOnce(plan, revision, id)).contains(first);

            assertThat(database.one(COUNTS)).isEqualTo(counts);
            FormLedger.Receipt expected = StoreDatabase.receipt(plan, revision, first, id);
            assertThat(database.<Optional<FormLedger.Receipt>>commit(() -> database.ledger.receipt(id))).contains(expected);
        }
    }

    @Test
    void shouldLeaveNothing_whenWorkFailsAfterAppend() {
        String before = database.one(COUNTS);
        for (FormPlan plan : List.of(shapes, visit)) {
            assertThatThrownBy(() -> database.commit(() -> {
                backend(plan).append(plan, revision(plan, null, "one"));
                throw new IllegalStateException("effect failed");
            })).hasMessage("effect failed");
            assertThatThrownBy(() -> database.commit(() -> {
                var revision = revision(plan, null, "one");
                var stored = backend(plan).append(plan, revision);
                var receipt = StoreDatabase.receipt(plan, revision, stored.ref(), UUID.randomUUID());
                database.ledger.write(receipt);
                database.ledger.write(new FormLedger.Receipt(UUID.randomUUID(), receipt.securityNo(), receipt.providerNo(), receipt.demographicNo(), receipt.result(), 0, receipt.formId(),
                        receipt.edition(), receipt.manifest(), receipt.command()));
                return null;
            })).isInstanceOf(StoreRefusal.class);
        }
        assertThat(database.one(COUNTS)).isEqualTo(before);
        assertThat(database.pooledMode()).isEqualTo(database.jdbc.sql("SELECT @@SESSION.sql_mode").query(String.class).single());
    }

    @Test
    void shouldSaveOnlyOne_whenTwoEditSameBase() throws Exception {
        for (FormPlan plan : List.of(shapes, visit)) {
            var ref = saveOnce(plan, revision(plan, null, "base"), UUID.randomUUID()).orElseThrow();
            var base = backend(plan).read(plan, PATIENT, ref).orElseThrow();
            var start = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(4)) {
                var results = List.of("a", "b", "c", "d").stream().map(text -> pool.submit(() -> {
                    start.await();
                    return saveOnce(plan, revision(plan, base, text), UUID.randomUUID());
                })).toList();
                start.countDown();
                int saved = 0;
                for (var result : results) if (result.get(60, TimeUnit.SECONDS).isPresent()) saved++;
                assertThat(saved).isEqualTo(1);
            }
            assertThat(backend(plan).newest(plan, PATIENT, ref)).isNotEqualTo(ref);
        }
    }

    @Test
    void shouldSaveOnce_whenSameReceiptArrivesTwiceAtOnce() throws Exception {
        for (FormPlan plan : List.of(shapes, visit)) {
            String before = database.one("SELECT COUNT(*) FROM native_form_ledger WHERE demographic_no = ?", PATIENT);
            UUID id = UUID.randomUUID();
            var revision = revision(plan, null, "one");
            var start = new CountDownLatch(1);
            try (var pool = Executors.newFixedThreadPool(3)) {
                var results = List.of(1, 2, 3).stream().map(number -> pool.submit(() -> {
                    start.await();
                    return saveOnce(plan, revision, id).orElseThrow();
                })).toList();
                start.countDown();
                var first = results.getFirst().get(60, TimeUnit.SECONDS);
                for (var result : results) assertThat(result.get(60, TimeUnit.SECONDS)).isEqualTo(first);
            }
            assertThat(database.one("SELECT COUNT(*) - ? FROM native_form_ledger WHERE demographic_no = ?", before, PATIENT)).isEqualTo("1");
        }
    }

    @Test
    void shouldRefusePatient_whoDoesNotExist() {
        assertThatThrownBy(() -> database.commit(() -> {
            database.ledger.lockPatient(OTHER_PATIENT + 100);
            return null;
        })).isInstanceOf(SecurityException.class);
    }

    // ---- what the chart lists

    @Test
    void shouldListRecordsOfAllSources_withOneFailure() {
        var first = saveOnce(shapes, revision(shapes, null, "one"), UUID.randomUUID()).orElseThrow();
        var second = saveOnce(shapes, revision(shapes, database.mapped.read(shapes, PATIENT, first).orElseThrow(), "two"), UUID.randomUUID()).orElseThrow();
        var other = saveOnce(visit, revision(visit, null, "three"), UUID.randomUUID()).orElseThrow();
        database.sql("INSERT INTO formFakeShapes (demographic_no, provider_no, formCreated, formEdited) VALUES (?, 'x', '0000-00-00', '2001-01-01')", OTHER_PATIENT);
        database.table("CREATE TABLE formFakeOld (id int NOT NULL AUTO_INCREMENT PRIMARY KEY, Demographic_No int, formEdited varchar(20)) ENGINE=MyISAM");
        int old = database.sql("INSERT INTO formFakeOld (Demographic_No, formEdited) VALUES (?, 'yesterday')", PATIENT);
        var shape = database.directory.source("fakeShapes").orElseThrow();
        var plain = new HistorySource("formFakeOld", "FAKE old", java.util.Set.of(), "carlos",
                Map.of("record", new HistorySource.Relation("formFakeOld", "id", "demographic_no", null, null, "formedited", null, Map.of())), false, shape.access(), shape.listing(), HistorySource.Write.NONE, 0);
        var missing = new HistorySource("formFakeGone", "FAKE gone", java.util.Set.of(), "carlos",
                Map.of("record", new HistorySource.Relation("formFakeGone", "id", "demographic_no", null, null, null, null, Map.of())), false, shape.access(), shape.listing(), HistorySource.Write.NONE, 0);

        var chart = database.directory.chartRecords(List.of(shape, plain, missing), PATIENT);

        assertThat(chart.get("fakeShapes").records()).extracting(record -> record.ref().id()).containsExactly(second.id(), first.id());
        assertThat(chart.get("fakeShapes").records()).extracting(RecordSummary::latest).containsExactly(true, false);
        assertThat(chart.get("fakeShapes").records().getFirst().manifest()).isEqualTo(shapes.manifest());
        assertThat(chart.get("formFakeOld").records()).containsExactly(new RecordSummary(new RecordRef("formFakeOld", old), null, null, null, null, null, "unknown", null, true));
        assertThat(chart.get("formFakeGone").failure().reason()).isEqualTo(StorageMismatch.Reason.RELATION_MISSING);
        assertThat(database.directory.engineRecords(PATIENT)).singleElement().satisfies(record -> {
            assertThat(record.ref()).isEqualTo(other);
            assertThat(record.formKey()).isEqualTo("visit-check");
            assertThat(record.complete()).isFalse();
        });
        assertThat(database.directory.releaseLabel("visit-check")).contains(visit.registration().names().get(visit.language()));
    }

    @Test
    void shouldReadNamedColumns_ofOneRowOfThisPatient() throws Exception {
        int row = database.sql("INSERT INTO formFakeShapes (demographic_no, formCreated, area, remark, outline) VALUES (?, '0000-00-00', NULL, 'FAKE  é ', 1)", PATIENT);
        int other = database.sql("INSERT INTO formFakeShapes (demographic_no, remark) VALUES (?, 'FAKE other')", OTHER_PATIENT);
        var source = database.directory.source("fakeShapes").orElseThrow();

        assertThat(database.directory.columns(source, row, PATIENT, List.of("remark", "area", "OUTLINE", "formCreated")))
                .isEqualTo(Map.of("remark", "FAKE  é ", "OUTLINE", "1", "formCreated", "0000-00-00"));
        database.table("CREATE TABLE formFakeScale (id int NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int, weight float, exact_weight decimal(5,2))");
        int scale = database.sql("INSERT INTO formFakeScale (demographic_no, weight, exact_weight) VALUES (?, 0.1, 70.50)", PATIENT);
        var scales = new HistorySource("formFakeScale", "FAKE scale", java.util.Set.of(), "carlos", Map.of("record", new HistorySource.Relation("formFakeScale", "id", "demographic_no", null, null, null, null, Map.of())),
                false, source.access(), source.listing(), HistorySource.Write.NONE, 0);
        assertThat(database.directory.columns(scales, scale, PATIENT, List.of("weight", "exact_weight"))).isEqualTo(Map.of("weight", "0.1", "exact_weight", "70.50"));
        assertThatThrownBy(() -> database.directory.columns(source, other, PATIENT, List.of("remark"))).isInstanceOf(StorageMismatch.class).hasMessageNotContaining("FAKE");
        assertThatThrownBy(() -> database.directory.columns(source, row, PATIENT, List.of("remark` FROM demographic -- "))).isInstanceOf(StorageMismatch.class);
    }

    @Test
    void shouldListManySources_withOneStatement() {
        var sources = database.directory.sources();
        assertThat(sources).hasSizeGreaterThan(40);
        database.directory.chartRecords(sources, PATIENT);
        long start = System.nanoTime();
        var chart = database.directory.chartRecords(sources, PATIENT);
        assertThat(chart).hasSameSizeAs(sources);
        // Migration 104 also enters a source whose relation only an import brings. It must not disturb the others.
        var existing = database.rows("SELECT TABLE_NAME AS name FROM information_schema.TABLES WHERE TABLE_SCHEMA = DATABASE()").stream().map(row -> row.get("name")).toList();
        assertThat(sources).allSatisfy(source -> {
            var failure = chart.get(source.key()).failure();
            if (existing.contains(source.relations().get("record").table())) assertThat(failure).isNull();
            else assertThat(failure.reason()).isEqualTo(StorageMismatch.Reason.RELATION_MISSING);
        });
        // Generous, because a loaded test machine is slow. One statement for each source would take longer.
        assertThat(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start)).isLessThan(3000);
    }
}
