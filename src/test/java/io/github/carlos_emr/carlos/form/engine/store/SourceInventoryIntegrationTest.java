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
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.carlos_emr.carlos.form.engine.compiler.SamplePackage;
import io.github.carlos_emr.carlos.form.engine.plan.FormPlan;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/** What a site inventory may change, and what it may not. */
@Tag("integration")
class SourceInventoryIntegrationTest {
    private StoreDatabase database;

    @BeforeEach
    void open() {
        database = new StoreDatabase(StoreDatabase.PACKAGED);
        for (String table : List.of("formFakeOne", "formFakeTwo")) {
            database.table("CREATE TABLE " + table + " (ID int NOT NULL AUTO_INCREMENT PRIMARY KEY, demographic_no int NOT NULL, kind varchar(10)) ENGINE=InnoDB");
        }
    }

    @AfterEach
    void close() throws Exception {
        if (database == null) return;
        database.close();
    }

    private static JsonNode inventory(String... sources) {
        return SamplePackage.parse("{'format':1,'sources':[" + String.join(",", sources) + "]}");
    }

    private static String source(String key, String table, String write, String more) {
        return "{'key':'%s','label':'FAKE','names':['Fake'],'write':'%s','relations':{'record':{'table':'%s'}%s}}".formatted(key, write, table, more);
    }

    private List<SourceInventory.Problem> apply(String province, String... sources) {
        return database.inventory.apply(inventory(sources), province);
    }

    private Map<String, String> row(String key) {
        return database.rows("SELECT * FROM native_form_source WHERE source_key = ?", key).getFirst();
    }

    private String count(String key) {
        return database.one("SELECT COUNT(*) FROM native_form_source WHERE source_key = ?", key);
    }

    @Test
    void shouldVerifyWithoutInstallingOrUpdating_whenReadingForReports() {
        String source = source("fakeOne", "formFakeOne", "append", "");
        JsonNode original = inventory(source);
        assertThat(database.inventory.verify(original, "ON")).extracting(SourceInventory.Problem::source).containsExactly("fakeOne");
        assertThat(count("fakeOne")).isEqualTo("0");
        assertThat(database.inventory.apply(original, "ON")).isEmpty();
        var before = row("fakeOne");
        assertThat(database.inventory.verify(original, "ON")).isEmpty();
        var restricted = inventory(source.replace("'label'", "'access':{'authorOnly':true},'label'"));
        assertThat(database.inventory.verify(restricted, "ON")).extracting(SourceInventory.Problem::source).containsExactly("fakeOne");
        assertThat(row("fakeOne")).isEqualTo(before);
    }

    @Test
    void shouldChangeNothing_whenAppliedAgain() {
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", ""))).isEmpty();
        // A second write would set a new date.
        database.sql("UPDATE native_form_source SET lastUpdateDate = '2001-01-01 00:00:00' WHERE source_key = 'fakeOne'");
        var first = row("fakeOne");
        assertThat(first.get("relations")).isEqualTo("{\"record\":{\"table\":\"formFakeOne\",\"id\":\"ID\",\"patient\":\"demographic_no\"}}");

        assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", ""))).isEmpty();
        assertThat(database.inventory.apply(null, "ON")).isEmpty();
        assertThat(apply("ON")).isEmpty();

        assertThat(row("fakeOne")).isEqualTo(first);
    }

    /** The administration report tells the clinic when its own choice does not hold. */
    @Test
    void shouldKnowTheChoiceOfTheSite_whenItRepeatsWhatWasThere() {
        String same = source("fakeOne", "formFakeOne", "append", "");
        apply("ON", same);
        database.sql("UPDATE native_form_source SET lastUpdateUser = 'system' WHERE source_key = 'fakeOne'");
        String shipped = row("fakeOne").get("relations");
        assertThat(database.inventory.siteKeys()).doesNotContain("fakeOne");

        assertThat(apply("ON", same)).isEmpty();

        assertThat(database.inventory.siteKeys()).contains("fakeOne");
        assertThat(row("fakeOne").get("relations")).isEqualTo(shipped);
    }

    @Test
    void shouldApplyOnlySources_ofThisProvince() {
        String bc = source("fakeOne", "formFakeOne", "append", "").replace("'write'", "'provinces':['BC'],'write'");
        assertThat(apply("ON", bc, source("fakeTwo", "formFakeTwo", "append", ""))).isEmpty();
        assertThat(count("fakeOne") + count("fakeTwo")).isEqualTo("01");
        assertThat(apply("BC", bc)).isEmpty();
        assertThat(count("fakeOne")).isEqualTo("1");
    }

    @Test
    void shouldRefuseOnlyTheWrongSource_whenRowsAlreadyHaveAnOwner() {
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", ""))).isEmpty();
        var first = row("fakeOne");

        var problems = apply("ON", source("fakeOne", "formFakeTwo", "append", ""), source("fakeCopy", "formFakeOne", "append", ""), source("fakeTwo", "formFakeTwo", "append", ""));

        assertThat(problems).extracting(SourceInventory.Problem::source).containsExactly("fakeOne", "fakeCopy");
        assertThat(row("fakeOne")).isEqualTo(first);
        assertThat(count("fakeCopy") + count("fakeTwo")).isEqualTo("01");
    }

    @Test
    void shouldShareRelation_betweenDifferentFixedColumns() {
        String shared = source("fakeA", "formFakeOne", "append", "").replace("'table':'formFakeOne'", "'table':'formFakeOne','match':{'kind':'%s'}");

        assertThat(apply("ON", shared.formatted("a"), shared.replace("fakeA", "fakeB").formatted("b"), shared.replace("fakeA", "fakeC").formatted("a")))
                .extracting(SourceInventory.Problem::source).containsExactly("fakeC");

        database.sql("INSERT INTO formFakeOne (ID, demographic_no, kind) VALUES (7, ?, 'b')", StoreDatabase.PATIENT);
        assertThat(database.inventory.keyOf("formFakeOne", StoreDatabase.PATIENT, 7)).contains("fakeB");
        assertThat(database.inventory.keyOf("formFakeOne", StoreDatabase.OTHER_PATIENT, 7)).isEmpty();
    }

    @Test
    void shouldAllocateUniqueIds_whenFrozenSourcesShareATable() throws Exception {
        database.sql("INSERT INTO formFakeOne (ID, demographic_no, kind) VALUES (7, ?, 'a')", PATIENT);
        String shared = source("fakeA", "formFakeOne", "frozen", "").replace("'table':'formFakeOne'", "'table':'formFakeOne','match':{'kind':'%s'}");
        assertThat(apply("ON", shared.formatted("a"), shared.replace("fakeA", "fakeB").formatted("b"),
                source("fakeOther", "formFakeTwo", "frozen", ""))).isEmpty();

        FormPlan plan = SamplePackage.plan("visit-check");
        var first = save(plan, "fakeA");
        var second = save(plan, "fakeB");
        assertThat(first.result()).isEqualTo(new RecordRef("fakeA", 8));
        assertThat(second.result()).isEqualTo(new RecordRef("fakeB", 9));
        assertThat(database.inventory.nextId("fakeOther")).isEqualTo(1);
        var start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var pending = List.of("fakeA", "fakeB").stream().map(key -> pool.submit(() -> {
                start.await();
                return save(plan, key);
            })).toList();
            start.countDown();
            var a = pending.getFirst().get(60, TimeUnit.SECONDS);
            var b = pending.getLast().get(60, TimeUnit.SECONDS);
            assertThat(List.of(a.result().id(), b.result().id())).containsExactlyInAnyOrder(10, 11);
            for (var receipt : List.of(first, second, a, b)) {
                var found = database.commit(() -> database.ledger.receipt(receipt.id()));
                assertThat(found).contains(receipt);
            }
        }
        assertThat(database.inventory.nextId("fakeA")).isEqualTo(12);
        try (var pool = Executors.newFixedThreadPool(4)) {
            var claims = new java.util.ArrayList<java.util.concurrent.Future<Integer>>();
            for (int i = 0; i < 24; i++) {
                String source = i % 2 == 0 ? "fakeA" : "fakeB";
                claims.add(pool.submit(() -> database.inventory.nextId(source)));
            }
            var allocated = new java.util.TreeSet<Integer>();
            for (var claim : claims) allocated.add(claim.get(60, TimeUnit.SECONDS));
            assertThat(allocated).containsExactlyElementsOf(java.util.stream.IntStream.range(13, 37).boxed().toList());
        }
    }

    @Test
    void shouldRetryOnlyRolledBackCounterConflicts_whenMariaDbRejectsALockingRead() {
        assertThat(apply("ON", source("fakeA", "formFakeOne", "frozen", ""))).isEmpty();
        var counter = org.mockito.Mockito.spy(database.persistence);
        var inventory = new SourceInventory(counter, database.tables, database.manager);
        var changed = new jakarta.persistence.PersistenceException(new java.sql.SQLException("FAKE conflict", "HY000", 1020));
        var unrelated = new jakarta.persistence.PersistenceException(new java.sql.SQLException("FAKE error", "HY000", 1000));
        org.mockito.Mockito.doThrow(changed).doCallRealMethod().doThrow(unrelated).doThrow(changed)
                .when(counter).rows(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(List.of("fakeA")));
        assertThat(inventory.nextId("fakeA")).isOne();
        assertThatThrownBy(() -> inventory.nextId("fakeA")).isInstanceOf(StoreRefusal.class).hasMessageContaining("1000");
        assertThatThrownBy(() -> inventory.nextId("fakeA")).isInstanceOf(StoreRefusal.class).hasMessageContaining("1020");
        org.mockito.Mockito.verify(counter, org.mockito.Mockito.times(8))
                .rows(org.mockito.ArgumentMatchers.anyString(), org.mockito.ArgumentMatchers.eq(List.of("fakeA")));
        assertThat(database.inventory.nextId("fakeA")).isEqualTo(2);
        assertThatThrownBy(() -> database.inventory.nextId("fakeMissing")).isInstanceOfSatisfying(StoreRefusal.class,
                failure -> assertThat(failure.code()).isEqualTo(StoreRefusal.Code.READ_ONLY));
    }

    private FormLedger.Receipt save(FormPlan plan, String source) {
        // Allocate before the patient lock so that the two requests also exercise the counter concurrently.
        int number = database.inventory.nextId(source);
        var answers = new Answers(Map.of("comments", Answer.of(source)), Map.of());
        var revision = StoreDatabase.revision(null, answers, Map.of(), LocalDateTime.of(2026, 3, 4, 10, 20));
        return database.commit(() -> {
            database.ledger.lockPatient(PATIENT);
            var record = database.generic.begin(plan, revision, revision.recorded(), source, null, number, Snapshot.EMPTY);
            var receipt = StoreDatabase.receipt(plan, revision, record.ref(), UUID.randomUUID());
            database.ledger.write(receipt);
            return receipt;
        });
    }

    @Test
    void shouldNameTheKey_whenRelationIsRegisteredAsWhole() {
        // As the migration does it for every form table of the site.
        assertThat(apply("ON", source("formFakeOne", "formFakeOne", "none", ""))).isEmpty();
        String part = source("fakePart", "formFakeOne", "append", "").replace("'table':'formFakeOne'", "'table':'formFakeOne','match':{'kind':'a'}");
        String whole = source("fakeWhole", "formFakeOne", "append", "");

        assertThat(apply("ON", whole, part, source("fakeTwo", "formFakeTwo", "append", "")))
                .containsExactly(new SourceInventory.Problem("fakeWhole", "The relation formFakeOne is registered as formFakeOne; use that key"),
                        new SourceInventory.Problem("fakePart", "The relation formFakeOne is registered as formFakeOne; use that key"));

        assertThat(count("fakeWhole") + count("fakePart") + count("fakeTwo")).isEqualTo("001");
        assertThat(apply("ON", source("formFakeOne", "formFakeOne", "append", ""))).isEmpty();
        assertThat(row("formFakeOne")).containsEntry("write_mode", "append");
    }

    @Test
    void shouldRefusePartOfPart_whenOneRowWouldBelongToBoth() {
        String shared = source("fakeA", "formFakeOne", "append", "").replace("'table':'formFakeOne'", "'table':'formFakeOne','match':{%s}");

        assertThat(apply("ON", shared.formatted("'kind':'a'"), shared.replace("fakeA", "fakeB").formatted("'kind':'a','demographic_no':'5'"),
                shared.replace("fakeA", "fakeC").formatted("'demographic_no':'5'"), shared.replace("fakeA", "fakeD").formatted("'kind':'b','demographic_no':'5'")))
                .extracting(SourceInventory.Problem::source).containsExactly("fakeB", "fakeC");
    }

    @Test
    void shouldNotTakeRecordsOutOfTheChart_whenSourceIsLimitedLater() {
        assertThat(apply("ON", source("formFakeOne", "formFakeOne", "append", ""))).isEmpty();
        var first = row("formFakeOne");
        String part = source("formFakeOne", "formFakeOne", "append", "").replace("'table':'formFakeOne'", "'table':'formFakeOne','match':{'kind':'a'}");
        database.sql("INSERT INTO formFakeOne (demographic_no, kind) VALUES (?, 'a')", PATIENT);
        // The value is not known, so the record would not match any more.
        int unknown = database.sql("INSERT INTO formFakeOne (demographic_no, kind) VALUES (?, NULL)", PATIENT);

        assertThat(apply("ON", part)).containsExactly(new SourceInventory.Problem("formFakeOne", "The source has saved records that do not match"));
        assertThat(row("formFakeOne")).isEqualTo(first);

        database.sql("UPDATE formFakeOne SET kind = 'A' WHERE ID = ?", unknown);
        assertThat(apply("ON", part)).hasSize(1);
        database.sql("DELETE FROM formFakeOne WHERE ID = ?", unknown);
        assertThat(apply("ON", part)).isEmpty();
        assertThat(row("formFakeOne").get("relations")).contains("\"match\":{\"kind\":\"a\"}");
    }

    @Test
    void shouldNeverThawOrLowerMark_ofFrozenSource() {
        for (int i = 0; i < 3; i++) database.sql("INSERT INTO formFakeOne (demographic_no) VALUES (?)", PATIENT);
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "frozen", ""))).isEmpty();
        assertThat(row("fakeOne")).containsEntry("high_water_id", "3").containsEntry("next_id", "4");

        assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", ""))).hasSize(1);
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "none", ""))).hasSize(1);
        assertThat(row("fakeOne")).containsEntry("write_mode", "frozen");
        // Also when the last rows are gone and the counter starts again.
        database.sql("DELETE FROM formFakeOne WHERE ID > 1");
        database.sql("ALTER TABLE formFakeOne AUTO_INCREMENT = 2");
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "frozen", ""))).isEmpty();
        assertThat(row("fakeOne")).containsEntry("high_water_id", "3").containsEntry("next_id", "4");
    }

    @Test
    void shouldKeepGrantedRole_andLeaveOutOneThatNeverExisted() {
        String child = ",'marks':{'table':'formFakeTwo','owner':'demographic_no'},'gone':{'table':'formFakeNever','owner':'x'}";
        assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", child))).isEmpty();
        assertThat(row("fakeOne").get("relations")).contains("\"marks\"").doesNotContain("gone");

        database.sql("RENAME TABLE formFakeTwo TO formFakeAway");
        try {
            assertThat(apply("ON", source("fakeOne", "formFakeOne", "append", child))).isEmpty();
            assertThat(row("fakeOne").get("relations")).contains("\"marks\"").doesNotContain("gone");
        } finally {
            database.sql("RENAME TABLE formFakeAway TO formFakeTwo");
        }
    }
}
